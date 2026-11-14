package prog.recording;

import java.io.File;
import java.net.SocketAddress;
import java.nio.file.Files;

import parser.Indicators;
import parser.MapInfo;
import parser.State;
import parser.record.RecordFrame;
import parser.record.RecordMeta;
import parser.record.WprCodec;
import prog.Service;
import prog.config.ConfigProvider;
import prog.util.Logger;

/**
 * 每局自动记录飞行数据（`.wpr` v2，组 0 = 玩家）。
 *
 * <p>由 Service 在地图轮询（约 2Hz）时调用 {@link #onMapTick}：只有"玩家在场上、坐标有效、
 * 地图信息就绪"的帧才写入；阵亡/观战/菜单/过渡帧直接跳过。连续无效超过
 * {@link #STOP_INVALID_TICKS} 个轮询就收尾，换机型立即收尾并开新记录。
 *
 * <p>记录期间只往内存 StringBuilder 追加 CSV，收尾时一次性编码 + 写盘；写盘失败只记日志，
 * 绝不影响飞行。底图走 {@link MapImageCache} 异步拉取，没拉到位就写无底图记录。
 */
public final class FlightRecorder {
	/** 连续多少个地图轮询无效后收尾（2Hz 下约 2 秒）。 */
	private static final int STOP_INVALID_TICKS = 4;
	/** 少于此帧数的记录直接丢弃（避免出生瞬间留下空文件）。 */
	private static final int MIN_FRAMES = 3;

	/** 当前活动记录器；JVM 正常退出（托盘关闭/主窗关闭走 System.exit）时由钩子收尾。 */
	private static volatile FlightRecorder active;

	static {
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			FlightRecorder r = active;
			if (r != null)
				r.close();
		}, "FlightRecorderShutdown"));
	}

	private final Service s;
	private final ConfigProvider config;

	private final StringBuilder csv = new StringBuilder(1 << 14);
	private boolean recording;
	private int frames;
	private int invalidTicks;
	private long createdAt;
	private long firstNs;
	private long lastNs;
	private String aircraft = "";
	private String mapKey = "";
	private byte[] mapImage;
	private RecordMeta meta = new RecordMeta();

	public FlightRecorder(Service service, ConfigProvider config) {
		this.s = service;
		this.config = config;
		active = this;
	}

	/** Service 地图轮询入口；任何异常都收敛为日志，不向轮询线程抛出。 */
	public synchronized void onMapTick(boolean playerDead, MapInfo mapinfo) {
		try {
			String type = normalizeType(s != null && s.sIndic != null ? s.sIndic.type : null);
			boolean live = isEnabled() && isLive(playerDead, mapinfo, type);
			if (recording) {
				if (live) {
					// "Unknown" 是同一架飞机的无座舱视角，不当作换机；只有两个真实机型之间才分段
					if (!type.equals(aircraft) && !"Unknown".equals(type) && !"Unknown".equals(aircraft)) {
						// 换机型：旧记录收尾，新记录立刻开始（不继承旧数据）
						finish();
						start(type, mapinfo);
					}
					appendFrame();
					invalidTicks = 0;
				} else if (++invalidTicks >= STOP_INVALID_TICKS) {
					finish();
				}
			} else if (live) {
				start(type, mapinfo);
				appendFrame();
			}
		} catch (Exception e) {
			Logger.error("FlightRecorder", "记录轮询异常: " + e.getMessage());
		}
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

	/** 玩家真的在场上且有可信坐标；阵亡回放期 playerLive 可能仍为 true，靠 playerDead 收口。 */
	private boolean isLive(boolean playerDead, MapInfo mapinfo, String type) {
		if (s == null || s.sState == null || s.sIndic == null)
			return false;
		if (!s.sState.flag || !s.sIndic.flag)
			return false;
		if (!s.playerLive || playerDead)
			return false;
		// DUMMY_PLANE 是载入后的幽灵帧（上一局冻结数据）；"Unknown" 是合法的无座舱视角，
		// 仍要记录（文件名用 Unknown）
		if ("DUMMY_PLANE".equals(type))
			return false;
		if (s.loc == null || s.loc.length < 2)
			return false;
		if (!(s.loc[0] >= 0 && s.loc[0] <= 1 && s.loc[1] >= 0 && s.loc[1] <= 1))
			return false;
		if (s.loc[0] == 0 && s.loc[1] == 0)
			return false; // 地图对象未就绪的初值
		// grid_size 是机场/距离换算的米制基准；缺失时不写，等下一次 map poll 补拉
		return mapinfo != null && mapinfo.grid_sizeX > 0 && mapinfo.grid_sizeY > 0;
	}

	private void start(String type, MapInfo info) {
		aircraft = type;
		csv.setLength(0);
		csv.append(RecordFrame.CSV_HEADER).append('\n');
		frames = 0;
		invalidTicks = 0;
		createdAt = System.currentTimeMillis();
		firstNs = 0;
		lastNs = 0;
		mapImage = null;
		meta = new RecordMeta();
		meta.createdMs = createdAt;
		meta.aircraft = aircraft;
		meta.map = snapshotMap(info);
		mapKey = mapKey(info);
		recording = true;
		// 触发异步拉取；本次通常拿不到，收尾前会再试一次
		attachImage(MapImageCache.get(mapKey, activeDest()));
		Logger.info("FlightRecorder", "开始记录: " + aircraft + " (" + mapKey + ")");
	}

	private void appendFrame() {
		State st = s.sState;
		Indicators ind = s.sIndic;
		RecordFrame r = new RecordFrame();
		r.timeNs = System.currentTimeMillis() * 1_000_000L;
		r.type = aircraft;
		double[] v = r.v;

		v[RecordFrame.COL_FRAME] = frames;
		v[RecordFrame.COL_X] = clamp01(s.loc[0]);
		v[RecordFrame.COL_Y] = clamp01(s.loc[1]);
		v[RecordFrame.COL_ALTITUDE] = val(st.heightm);
		v[RecordFrame.COL_RADIO_ALTITUDE] = ind.radio_altitude >= 0 ? val(ind.radio_altitude) : 0;
		v[RecordFrame.COL_IAS] = val(st.IAS);
		v[RecordFrame.COL_TAS] = val(st.TAS);
		v[RecordFrame.COL_MACH] = val(st.M);
		v[RecordFrame.COL_AOA] = val(st.AoA);
		v[RecordFrame.COL_AOS] = val(st.AoS);
		v[RecordFrame.COL_NY] = val(st.Ny);
		v[RecordFrame.COL_VY] = val(st.Vy);
		v[RecordFrame.COL_WX] = val(st.Wx);
		v[RecordFrame.COL_HEADING] = heading();
		// 无姿态仪机型 aviahorizon_* 是哨兵 -65535；按 0 记录，别把 -65535 灌进回放
		v[RecordFrame.COL_ROLL] = val(ind.aviahorizon_roll);
		v[RecordFrame.COL_PITCH] = val(ind.aviahorizon_pitch);
		v[RecordFrame.COL_AILERON] = val(st.aileron);
		v[RecordFrame.COL_ELEVATOR] = val(st.elevator);
		v[RecordFrame.COL_RUDDER] = val(st.rudder);
		v[RecordFrame.COL_TRIMMER] = val(ind.trimmer);
		v[RecordFrame.COL_FLAPS] = val(st.flaps);
		v[RecordFrame.COL_GEAR] = val(st.gear);
		v[RecordFrame.COL_AIRBRAKE] = val(st.airbrake);
		v[RecordFrame.COL_THROTTLE] = val(st.throttle) / 100.0;
		v[RecordFrame.COL_WING_SWEEP] = val(ind.wsweep_indicator);
		v[RecordFrame.COL_TURN_RATE] = turnRate();
		v[RecordFrame.COL_TURN_RADIUS] = turnRadius(val(st.TAS));
		v[RecordFrame.COL_SEP] = val(s.SEP);
		v[RecordFrame.COL_ENERGY_HEIGHT] = val(s.energyM);
		v[RecordFrame.COL_THRUST_TO_WEIGHT] = thrustToWeight();
		v[RecordFrame.COL_TOTAL_THRUST] = val(s.totalThrust);
		v[RecordFrame.COL_TOTAL_HP] = val(s.totalHp);
		v[RecordFrame.COL_THRUST_PERCENT] = val(s.thurstPercent);
		v[RecordFrame.COL_TOTAL_DRAG] = 0; // VoidMei 没有阻力遥测；wp8f 列位保留
		v[RecordFrame.COL_MANIFOLD] = val(st.manifoldpressure);
		v[RecordFrame.COL_FUEL_KG] = val(st.mfuel);
		v[RecordFrame.COL_FUEL_PERCENT] = fuelPercent(st);
		v[RecordFrame.COL_FUEL1_KG] = val(st.mfuel_1);
		// 告警位的采集依赖 VoiceWarning 内部状态，首版不记录（0 = 无告警）
		v[RecordFrame.COL_OVERSPEED_WARNING] = 0;
		v[RecordFrame.COL_MACH_WARNING] = 0;
		v[RecordFrame.COL_G_LOAD_WARNING] = 0;
		v[RecordFrame.COL_VOICE_ALARM] = 0;
		v[RecordFrame.COL_BRAKE_CAUTION] = 0;

		if (frames == 0)
			firstNs = r.timeNs;
		lastNs = r.timeNs;
		csv.append(r.toCsvLine()).append('\n');
		frames++;
	}

	private void finish() {
		if (!recording)
			return;
		recording = false;
		try {
			if (frames < MIN_FRAMES)
				return;
			// 底图可能在这段时间里拉到了；没收尾前再取一次
			if (meta.map.imgW <= 0)
				attachImage(MapImageCache.get(mapKey, activeDest()));
			meta.frames = frames;
			meta.pollHz = pollHz();
			byte[] data = WprCodec.encode(meta, csv.toString(), mapImage);
			File f = RecordStore.newRecordFile(aircraft, createdAt);
			// 先写临时文件再原子改名：导出/列表永远看不到半截 .wpr
			File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
			Files.write(tmp.toPath(), data);
			try {
				Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
						java.nio.file.StandardCopyOption.ATOMIC_MOVE);
			} catch (java.nio.file.AtomicMoveNotSupportedException e) {
				Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
			Logger.info("FlightRecorder", "飞行记录已保存: " + f.getPath() + " (" + frames + " 帧, "
					+ data.length + " bytes)");
			RecordStore.enforceRetention(f, config);
		} catch (Exception e) {
			Logger.warn("FlightRecorder", "保存飞行记录失败: " + e.getMessage());
		} finally {
			resetState();
		}
	}

	private void resetState() {
		csv.setLength(0);
		frames = 0;
		invalidTicks = 0;
		firstNs = 0;
		lastNs = 0;
		mapImage = null;
		mapKey = "";
		meta = new RecordMeta();
	}

	private double pollHz() {
		long dt = lastNs - firstNs;
		if (dt <= 0 || frames <= 1)
			return 2.0;
		double hz = (frames - 1) * 1e9 / dt;
		return hz < 0.1 ? 0.1 : (hz > 20 ? 20 : hz);
	}

	private void attachImage(MapImageCache.Image img) {
		if (img == null)
			return;
		mapImage = img.bytes;
		meta.map.imgW = img.width;
		meta.map.imgH = img.height;
		meta.map.imgMime = img.mime;
	}

	private SocketAddress activeDest() {
		return s != null ? s.getActiveDest() : null;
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

	private static String normalizeType(String type) {
		if (type == null || type.trim().isEmpty() || "NO COCKPIT".equalsIgnoreCase(type.trim()))
			return "Unknown";
		return type.trim();
	}

	private double heading() {
		Indicators ind = s.sIndic;
		if (ind != null && ind.compass != -65535 && Double.isFinite(ind.compass))
			return norm360(ind.compass);
		// 无仪表罗盘：用 map_obj 的 dx/dy 回退（与 Service.updateCompass 同公式）
		if (s.dir == null || s.dir.length < 2)
			return 0;
		double dx = s.dir[0];
		double dy = s.dir[1];
		if (dx == -65535 || dy == -65535 || !Double.isFinite(dx) || !Double.isFinite(dy))
			return 0;
		if (dx == 0 && dy == 0)
			return 0;
		double h = dy < 0 ? (360 - Math.toDegrees(Math.atan(dx / dy))) % 360
				: (180 - Math.toDegrees(Math.atan(dx / dy)));
		return norm360(h);
	}

	private double turnRate() {
		double t = s.turnRate;
		return Double.isFinite(t) && t >= 0 && t < 999 ? t : 0;
	}

	private double turnRadius(double tasKmh) {
		double mps = tasKmh / 3.6;
		double rate = turnRate();
		if (!(mps > 0) || !(rate > 0.01))
			return 0;
		return mps / Math.toRadians(rate);
	}

	private double thrustToWeight() {
		double weight = s.getTotalWeight();
		if (!(weight > 0) || s.totalThrust <= 0)
			return 0;
		return s.totalThrust / weight;
	}

	private static double fuelPercent(State st) {
		if (!(st.mfuel0 > 0) || st.mfuel < 0 || st.mfuel == -65535)
			return 0;
		double p = 100.0 * st.mfuel / st.mfuel0;
		return p < 0 ? 0 : (p > 100 ? 100 : p);
	}

	private static double val(double v) {
		if (Double.isNaN(v) || Double.isInfinite(v) || v == -65535)
			return 0;
		return v;
	}

	private static double clamp01(double v) {
		return v < 0 ? 0 : (v > 1 ? 1 : v);
	}

	private static double norm360(double h) {
		double r = h % 360;
		return r < 0 ? r + 360 : r;
	}
}
