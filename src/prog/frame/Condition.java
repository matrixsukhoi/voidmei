package prog.frame;

import java.util.ArrayList;
import java.util.List;

import prog.config.SExpParser.SAtom;
import prog.config.SExpParser.SExp;
import prog.util.Logger;

/**
 * cfg 里 :visible-when / :na-when 的条件, 如 (and (hasWep) (> value 0)); value 指该行自己的数值。
 * 加载时编译一次。缺失值参与的比较一律不成立。
 */
public final class Condition {
	/** 相等比较的容差 */
	private static final double EPSILON = 0.0001;

	private interface Test {
		boolean on(Frame f, double value);
	}

	private interface Operand {
		double of(Frame f, double value);
	}

	private final Test test;

	private Condition(Test test) {
		this.test = test;
	}

	/** 没写条件返回 null; 写错的条件报错一次并按成立处理 */
	public static Condition of(SExp exp) {
		if (exp == null)
			return null;
		try {
			return new Condition(compile(exp));
		} catch (RuntimeException e) {
			Logger.error("Condition", "条件无法解析, 按成立处理: " + exp + " (" + e.getMessage() + ")");
			return new Condition((f, v) -> true);
		}
	}

	public boolean test(Frame f, double value) {
		return test.on(f, value);
	}

	private static Test compile(SExp exp) {
		if (exp.isAtom()) {
			SAtom atom = exp.asAtom();
			boolean literal = atom.getBool();
			return atom.type == SAtom.AtomType.BOOLEAN ? (f, v) -> literal : flag(atom.getString());
		}
		List<SExp> list = exp.asList().children;
		if (list.isEmpty())
			return (f, v) -> true;
		String op = list.get(0).asAtom().getString();
		switch (op) {
		case "not":
			Test inner = compile(list.get(1));
			return (f, v) -> !inner.on(f, v);
		case "and":
		case "or":
			return all(list, "and".equals(op));
		case ">":
		case ">=":
		case "<":
		case "<=":
		case "=":
		case "==":
		case "!=":
			return compare(op, operand(list.get(1)), operand(list.get(2)));
		default:
			return flag(op);
		}
	}

	/** and 遇到不成立、or 遇到成立即停 */
	private static Test all(List<SExp> list, boolean and) {
		List<Test> tests = new ArrayList<>();
		for (SExp e : list.subList(1, list.size()))
			tests.add(compile(e));
		return (f, v) -> {
			for (Test t : tests)
				if (t.on(f, v) != and)
					return !and;
			return and;
		};
	}

	private static Test compare(String op, Operand a, Operand b) {
		switch (op) {
		case ">":
			return (f, v) -> a.of(f, v) > b.of(f, v);
		case ">=":
			return (f, v) -> a.of(f, v) >= b.of(f, v);
		case "<":
			return (f, v) -> a.of(f, v) < b.of(f, v);
		case "<=":
			return (f, v) -> a.of(f, v) <= b.of(f, v);
		case "!=":
			return (f, v) -> Math.abs(a.of(f, v) - b.of(f, v)) >= EPSILON;
		default:
			return (f, v) -> Math.abs(a.of(f, v) - b.of(f, v)) < EPSILON;
		}
	}

	private static Operand operand(SExp exp) {
		SAtom atom = exp.asAtom();
		if ("value".equals(atom.getString()))
			return (f, v) -> v;
		if (atom.type == SAtom.AtomType.NUMBER) {
			double number = atom.getDouble();
			return (f, v) -> number;
		}
		VarRef ref = VarRef.parse(atom.getString());
		return (f, v) -> ref.read(f);
	}

	private static Test flag(String name) {
		Var var = Var.find(name);
		if (var == null)
			throw new IllegalArgumentException("没有这个数据: " + name);
		return (f, v) -> f.is(var);
	}
}
