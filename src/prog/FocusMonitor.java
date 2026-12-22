package prog;

import prog.config.ConfigProvider;
import prog.util.WindowsFocusDetector;

/** 前台窗口是不是游戏。每 200ms 查一次系统, 其间返回上次的结果。 */
final class FocusMonitor {
	private static final long CHECK_INTERVAL_MS = 200;

	private final ConfigProvider config;
	private long nextCheckMs;
	private boolean focused = true;

	FocusMonitor(ConfigProvider config) {
		this.config = config;
	}

	/** 用户关掉"失焦自动隐藏"时恒为 true */
	boolean focused(long nowMs) {
		if (nowMs >= nextCheckMs) {
			nextCheckMs = nowMs + CHECK_INTERVAL_MS;
			focused = !enabled() || WindowsFocusDetector.isWarThunderFocused();
		}
		return focused;
	}

	private boolean enabled() {
		String value = config.getConfig("autoHideOnFocusLoss");
		return value == null || value.isEmpty() || Boolean.parseBoolean(value);
	}
}
