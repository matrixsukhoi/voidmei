package prog;

import prog.config.HUDSettings;
import prog.frame.Frame;
import prog.recording.FlightRecorder;

/**
 * 轮询循环对外的全部依赖。{@link Controller} 是线上实现；
 * 离线回放用空壳实现，因此 {@link Service} 不得再直接引用 Controller。
 */
public interface ServiceHost {

	/** 轮询周期（毫秒），由用户配置 */
	long pollIntervalMs();

	/** 开始轮询，尚未确认连接 */
	void onPolling();

	/** 8111 有响应 */
	void onConnected();

	/** 确认玩家在飞机里 */
	void onPlayerLive();

	/** 当前机型（每轮调用，未变时零成本） */
	void onAircraft(String type);

	/** 数据失效或连接断开，本次会话结束 */
	void onSessionLost();

	/** 每轮轮询结束时的完整结果, 在轮询线程上调用 */
	void onFrame(Frame f);

	/** MiniHUD 的告警阈值；没有界面时返回 null */
	HUDSettings hudSettings();

	/** 当前记录器；不在会话中时为 null */
	FlightRecorder recorder();
}
