package prog;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;

import prog.config.ConfigurationService;
import prog.event.UIStateBus;
import prog.event.UIStateEvents;
import prog.fm.FMHandle;
import prog.fm.FMManager;
import prog.fm.FMStatus;
import prog.hotkey.HotkeyManager;
import prog.i18n.Lang;
import prog.util.HttpHelper;
import prog.util.Logger;
import ui.MainForm;
import ui.util.Toast;

/**
 * 在设置界面 (可带预览) 和游戏模式之间切换, 并把配置、FM、热键的变化转给 overlay。
 * 除后台识别机型外, 只在 EDT 上使用。
 */
public final class Controller {
	private static final String TAG = "Controller";
	/** 拖动滑块时配置连续变化, 停下这么久才刷新 */
	private static final int CONFIG_SETTLE_MS = 200;

	private final ConfigurationService config = new ConfigurationService();
	private final OverlayManager overlays = new OverlayManager(config);
	private final UIStateBus bus = UIStateBus.getInstance();
	private final Consumer<Object> onConfigChanged = key -> SwingUtilities.invokeLater(() -> configChanged(key));
	private final Consumer<Object> onFmChanged = fm -> SwingUtilities.invokeLater(() -> fmChanged((FMHandle) fm));
	private final Consumer<Object> onFmHotkey = key -> SwingUtilities
			.invokeLater(() -> overlays.toggle(OverlayCatalog.FM_DATA));
	private final Consumer<Object> onUiReady = x -> startPreview();

	private final Timer configSettled = new Timer(CONFIG_SETTLE_MS, e -> applyConfigChanges());
	/** 还没刷新到预览的配置键; null = 全部 */
	private Set<String> changedKeys = new HashSet<>();
	private int fmHotkey;

	private MainForm form;
	/** null = 在设置界面 */
	private GameMode game;
	/** 后台识别机型时也要看它 */
	private volatile boolean previewing;

	/** 从托盘回到设置界面 */
	public Controller() {
		this(false);
	}

	/** @param launching 程序刚启动: 用户可以设成跳过设置界面 */
	public Controller(boolean launching) {
		config.initConfig();
		config.applyGlobals();
		OverlayCatalog.addAll(overlays, config);
		configSettled.setRepeats(false);

		HotkeyManager.getInstance().init();
		bindFmHotkey();
		bus.subscribe(UIStateEvents.CONFIG_CHANGED, onConfigChanged);
		bus.subscribe(UIStateEvents.FM_CHANGED, onFmChanged);
		bus.subscribe(UIStateEvents.FM_OVERLAY_TOGGLE, onFmHotkey);
		bus.subscribe(UIStateEvents.UI_READY, onUiReady);

		if (launching && Boolean.parseBoolean(config.getConfig("autoStartGameMode"))) {
			Logger.info(TAG, "Auto-start enabled, entering game mode directly...");
			start();
		} else {
			form = new MainForm(this);
			form.startRepaintTimer();
		}
	}

	public ConfigurationService getConfigService() {
		return config;
	}

	public OverlayManager getOverlayManager() {
		return overlays;
	}

	/** 离开设置界面, 开始轮询游戏 */
	public void start() {
		endPreview();
		closeForm();
		config.saveLayoutConfig();
		config.applyGlobals();
		Logger.info(TAG, "ACTION: Starting Game Mode Services...");
		game = new GameMode(config, overlays);
		game.start();
	}

	/** 关掉一切; 之后本对象不能再用 */
	public void stop() {
		configSettled.stop();
		bus.unsubscribe(UIStateEvents.CONFIG_CHANGED, onConfigChanged);
		bus.unsubscribe(UIStateEvents.FM_CHANGED, onFmChanged);
		bus.unsubscribe(UIStateEvents.FM_OVERLAY_TOGGLE, onFmHotkey);
		bus.unsubscribe(UIStateEvents.UI_READY, onUiReady);
		HotkeyManager.getInstance().unbind(fmHotkey);

		endPreview();
		closeForm();
		if (game != null) {
			game.stop();
			game = null;
		}
	}

	private void closeForm() {
		if (form == null)
			return;
		form.stopRepaintTimer();
		form.dispose();
		form = null;
	}

	// ---- 预览 ----

	/** 立刻用手头的 FM 显示; 识别到正在开的飞机后会再刷新 */
	public void startPreview() {
		previewing = true;
		config.applyGlobals();
		overlays.preview(FMManager.getInstance().current(), null);
		new Thread(this::identifyForPreview, "FM-Detect").start();
	}

	public void endPreview() {
		previewing = false;
		overlays.closeAll();
	}

	/** 要连一次 8111, 可能等上半秒, 所以在后台做。没在游戏里就用用户选的默认机型 */
	private void identifyForPreview() {
		String aircraft = new HttpHelper().getLiveAircraftType();
		if (aircraft == null)
			aircraft = config.getConfig("selectedFM0");
		if (previewing && !aircraft.isEmpty())
			FMManager.getInstance().identify(aircraft);
	}

	private void fmChanged(FMHandle fm) {
		if (fm.isMissingLike())
			Toast.show(fm.name + "\n" + (fm.status == FMStatus.CORRUPT ? Lang.fmCorruptToast : Lang.fmMissingToast), 5000);
		if (previewing)
			overlays.preview(fm, null);
	}

	// ---- 配置 ----

	private void configChanged(Object key) {
		if (UIStateEvents.ACTION_RESET_REQUEST.equals(key)) {
			config.resetAllLayoutDefaults();
			return;
		}
		boolean everything = !(key instanceof String) || UIStateEvents.ACTION_RESET_COMPLETED.equals(key);
		if (everything)
			changedKeys = null;
		else if (changedKeys != null)
			changedKeys.add((String) key);
		if (everything || "displayFmKey".equals(key) || OverlayCatalog.FM_DATA.equals(key))
			bindFmHotkey();
		configSettled.restart();
	}

	private void applyConfigChanges() {
		config.applyGlobals();
		if (previewing)
			overlays.preview(FMManager.getInstance().current(), changedKeys);
		else
			overlays.reinit();
		changedKeys = new HashSet<>();
	}

	private void bindFmHotkey() {
		HotkeyManager.getInstance().unbind(fmHotkey);
		try {
			fmHotkey = Integer.parseInt(config.getConfig("displayFmKey"));
		} catch (NumberFormatException e) {
			fmHotkey = NativeKeyEvent.VC_P;
		}
		if (Boolean.parseBoolean(config.getConfig(OverlayCatalog.FM_DATA)))
			HotkeyManager.getInstance().bind(fmHotkey, UIStateEvents.FM_OVERLAY_TOGGLE);
	}
}
