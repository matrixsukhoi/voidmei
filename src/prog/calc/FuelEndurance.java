package prog.calc;

/** 按最近的油耗估算剩余燃油能飞多久。每半秒左右采样一次。 */
final class FuelEndurance {
	private static final long SAMPLE_MS = 500;

	private final int cyclesPerSample;
	private final long sampleMs;
	private final MovingAverage smooth = new MovingAverage(4);

	private long cycles;
	private double lastFuel;
	private long lastChangeAt;
	private long changeTook;
	private double lastChange;
	private double millis = Double.NaN;

	FuelEndurance(long pollMs) {
		cyclesPerSample = (int) Math.max(1, SAMPLE_MS / pollMs);
		sampleMs = cyclesPerSample * pollMs;
	}

	/** 最近一次采样的油量 */
	double lastSample() {
		return lastFuel;
	}

	/**
	 * @param coarse 油量只有整公斤精度: 单次采样差值不可用, 改按"少一公斤花了多久"估算
	 * @return 剩余毫秒数, 还估不出来时为 NaN
	 */
	double update(double fuel, boolean coarse, long nowMs) {
		if (cycles == 0)
			lastChangeAt = nowMs;
		if (cycles++ % cyclesPerSample != 0)
			return millis;
		double burned = lastFuel - fuel;
		lastFuel = fuel;
		if (burned > 0) {
			changeTook = nowMs - lastChangeAt;
			lastChangeAt = nowMs;
			lastChange = burned;
		}
		if (lastChange == 0)
			return millis;
		if (burned > 0 && !coarse) {
			millis = smooth.add(fuel * sampleMs / burned);
		} else {
			double estimate = smooth.add(fuel * changeTook / lastChange);
			millis = burned > 0 && millis > 0 ? Math.min(millis, estimate) : estimate;
		}
		return millis;
	}
}
