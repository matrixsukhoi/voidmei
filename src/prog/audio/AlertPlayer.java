package prog.audio;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import javax.sound.sampled.Clip;

import prog.config.ConfigProvider;
import prog.event.UIStateBus;
import prog.event.UIStateEvents;
import prog.frame.Frame;
import prog.util.Logger;

/**
 * 播放每份 {@link Frame} 里的告警。逐份接收, 不丢只出现一轮的告警。
 * 声卡可能卡顿, 因此全部音频操作都在自己的线程上做。
 */
public final class AlertPlayer {
	private final ConfigProvider config;
	/** (语音键, 语音包) -> 音频 */
	private final BiFunction<String, String, Clip> loader;
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "AlertPlayer");
		t.setDaemon(true);
		return t;
	});
	private final Consumer<Object> onConfigChanged = this::configChanged;

	private final Map<VoiceAlertType, Sound> sounds = new EnumMap<>(VoiceAlertType.class);
	private boolean inSession;

	public AlertPlayer(ConfigProvider config) {
		this(config, VoiceResourceManager.getInstance()::loadClip);
	}

	AlertPlayer(ConfigProvider config, BiFunction<String, String, Clip> loader) {
		this.config = config;
		this.loader = loader;
		UIStateBus.getInstance().subscribe(UIStateEvents.CONFIG_CHANGED, onConfigChanged);
	}

	public void accept(Frame f) {
		worker.execute(() -> guarded(() -> play(f)));
	}

	public void close() {
		UIStateBus.getInstance().unsubscribe(UIStateEvents.CONFIG_CHANGED, onConfigChanged);
		worker.execute(() -> guarded(this::unload));
		worker.shutdown();
	}

	private static void guarded(Runnable r) {
		try {
			r.run();
		} catch (RuntimeException e) {
			Logger.error("AlertPlayer", "播放失败: " + e);
		}
	}

	// ---- 以下都在播放线程上 ----

	private void play(Frame f) {
		boolean entered = f.phase.inSession() && !inSession;
		inSession = f.phase.inSession();
		if (!enabled(config)) {
			unload();
			return;
		}
		if (sounds.isEmpty())
			for (VoiceAlertType type : VoiceAlertType.values())
				sounds.put(type, new Sound(type));
		if (entered)
			sounds.get(VoiceAlertType.START1).play(f.timeMs);
		if (!f.flying()) {
			// 阵亡后不留余音; 进场提示音除外, 那时也还没确认存活
			for (Sound s : sounds.values())
				if (s.type != VoiceAlertType.START1)
					s.stop();
			return;
		}
		for (VoiceAlertType type : f.alerts)
			sounds.get(type).play(f.timeMs);
		// 已经在喊临界攻角了, 退回高攻角时不要紧接着再报一遍
		if (f.alerts.contains(VoiceAlertType.AOA_CRIT))
			sounds.get(VoiceAlertType.AOA_HIGH).lastPlayed = f.timeMs;
	}

	public static boolean enabled(ConfigProvider config) {
		return Boolean.parseBoolean(config.getConfig("enableVoiceWarn"));
	}

	private void unload() {
		for (Sound s : sounds.values())
			s.close();
		sounds.clear();
	}

	private void configChanged(Object key) {
		if (!(key instanceof String) || !((String) key).startsWith(VoicePackConfig.VOICE_PREFIX))
			return;
		String name = VoicePackConfig.stripVoicePrefix((String) key);
		worker.execute(() -> guarded(() -> {
			for (Sound s : sounds.values())
				if (s.type.getKey().equals(name))
					s.reload();
		}));
	}

	private final class Sound {
		private static final long NEVER = Long.MIN_VALUE / 2;

		final VoiceAlertType type;
		long lastPlayed = NEVER;
		/** 用户关掉或文件缺失时为 null */
		private Clip clip;

		Sound(VoiceAlertType type) {
			this.type = type;
			reload();
		}

		void reload() {
			close();
			VoicePackConfig pack = VoicePackConfig.parse(config.getConfig(VoicePackConfig.withVoicePrefix(type.getKey())));
			clip = pack.enabled ? loader.apply(type.getKey(), pack.packName) : null;
		}

		void play(long nowMs) {
			if (clip == null || nowMs - lastPlayed <= type.getCooldownMs() || clip.isRunning())
				return;
			lastPlayed = nowMs;
			clip.setFramePosition(0);
			clip.start();
		}

		void stop() {
			lastPlayed = NEVER;
			if (clip != null && clip.isRunning())
				clip.stop();
		}

		void close() {
			if (clip == null)
				return;
			stop();
			clip.close();
			clip = null;
		}
	}
}
