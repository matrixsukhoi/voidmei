package parser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** /map_info.json: 地图尺寸和网格。没拿到的字段为 0 */
public final class MapInfo {
	private static final double[] NONE = { 0, 0 };
	public static final MapInfo EMPTY = new MapInfo("");

	public final double grid_stepsX;
	public final double grid_stepsY;
	public final double grid_zeroX;
	public final double grid_zeroY;
	/**
	 * 网格覆盖的物理尺寸(米): 归一化坐标 × 本值 = 世界米数。
	 * 真机上它与 {@link #cmapmaxsizeX} 不相等, 不能互相代替
	 */
	public final double grid_sizeX;
	public final double grid_sizeY;
	public final double map_minX;
	public final double map_minY;
	/** 整张地图的尺寸 (map_max - map_min) */
	public final double cmapmaxsizeX;
	public final double cmapmaxsizeY;
	/** 换一张地图就加一; 用来区分同尺寸的不同地图 */
	public final int map_generation;

	/** 网格编号: 归一化坐标 × mapStage + inGameOffset; 没有网格信息时为 NaN */
	final double mapStage;
	final double inGameOffset;

	private MapInfo(String json) {
		double[] steps = pair(json, "grid_steps");
		double[] zero = pair(json, "grid_zero");
		double[] size = pair(json, "grid_size");
		double[] max = pair(json, "map_max");
		double[] min = pair(json, "map_min");
		grid_stepsX = steps[0];
		grid_stepsY = steps[1];
		grid_zeroX = zero[0];
		grid_zeroY = zero[1];
		grid_sizeX = size[0];
		grid_sizeY = size[1];
		map_minX = min[0];
		map_minY = min[1];
		cmapmaxsizeX = max[0] - min[0];
		cmapmaxsizeY = max[1] - min[1];
		Matcher m = Pattern.compile("\"map_generation\"\\s*:\\s*(\\d{1,9})").matcher(json);
		map_generation = m.find() ? Integer.parseInt(m.group(1)) : 0;

		mapStage = (max[0] + max[1]) * 2 / (steps[0] + steps[1]);
		inGameOffset = ((zero[1] - zero[0]) - (max[0] + max[1])) / (steps[0] + steps[1]);
	}

	public static MapInfo parse(String json) {
		return new MapInfo(json);
	}

	private static double[] pair(String json, String key) {
		String number = "\\s*(-?\\d[\\d.eE+-]*)\\s*";
		Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\\[" + number + "," + number + "\\]").matcher(json);
		return m.find() ? new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) } : NONE;
	}
}
