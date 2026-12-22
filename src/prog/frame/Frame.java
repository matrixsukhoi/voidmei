package prog.frame;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import parser.Airfield;
import prog.fm.FMHandle;

/**
 * 某一轮轮询的全部结果, 不可变。每轮必出一份, 断线、阵亡也不例外,
 * 所以读取方只看最新的一份就够了, 不需要另外的通知。
 */
public final class Frame {
	public final long timeMs;
	public final Phase phase;
	/** 8111 的机型名, 局外为空串 */
	public final String aircraft;
	public final FMHandle fm;
	public final List<Airfield> airfields;
	/** 玩家所在的地图网格, 如 C4 */
	public final String mapGrid;
	private final double[] values;
	private final double[] thrust;
	private final double[] power;

	private Frame(Builder b) {
		timeMs = b.timeMs;
		phase = b.phase;
		aircraft = b.aircraft;
		fm = b.fm;
		airfields = b.airfields;
		mapGrid = b.mapGrid;
		values = b.values.clone();
		thrust = b.thrust;
		power = b.power;
	}

	/** 缺失返回 NaN */
	public double get(Var v) {
		return values[v.ordinal()];
	}

	public double get(Var v, double fallback) {
		double x = get(v);
		return Double.isNaN(x) ? fallback : x;
	}

	/** 开关量; 缺失按否 */
	public boolean is(Var v) {
		double x = get(v);
		return x != 0 && !Double.isNaN(x);
	}

	public boolean has(Var v) {
		return !Double.isNaN(get(v));
	}

	/** 第 no 台发动机 (从 1 起) 的数据, 没有这台返回 NaN */
	public double engine(Var v, int no) {
		double[] a = v == Var.ENGINE_THRUST ? thrust : power;
		return no >= 1 && no <= a.length ? a[no - 1] : Double.NaN;
	}

	/** 只在产出线程上使用, build 之后不再共享可变状态。 */
	public static final class Builder {
		private static final double[] NONE = {};

		public long timeMs;
		public Phase phase = Phase.OFFLINE;
		public String aircraft = "";
		public FMHandle fm = FMHandle.UNRESOLVED;
		public List<Airfield> airfields = Collections.emptyList();
		public String mapGrid = "--";
		private final double[] values = new double[Var.values().length];
		private double[] thrust = NONE;
		private double[] power = NONE;

		public Builder() {
			Arrays.fill(values, Double.NaN);
		}

		public Builder put(Var v, double value) {
			// 0/0、除零得到的无穷大同样不是能显示的数
			values[v.ordinal()] = Double.isInfinite(value) ? Double.NaN : value;
			return this;
		}

		public Builder put(Var v, boolean value) {
			return put(v, value ? 1 : 0);
		}

		public Builder engines(double[] thrust, double[] power) {
			this.thrust = thrust;
			this.power = power;
			return put(Var.ENGINE_COUNT, thrust.length);
		}

		public Frame build() {
			return new Frame(this);
		}
	}
}
