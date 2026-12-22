package prog;

import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import prog.config.ConfigProvider;
import prog.config.OverlaySettings;
import prog.fm.FMHandle;
import prog.frame.Frame;
import prog.util.Logger;
import ui.base.DraggableOverlay;
import ui.util.NativeWindowStyle;

/**
 * 决定每个 overlay 该不该开、该不该可见。只在 EDT 上使用。
 *
 * 可见性每次都从当前状态重新算, 与窗口实际不符才改; 没有"上次隐藏了谁"的记录,
 * 所以切焦再快也不会留下该显示却看不见的窗口。
 */
public final class OverlayManager {
	private static final String TAG = "OverlayManager";
	/** 改了会影响所有面板的配置 */
	private static final Set<String> GLOBAL_KEYS = new HashSet<>(
			Arrays.asList("AAEnable", "simpleFont", "Interval", "voiceVolume", "ui_layout.cfg"));

	private final ConfigProvider config;
	private final Map<String, Entry> entries = new LinkedHashMap<>();
	private Frame last;
	private boolean focused = true;

	public OverlayManager(ConfigProvider config) {
		this.config = config;
	}

	/** @param switchKey 控制开关的配置键, 也是面板的名字 */
	public Entry add(String switchKey, OverlaySettings settings, Supplier<? extends DraggableOverlay> factory) {
		Entry entry = new Entry(switchKey, settings, factory);
		entries.put(switchKey, entry);
		return entry;
	}

	/** 游戏中定时调用: 有新数据就更新面板, 并让窗口与当前状态一致 */
	public void tick(Frame f, boolean focused) {
		boolean fresh = f != last;
		last = f;
		this.focused = focused;
		for (Entry e : entries.values())
			e.guard("更新", x -> x.tick(f, fresh));
	}

	/** 设置界面里的预览。changed 是改动过的配置键, null 表示全部刷新 */
	public void preview(FMHandle fm, Set<String> changed) {
		for (Entry e : entries.values())
			if (changed == null || changed.stream().anyMatch(e::dependsOn))
				e.guard("预览", x -> x.preview(fm));
	}

	/** 游戏中改了配置: 已打开的面板重读一遍 */
	public void reinit() {
		for (Entry e : entries.values())
			e.guard("刷新", Entry::reinit);
	}

	/** 热键显示/隐藏。切到别的程序时按键与 HUD 无关, 不响应 */
	public void toggle(String switchKey) {
		if (focused)
			entries.get(switchKey).wanted ^= true;
	}

	public void closeAll() {
		for (Entry e : entries.values())
			e.guard("关闭", Entry::endSession);
		last = null;
	}

	/** 没打开时返回 null */
	public DraggableOverlay get(String switchKey) {
		return entries.get(switchKey).instance;
	}

	public final class Entry {
		private final String key;
		private final OverlaySettings settings;
		private final Supplier<? extends DraggableOverlay> factory;
		private final List<String> interests = new ArrayList<>();
		private boolean startsHidden;

		private DraggableOverlay instance;
		/** 用户想不想看到它; 与焦点无关 */
		private boolean wanted = true;
		/** 本局建窗失败过, 不再重试 */
		private boolean broken;
		private String lastError;

		private Entry(String key, OverlaySettings settings, Supplier<? extends DraggableOverlay> factory) {
			this.key = key;
			this.settings = settings;
			this.factory = factory;
			interests.add(key);
		}

		/** 除自己的开关外, 以这些前缀开头的配置改了也要刷新预览 */
		public Entry withInterest(String... prefixes) {
			interests.addAll(Arrays.asList(prefixes));
			return this;
		}

		/** 开局不显示, 按热键才出来 */
		public Entry startsHidden() {
			startsHidden = true;
			wanted = false;
			return this;
		}

		private boolean dependsOn(String changedKey) {
			return GLOBAL_KEYS.contains(changedKey) || changedKey.startsWith("Global")
					|| changedKey.startsWith("font") || interests.stream().anyMatch(changedKey::startsWith);
		}

		private boolean enabled() {
			return Boolean.parseBoolean(config.getConfig(key));
		}

		private void tick(Frame f, boolean fresh) {
			if (!f.phase.inSession()) {
				endSession();
				return;
			}
			if (!enabled()) {
				close();
				return;
			}
			if (broken)
				return;
			boolean opened = instance == null;
			if (opened) {
				open(false);
				letClicksThrough(instance);
			}
			// 先喂数据再显示, 免得闪一下演示值
			if (opened || fresh)
				instance.onFrame(f);
			show(focused && wanted);
		}

		private void preview(FMHandle fm) {
			if (!enabled()) {
				close();
				return;
			}
			if (instance == null)
				open(true);
			else
				instance.reinitConfig();
			instance.onPreview(fm);
			show(true);
		}

		private void reinit() {
			if (instance == null)
				return;
			instance.reinitConfig();
			if (last != null)
				instance.onFrame(last);
		}

		private void open(boolean preview) {
			Logger.info(TAG, "Opening overlay: " + key);
			broken = true;
			DraggableOverlay window = factory.get();
			try {
				window.open(config, settings, preview);
			} catch (RuntimeException e) {
				window.dispose();
				throw e;
			}
			instance = window;
			broken = false;
		}

		private void show(boolean visible) {
			// 重复 setVisible 会让全屏游戏掉帧 (issue #54)
			if (instance.isVisible() != visible)
				instance.setVisible(visible);
		}

		private void close() {
			if (instance == null)
				return;
			Logger.info(TAG, "Closing overlay: " + key);
			instance.dispose();
			instance = null;
		}

		private void endSession() {
			close();
			wanted = !startsHidden;
			broken = false;
			lastError = null;
		}

		/** 一个面板出错不连累其他面板; 同样的错误只记一次 */
		private void guard(String action, Consumer<Entry> body) {
			try {
				body.accept(this);
			} catch (RuntimeException e) {
				String error = action + ": " + e;
				if (!error.equals(lastError))
					Logger.error(TAG, key + " " + action + "失败", e);
				lastError = error;
			}
		}
	}

	/** 窗口显示后才有句柄, 所以在 componentShown 里设置 */
	private static void letClicksThrough(DraggableOverlay window) {
		window.addComponentListener(new ComponentAdapter() {
			@Override
			public void componentShown(ComponentEvent e) {
				NativeWindowStyle.setClickThrough(window, true);
			}
		});
	}
}
