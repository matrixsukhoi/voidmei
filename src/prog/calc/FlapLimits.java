package prog.calc;

import parser.Blkx;

/** 襟翼限制: FM 给出若干"开度 -> 最大表速"的点, 点之间线性插值。 */
public final class FlapLimits {
	/** 没有限制 */
	public static final double UNLIMITED_ANGLE = 125;

	private FlapLimits() {
	}

	/** 这个表速下最多能放到的开度 (%), 0 ~ {@link #UNLIMITED_ANGLE}。 */
	public static double allowedAngle(double ias, Blkx fm) {
		if (ias == 0 || fm == null)
			return UNLIMITED_ANGLE;
		double[][] p = fm.FlapsDestructionIndSpeed;
		int i = 0;
		while (i < fm.FlapsDestructionNum - 1 && ias <= p[i][1])
			i++;
		// 比第一个点还快时, 用头两个点向外延伸
		int from = Math.max(0, i - 1);
		double x0 = p[from][1], y0 = p[from][0] * 100.0f;
		double x1 = p[from + 1][1], y1 = p[from + 1][0] * 100.0f;
		double slope = x1 == x0 ? 0 : (y1 - y0) / (x1 - x0);
		return Math.max(0, Math.min(UNLIMITED_ANGLE, y0 + (ias - x0) * slope));
	}
}
