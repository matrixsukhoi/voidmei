package ui.minihud.widget;

import static ui.minihud.MiniHudProps.*;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;

import prog.Application;
import prog.config.FieldDef;
import prog.frame.Frame;
import prog.frame.Var;
import ui.util.HudPainter;
import ui.component.HUDComponent;
import ui.minihud.MiniHudWidget;
import ui.minihud.WidgetBuildContext;
import ui.model.FieldText;
import ui.overlay.MinimalHUDContext;
import ui.util.GraphicsUtil;

/**
 * 一个读数或一段静态文本。来源有三种: 内置读数 ({@link Builtin})、cfg 里的任意数据字段、固定文字。
 */
public final class TextWidget extends HUDComponent {

	/** 内置读数。模板决定宽度, 演示值供预览 */
	private enum Builtin {
		IAS(SRC_IAS, "SPD", "  360", "  360"),
		MACH(SRC_MACH, "M", " 0.85", " 0.85"),
		ALTITUDE(SRC_ALTITUDE, "ALT", "  1024", "  1024"),
		ENERGY(SRC_ENERGY, "E", "114514", "114514"),
		AOA(SRC_AOA, "α", " 20", "  4"),
		SEP(SRC_SEP, "SEP", "↑30  ", "↑30  "),
		GLOAD(SRC_GLOAD, "G", "  2.0", "  2.0"),
		FLAPS(SRC_FLAPS, null, "F100 ", "F 20 "),
		AIRBRAKE(SRC_AIRBRAKE, null, "BRK ", ""),
		GEAR(SRC_GEAR, null, "GEA", "GEA"),
		TIME(SRC_TIME, null, "12:00", "12:00"),
		FLAP_ANGLE(SRC_FLAP_ANGLE, null, "  0/100", " 20/100"),
		THROTTLE(SRC_THROTTLE, null, "100", "100");

		final String id;
		/** null 表示不带名称 */
		final String label;
		final String template;
		final String sample;

		Builtin(String id, String label, String template, String sample) {
			this.id = id;
			this.label = label;
			this.template = template;
			this.sample = sample;
		}

		static Builtin find(String id) {
			for (Builtin b : values())
				if (b.id.equals(id))
					return b;
			return null;
		}
	}

	private final Builtin builtin;
	private final FieldText field;
	private final String label;
	private final String altSource;
	private final boolean arrow;
	private final String colorMode;
	private final double aoaWarnRatio;

	private final Font font;
	private final int ascent;
	private final int width;
	private final int height;
	private final String align;
	private final boolean preview;

	private String text;
	private Color color = Application.colorNum;

	public TextWidget(WidgetBuildContext c) {
		MiniHudWidget w = c.widget;
		MinimalHUDContext ctx = c.ctx;
		String source = w.get(SOURCE, SRC_STATIC);
		builtin = Builtin.find(source);
		altSource = w.get(ALT_SOURCE, ALT_AUTO);
		arrow = w.getBool(ARROW, true);
		colorMode = w.get(COLOR, COLOR_NORMAL);
		align = w.get(ALIGN, ALIGN_LEFT);
		aoaWarnRatio = c.settings.getAoAWarningRatio();
		preview = c.preview;

		String customLabel = w.get(LABEL, null);
		String template;
		String sample;
		if (SRC_FIELD.equals(source)) {
			FieldDef def = fieldDef(c);
			field = new FieldText(def);
			label = customLabel != null ? customLabel : def.label;
			String value = def.previewValue == null || def.previewValue.isEmpty() ? "8888" : def.previewValue;
			template = sample = label + value + def.unit;
		} else if (builtin != null) {
			field = null;
			label = builtin.label == null ? "" : customLabel != null ? customLabel : builtin.label;
			template = label + builtin.template;
			sample = label + builtin.sample;
		} else {
			field = null;
			label = "";
			template = sample = w.get(TEXT, "");
		}
		text = w.props.containsKey(PREVIEW) ? w.get(PREVIEW, "") : sample;
		if (!preview && field == null && builtin == null)
			text = w.get(TEXT, "");

		String fontMode = w.get(FONT, FONT_MAIN);
		font = FONT_SMALL.equals(fontMode) ? ctx.drawFontSmall
				: FONT_TINY.equals(fontMode) ? ctx.drawFontSSmall : ctx.drawFont;
		// 行内小字可以指定与主字体共用基线
		ascent = GraphicsUtil.metrics(BASELINE_MAIN.equals(w.get(BASELINE, BASELINE_FONT)) ? ctx.drawFont : font)
				.getAscent();
		height = ctx.hudFontSize;
		double widthUnits = w.getDouble(WIDTH_UNITS, 0);
		String customTemplate = w.get(TEMPLATE, "");
		width = Math.max(1, widthUnits > 0 ? Math.round((float) (widthUnits * ctx.hudFontSize))
				: GraphicsUtil.metrics(font).stringWidth(customTemplate.isEmpty() ? template : customTemplate));
	}

	private static FieldDef fieldDef(WidgetBuildContext c) {
		String key = c.widget.get(FIELD, "");
		FieldDef def = c.catalog.get(key);
		if (def == null)
			def = FieldDef.unlisted(key);
		String unit = c.widget.get(UNIT, null);
		int precision = c.widget.getInt(PRECISION, -1);
		return def.withStyle(unit != null ? unit : def.unit, precision >= 0 ? precision : def.precision);
	}

	@Override
	public Dimension getPreferredSize() {
		return new Dimension(width, height);
	}

	@Override
	public void onFrame(Frame f) {
		// 预览停在组件自己的演示文字上
		if (preview)
			return;
		if (field != null) {
			field.update(f);
			text = field.visible() ? label + field + field.unit() : "";
		} else if (builtin != null) {
			text = read(f);
		}
		color = color(f);
	}

	private String read(Frame f) {
		switch (builtin) {
		case IAS:
			return label + number(f.get(Var.IAS), 5, 0);
		case MACH:
			return label + number(f.get(Var.MACH), 5, 2);
		case ALTITUDE:
			boolean radar = ALT_RADAR.equals(altSource) && f.has(Var.RADIO_ALTITUDE)
					|| ALT_AUTO.equals(altSource) && f.is(Var.NEAR_GROUND);
			return label + (radar ? "R" + number(f.get(Var.RADIO_ALTITUDE), 5, 0)
					: number(f.get(Var.ALTITUDE), 6, 0));
		case ENERGY:
			return label + number(f.get(Var.ENERGY_HEIGHT), 5, 0);
		case AOA:
			return label + number(f.get(Var.AOA), 3, 0);
		case SEP:
			double sep = f.get(Var.SEP);
			return label + (arrow ? sep > 0 ? "↑" : "↓" : "") + number(sep, -4, 0);
		case GLOAD:
			double g = f.get(Var.NY);
			// 平飞时过载没有信息量, 让位给剩余燃油时间
			return g > 1.5 || g < -0.5 ? label + number(g, 5, 1) : "L" + fuelTime(f);
		case FLAPS:
			if (f.get(Var.FLAPS) > 0)
				return "F" + number(f.get(Var.FLAPS), 3, 0);
			return f.fm.hasFM() && f.fm.blkx.isVWing ? "W" + number(f.get(Var.WING_SWEEP) * 100, 3, 0) : "";
		case AIRBRAKE:
			return f.get(Var.AIRBRAKE) > 0 ? "BRK" : "";
		case GEAR:
			return f.get(Var.GEAR) > 0 ? "GEA" : "";
		case TIME:
			return fuelTime(f);
		case FLAP_ANGLE:
			return number(f.get(Var.FLAPS), 3, 0) + "/" + number(f.get(Var.FLAPS_LIMIT), 3, 0);
		default:
			return number(f.get(Var.THROTTLE), 3, 0);
		}
	}

	/** @param width 占几个字符, 负数为左对齐。缺失时也占满, 免得后面的内容左右跳 */
	private static String number(double v, int width, int precision) {
		return Double.isNaN(v) ? String.format("%" + width + "s", "-")
				: String.format("%" + width + "." + precision + "f", v);
	}

	private static String fuelTime(Frame f) {
		double millis = f.get(Var.FUEL_MILLIS);
		if (Double.isNaN(millis))
			return "-";
		long seconds = (long) millis / 1000;
		if (seconds >= 100 * 60)
			return String.format("%.0f", millis / 60000);
		return String.format("%02d'%02d", seconds / 60, seconds % 60 / 10 * 10);
	}

	private Color color(Frame f) {
		return warns(f) ? Application.colorWarning : Application.colorNum;
	}

	private boolean warns(Frame f) {
		// 数据字段一向只用普通色
		if (field != null)
			return false;
		if (COLOR_WARNING.equals(colorMode))
			return true;
		if (COLOR_AOA.equals(colorMode))
			return f.get(Var.AOA_MARGIN) < aoaWarnRatio;
		if (!COLOR_AUTO.equals(colorMode) || builtin == null)
			return false;
		switch (builtin) {
		case IAS:
		case MACH:
			return f.is(Var.OVERSPEED);
		case ALTITUDE:
			return f.is(Var.NEAR_GROUND);
		case FLAPS:
		case AIRBRAKE:
		case GEAR:
			return f.is(Var.CONFIG_MOVING);
		default:
			return false;
		}
	}

	@Override
	public void draw(Graphics2D g, int x, int y) {
		if (text.isEmpty())
			return;
		int spare = Math.max(0, width - g.getFontMetrics(font).stringWidth(text));
		int dx = ALIGN_CENTER.equals(align) ? spare / 2 : ALIGN_RIGHT.equals(align) ? spare : 0;
		HudPainter.text(g, x + dx, y + ascent, text, font, color);
	}
}
