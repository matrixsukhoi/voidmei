package parser;

import java.util.List;

/** 最近一次地图轮询的结果。地图比主数据轮询得慢, 两次之间沿用旧值。 */
public final class MapView {
	public final MapInfo info = new MapInfo();
	/** 玩家归一化坐标 0~1, {@link #playerVisible} 为真时才可信 */
	public final double[] loc = new double[2];
	/** 玩家图标朝向 (dx, dy) */
	public final double[] heading = new double[2];
	/** 地图上有玩家图标且坐标合法; 阵亡、观战、载入时没有 */
	public boolean playerVisible;
	/** 轮询次数, 用来判断某个时刻之后有没有新结果 */
	public int polls;
	private String json = "";

	/** 请求失败 (空串) 时沿用上次的结果: 丢一次请求不等于阵亡 */
	public void update(String mapObjJson) {
		if (mapObjJson.isEmpty())
			return;
		json = mapObjJson;
		playerVisible = !MapObj.isPlayerDead(json, loc);
		MapObj.getPlayerDir(json, heading);
		polls++;
	}

	/** 距离换算的基准还没拿到 */
	public boolean needsInfo() {
		return !(info.grid_sizeX > 0) || !(info.grid_sizeY > 0);
	}

	/** 换图前作废旧的地图尺寸 */
	public void expireInfo() {
		info.grid_sizeX = 0;
		info.grid_sizeY = 0;
	}

	public List<Airfield> airfields() {
		return MapObj.resolveAirfields(MapObj.parseAirfields(json), loc, info);
	}

	public String playerGrid() {
		return MapObj.mapGrid(loc[0], loc[1], info);
	}
}
