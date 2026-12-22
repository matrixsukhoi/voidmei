package prog.frame;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** cfg 里 :target 的写法: 变量名, 可带发动机编号和常数倍率, 如 "getWingSweep * 100"、"engineThrust[2]"。 */
public final class VarRef {
	private static final Pattern SYNTAX = Pattern
			.compile("\\s*(\\w+)\\s*(?:\\[\\s*(\\d+)\\s*])?\\s*(?:\\*\\s*([-+.\\deE]+)\\s*)?");

	public final Var var;
	private final int engineNo;
	private final double scale;

	private VarRef(Var var, int engineNo, double scale) {
		this.var = var;
		this.engineNo = engineNo;
		this.scale = scale;
	}

	/** @throws IllegalArgumentException 语法不对或没有这个变量; 加载时就报错, 不在界面上装作 0 */
	public static VarRef parse(String text) {
		Matcher m = SYNTAX.matcher(text == null ? "" : text);
		if (!m.matches())
			throw new IllegalArgumentException("无法解析的数据来源: " + text);
		Var var = Var.find(m.group(1));
		if (var == null || var.perEngine() != (m.group(2) != null))
			throw new IllegalArgumentException("没有这个数据: " + text);
		return new VarRef(var, m.group(2) == null ? 0 : Integer.parseInt(m.group(2)),
				m.group(3) == null ? 1 : Double.parseDouble(m.group(3)));
	}

	public double read(Frame f) {
		return (engineNo > 0 ? f.engine(var, engineNo) : f.get(var)) * scale;
	}
}
