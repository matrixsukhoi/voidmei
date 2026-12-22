package prog.audio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 全部语音告警: 语音文件名 (同时是配置键 voice_xxx)、两次播报的最短间隔, 以及是否危及飞机。 */
public enum VoiceAlertType {
	// 攻角
	AOA_CRIT("aoaCrit", 1, true),
	AOA_HIGH("aoaHigh", 8),

	// 速度
	WARN_IAS("warn_ias", 10, true),
	WARN_MACH("warn_mach", 10, true),
	WARN_STALL("warn_stall", 2),

	// 结构
	WARN_GEAR("warn_gear", 7, true),
	WARN_FLAP("warn_flap", 1, true),
	WARN_LOADFACTOR("warn_loadfactor", 2, true),
	WARN_BRAKE("warn_brake", 8),

	// 发动机
	WARN_ENGINEOVERHEAT("warn_engineoverheat", 60),
	FAIL_ENGINE("fail_engine", 60),
	/** 倒飞断油, 与发动机失效共用一段语音, 但要更频繁地提醒 */
	ENGINE_STARVED("fail_engine", 5),
	WARN_LOWRPM("warn_lowrpm", 10),
	WARN_HIGHRPM("warn_highrpm", 10),
	WARN_LOWPRESSURE("warn_lowpressure", 30),
	/** 重复间隔由判定侧控制 */
	WARN_COMPRESSOR("warn_compressor", 0),

	// 燃油
	WARN_LOWFUEL("warn_lowfuel", 60),
	FAIL_NOFUEL("fail_nofuel", 60),

	// 高度
	WARN_ALTITUDE("warn_altitude", 5, true),
	WARN_TERRAIN("warn_terrain", 5, true),
	WARN_HIGHVARIO("warn_highvario", 5),

	// 舵效
	RUDDER_EFF("rudderEff", 10),
	ELEVATOR_EFF("elevatorEff", 10),
	AILERON_EFF("aileronEff", 10),

	/** 进入对局的提示音 */
	START1("start1", 1);

	private static final List<String> KEYS;
	static {
		Set<String> keys = new LinkedHashSet<>();
		for (VoiceAlertType type : values())
			keys.add(type.key);
		KEYS = Collections.unmodifiableList(new ArrayList<>(keys));
	}

	private final String key;
	private final int cooldownSeconds;
	private final boolean fatal;

	VoiceAlertType(String key, int cooldownSeconds) {
		this(key, cooldownSeconds, false);
	}

	VoiceAlertType(String key, int cooldownSeconds, boolean fatal) {
		this.key = key;
		this.cooldownSeconds = cooldownSeconds;
		this.fatal = fatal;
	}

	public String getKey() {
		return key;
	}

	public int getCooldownSeconds() {
		return cooldownSeconds;
	}

	public long getCooldownMs() {
		return cooldownSeconds * 1000L;
	}

	/** 再不处理就会损失飞机: MiniHUD 画大叉 */
	public boolean isFatal() {
		return fatal;
	}

	/** 全部语音键, 不重复 */
	public static List<String> getAllKeys() {
		return KEYS;
	}

	public static VoiceAlertType fromKey(String key) {
		for (VoiceAlertType type : values())
			if (type.key.equals(key))
				return type;
		return null;
	}

	public static int getAlertCount() {
		return KEYS.size();
	}
}
