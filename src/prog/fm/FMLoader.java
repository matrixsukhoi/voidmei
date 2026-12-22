package prog.fm;

import java.io.File;

import prog.util.FMPowerExtractor;
import prog.util.Logger;
import prog.util.PistonPowerModel;

/**
 * 无状态的 FM 加载器，项目内唯一 {@code new Blkx} 的地方。
 *
 * <p>中央文件 → 燃油改装与 fmFile 字段 → 物理文件全量解析 → 派生功率/推力 → {@link FMHandle}。
 * 任何异常都收敛为 CORRUPT 句柄：调用方是游戏循环，不能被坏文件打断。
 */
public final class FMLoader {

	/** 白盒测试计数器：FMLoader.load 真正执行（进入加载流程）的次数 */
	private static volatile long loadCount = 0;

	private FMLoader() {
	}

	/** 白盒测试用：读取 load 执行计数 */
	public static long getLoadCount() {
		return loadCount;
	}

	/** 白盒测试用：清零计数 */
	public static void resetLoadCount() {
		loadCount = 0;
	}

	/**
	 * 加载指定机型的 FM 数据。任何一步失败都返回 MISSING/CORRUPT 句柄，绝不抛出、
	 * 绝不返回 null。
	 *
	 * @param planeName 机型名（任意大小写/空白，内部规范化）
	 * @return 加载结果句柄；name 为空时返回 UNRESOLVED
	 */
	public static FMHandle load(String planeName) {
		// 空名直接 UNRESOLVED（白盒测试与工具可直接调用）
		if (planeName == null || planeName.isEmpty()) {
			return FMHandle.UNRESOLVED;
		}
		final String name = planeName.toLowerCase().trim();
		loadCount++;

		try {
			// 1. 中央文件不存在 → 确认机型不在库 → MISSING
			File central = FMDataPaths.centralFile(name);
			if (!central.exists()) {
				return FMHandle.missing(name);
			}

			// 2. 只读解析中央文件（doLoad=false，不触发全量 FM 解析）
			parser.Blkx lookupBlkx = new parser.Blkx(central.getPath(), name + ".blk", false);

			// 3. 提取燃油改装修正（中央文件专属信息，物理文件里没有）
			parser.Blkx.FuelModification fuelMod = null;
			String fmfile = null;
			if (lookupBlkx.valid && lookupBlkx.data != null) {
				fuelMod = parser.Blkx.extractFuelModifications(lookupBlkx.data);
				if (fuelMod.type != parser.Blkx.FuelModification.FuelType.NONE) {
					Logger.info("FMLoader", "Fuel modification detected: " + fuelMod.type
							+ " (HP bonus=" + fuelMod.sovietOctaneHpBonus + ")");
				}

				// 4. 从中央文件取物理 FM 文件相对路径（fmFile:t = "fm/xxx.blk"）
				fmfile = lookupBlkx.getlastone("fmfile");
				if (fmfile != null) {
					// 剥首尾引号并去前导 '/'
					fmfile = fmfile.substring(fmfile.indexOf("\"") + 1, fmfile.length() - 1);
					if (fmfile.charAt(0) == '/')
						fmfile = fmfile.substring(1);
				}
			}
			if (fmfile == null) {
				// 中央文件里没写 fmFile → 按目录约定回退
				fmfile = "fm/" + name + ".blk";
			}
			if (-1 == fmfile.indexOf(".blk")) {
				fmfile += ".blk";
			}

			// 5. 全量解析物理 FM 文件（物理文件 = fmfile + "x"，即 .blkx）
			parser.Blkx blkx = new parser.Blkx(FMDataPaths.physicalFile(fmfile + "x").getPath(), fmfile);
			if (!blkx.valid) {
				// 中央文件在库但物理文件缺失/解析失败 → CORRUPT（数据不完整）
				Logger.warn("FMLoader", "FM文件不存在或解析失败: " + name);
				return FMHandle.corrupt(name);
			}

			// 6. plot 数据解析同样可能抛异常，必须留在 try 内
			blkx.getAllplotdata();
			blkx.finalizeLoading();

			// 7. 按发动机类型提取派生数据
			if (FMPowerExtractor.isPistonEngine(blkx)) {
				PistonPowerModel.CompressorStageParams[] stages = FMPowerExtractor.extractStages(blkx, fuelMod);
				// 多发飞机乘引擎数（与喷气推力计算口径一致）
				double peakWep = PistonPowerModel.peakWepPower(stages) * blkx.engineNum;
				return FMHandle.ready(name, blkx, peakWep, 0, stages);
			} else {
				// 喷气机固定取加力峰值推力
				return FMHandle.ready(name, blkx, 0, blkx.peakThrust(true), null);
			}
		} catch (Throwable t) {
			Logger.error("FMLoader", "FM加载异常(" + name + "): " + t, t);
			return FMHandle.corrupt(name);
		}
	}
}
