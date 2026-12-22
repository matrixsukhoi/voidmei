package prog.calc;

import parser.State;

/** 8111 不直接给发动机类型, 靠字段特征投票: 只有活塞机有磁电机, 有桨距而无磁电机的是涡桨。 */
final class EngineVote {
	private static final int ENOUGH = 100;

	private int magneto;
	private int pitch;
	private boolean done;

	void update(State s) {
		if (done)
			return;
		magneto += s.magenato < 0 ? -1 : 1;
		pitch += s.pitch[0] != -65535 ? 1 : -1;
		done = Math.abs(magneto) >= ENOUGH;
	}

	boolean done() {
		return done;
	}

	boolean piston() {
		return done && magneto > 0;
	}

	boolean turboprop() {
		return done && magneto < 0 && pitch > 0;
	}

	boolean jet() {
		return done && magneto < 0 && pitch <= 0;
	}
}
