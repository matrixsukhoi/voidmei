package parser;

import prog.Application;

class zb {
	double x;
	double y;
}

public class MapInfo {
	private static final java.util.regex.Pattern GRID_SIZE_PATTERN = java.util.regex.Pattern
			.compile("\"grid_size\"\\s*:\\s*\\[\\s*(-?[\\d.eE+-]+)\\s*,\\s*(-?[\\d.eE+-]+)\\s*\\]");
	/** 地图代数：飞行记录底图缓存用它区分同尺寸的不同地图。 */
	private static final java.util.regex.Pattern MAP_GENERATION_PATTERN = java.util.regex.Pattern
			.compile("\"map_generation\"\\s*:\\s*(-?\\d+)");
	// 二元素数组统一用正则解析：老 getMapInfoParserArray 按固定空格位移，遇到紧凑 JSON 会错位。
	// TODO: 8111 JSON 解析全量迁移到标准库后删除这段手写解析（见根 CLAUDE.md「依赖策略」）。
	private static final java.util.regex.Pattern GRID_STEPS_PATTERN = pairPattern("grid_steps");
	private static final java.util.regex.Pattern GRID_ZERO_PATTERN = pairPattern("grid_zero");
	private static final java.util.regex.Pattern MAP_MAX_PATTERN = pairPattern("map_max");
	private static final java.util.regex.Pattern MAP_MIN_PATTERN = pairPattern("map_min");

	private static java.util.regex.Pattern pairPattern(String key) {
		return java.util.regex.Pattern.compile("\"" + key
				+ "\"\\s*:\\s*\\[\\s*(-?[\\d.eE+-]+)\\s*,\\s*(-?[\\d.eE+-]+)\\s*\\]");
	}

	private static double[] parsePair(java.util.regex.Pattern p, String text) {
		java.util.regex.Matcher m = p.matcher(text);
		if (!m.find())
			return null;
		try {
			return new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
		} catch (NumberFormatException e) {
			return null;
		}
	}
	String s;
	public double grid_stepsX;
	public double grid_stepsY;
	public double grid_zeroX;
	public double grid_zeroY;
	// 地图网格覆盖的物理尺寸(米): map_obj 归一化坐标 × 本值 = 世界米数
	// 注意不能用 cmapmaxsize(map_max-map_min) 代替: 真机快照里二者不相等
	public double grid_sizeX;
	public double grid_sizeY;
	public int map_generation;
	public double map_maxX;
	public double map_maxY;
	public double map_minX;
	public double map_minY;
	public double cmapmaxsizeX;
	public double cmapmaxsizeY;

	public double inGameOffset; // 游戏内地图的偏移量
	zb tp;
	public double mapStage;

	double StringtoFloat(String a) {
		if (a.length() != 0)
			return Float.parseFloat(a);
		else
			return 0;

	}

	public zb getMapInfoParserArray(String t) {
		int bix;
		int eix;
		zb a = new zb();
		bix = s.indexOf(t);

		if (bix >= 0) {
			eix = bix;
			while (s.charAt(eix) != ':') {
				eix++;
			}
			eix++;
			bix = eix + 3;
			while (s.charAt(eix) != ',') {
				eix++;
				if (eix == s.length() + 1)
					break;
			}

			a.x = StringtoFloat(s.substring(bix, eix));

			bix = eix + 2;
			while (s.charAt(eix) != ']') {
				eix++;
				if (eix == s.length() + 1)
					break;
			}
			eix = eix - 1;

			a.y = StringtoFloat(s.substring(bix, eix));

		}
		return a;

	}

	public static MapInfo parse(String json) {
		MapInfo info = new MapInfo();
		info.update(json);
		return info;
	}

	public void update(String S) {
		s = S;
		// System.out.print(s);
		// grid_size 用容错正则单独解析: 距离换算依赖它, 不随原文空格格式变化
		java.util.regex.Matcher gs = GRID_SIZE_PATTERN.matcher(s);
		if (gs.find()) {
			grid_sizeX = Double.parseDouble(gs.group(1));
			grid_sizeY = Double.parseDouble(gs.group(2));
		}
		java.util.regex.Matcher mg = MAP_GENERATION_PATTERN.matcher(s);
		if (mg.find()) {
			try {
				map_generation = Integer.parseInt(mg.group(1));
			} catch (NumberFormatException e) {
				map_generation = 0;
			}
		}
		double[] v = parsePair(GRID_STEPS_PATTERN, s);
		if (v == null) {
			tp = getMapInfoParserArray("grid_steps");
			v = new double[] { tp.x, tp.y };
		}
		grid_stepsX = v[0];
		grid_stepsY = v[1];

		v = parsePair(GRID_ZERO_PATTERN, s);
		if (v == null) {
			tp = getMapInfoParserArray("grid_zero");
			v = new double[] { tp.x, tp.y };
		}
		grid_zeroX = v[0];
		grid_zeroY = v[1];

		v = parsePair(MAP_MAX_PATTERN, s);
		if (v == null) {
			tp = getMapInfoParserArray("map_max");
			v = new double[] { tp.x, tp.y };
		}
		map_maxX = v[0];
		map_maxY = v[1];

		v = parsePair(MAP_MIN_PATTERN, s);
		if (v == null) {
			tp = getMapInfoParserArray("map_min");
			v = new double[] { tp.x, tp.y };
		}
		map_minX = v[0];
		map_minY = v[1];
		cmapmaxsizeX = map_maxX - map_minX;
		cmapmaxsizeY = map_maxY - map_minY;
		inGameOffset = ((grid_zeroY - grid_zeroX) - (map_maxX + map_maxY)) / (grid_stepsX + grid_stepsY);
		mapStage = (map_maxX + map_maxY) * 2 / (grid_stepsX + grid_stepsY);

		// Application.debugPrint("ingame mapinfo offset:" + inGameOffset + "map stage: " + mapStage);
	}
}