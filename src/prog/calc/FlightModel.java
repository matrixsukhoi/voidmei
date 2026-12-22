package prog.calc;

import static prog.util.PhysicsConstants.PRESSURE_ALTITUDE_COEFF;
import static prog.util.PhysicsConstants.PRESSURE_ALTITUDE_EXP;
import static prog.util.PhysicsConstants.SEA_LEVEL_DENSITY;
import static prog.util.PhysicsConstants.SEA_LEVEL_PRESSURE;
import static prog.util.PhysicsConstants.g;

import parser.Blkx;
import parser.Indicators;
import parser.State;
import prog.fm.FMHandle;
import prog.frame.Frame;
import prog.frame.Var;
import prog.util.PistonPowerModel;

/**
 * 把 8111 原始数据和 FM 推算成全部命名变量。
 * 平滑窗口、加力消耗、耐热余量等状态都在实例里, 出生和换机时换一个新实例就是重置。
 */
public final class FlightModel {
	private static final double MISSING = Double.NaN;
	private static final double WATTS_PER_HP = 735;
	private static final double RADIO_WARN_M = 500;
	private static final double MAX_TURN_RATE = 999;
	private static final double FEET = 0.3048;
	/** 英制判定累计这么久就定案 */
	private static final long UNIT_VOTE_MS = 10000;
	private static final double MAX_FUEL_MILLIS = 24 * 3600 * 1000;

	/** 一阶滤波系数 */
	private final double k;
	private final long pollMs;
	private final EngineVote engine;
	private final HeatBudget heat = new HeatBudget();
	private final FuelEndurance endurance;
	private final MovingAverage tasPerDial, speedStep, sepSmooth, radiusSmooth;

	private boolean started;
	private double dialToTas = 1;
	private double speed;
	private double prevDialAltitude;
	private long unitVote;
	private boolean unitDecided;
	private double radioAltitude, radioRate;
	private double radius = MISSING, turnRate = MISSING;
	private int flaps;
	private long wepUsedMs;
	private double wepSeconds = MISSING;
	private double output, response;
	private int bestThrust, bestPower;
	private double learnedRpm = 1;
	private int rpmSamples;

	public FlightModel(long pollMs) {
		this(pollMs, new EngineVote());
	}

	private FlightModel(long pollMs, EngineVote engine) {
		this.engine = engine;
		this.pollMs = pollMs;
		this.k = pollMs / 1000.0;
		this.endurance = new FuelEndurance(pollMs);
		int second = (int) (1000 / pollMs);
		tasPerDial = new MovingAverage(second);
		speedStep = new MovingAverage(second);
		sepSmooth = new MovingAverage(second);
		radiusSmooth = new MovingAverage(second);
	}

	/** 同一机型的下一条命: 只保留发动机类型, 不必再等投票 */
	public FlightModel respawned() {
		return new FlightModel(pollMs, engine);
	}

	/**
	 * 推进一轮。
	 *
	 * @param heading 地图箭头方向 (dx, dy), 座舱没有罗盘时用
	 * @param dtMs    距上一轮的时间
	 */
	public void update(State s, Indicators i, FMHandle handle, double[] heading, long nowMs, long dtMs,
			Frame.Builder out) {
		Blkx fm = handle.blkx;
		double sweep = raw(i.wsweep_indicator);
		copyRaw(s, i, sweep, out);

		int prevFlaps = started ? flaps : s.flaps;
		flaps = s.flaps;
		out.put(Var.FLAPS_EXTENDING, flaps > prevFlaps);

		altitude(s, i, dtMs, out);
		double climb = Double.isNaN(raw(i.vario)) ? raw(s.Vy) : i.vario;
		out.put(Var.CLIMB, climb);
		out.put(Var.COMPASS, compass(i, heading));
		motion(s, i, climb, dtMs, out);
		if (refueled(s, i)) {
			wepUsedMs = 0;
			wepSeconds = MISSING;
			heat.refill(fm);
		}
		power(s, handle, dtMs, out);
		heat(s, i, fm, dtMs, out);
		fuel(s, i, fm, nowMs, out);
		limits(s, fm, fm != null && fm.isVWing ? orZero(sweep) : 0, out);
		compressor(s, handle, out);
		started = true;
	}

	// ---- 原始数据 ----

	/** 8111 用 ±65535 表示没有这个字段 */
	private static double raw(double v) {
		return Math.abs(v) == 65535 ? MISSING : v;
	}

	private static double orZero(double v) {
		return Double.isNaN(v) ? 0 : v;
	}

	private static void copyRaw(State s, Indicators i, double sweep, Frame.Builder out) {
		out.put(Var.IAS, raw(s.IAS)).put(Var.TAS, raw(s.TAS)).put(Var.MACH_RAW, raw(s.M));
		out.put(Var.CLIMB_RAW, raw(s.Vy)).put(Var.NY, raw(s.Ny));
		out.put(Var.AOA, raw(s.AoA)).put(Var.AOS, raw(s.AoS));
		out.put(Var.ROLL_RATE_RAW, raw(s.Wx)).put(Var.ROLL_RATE, Math.abs(raw(s.Wx)));
		out.put(Var.HORIZON_PITCH, raw(i.aviahorizon_pitch)).put(Var.HORIZON_ROLL, raw(i.aviahorizon_roll));
		out.put(Var.AILERON, raw(s.aileron)).put(Var.ELEVATOR, raw(s.elevator)).put(Var.RUDDER, raw(s.rudder));
		out.put(Var.TRIMMER, raw(i.trimmer)).put(Var.WING_SWEEP, sweep);
		out.put(Var.FLAPS, raw(s.flaps)).put(Var.GEAR, raw(s.gear)).put(Var.AIRBRAKE, raw(s.airbrake));
		out.put(Var.CONFIG_MOVING, moving(s.gear) || moving(s.airbrake));
		out.put(Var.THROTTLE, raw(s.throttle)).put(Var.RPM, raw(s.RPM)).put(Var.PROP_PITCH, raw(s.pitch[0]));
		out.put(Var.FUEL_PRESSURE, i.fuel_pressure < 0 ? MISSING : i.fuel_pressure);
		// 解析层把这三项的缺失归成了 -1 和 0
		out.put(Var.RPM_THROTTLE, s.RPMthrottle < 0 ? MISSING : s.RPMthrottle);
		out.put(Var.MIXTURE, s.mixture < 0 ? MISSING : s.mixture);
		out.put(Var.COMPRESSOR, s.compressorstage <= 0 ? MISSING : s.compressorstage);
		out.put(Var.RADIATOR, raw(s.radiator));
	}

	private static boolean moving(int percent) {
		return percent > 0 && percent < 100;
	}

	// ---- 高度与运动 ----

	private void altitude(State s, Indicators i, long dtMs, Frame.Builder out) {
		out.put(Var.ALTITUDE, raw(s.heightm));

		// 英制座舱: 表上高度的变化比实际爬升快得多, 说明表是英尺
		double dial = i.altitude_10k;
		if (started && !unitDecided && Math.abs(s.Vy) > 0) {
			boolean faster = Math.abs(dial - prevDialAltitude) * 1000 > Math.abs(2 * s.Vy * dtMs);
			unitVote += faster ? dtMs : -dtMs;
			unitDecided = Math.abs(unitVote) > UNIT_VOTE_MS;
		}
		prevDialAltitude = dial;
		boolean imperial = unitVote > 0;
		out.put(Var.IMPERIAL, imperial);

		double radio = raw(i.radio_altitude);
		out.put(Var.RADIO_ALTITUDE_RAW, radio);
		if (imperial)
			radio *= FEET;
		if (Double.isNaN(radio) || Double.isNaN(radioAltitude) || !started)
			radioRate = 0;
		else
			radioRate = (1 - k) * radioRate + k * 1000 * (radio - radioAltitude) / dtMs;
		radioAltitude = radio;
		out.put(Var.RADIO_ALTITUDE, radio);
		out.put(Var.RADIO_ALTITUDE_RATE, Double.isNaN(radio) ? MISSING : radioRate);
		out.put(Var.NEAR_GROUND, radio <= RADIO_WARN_M);

		double ata = raw(s.manifoldpressure);
		double psi = (ata - 1) * 14.696;
		out.put(Var.MANIFOLD, ata).put(Var.MANIFOLD_PSI, psi).put(Var.MANIFOLD_INHG, ata * 760 / 25.4);
		out.put(Var.MANIFOLD_LOCAL, imperial ? psi : ata).put(Var.MANIFOLD_LOCAL_PRECISION, imperial ? 1 : 2);
	}

	private static double compass(Indicators i, double[] heading) {
		double dial = raw(i.compass);
		if (!Double.isNaN(dial))
			return dial;
		double dx = raw(heading[0]), dy = raw(heading[1]);
		if (dx == 0 && dy == 0)
			return MISSING;
		return (Math.toDegrees(Math.atan2(dx, -dy)) + 360) % 360;
	}

	private void motion(State s, Indicators i, double climb, long dtMs, Frame.Builder out) {
		double ias = raw(s.IAS), tas = raw(s.TAS);
		// 真空速只有整数, 用表速 (精度更高) 乘上两者的平滑比值
		double dial = Double.isNaN(raw(i.speed)) ? ias / 3.6 : i.speed;
		if (Double.isNaN(dial) || Double.isNaN(tas))
			return;
		if (dial != 0)
			dialToTas = tasPerDial.add(tas / (dial * 3.6));
		double prev = started ? speed : dial * dialToTas;
		speed = dial * dialToTas;
		double sum = speed + prev;

		double ny = raw(s.Ny);
		if (!Double.isNaN(ny)) {
			// 转弯加速度约等于法向过载与重力的矢量和; 没有地平仪时近似取法向过载
			double tilt = Math.cos(Math.toRadians(raw(i.aviahorizon_roll)))
					* Math.cos(Math.toRadians(raw(i.aviahorizon_pitch) + raw(s.AoA)));
			double load = Double.isNaN(tilt) ? ny : Math.sqrt(ny * ny + 1 - 2 * ny * tilt);
			out.put(Var.TURN_LOAD, load);
			if (load != 0) {
				double accel = load * g;
				radius = radiusSmooth.add(sum * sum / (4 * accel));
				turnRate = Math.toDegrees(Math.sqrt(accel / radius));
			}
		}
		out.put(Var.TURN_RADIUS, Math.abs(radius));
		// 速度接近 0 时公式发散, 没有意义
		out.put(Var.TURN_RATE, turnRate < MAX_TURN_RATE ? turnRate : MISSING);

		out.put(Var.ACCELERATION, speedStep.add(speed - prev) * 1000 / dtMs);
		if (!Double.isNaN(climb))
			out.put(Var.SEP, sepSmooth.add(sum * (speed - prev) * 1000 / (2 * dtMs * g) + climb));
		double height = raw(s.heightm);
		out.put(Var.ENERGY, sum * sum / 8 + g * height);
		out.put(Var.ENERGY_HEIGHT, sum * sum / (8 * g) + height);
	}

	// ---- 动力 ----

	private void power(State s, FMHandle fm, long dtMs, Frame.Builder out) {
		engine.update(s);
		out.put(Var.ENGINE_KNOWN, engine.done()).put(Var.JET, engine.jet()).put(Var.PISTON, engine.piston());
		out.put(Var.TURBOPROP, engine.turboprop()).put(Var.PROP, engine.piston() || engine.turboprop());

		int n = s.engineNum;
		double[] thrusts = new double[n], powers = new double[n];
		double totalPower = 0, totalEffective = 0;
		for (int e = 0; e < n; e++) {
			thrusts[e] = raw(s.thrust[e]);
			powers[e] = raw(s.power[e]);
			totalPower += orZero(powers[e]);
			totalEffective += thrusts[e] * g * speed / WATTS_PER_HP;
		}
		int thrust = (int) s.totalThr, power = (int) totalPower, effective = (int) totalEffective;
		boolean jet = engine.jet();
		out.engines(thrusts, powers);
		out.put(Var.THRUST, thrust).put(Var.POWER, power).put(Var.EFFECTIVE_POWER, effective);
		out.put(Var.PROP_EFFICIENCY, jet || power == 0 ? 0 : 100.0 * effective / power);

		// 出力百分比以 FM 峰值为准, 没有 FM 时边飞边学
		if (s.throttle >= 100) {
			if (bestThrust < thrust)
				bestThrust = (int) ((1 - k) * bestThrust + k * thrust);
			if (bestPower < effective)
				bestPower = (int) ((1 - k) * bestPower + k * effective);
		}
		double now = jet ? thrust : power;
		double peak = jet ? fm.peakThrust : fm.peakWepPower;
		double best = peak > 0 ? peak : jet ? bestThrust : bestPower;
		double prevOutput = output;
		if (best != 0)
			output = 100.0 * now / best;
		response = (1 - k) * response + k * (output - prevOutput) * 1000 / dtMs;
		out.put(Var.OUTPUT_PERCENT, output).put(Var.POWER_PERCENT, Math.min(output, 100));
		out.put(Var.ENGINE_RESPONSE, response);
		out.put(Var.MAX_RPM, maxRpm(s, fm.blkx));

		int boosting = 0;
		for (int e = 0; e < n; e++)
			if (s.throttles[e] > 100)
				boosting++;
		wepUsedMs += boosting * dtMs;
		boolean hasWep = fm.blkx != null && fm.blkx.nitro > 0;
		out.put(Var.HAS_WEP, hasWep);
		if (hasWep) {
			out.put(Var.WEP, Math.max(0, fm.blkx.nitro - wepUsedMs * fm.blkx.nitroDecr / 1000));
			if (boosting > 0 && fm.blkx.nitroDecr > 0)
				wepSeconds = (int) ((fm.blkx.nitro / fm.blkx.nitroDecr - wepUsedMs / 1000) / boosting);
			out.put(Var.WEP_SECONDS, wepSeconds);
		}
	}

	/** 没有 FM 时取飞行中见过的最高转速, 样本攒够 20 秒才可信 */
	private double maxRpm(State s, Blkx fm) {
		if (fm != null)
			return fm.maxRPM;
		if (rpmSamples >= 20000 / pollMs)
			return learnedRpm;
		if (s.IAS > 50) {
			if (s.RPM >= learnedRpm)
				learnedRpm = (1 - k) * learnedRpm + k * s.RPM;
			rpmSamples++;
		}
		return MISSING;
	}

	private void heat(State s, Indicators i, Blkx fm, long dtMs, Frame.Builder out) {
		double oil = i.oilTemp <= -65534 ? s.oiltemp : i.oilTemp;
		double water = i.waterTemp > -65534 ? i.waterTemp
				: i.engine_temperature > -65534 ? i.engine_temperature : s.watertemp;
		boolean engineOff = s.power[0] == 0 && s.throttle > 0;
		out.put(Var.HEAT_SECONDS, heat.update(fm, water, oil, engineOff, dtMs) / 1000);
		out.put(Var.WATER_TEMP, temperature(water)).put(Var.OIL_TEMP, temperature(oil));
	}

	/** 出生前的占位帧会报绝对零度 */
	private static double temperature(double celsius) {
		return celsius < -100 ? MISSING : celsius;
	}

	private void compressor(State s, FMHandle fm, Frame.Builder out) {
		PistonPowerModel.CompressorStageParams[] stages = fm.compressorStages;
		out.put(Var.COMPRESSOR_MISMATCH, false);
		if (stages == null || stages.length <= 1)
			return;
		boolean full = false, wep = false;
		for (int e = 0; e < s.engineNum; e++) {
			full |= s.throttles[e] >= 100;
			wep |= s.throttles[e] > 100;
		}
		int best = PistonPowerModel.findOptimalStageIndex(stages, s.heightm, wep, s.IAS, true, 15.0);
		out.put(Var.COMPRESSOR_OPTIMAL, best);
		// 油门不满时不评判; 有些机型不报档位
		out.put(Var.COMPRESSOR_MISMATCH, full && s.compressorstage > 0 && s.compressorstage - 1 != best);
	}

	// ---- 油料 ----

	/** 有油表按油表 (小数精度), 否则用 8111 的整公斤数 */
	private static double fuelOf(State s, Indicators i) {
		double gauge = i.fuelnum != 0 ? i.fuel[0] : 0;
		return gauge != 0 ? gauge : s.mfuel;
	}

	/** 停在原地而油量变多: 在机场加油维修, 加力和耐热也一起回满 */
	private boolean refueled(State s, Indicators i) {
		return started && Math.abs(speed) < 10 && fuelOf(s, i) - endurance.lastSample() > 1;
	}

	private void fuel(State s, Indicators i, Blkx fm, long nowMs, Frame.Builder out) {
		double fuel = fuelOf(s, i);
		boolean coarse = i.fuelnum == 0 || i.fuel[0] == 0;
		out.put(Var.FUEL, raw(fuel)).put(Var.FUEL_RAW, raw(s.mfuel));
		out.put(Var.FUEL_PERCENT, s.mfuel0 > 0 ? (int) (100 * fuel / s.mfuel0) : MISSING);
		double millis = endurance.update(fuel, coarse, nowMs);
		out.put(Var.FUEL_MILLIS, millis > 0 && millis <= MAX_FUEL_MILLIS ? millis : MISSING);

		boolean booster = s.mfuel_1 > 0 && s.mfuel0_1 > 0;
		out.put(Var.HAS_BOOSTER, booster).put(Var.BOOSTER, Math.max(0, s.mfuel_1));
		out.put(Var.BOOSTER_PERCENT, s.mfuel0_1 <= 0 ? 0 : Math.min(100, 100 * s.mfuel_1 / s.mfuel0_1));

		if (fm != null) {
			double weight = fm.nofuelweight + s.mfuel;
			out.put(Var.WEIGHT, weight);
			if (fm.nofuelweight > 0 && weight > 0)
				out.put(Var.FUEL_FRACTION, 1 - fm.nofuelweight / weight);
		}
	}

	// ---- 极限 ----

	private void limits(State s, Blkx fm, double sweep, Frame.Builder out) {
		double ias = raw(s.IAS);
		// 当前高度上 1 马赫对应的表速 (km/h)
		double iasPerMach = 3.6 * Math.sqrt(1.4 / SEA_LEVEL_DENSITY * SEA_LEVEL_PRESSURE
				* Math.pow(1 - PRESSURE_ALTITUDE_COEFF * s.heightm, PRESSURE_ALTITUDE_EXP));
		double mach = ias / iasPerMach;
		out.put(Var.MACH, mach);
		out.put(Var.HAS_FLAPS, fm == null || fm.hasFlapsControl);
		out.put(Var.HELICOPTER, fm != null && fm.isHelicopter);
		out.put(Var.FLAPS_LIMIT, FlapLimits.allowedAngle(s.IAS, fm));
		boolean brakeOut = s.airbrake == 100;
		out.put(Var.OVERSPEED, brakeOut);
		if (fm == null)
			return;

		double iasLimit = fm.getVNEVWing(sweep), machLimit = fm.getMNEVWing(sweep);
		out.put(Var.IAS_LIMIT, iasLimit).put(Var.MACH_LIMIT, machLimit);
		out.put(Var.OVERSPEED, brakeOut || ias >= iasLimit * 0.95 || mach >= machLimit * 0.95f);

		// 速度条的满格取表速极限和马赫极限中更先到的那个
		double full = ias / iasLimit >= mach / machLimit ? iasLimit : machLimit * iasPerMach;
		double ratio = ias / full;
		out.put(Var.SPEED_RATIO, ratio);
		out.put(Var.AILERON_LOCK_RATIO, fm.isHelicopter ? 0 : fm.aileronEff / full);
		out.put(Var.RUDDER_LOCK_RATIO, fm.isHelicopter ? 0 : fm.rudderEff / full);
		out.put(Var.UNIT_MACH_RATIO, iasPerMach / full);

		// 直升机没有机翼失速的概念 (issue #65)
		if (fm.isHelicopter) {
			out.put(Var.STALL_RATIO, 0);
			return;
		}
		double stall = stallSpeed(s, fm);
		out.put(Var.STALL_SPEED, stall);
		out.put(Var.STALL_RATIO, stall / full);
		double critical = fm.getAoAHighVWing(sweep, Math.max(0, s.flaps));
		out.put(Var.AOA_LIMIT, critical);
		out.put(Var.AOA_MARGIN, critical > 0.001 ? (critical - raw(s.AoA)) / critical : 0);
	}

	private static double stallSpeed(State s, Blkx fm) {
		double clean = liftArea(fm, fm.NoFlapsWing), full = liftArea(fm, fm.FullFlapsWing);
		// 假设升力随襟翼开度线性变化
		double flapped = Math.max(0, s.flaps) / 100.0;
		double area = (1 - flapped) * clean + flapped * full;
		double weight = fm.nofuelweight + s.mfuel;
		return 3.6 * Math.sqrt(2 * weight * g / (SEA_LEVEL_DENSITY * area));
	}

	private static double liftArea(Blkx fm, Blkx.fm_parts wing) {
		return fm.AWing * wing.ClCritHigh
				+ fm.AFuselage * fm.fuseClHigh * (wing.AoACritHigh / fm.Fuselage.AoACritHigh);
	}
}
