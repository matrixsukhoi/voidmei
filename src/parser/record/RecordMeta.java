package parser.record;

/**
 * `.wpr` v2 的 JSON 元信息。
 *
 * <p>字段名照抄 wp8f 的 {@code RecordMeta}/{@code MapMeta}，保证 VoidMei 记录可被
 * wp8f 控制台直接打开。额外字段（grid_size_x/grid_size_y）wp8f 的 serde 会忽略，
 * 只给 VoidMei 自己的 ACMI/CSV 导出用。
 */
public final class RecordMeta {
	/** 记录创建时刻（UNIX 毫秒）。 */
	public long createdMs;
	/** 记录频率（Hz）。 */
	public double pollHz = 2.0;
	/** 玩家组机型。 */
	public String aircraft = "";
	/** 生成者。 */
	public String generator = "VoidMei";
	/** 玩家组帧数（encode 时由 CSV 行数覆盖）。 */
	public int frames;
	public MapMeta map = new MapMeta();

	public static final class MapMeta {
		/** 地图矩形东西向尺寸（米，= map_max - map_min；wp8f 按它铺底图）。 */
		public double widthM;
		/** 地图矩形南北向尺寸（米）。 */
		public double heightM;
		/** 地图矩形西/南边界的世界坐标（米）。 */
		public double minXM;
		public double minYM;
		/** 实际物理网格尺寸（米，= map_info.grid_size）；VoidMei 导出距离用它。 */
		public double gridSizeX;
		public double gridSizeY;
		public double[] gridZero = new double[] { 0, 0 };
		public double[] gridSteps = new double[] { 0, 0 };
		public int imgW;
		public int imgH;
		public String imgMime = "";
	}
}
