package prog.calc;

/** 滑动平均。窗口只有一秒左右的样本, 每次重新求和, 不积累舍入误差。 */
final class MovingAverage {
	private final double[] window;
	private int count;

	MovingAverage(int size) {
		window = new double[Math.max(1, size)];
	}

	double add(double x) {
		window[count++ % window.length] = x;
		int n = Math.min(count, window.length);
		double sum = 0;
		for (int i = 0; i < n; i++)
			sum += window[i];
		return sum / n;
	}
}
