package prog.calc;

import java.util.Arrays;

import parser.Blkx;
import parser.Blkx.engineLoad;

/**
 * 发动机耐热余量：FM 的每个温度档位都有"可工作时间"，超温时扣减，回到限值内按恢复速率补回。
 * 余量是会话状态，只存在这里；{@link Blkx} 保持只读。
 */
public final class HeatBudget {

	/** 没有超温或没有 FM 时的余量（毫秒），远大于任何真实档位 */
	public static final double UNLIMITED_MS = 99999 * 1000;

	private Blkx fm;
	private double[] water = {};
	private double[] oil = {};

	/** 各档位恢复满值（换机、加油维修、新会话） */
	public void refill(Blkx fm) {
		this.fm = fm;
		water = new double[fm == null ? 0 : fm.maxEngLoad];
		for (int i = 0; i < water.length; i++)
			water[i] = fm.engLoad[i].WorkTime * 1000;
		oil = Arrays.copyOf(water, water.length);
	}

	/**
	 * 推进一轮。
	 *
	 * @param dtMs 距上一轮的时间
	 * @return 正在消耗的档位里最短的余量（毫秒）；没有超温时为 {@link #UNLIMITED_MS}
	 */
	public double update(Blkx fm, double waterTemp, double oilTemp, boolean engineOff, long dtMs) {
		if (fm != this.fm)
			refill(fm);
		if (fm == null)
			return UNLIMITED_MS;
		return Math.min(
				step(water, fm.findmaxWaterLoad(fm.engLoad, waterTemp), engineOff, dtMs),
				step(oil, fm.findmaxOilLoad(fm.engLoad, oilTemp), engineOff, dtMs));
	}

	/** @param over 当前温度越过的档位数，下标小于它的档位正在消耗 */
	private double step(double[] left, int over, boolean engineOff, long dtMs) {
		double min = UNLIMITED_MS;
		for (int i = 0; i < left.length; i++) {
			engineLoad load = fm.engLoad[i];
			double full = load.WorkTime * 1000;
			if (i < over) {
				if (load.WorkTime != 0) {
					left[i] -= dtMs;
					min = Math.min(min, left[i]);
				}
			} else if (engineOff) {
				// 停车冷却：越过的最高档没有时限（地面维修）时直接回满
				if (over == 0 || fm.engLoad[over - 1].WorkTime < 0.1)
					left[i] = full;
			} else if (load.RecoverTime != 0 && left[i] < full) {
				left[i] += (double) dtMs * load.WorkTime / load.RecoverTime;
			}
		}
		return min;
	}
}
