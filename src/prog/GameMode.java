package prog;

import javax.swing.Timer;

import prog.audio.AlertPlayer;
import prog.config.ConfigurationService;
import prog.frame.Frame;
import prog.recording.FlightRecorder;
import prog.recording.MapImageCache;
import prog.recording.RecordStore;
import ui.StatusBar;

/**
 * 从点"开始"到回到设置界面之间存在的一切。轮询线程产出 {@link Frame},
 * 告警和飞行记录逐份接收; 界面由定时器取最新的一份。
 */
final class GameMode {
	private static final int REFRESH_MS = 33;

	private final OverlayManager overlays;
	private final FocusMonitor focus;
	private final StatusBar statusBar;
	private final AlertPlayer alerts;
	private final FlightRecorder recorder;
	private final Service service;
	private final Timer refresher = new Timer(REFRESH_MS, e -> refresh());

	GameMode(ConfigurationService config, OverlayManager overlays) {
		this.overlays = overlays;
		focus = new FocusMonitor(config);
		statusBar = new StatusBar(config);
		alerts = new AlertPlayer(config);
		service = new Service(config.pollIntervalMs(), this::accept);
		RecordStore.cleanupTemp();
		recorder = new FlightRecorder(config, key -> MapImageCache.get(key, service.address()));
	}

	void start() {
		service.start();
		refresher.start();
	}

	void stop() {
		refresher.stop();
		service.stop();
		alerts.close();
		recorder.close();
		statusBar.close();
		overlays.closeAll();
	}

	/** 在轮询线程上 */
	private void accept(Frame f) {
		alerts.accept(f);
		recorder.accept(f);
	}

	private void refresh() {
		long now = System.currentTimeMillis();
		Frame f = service.frame();
		statusBar.update(f.phase, now);
		overlays.tick(f, focus.focused(now));
	}

	/** 调试探针用 */
	Frame frame() {
		return service.frame();
	}
}
