package prog.frame;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import parser.Airfield;
import parser.MapInfo;
import prog.audio.VoiceAlertType;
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
	public final MapInfo map;
	/** 坐标来自第几次地图轮询; 变了才说明坐标是新的 */
	public final int mapPoll;
	/** 本轮成立的告警; 阵亡或局外为空 */
	public final Set<VoiceAlertType> alerts;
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
		map = b.map;
		mapPoll = b.mapPoll;
		alerts = b.alerts;
		values = b.values.clone();
		thrust = b.thrust;
		power = b.power;
	}

	public boolean flying() {
		return phase == Phase.FLYING;
	}

	/** 有危及飞机的告警 */
	public boolean fatal() {
		for (VoiceAlertType a : alerts)
			if (a.isFatal())
				return true;
		return false;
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
		public MapInfo map = new MapInfo();
		public int mapPoll;
		public Set<VoiceAlertType> alerts = Collections.emptySet();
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

		public double get(Var v) {
			return values[v.ordinal()];
		}

		public double get(Var v, double fallback) {
			return has(v) ? get(v) : fallback;
		}

		public boolean is(Var v) {
			return has(v) && get(v) != 0;
		}

		public boolean has(Var v) {
			return !Double.isNaN(get(v));
		}

		public double firstEngineThrust() {
			return thrust.length > 0 ? thrust[0] : Double.NaN;
		}

		public Frame build() {
			return new Frame(this);
		}
	}
}
