package prog;

import java.net.SocketAddress;
import java.util.function.Consumer;

import parser.Indicators;
import parser.MapInfo;
import parser.MapView;
import parser.State;
import prog.frame.Frame;
import prog.util.Clock;
import prog.util.HttpHelper;
import prog.util.Logger;

/**
 * 轮询线程: 抓取 8111, 解析, 交给 {@link Session} 算成 {@link Frame}。
 * 每轮必出一份 Frame, 断线、阵亡也不例外。不认识界面。
 */
public final class Service implements Runnable {
	/** 地图变化慢, 隔这么多个周期才抓一次 */
	private static final int MAP_PERIODS = 10;
	/** 机库、载入时没有数据可算, 放慢轮询 */
	private static final long IDLE_MS = 500;
	private static final long RETRY_MS = 1000;

	private final long periodMs;
	/** 在轮询线程上调用 */
	private final Consumer<Frame> sink;
	private final HttpHelper http;
	private final Clock clock;
	private final Session session;

	private final State state = new State();
	private final Indicators indicators = new Indicators();
	private final MapView map = new MapView();
	private long lastTickMs;
	private long lastMapMs;

	private volatile boolean backupPort;
	private volatile Frame frame = new Frame.Builder().build();
	private volatile Thread thread;
	private boolean stopped;

	public Service(long periodMs, Consumer<Frame> sink) {
		this(periodMs, sink, new HttpHelper(), Clock.SYSTEM);
	}

	/** 数据源与时钟可替换: 离线回放用抓包和手动时钟驱动同一份计算 */
	public Service(long periodMs, Consumer<Frame> sink, HttpHelper http, Clock clock) {
		this.periodMs = periodMs;
		this.sink = sink;
		this.http = http;
		this.clock = clock;
		session = new Session(periodMs);
		state.init();
		indicators.init();
		// 第一轮就算到期
		lastTickMs = clock.millis() - periodMs;
		lastMapMs = clock.millis() - MAP_PERIODS * periodMs;
	}

	public void start() {
		thread = new Thread(this, "Service");
		thread.setPriority(Thread.MAX_PRIORITY);
		thread.start();
	}

	/** 不等线程退出, 但返回后保证不再送出 Frame: 接收方可以放心关闭 */
	public synchronized void stop() {
		stopped = true;
		Thread t = thread;
		thread = null;
		if (t != null)
			t.interrupt();
	}

	/** 最近一轮的完整结果, 永不为 null */
	public Frame frame() {
		return frame;
	}

	/** 当前连着的端口: 主端口连不上时会和备用端口轮流试 */
	public SocketAddress address() {
		return backupPort ? Application.requestDestBkp : Application.requestDest;
	}

	@Override
	public void run() {
		Thread self = Thread.currentThread();
		while (thread == self) {
			long started = clock.millis();
			try {
				tick();
				clock.sleep(Math.max(0, started + periodMs - clock.millis()));
			} catch (RuntimeException e) {
				Logger.error("Service", "本轮轮询失败", e);
				clock.sleep(RETRY_MS);
			}
		}
		Logger.info("Service", "轮询线程退出");
	}

	/** 跑一轮。离线回放直接调用本方法, 时间只取自 {@link #clock} */
	public void tick() {
		long now = clock.millis();
		SocketAddress address = address();
		http.getReqResult(address);
		boolean connected = !http.strState.isEmpty() && !http.strIndic.isEmpty();
		if (connected) {
			state.update(http.strState);
			indicators.update(http.strIndic);
		} else {
			Logger.debug("Service", "Waiting for game connection (8111/9222)...");
			backupPort = !backupPort;
		}
		if (now - lastMapMs >= MAP_PERIODS * periodMs) {
			lastMapMs = now;
			pollMap(address);
		}
		frame = session.advance(connected, state, indicators, map, now, now - lastTickMs);
		lastTickMs = now;
		deliver(frame);

		if (connected && !(state.flag && indicators.flag))
			clock.sleep(IDLE_MS);
	}

	private synchronized void deliver(Frame f) {
		if (!stopped)
			sink.accept(f);
	}

	private void pollMap(SocketAddress address) {
		// 换图后尺寸作废, 拿不到就每次地图轮询都补拉
		if (map.needsInfo()) {
			http.getReqMapInfoResult(address);
			map.info = MapInfo.parse(http.strMapInfo);
		}
		http.getReqMapObjResult(address);
		map.update(http.strMapObj);
	}
}
