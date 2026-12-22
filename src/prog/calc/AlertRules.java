package prog.calc;

import static prog.audio.VoiceAlertType.*;

import java.util.EnumSet;
import java.util.Set;

import parser.Blkx;
import prog.audio.VoiceAlertType;
import prog.frame.Frame;
import prog.frame.Var;

/**
 * 判定本轮有哪些告警。只管条件是否成立, 多久播一次由播放侧决定。
 * 任何一项数据缺失 (NaN) 时比较都不成立, 对应的告警自然不触发。
 * 每条命用一个新实例。
 */
public final class AlertRules {
	private static final double NO_FM_AOA_LIMIT = 15;
	private static final double NO_FM_GEAR_SPEED = 450;
	private static final double[] NO_FM_LOAD = { -4, 10 };
	private static final double LOW_FUEL_PERCENT = 10;
	private static final double OVERHEAT_SECONDS = 300;

	/** 刚出生时数据还在跳变, 先不评判 */
	private static final long SETTLE_MS = 1000;
	private static final long FUEL_HOLD_MS = 1700;
	private static final long PRESSURE_HOLD_MS = 2000;
	private static final long FAILURE_HOLD_MS = 1000;
	private static final long COMPRESSOR_REPEAT_MS = 3000;
	/** 超速这么久之后, 起落架/襟翼当作已经损坏, 不再提醒 */
	private static final long GEAR_BREAK_MS = 10000;
	private static final long FLAPS_BREAK_MS = 15000;

	private long age;
	private long noFuel, lowFuel, lowPressure, noPressure, compressor, gearOverspeed, flapsOverspeed;
	private boolean gearBroken, flapsBroken, engineDamaged;
	private boolean aileronHeavy, rudderHeavy;

	private Frame.Builder f;
	private Set<VoiceAlertType> alerts;

	/** @return 本轮成立的告警 */
	public Set<VoiceAlertType> judge(Frame.Builder frame, long dtMs) {
		f = frame;
		alerts = EnumSet.noneOf(VoiceAlertType.class);
		age += dtMs;
		if (age <= SETTLE_MS)
			return alerts;
		Blkx fm = frame.fm.blkx;
		boolean helicopter = f.is(Var.HELICOPTER);
		double ias = f.get(Var.IAS);

		speed(ias);
		gear(ias, fm, dtMs);
		flaps(dtMs);
		load(fm);
		altitude();
		engine(dtMs);
		fuel(dtMs);
		// 直升机没有机翼失速, 舵效速度也只是 FM 模板里的占位值 (issue #65)
		if (!helicopter) {
			aoa(ias);
			stall(ias);
			controls(ias, fm);
		}
		return alerts;
	}

	private void raise(boolean condition, VoiceAlertType alert) {
		if (condition)
			alerts.add(alert);
	}

	/** 条件连续成立的时长 */
	private static long held(boolean condition, long sofar, long dtMs) {
		return condition ? sofar + dtMs : 0;
	}

	private void aoa(double ias) {
		if (!(ias > 80))
			return;
		double limit = f.get(Var.AOA_LIMIT, NO_FM_AOA_LIMIT), aoa = f.get(Var.AOA);
		if (aoa > limit - 1)
			alerts.add(AOA_CRIT);
		else
			raise(aoa > limit * 0.75, AOA_HIGH);
	}

	private void speed(double ias) {
		raise(ias >= f.get(Var.IAS_LIMIT) * 0.95, WARN_IAS);
		raise(f.get(Var.MACH) >= f.get(Var.MACH_LIMIT) * 0.95, WARN_MACH);
	}

	private void gear(double ias, Blkx fm, long dtMs) {
		double gear = f.get(Var.GEAR);
		double limit = fm != null && fm.GearDestructionIndSpeed > 0 ? fm.GearDestructionIndSpeed : NO_FM_GEAR_SPEED;
		if (gear == 0)
			gearBroken = false;
		raise(!gearBroken && gear > 0 && ias >= limit, WARN_GEAR);
		raise(!gearBroken && gear >= 50 && f.get(Var.CLIMB_RAW) <= -8, WARN_HIGHVARIO);
		raise(gear < 100 && f.get(Var.AIRBRAKE) >= 90, WARN_BRAKE);
		gearOverspeed = held(gear > 0 && ias > limit, gearOverspeed, dtMs);
		gearBroken |= gearOverspeed >= GEAR_BREAK_MS;
	}

	private void flaps(long dtMs) {
		if (!f.is(Var.HAS_FLAPS))
			return;
		double flaps = f.get(Var.FLAPS), margin = f.get(Var.FLAPS_LIMIT) - flaps;
		if (flaps == 0)
			flapsBroken = false;
		// 正在放襟翼时提前提醒
		raise(!flapsBroken && flaps > 0 && margin < (f.is(Var.FLAPS_EXTENDING) ? 8 : 2), WARN_FLAP);
		flapsOverspeed = held(flaps > 0 && margin < 0, flapsOverspeed, dtMs);
		flapsBroken |= flapsOverspeed >= FLAPS_BREAK_MS;
	}

	private void load(Blkx fm) {
		double[] limit = NO_FM_LOAD;
		if (fm != null) {
			if (fm.rawWingCritOverload != null && fm.nofuelweight > 0)
				limit = fm.getMaxAllowGloadForWeight(fm.nofuelweight + f.get(Var.FUEL_RAW, 0));
			else if (fm.maxAllowGload[0] != 0 && fm.maxAllowGload[1] != 0)
				limit = fm.maxAllowGload;
		}
		double ny = f.get(Var.NY);
		raise(ny > limit[1] || ny < limit[0], WARN_LOADFACTOR);
	}

	/** 照现在的下降率, 10 秒内会撞地; 放了起落架视为在降落 */
	private void altitude() {
		if (f.get(Var.GEAR) > 0)
			return;
		double radio = f.get(Var.RADIO_ALTITUDE);
		if (f.get(Var.CLIMB_RAW) < -f.get(Var.ALTITUDE) / 10)
			alerts.add(WARN_ALTITUDE);
		else
			raise(radio > 0 && f.get(Var.RADIO_ALTITUDE_RATE) < -radio / 10, WARN_TERRAIN);
	}

	private void engine(long dtMs) {
		double throttle = f.get(Var.THROTTLE);
		raise(f.get(Var.HEAT_SECONDS) < OVERHEAT_SECONDS, WARN_ENGINEOVERHEAT);

		double pressure = f.get(Var.FUEL_PRESSURE);
		boolean starving = throttle - pressure * 10 > 2;
		lowPressure = held(starving, lowPressure, dtMs);
		raise(lowPressure >= PRESSURE_HOLD_MS, WARN_LOWPRESSURE);
		// 先是油压不足, 然后给着油门油压却归零: 发动机坏了
		engineDamaged |= lowPressure >= PRESSURE_HOLD_MS;
		noPressure = held(engineDamaged && starving && pressure == 0, noPressure, dtMs);
		if (noPressure >= FAILURE_HOLD_MS) {
			engineDamaged = false;
			alerts.add(FAIL_ENGINE);
		}

		boolean starved = f.get(Var.NY) < 0 && throttle > 50 && f.firstEngineThrust() < 50;
		raise(starved, ENGINE_STARVED);
		if (!starved) {
			double maxRpm = f.get(Var.MAX_RPM), rpm = maxRpm > 0 ? f.get(Var.RPM) * 100 / maxRpm : Double.NaN;
			// 定距桨的转速跟着空速走, 低转速是正常的
			boolean fixedPitch = !f.is(Var.JET) && !f.has(Var.RPM_THROTTLE);
			raise(!fixedPitch && rpm < throttle - 30, WARN_LOWRPM);
			raise(rpm >= 105, WARN_HIGHRPM);
		}

		compressor = held(f.is(Var.COMPRESSOR_MISMATCH), compressor, dtMs);
		if (compressor >= COMPRESSOR_REPEAT_MS) {
			compressor = 0;
			alerts.add(WARN_COMPRESSOR);
		}
	}

	private void fuel(long dtMs) {
		noFuel = held(f.get(Var.FUEL) == 0, noFuel, dtMs);
		lowFuel = held(f.get(Var.FUEL_PERCENT) <= LOW_FUEL_PERCENT, lowFuel, dtMs);
		raise(noFuel > FUEL_HOLD_MS, FAIL_NOFUEL);
		raise(lowFuel > FUEL_HOLD_MS, WARN_LOWFUEL);
	}

	private void stall(double ias) {
		// Vy 恰好为 0 说明停在地上
		boolean airborne = f.get(Var.GEAR) == 0 && Math.abs(f.get(Var.CLIMB_RAW)) > 0;
		raise(airborne && ias <= f.get(Var.STALL_SPEED), WARN_STALL);
	}

	/** 舵面变沉只在越过那一刻提醒一次 */
	private void controls(double ias, Blkx fm) {
		boolean aileron = fm != null && ias >= (int) fm.aileronEff;
		boolean rudder = fm != null && ias >= (int) fm.rudderEff;
		raise(aileron && !aileronHeavy, AILERON_EFF);
		raise(rudder && !rudderHeavy, RUDDER_EFF);
		aileronHeavy = aileron;
		rudderHeavy = rudder;
	}
}
