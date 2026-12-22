package prog.recording;

import java.io.File;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Function;

import parser.MapInfo;
import parser.record.RecordFrame;
import parser.record.RecordMeta;
import parser.record.WprCodec;
import prog.audio.VoiceAlertType;
import prog.config.ConfigProvider;
import prog.frame.Frame;
import prog.frame.Var;
import prog.util.Logger;

/**
 * 每条命自动记成一份 {@code .wpr} v2 (组 0 = 玩家)。坐标来自地图轮询 (约 2Hz), 所以每次地图更新记一帧。
 * 记录期间只在内存里追加 CSV, 收尾时一次写盘; 写盘失败只记日志, 不影响飞行。
 */
public final class FlightRecorder {
	/** 离开天空这么久才收尾, 容忍地图偶尔漏报 */
	private static final long STOP_AFTER_MS = 2000;
	/** 少于此帧数的记录直接丢弃（避免出生瞬间留下空文件）。 */
	private static final int MIN_FRAMES = 3;
	private static final String UNKNOWN = "Unknown";

	/** 当前活动记录器；JVM 正常退出（托盘关闭/主窗关闭走 System.exit）时由钩子收尾。 */
	private static volatile FlightRecorder active;

	static {
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			FlightRecorder r = active;
			if (r != null)
				r.close();
		}, "FlightRecorderShutdown"));
	}

	private final ConfigProvider config;
	/** 按地图标识取底图, 还没拉到时返回 null */
	private final Function<String, MapImageCache.Image> mapImages;

	private final StringBuilder csv = new StringBuilder(1 << 14);
	private boolean recording;
	private int frames;
	/** 已记到第几次地图轮询 */
	private int mapPoll;
	private long lastFlyingMs;
	private long createdMs;
	private long lastFrameMs;
	private String aircraft = "";
	private String mapKey = "";
	private byte[] mapImage;
	private RecordMeta meta = new RecordMeta();

	public FlightRecorder(ConfigProvider config, Function<String, MapImageCache.Image> mapImages) {
		this.config = config;
		this.mapImages = mapImages;
		active = this;
	}

	/** 在轮询线程上调用 */
	public synchronized void accept(Frame f) {
		try {
			if (isEnabled() && recordable(f)) {
				if (recording && differentAircraft(f))
					finish();
				if (!recording)
					start(f);
				if (f.mapPoll != mapPoll)
					append(f);
				lastFlyingMs = f.timeMs;
			} else if (recording && f.timeMs - lastFlyingMs >= STOP_AFTER_MS) {
				finish();
			}
		} catch (RuntimeException e) {
			Logger.error("FlightRecorder", "记录异常: " + e);
		}
	}

	/** 没有 grid_size 就换算不出米数, 等地图信息到位 */
	private static boolean recordable(Frame f) {
		boolean located = f.get(Var.MAP_X) != 0 || f.get(Var.MAP_Y) != 0;
		return f.flying() && located && f.map.grid_sizeX > 0 && f.map.grid_sizeY > 0;
	}

	/** 无座舱视角下 8111 不报机型, 那仍是同一架飞机 */
	private boolean differentAircraft(Frame f) {
		String now = typeOf(f);
		return !now.equals(aircraft) && !UNKNOWN.equals(now) && !UNKNOWN.equals(aircraft);
	}

	/** 会话结束/应用退出时收尾；幂等。 */
	public synchronized void close() {
		finish();
		if (active == this)
			active = null;
	}

	public synchronized boolean isRecording() {
		return recording;
	}

	private boolean isEnabled() {
		if (config == null)
			return true; // 模板默认开启；配置缺失按开启处理
		String v = config.getConfig("flightRecording");
		return v == null || v.trim().isEmpty() || Boolean.parseBoolean(v.trim());
	}

	private void start(Frame f) {
		aircraft = typeOf(f);
		csv.setLength(0);
		csv.append(RecordFrame.CSV_HEADER).append('\n');
		frames = 0;
		mapPoll = f.mapPoll - 1;
		createdMs = f.timeMs;
		mapImage = null;
		meta = new RecordMeta();
		meta.createdMs = createdMs;
		meta.aircraft = aircraft;
		meta.map = snapshotMap(f.map);
		mapKey = mapKey(f.map);
		recording = true;
		// 首次通常只是触发后台拉取, 收尾时再取一次
		attachImage();
		Logger.info("FlightRecorder", "开始记录: " + aircraft + " (" + mapKey + ")");
	}

	private void append(Frame f) {
		mapPoll = f.mapPoll;
		RecordFrame r = new RecordFrame();
		r.timeNs = f.timeMs * 1_000_000L;
		r.type = aircraft;
		double[] v = r.v;
		// 缺失值按 0 写, 不把哨兵值灌进回放
		v[RecordFrame.COL_FRAME] = frames;
		v[RecordFrame.COL_X] = f.get(Var.MAP_X);
		v[RecordFrame.COL_Y] = f.get(Var.MAP_Y);
		v[RecordFrame.COL_ALTITUDE] = f.get(Var.ALTITUDE, 0);
		v[RecordFrame.COL_RADIO_ALTITUDE] = Math.max(0, f.get(Var.RADIO_ALTITUDE_RAW, 0));
		v[RecordFrame.COL_IAS] = f.get(Var.IAS, 0);
		v[RecordFrame.COL_TAS] = f.get(Var.TAS, 0);
		v[RecordFrame.COL_MACH] = f.get(Var.MACH_RAW, 0);
		v[RecordFrame.COL_AOA] = f.get(Var.AOA, 0);
		v[RecordFrame.COL_AOS] = f.get(Var.AOS, 0);
		v[RecordFrame.COL_NY] = f.get(Var.NY, 0);
		v[RecordFrame.COL_VY] = f.get(Var.CLIMB_RAW, 0);
		v[RecordFrame.COL_WX] = f.get(Var.ROLL_RATE_RAW, 0);
		v[RecordFrame.COL_HEADING] = norm360(f.get(Var.COMPASS, 0));
		v[RecordFrame.COL_ROLL] = f.get(Var.HORIZON_ROLL, 0);
		v[RecordFrame.COL_PITCH] = f.get(Var.HORIZON_PITCH, 0);
		v[RecordFrame.COL_AILERON] = f.get(Var.AILERON, 0);
		v[RecordFrame.COL_ELEVATOR] = f.get(Var.ELEVATOR, 0);
		v[RecordFrame.COL_RUDDER] = f.get(Var.RUDDER, 0);
		v[RecordFrame.COL_TRIMMER] = f.get(Var.TRIMMER, 0);
		v[RecordFrame.COL_FLAPS] = f.get(Var.FLAPS, 0);
		v[RecordFrame.COL_GEAR] = f.get(Var.GEAR, 0);
		v[RecordFrame.COL_AIRBRAKE] = f.get(Var.AIRBRAKE, 0);
		v[RecordFrame.COL_THROTTLE] = f.get(Var.THROTTLE, 0) / 100;
		v[RecordFrame.COL_WING_SWEEP] = f.get(Var.WING_SWEEP, 0);
		v[RecordFrame.COL_TURN_RATE] = f.get(Var.TURN_RATE, 0);
		v[RecordFrame.COL_TURN_RADIUS] = f.get(Var.TURN_RADIUS, 0);
		v[RecordFrame.COL_SEP] = f.get(Var.SEP, 0);
		v[RecordFrame.COL_ENERGY_HEIGHT] = f.get(Var.ENERGY_HEIGHT, 0);
		v[RecordFrame.COL_THRUST_TO_WEIGHT] = Math.max(0, f.get(Var.THRUST, 0)) / f.get(Var.WEIGHT);
		v[RecordFrame.COL_TOTAL_THRUST] = f.get(Var.THRUST, 0);
		v[RecordFrame.COL_TOTAL_HP] = f.get(Var.POWER, 0);
		v[RecordFrame.COL_THRUST_PERCENT] = f.get(Var.OUTPUT_PERCENT, 0);
		v[RecordFrame.COL_TOTAL_DRAG] = 0; // 没有阻力数据, 列位留给 wp8f
		v[RecordFrame.COL_MANIFOLD] = f.get(Var.MANIFOLD, 0);
		v[RecordFrame.COL_FUEL_KG] = f.get(Var.FUEL_RAW, 0);
		v[RecordFrame.COL_FUEL_PERCENT] = f.get(Var.FUEL_PERCENT, 0);
		v[RecordFrame.COL_FUEL1_KG] = f.get(Var.BOOSTER, 0);
		v[RecordFrame.COL_OVERSPEED_WARNING] = flag(f, VoiceAlertType.WARN_IAS);
		v[RecordFrame.COL_MACH_WARNING] = flag(f, VoiceAlertType.WARN_MACH);
		v[RecordFrame.COL_G_LOAD_WARNING] = flag(f, VoiceAlertType.WARN_LOADFACTOR);
		v[RecordFrame.COL_VOICE_ALARM] = f.alerts.isEmpty() ? 0 : 1;
		v[RecordFrame.COL_BRAKE_CAUTION] = flag(f, VoiceAlertType.WARN_BRAKE);
		csv.append(r.toCsvLine()).append('\n');
		lastFrameMs = f.timeMs;
		frames++;
	}

	private static int flag(Frame f, VoiceAlertType alert) {
		return f.alerts.contains(alert) ? 1 : 0;
	}

	private void finish() {
		if (!recording)
			return;
		recording = false;
		if (frames < MIN_FRAMES)
			return;
		try {
			if (mapImage == null)
				attachImage();
			meta.frames = frames;
			meta.pollHz = pollHz();
			byte[] data = WprCodec.encode(meta, csv.toString(), mapImage);
			File file = RecordStore.newRecordFile(aircraft, createdMs);
			writeAtomically(file.toPath(), data);
			Logger.info("FlightRecorder", "飞行记录已保存: " + file.getPath() + " (" + frames + " 帧, "
					+ data.length + " bytes)");
			RecordStore.enforceRetention(file, config);
		} catch (Exception e) {
			Logger.warn("FlightRecorder", "保存飞行记录失败: " + e.getMessage());
		}
	}

	/** 先写临时文件再改名, 列表和导出永远看不到半截文件 */
	private static void writeAtomically(Path target, byte[] data) throws java.io.IOException {
		Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
		Files.write(tmp, data);
		try {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private double pollHz() {
		double seconds = (lastFrameMs - createdMs) / 1000.0;
		return seconds > 0 ? Math.max(0.1, Math.min(20, (frames - 1) / seconds)) : 2;
	}

	private void attachImage() {
		MapImageCache.Image img = mapImages.apply(mapKey);
		if (img == null)
			return;
		mapImage = img.bytes;
		meta.map.imgW = img.width;
		meta.map.imgH = img.height;
		meta.map.imgMime = img.mime;
	}

	private static RecordMeta.MapMeta snapshotMap(MapInfo info) {
		RecordMeta.MapMeta m = new RecordMeta.MapMeta();
		// wp8f 用 map_max-map_min 作为地图矩形尺寸（底图铺放口径）；grid_size 是物理米数，
		// 另存一份给 VoidMei 导出距离，二者真机不相等，不能混用
		m.widthM = info.cmapmaxsizeX > 0 ? info.cmapmaxsizeX : info.grid_sizeX;
		m.heightM = info.cmapmaxsizeY > 0 ? info.cmapmaxsizeY : info.grid_sizeY;
		m.minXM = info.map_minX;
		m.minYM = info.map_minY;
		m.gridSizeX = info.grid_sizeX;
		m.gridSizeY = info.grid_sizeY;
		m.gridZero = new double[] { info.grid_zeroX, info.grid_zeroY };
		m.gridSteps = new double[] { info.grid_stepsX, info.grid_stepsY };
		return m;
	}

	private static String mapKey(MapInfo info) {
		return info.map_generation + ":" + (long) info.cmapmaxsizeX + "x" + (long) info.cmapmaxsizeY;
	}

	private static String typeOf(Frame f) {
		return f.aircraft.isEmpty() ? UNKNOWN : f.aircraft;
	}

	private static double norm360(double h) {
		double r = h % 360;
		return r < 0 ? r + 360 : r;
	}
}
