package prog.fm;

import prog.util.PistonPowerModel;

/**
 * 一次 FM 识别的不可变结果：机型名、状态、解析好的 {@link parser.Blkx} 与由它派生的功率/推力。
 * 换机就是换一个新句柄，不存在半新半旧的中间态。
 */
public final class FMHandle {

	/**
	 * 哨兵句柄：未识别到机型时的初始值。字段值恒为
	 * name=null / status=UNRESOLVED / blkx=null / 功率推力全 0。
	 */
	public static final FMHandle UNRESOLVED = new FMHandle(null, FMStatus.UNRESOLVED, null, 0, 0, null);

	/** 规范化小写机型名（toLowerCase+trim）；UNRESOLVED 时为 null */
	public final String name;
	/** 加载结果状态 */
	public final FMStatus status;
	/** 解析完成的 FM 对象；仅 {@link FMStatus#READY} 时非 null */
	public final parser.Blkx blkx;
	/** 活塞机 WEP 峰值功率（hp，已乘引擎数）；非活塞/未就绪为 0 */
	public final double peakWepPower;
	/** 喷气机加力峰值推力（kgf）；活塞机/未就绪为 0 */
	public final double peakThrust;
	/** 活塞机多级增压器参数；喷气机/未就绪为 null */
	public final PistonPowerModel.CompressorStageParams[] compressorStages;

	private FMHandle(String name, FMStatus status, parser.Blkx blkx, double peakWepPower, double peakThrust,
			PistonPowerModel.CompressorStageParams[] compressorStages) {
		this.name = name;
		this.status = status;
		this.blkx = blkx;
		this.peakWepPower = peakWepPower;
		this.peakThrust = peakThrust;
		this.compressorStages = compressorStages;
	}

	/** 加载成功句柄（仅 READY 允许携带 blkx） */
	public static FMHandle ready(String name, parser.Blkx blkx, double peakWepPower, double peakThrust,
			PistonPowerModel.CompressorStageParams[] compressorStages) {
		return new FMHandle(name, FMStatus.READY, blkx, peakWepPower, peakThrust, compressorStages);
	}

	/** 中央文件确认不存在 */
	public static FMHandle missing(String name) {
		return new FMHandle(name, FMStatus.MISSING, null, 0, 0, null);
	}

	/**
	 * 非飞机载具（陆战坦克/军舰等，type 带路径前缀如 "tankmodels/..."）。
	 * FM 不适用而非数据缺失：不进负缓存、不触发缺失 toast（见 {@link #isMissingLike()}）。
	 */
	public static FMHandle notAircraft(String name) {
		return new FMHandle(name, FMStatus.NOT_AIRCRAFT, null, 0, 0, null);
	}

	/** 存在但解析失败（物理文件缺失 / 解析异常） */
	public static FMHandle corrupt(String name) {
		return new FMHandle(name, FMStatus.CORRUPT, null, 0, 0, null);
	}

	/**
	 * 是否持有可用的 FM 数据；其余状态对调用方一律视为"无 FM"。
	 */
	public boolean hasFM() {
		return status == FMStatus.READY && blkx != null;
	}

	/**
	 * 是否属于"缺失类"状态（MISSING 或 CORRUPT）。
	 * 这类机型 {@link FMManager} 不再重试，Controller 据此弹缺失提示。
	 * 注意 NOT_AIRCRAFT 刻意不在其中——坦克/军舰不是数据缺失，不该被当飞机提示。
	 */
	public boolean isMissingLike() {
		return status == FMStatus.MISSING || status == FMStatus.CORRUPT;
	}

	@Override
	public String toString() {
		return "FMHandle[" + status + " " + name + "]";
	}
}
