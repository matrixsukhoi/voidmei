package prog;

import java.util.Collections;
import java.util.List;

import parser.Airfield;
import parser.Indicators;
import parser.MapView;
import parser.State;
import prog.calc.AlertRules;
import prog.calc.FlightModel;
import prog.fm.FMHandle;
import prog.fm.FMManager;
import prog.frame.Frame;
import prog.frame.Phase;
import prog.frame.Var;
import prog.util.Logger;

/**
 * 把每轮的原始数据变成一份 {@link Frame}: 判定阶段、换机重置、推算、告警、出生计时。
 * 不做网络 IO, 也不认识界面。
 */
final class Session {
	private final long pollMs;

	private Phase phase = Phase.OFFLINE;
	private String aircraft = "";
	private FlightModel model;
	private AlertRules rules;
	private boolean died;
	/** 进入本局时的地图轮询次数; 之后的地图结果才算数 */
	private int enteredAtPoll;
	private long spawnedAt;

	private int airfieldsPoll = -1;
	private List<Airfield> airfields = Collections.emptyList();

	Session(long pollMs) {
		this.pollMs = pollMs;
	}

	/** @param connected 本轮 8111 有应答; 为 false 时 s、i 是旧数据, 不会被读取 */
	Frame advance(boolean connected, State s, Indicators i, MapView map, long nowMs, long dtMs) {
		boolean hasPlane = connected && s.flag && i.flag && !"DUMMY_PLANE".equals(i.type);
		boolean powered = hasPlane && (s.totalThr > 0 || s.RPM > 0);
		Phase prev = phase;
		phase = Phase.next(prev, connected, hasPlane, powered,
				prev.inSession() && map.playerVisible && map.polls != enteredAtPoll);
		if (phase != prev)
			Logger.info("Session", prev + " -> " + phase);

		Frame.Builder out = new Frame.Builder();
		out.timeMs = nowMs;
		out.phase = phase;
		if (phase.inSession()) {
			if (!prev.inSession())
				enter(map);
			fly(prev, s, i, map, nowMs, dtMs, out);
		} else if (prev.inSession()) {
			leave();
		}
		return out.build();
	}

	private void enter(MapView map) {
		enteredAtPoll = map.polls;
		map.expireInfo();
		aircraft = "";
	}

	private void leave() {
		aircraft = "";
		model = null;
		spawnedAt = 0;
		FMManager.getInstance().clearTarget();
	}

	private void fly(Phase prev, State s, Indicators i, MapView map, long nowMs, long dtMs, Frame.Builder out) {
		FMHandle fm = FMManager.getInstance().identify(i.type);
		if (!i.type.equals(aircraft)) {
			aircraft = i.type;
			model = new FlightModel(pollMs);
			rules = null;
			died = false;
		}
		if (prev == Phase.FLYING && phase == Phase.DEAD) {
			died = true;
		} else if (died && phase == Phase.FLYING) {
			// 同机型重生: 加力、耐热都是新的
			model = model.respawned();
			died = false;
		}
		out.aircraft = aircraft;
		out.fm = fm;

		if (phase != Phase.FLYING)
			spawnedAt = 0;
		else if (spawnedAt == 0)
			spawnedAt = nowMs;
		if (spawnedAt != 0)
			out.put(Var.SPAWN_SECONDS, (nowMs - spawnedAt) / 1000.0);

		if (phase == Phase.FLYING) {
			out.put(Var.MAP_X, map.loc[0]).put(Var.MAP_Y, map.loc[1]);
			out.mapGrid = map.playerGrid();
			if (airfieldsPoll != map.polls) {
				airfieldsPoll = map.polls;
				airfields = map.airfields();
			}
			// 阵亡后地图仍会报机场, 但已经没有参照位置
			out.airfields = airfields;
		}
		// 出错只损失没算完的部分, 本轮照常送出
		guarded("推算", () -> model.update(s, i, fm, map.heading, nowMs, dtMs, out));
		if (phase == Phase.FLYING) {
			if (prev != Phase.FLYING || rules == null)
				rules = new AlertRules();
			guarded("告警", () -> out.alerts = rules.judge(out, dtMs));
		}
	}

	private static void guarded(String what, Runnable step) {
		try {
			step.run();
		} catch (RuntimeException e) {
			Logger.error("Session", what + "中断: " + e);
		}
	}
}
