package ui.model;

import java.util.Arrays;

import prog.config.FieldDef;
import prog.frame.Condition;
import prog.frame.Frame;
import prog.frame.Var;
import prog.frame.VarRef;
import prog.util.Logger;
import ui.util.FastNumberFormatter;

/** 一个字段当前要显示的文本, 每帧从 Frame 重算。直接写字符缓冲, 不产生临时对象。 */
public final class FieldText {
	private static final int CAPACITY = 48;

	public final String label;
	private final FieldDef def;
	/** 变量名写错时为 null, 恒显示 "-" */
	private final VarRef source;
	private final VarRef precisionSource;
	private final Condition visibleWhen;
	private final Condition naWhen;
	private final boolean time;

	private boolean visible = true;
	private String unit;
	private char[] chars = new char[CAPACITY];
	private int length;
	private char[] next = new char[CAPACITY];

	private int inHgTenths = Integer.MIN_VALUE;
	private String imperialUnit = "";

	/** 一开始显示 cfg 里的演示值, 预览就停在这里 */
	public FieldText(FieldDef def) {
		this.def = def;
		label = def.label;
		unit = def.unit;
		source = ref(def.key);
		precisionSource = def.precisionSource == null || def.precisionSource.isEmpty() ? null
				: ref(def.precisionSource);
		visibleWhen = Condition.of(def.visibleWhen);
		naWhen = Condition.of(def.naWhen);
		time = "TIME_MM_SS".equals(def.format);
		String sample = def.previewValue == null ? "-" : def.previewValue;
		length = Math.min(sample.length(), CAPACITY);
		sample.getChars(0, length, chars, 0);
	}

	private static VarRef ref(String name) {
		try {
			return VarRef.parse(name);
		} catch (IllegalArgumentException e) {
			Logger.error("FieldText", e.getMessage());
			return null;
		}
	}

	/** @return 显示出来的内容有没有变 */
	public boolean update(Frame f) {
		double value = source == null ? Double.NaN : source.read(f);
		boolean show = visibleWhen == null || visibleWhen.test(f, value);
		int n = show ? format(f, value) : 0;
		String u = unit(f);
		if (show == visible && n == length && u.equals(unit) && startsWith(chars, next, n))
			return false;
		visible = show;
		unit = u;
		length = n;
		char[] shown = chars;
		chars = next;
		next = shown;
		return true;
	}

	private int format(Frame f, double value) {
		boolean na = naWhen != null && naWhen.test(f, value);
		if (time && !na)
			return FastNumberFormatter.formatTime(value, next);
		if (na || Double.isNaN(value)) {
			next[0] = '-';
			return 1;
		}
		int precision = precisionSource == null ? def.precision : (int) precisionSource.read(f);
		return FastNumberFormatter.format(value, next, precision);
	}

	/** 进气压的单位跟着座舱走: 公制标 Ata, 英制标磅并附上水银柱读数 */
	private String unit(Frame f) {
		if (!"getManifoldPressureDisplayUnit".equals(def.unitSource))
			return def.unit;
		if (!f.is(Var.IMPERIAL))
			return "Ata";
		int tenths = (int) Math.round(f.get(Var.MANIFOLD_INHG) * 10);
		if (tenths != inHgTenths) {
			inHgTenths = tenths;
			imperialUnit = String.format("P/%.1f''", tenths / 10.0);
		}
		return imperialUnit;
	}

	private static boolean startsWith(char[] a, char[] b, int n) {
		for (int i = 0; i < n; i++)
			if (a[i] != b[i])
				return false;
		return true;
	}

	public boolean visible() {
		return visible;
	}

	public String unit() {
		return unit;
	}

	public char[] chars() {
		return chars;
	}

	public int length() {
		return length;
	}

	@Override
	public String toString() {
		return new String(Arrays.copyOf(chars, length));
	}
}
