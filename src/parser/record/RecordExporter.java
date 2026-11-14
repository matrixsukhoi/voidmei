package parser.record;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * `.wpr` → 外部格式的纯函数转换器。
 *
 * <p>记录里存的是 VoidMei/8111 口径（归一化地图坐标、km/h、百分比操纵面、纳秒时间、
 * HUD 俯仰符号）；只有这里才换算成目标格式要求的样子。
 */
public final class RecordExporter {
	/** 地球平均半径（米）。 */
	private static final double EARTH_RADIUS_M = 6371000.0;
	/** km/h → m/s。 */
	private static final double KMH_TO_MS = 3.6;

	public static final String TACVIEW_CSV_HEADER = "Time,Longitude,Latitude,Altitude,Roll,Pitch,Yaw,"
			+ "IAS,TAS,Mach,AOA,AOS,Ny,Throttle,AirBrakes,Flaps,LandingGear,FuelWeight";

	private RecordExporter() {
	}

	/** 解析记录里的数据行（坏行跳过，不中断整份导出）。 */
	public static List<RecordFrame> rows(String csv) {
		List<RecordFrame> out = new ArrayList<>();
		if (csv == null)
			return out;
		boolean header = true;
		for (String line : csv.split("\n")) {
			if (line.trim().isEmpty())
				continue;
			if (header) {
				header = false;
				continue;
			}
			RecordFrame r = RecordFrame.fromCsvLine(line);
			if (r != null)
				out.add(r);
		}
		return out;
	}

	/** 组 0 的原始 CSV（wp8f 口径，零换算）。 */
	public static String toFlatCsv(WprCodec.WprData data) {
		return data == null || data.csv == null ? "" : data.csv;
	}

	/**
	 * TacView ACMI 2.2。零点经纬度代表地图中心 (0.5, 0.5)；坐标为相对零点的经纬度偏移，
	 * 与 wp8f 的导出行为一致。
	 */
	public static String toAcmi(WprCodec.WprData data, double originLat, double originLon) {
		List<RecordFrame> rows = rows(data != null ? data.csv : null);
		StringBuilder sb = new StringBuilder(320 + rows.size() * 260);
		// 参考时间取第一帧而不是记录创建时刻：ACMI 的 #t 从第一帧归零
		long refMs = !rows.isEmpty() ? rows.get(0).timeNs / 1_000_000L
				: (data != null ? data.meta.createdMs : 0);
		sb.append("FileType=text/acmi/tacview\n");
		sb.append("FileVersion=2.2\n");
		sb.append("0,ReferenceTime=").append(isoTime(refMs)).append('\n');
		sb.append("0,ReferenceLongitude=").append(fmt(originLon, 7)).append('\n');
		sb.append("0,ReferenceLatitude=").append(fmt(originLat, 7)).append('\n');
		sb.append("0,Title=VoidMei recording\n");
		sb.append("0,DataRecorder=VoidMei\n");
		sb.append("0,DataSource=War Thunder 8111\n");
		if (rows.isEmpty())
			return sb.toString();

		long firstNs = rows.get(0).timeNs;
		boolean declared = false;
		for (RecordFrame r : rows) {
			sb.append('#').append(fmt((r.timeNs - firstNs) / 1e9, 3)).append('\n');
			double[] ll = toLonLat(data.meta, r.v[RecordFrame.COL_X], r.v[RecordFrame.COL_Y], originLat, originLon);
			sb.append("-1,");
			if (!declared) {
				String name = data.meta.aircraft;
				if (name == null || name.trim().isEmpty())
					name = r.type;
				if (name == null || name.trim().isEmpty())
					name = "Unknown";
				sb.append("Type=Air+FixedWing,Name=").append(RecordFrame.sanitize(name)).append(',');
				declared = true;
			}
			sb.append("T=")
					.append(fmt(ll[0] - originLon, 7)).append('|')
					.append(fmt(ll[1] - originLat, 7)).append('|')
					.append(fmt(r.v[RecordFrame.COL_ALTITUDE], 2)).append('|')
					.append(fmt(r.v[RecordFrame.COL_ROLL], 1)).append('|')
					.append(fmt(-r.v[RecordFrame.COL_PITCH], 1)).append('|')
					.append(fmt(r.v[RecordFrame.COL_HEADING], 1));
			sb.append(",TAS=").append(fmt(r.v[RecordFrame.COL_TAS] / KMH_TO_MS, 2));
			sb.append(",IAS=").append(fmt(r.v[RecordFrame.COL_IAS] / KMH_TO_MS, 2));
			sb.append(",Mach=").append(fmt(r.v[RecordFrame.COL_MACH], 3));
			sb.append(",AOA=").append(fmt(r.v[RecordFrame.COL_AOA], 2));
			sb.append(",AOS=").append(fmt(r.v[RecordFrame.COL_AOS], 2));
			sb.append(",VerticalGForce=").append(fmt(r.v[RecordFrame.COL_NY], 3));
			sb.append(",Throttle=").append(fmt(r.v[RecordFrame.COL_THROTTLE], 3));
			sb.append(",AirBrakes=").append(fmt(r.v[RecordFrame.COL_AIRBRAKE] / 100.0, 2));
			sb.append(",Flaps=").append(fmt(r.v[RecordFrame.COL_FLAPS] / 100.0, 2));
			sb.append(",LandingGear=").append(fmt(r.v[RecordFrame.COL_GEAR] / 100.0, 2));
			sb.append(",FuelWeight=").append(fmt(r.v[RecordFrame.COL_FUEL_KG], 1));
			sb.append('\n');
		}
		return sb.toString();
	}

	/** TacView Real-life CSV（18 列，绝对经纬度）。 */
	public static String toTacviewCsv(WprCodec.WprData data, double originLat, double originLon) {
		List<RecordFrame> rows = rows(data != null ? data.csv : null);
		StringBuilder sb = new StringBuilder(120 + rows.size() * 150);
		sb.append(TACVIEW_CSV_HEADER).append('\n');
		if (rows.isEmpty())
			return sb.toString();
		long firstNs = rows.get(0).timeNs;
		for (RecordFrame r : rows) {
			double[] ll = toLonLat(data.meta, r.v[RecordFrame.COL_X], r.v[RecordFrame.COL_Y], originLat, originLon);
			// TacView Real-life CSV 的 Time 是"自起飞起的秒数"（不是毫秒），按记录起点归零
			sb.append(fmt((r.timeNs - firstNs) / 1e9, 3)).append(',');
			sb.append(fmt(ll[0], 7)).append(',').append(fmt(ll[1], 7)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_ALTITUDE], 2)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_ROLL], 1)).append(',');
			sb.append(fmt(-r.v[RecordFrame.COL_PITCH], 1)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_HEADING], 1)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_IAS] / KMH_TO_MS, 2)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_TAS] / KMH_TO_MS, 2)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_MACH], 3)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_AOA], 2)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_AOS], 2)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_NY], 3)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_THROTTLE], 3)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_AIRBRAKE] / 100.0, 2)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_FLAPS] / 100.0, 2)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_GEAR] / 100.0, 2)).append(',');
			sb.append(fmt(r.v[RecordFrame.COL_FUEL_KG], 1)).append('\n');
		}
		return sb.toString();
	}

	/**
	 * 归一化地图坐标 → 经纬度。北向 = (0.5 - y)，东向 = (x - 0.5)；
	 * 距离优先用 map_info.grid_size（真机实测的物理米数），缺失时才退回地图矩形尺寸。
	 */
	public static double[] toLonLat(RecordMeta meta, double x, double y, double originLat, double originLon) {
		double spanX = meta != null && meta.map.gridSizeX > 0 ? meta.map.gridSizeX
				: (meta != null ? meta.map.widthM : 0);
		double spanY = meta != null && meta.map.gridSizeY > 0 ? meta.map.gridSizeY
				: (meta != null ? meta.map.heightM : 0);
		double east = (x - 0.5) * spanX;
		double north = (0.5 - y) * spanY;
		double cosLat = Math.cos(Math.toRadians(originLat));
		if (Math.abs(cosLat) < 1e-6)
			cosLat = 1e-6;
		double dLat = north / EARTH_RADIUS_M * 180.0 / Math.PI;
		double dLon = east / (EARTH_RADIUS_M * cosLat) * 180.0 / Math.PI;
		return new double[] { originLon + dLon, originLat + dLat };
	}

	private static String fmt(double v, int decimals) {
		return String.format(Locale.ROOT, "%." + decimals + "f", RecordFrame.fin(v));
	}

	private static String isoTime(long epochMs) {
		SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
		f.setTimeZone(TimeZone.getTimeZone("UTC"));
		return f.format(new Date(epochMs > 0 ? epochMs : 0));
	}
}
