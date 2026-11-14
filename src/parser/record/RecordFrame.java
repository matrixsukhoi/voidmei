package parser.record;

import java.util.Locale;

/**
 * 一帧飞行记录（列义与 wp8f `.wpr` v2 完全一致）。
 *
 * <p>列顺序 / 小数位是文件格式的一部分，改列必须同步改
 * {@link #CSV_HEADER}、{@link #COL_DECIMALS} 和写入端；wp8f 控制台按同一份表头解析。
 */
public final class RecordFrame {
	/** 除 time_ns / type 之外的数值列数。 */
	public static final int NUM_COLS = 43;

	/** 完整表头；前两列是 UNIX 纳秒时间与机型。 */
	public static final String CSV_HEADER = "time_ns,type,frame,x,y,altitude,radio_altitude,ias,tas,mach,aoa,aos,ny,vy,wx,heading,roll,pitch,aileron,elevator,rudder,trimmer,flaps,gear,airbrake,throttle,wing_sweep,turn_rate,turn_radius,sep,energy_height,thrust_to_weight,total_thrust,total_hp,thrust_percent,total_drag,manifold_pressure,fuel_kg,fuel_percent,fuel1_kg,overspeed_warning,mach_warning,g_load_warning,voice_alarm,brake_caution";

	/** 数值列下标，与 {@link #CSV_HEADER} 第 3 列起一一对应。 */
	public static final int COL_FRAME = 0;
	public static final int COL_X = 1;
	public static final int COL_Y = 2;
	public static final int COL_ALTITUDE = 3;
	public static final int COL_RADIO_ALTITUDE = 4;
	public static final int COL_IAS = 5;
	public static final int COL_TAS = 6;
	public static final int COL_MACH = 7;
	public static final int COL_AOA = 8;
	public static final int COL_AOS = 9;
	public static final int COL_NY = 10;
	public static final int COL_VY = 11;
	public static final int COL_WX = 12;
	public static final int COL_HEADING = 13;
	public static final int COL_ROLL = 14;
	public static final int COL_PITCH = 15;
	public static final int COL_AILERON = 16;
	public static final int COL_ELEVATOR = 17;
	public static final int COL_RUDDER = 18;
	public static final int COL_TRIMMER = 19;
	public static final int COL_FLAPS = 20;
	public static final int COL_GEAR = 21;
	public static final int COL_AIRBRAKE = 22;
	public static final int COL_THROTTLE = 23;
	public static final int COL_WING_SWEEP = 24;
	public static final int COL_TURN_RATE = 25;
	public static final int COL_TURN_RADIUS = 26;
	public static final int COL_SEP = 27;
	public static final int COL_ENERGY_HEIGHT = 28;
	public static final int COL_THRUST_TO_WEIGHT = 29;
	public static final int COL_TOTAL_THRUST = 30;
	public static final int COL_TOTAL_HP = 31;
	public static final int COL_THRUST_PERCENT = 32;
	public static final int COL_TOTAL_DRAG = 33;
	public static final int COL_MANIFOLD = 34;
	public static final int COL_FUEL_KG = 35;
	public static final int COL_FUEL_PERCENT = 36;
	public static final int COL_FUEL1_KG = 37;
	public static final int COL_OVERSPEED_WARNING = 38;
	public static final int COL_MACH_WARNING = 39;
	public static final int COL_G_LOAD_WARNING = 40;
	public static final int COL_VOICE_ALARM = 41;
	public static final int COL_BRAKE_CAUTION = 42;

	/** 每列小数位（与数值列一一对应）。 */
	public static final int[] COL_DECIMALS = {
			0,              // frame
			7, 7,           // x, y（归一化地图坐标 0..1）
			2, 2,           // altitude, radio_altitude (m)
			2, 2,           // ias, tas (km/h)
			3,              // mach
			2, 2,           // aoa, aos (deg)
			3, 3,           // ny (g), vy (m/s)
			2,              // wx (deg/s)
			1, 1, 1,        // heading, roll, pitch (deg)
			2, 2, 2,        // aileron, elevator, rudder (%)
			2,              // trimmer (%)
			2, 2, 2,        // flaps, gear, airbrake (%)
			3,              // throttle（0..1，加力可 >1）
			2,              // wing_sweep（0..1）
			2, 2,           // turn_rate (deg/s), turn_radius (m)
			1,              // sep (m/s)
			1,              // energy_height (m)
			3,              // thrust_to_weight
			1,              // total_thrust (kgf)
			1,              // total_hp
			2,              // thrust_percent
			1,              // total_drag (kgf)
			3,              // manifold_pressure (Ata)
			1, 1, 1,        // fuel_kg, fuel_percent, fuel1_kg
			0, 0, 0, 0, 0   // 五个告警位
	};

	private static final String[] FORMATS = new String[NUM_COLS];
	static {
		for (int i = 0; i < NUM_COLS; i++)
			FORMATS[i] = "%." + COL_DECIMALS[i] + "f";
	}

	public long timeNs;
	public String type = "";
	public final double[] v = new double[NUM_COLS];

	/** 一帧写成一行 CSV（逗号分隔；NaN/Inf 归零，机型里的逗号/换行替换掉）。 */
	public String toCsvLine() {
		StringBuilder sb = new StringBuilder(220);
		sb.append(timeNs).append(',');
		sb.append(sanitize(type));
		for (int i = 0; i < NUM_COLS; i++) {
			sb.append(',');
			sb.append(String.format(Locale.ROOT, FORMATS[i], fin(v[i])));
		}
		return sb.toString();
	}

	/** 解析一行 CSV；列数不符或数值非法时返回 null（导出端跳过坏行，不中断整份文件）。 */
	public static RecordFrame fromCsvLine(String line) {
		if (line == null || line.isEmpty())
			return null;
		String[] f = line.split(",", -1);
		if (f.length != NUM_COLS + 2)
			return null;
		RecordFrame r = new RecordFrame();
		try {
			r.timeNs = Long.parseLong(f[0].trim());
			r.type = f[1].trim();
			for (int i = 0; i < NUM_COLS; i++) {
				String s = f[i + 2].trim();
				r.v[i] = s.isEmpty() ? 0.0 : Double.parseDouble(s);
			}
		} catch (NumberFormatException e) {
			return null;
		}
		return r;
	}

	/** 非有限值归零，避免 NaN 传染下游回放/导出。 */
	public static double fin(double v) {
		return Double.isNaN(v) || Double.isInfinite(v) ? 0.0 : v;
	}

	/** 机型里出现逗号会破坏固定列数，统一替换成下划线。 */
	public static String sanitize(String s) {
		if (s == null)
			return "";
		return s.replace(',', '_').replace('\n', '_').replace('\r', '_');
	}
}
