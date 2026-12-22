package ui.minihud.widget;

import static ui.minihud.MiniHudProps.*;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;

import prog.Application;
import prog.frame.Frame;
import prog.frame.Var;
import prog.frame.VarRef;
import prog.util.Logger;
import ui.component.HUDComponent;
import ui.component.LinearGauge;
import ui.minihud.MiniHudWidget;
import ui.minihud.WidgetBuildContext;
import ui.overlay.MinimalHUDContext;
import ui.util.GraphicsUtil;

/** 一根条及其刻度: 襟翼角、速度比、油门、攻角余量、机动潜力, 或任意数据字段 */
public final class BarWidget extends HUDComponent {
	private static final int[] FLAP_TICKS = { 20, 33, 60, 100 };
	private static final int FLAP_MAX = 125;
	/** 机动条画满对应的燃油占比 */
	private static final double MANEUVER_MAX = 0.5;
	private static final BasicStroke THICK = new BasicStroke(2);
	private static final BasicStroke THIN = new BasicStroke(1, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

	private final MinimalHUDContext ctx;
	private final String source;
	private final int width;
	private final int height;
	private final boolean preview;

	private final double aoaWarnRatio;
	private final int mainAscent;
	private final Font tickFont;
	private LinearGauge throttle;

	private VarRef field;
	private final boolean fieldVertical;
	private final double min;
	private final double max;

	/** 条的主数值: 襟翼角、速度比、余量比例或字段值 */
	private double value;
	private double flapsLimit = 100;
	private double stallRatio;
	private double unitMachRatio;
	private double aileronLockRatio;
	private double rudderLockRatio;
	private Color aoaColor = Application.colorNum;

	public BarWidget(WidgetBuildContext c) {
		MiniHudWidget w = c.widget;
		ctx = c.ctx;
		source = w.get(BAR_SOURCE, BAR_FIELD);
		preview = c.preview;
		aoaWarnRatio = c.settings.getAoABarWarningRatio();
		mainAscent = GraphicsUtil.metrics(ctx.drawFont).getAscent();
		tickFont = ctx.drawFontSSmall;
		fieldVertical = ORIENT_V.equals(w.get(ORIENTATION, ORIENT_H));
		min = w.getDouble(MIN, 0);
		max = w.getDouble(MAX, 1);

		int length = Math.max(4, (int) Math.round(w.getDouble(LENGTH_UNITS, defaultLength(source)) * ctx.hudFontSize));
		switch (source) {
		case BAR_FLAP_ANGLE:
			width = length;
			height = ctx.lineWidth + 2;
			break;
		case BAR_AOA:
			width = length;
			height = ctx.lineWidth + 3;
			break;
		case BAR_MANEUVER:
			width = length;
			height = ctx.hudFontSize;
			break;
		case BAR_SPEED_RATIO:
			width = Math.max(6, (int) (ctx.hudFontSize * 0.25));
			height = length;
			break;
		case BAR_THROTTLE:
			throttle = new LinearGauge("", 110, true);
			width = tickFont.getSize() * 2 + ctx.barWidth;
			height = length;
			break;
		default:
			width = length;
			height = Math.max(3, (int) Math.round(w.getDouble(THICKNESS_UNITS, 0.25) * ctx.hudFontSize));
			field = parse(w.get(FIELD, ""));
			break;
		}
	}

	private static VarRef parse(String name) {
		if (name.isEmpty())
			return null;
		try {
			return VarRef.parse(name);
		} catch (IllegalArgumentException e) {
			Logger.error("MiniHUD", e.getMessage());
			return null;
		}
	}

	private static double defaultLength(String source) {
		switch (source) {
		case BAR_FLAP_ANGLE:
			return 6.0;
		case BAR_SPEED_RATIO:
		case BAR_MANEUVER:
			return 5.5;
		case BAR_THROTTLE:
			return 4.8;
		case BAR_AOA:
			return 4.8332;
		default:
			return 4.0;
		}
	}

	@Override
	public Dimension getPreferredSize() {
		return new Dimension(width, height);
	}

	/** 速度条的读数画在组件左侧之外, 点选和窗口留边都要算上这一截 */
	public int getHitPadLeft() {
		return BAR_SPEED_RATIO.equals(source) ? ctx.hudFontSize : 0;
	}

	@Override
	public void onFrame(Frame f) {
		switch (source) {
		case BAR_FLAP_ANGLE:
			value = f.get(Var.FLAPS, 0);
			flapsLimit = f.get(Var.FLAPS_LIMIT, FLAP_MAX);
			break;
		case BAR_SPEED_RATIO:
			value = f.get(Var.SPEED_RATIO, 0);
			stallRatio = f.get(Var.STALL_RATIO, 0);
			unitMachRatio = f.get(Var.UNIT_MACH_RATIO, 0);
			aileronLockRatio = f.get(Var.AILERON_LOCK_RATIO, 0);
			rudderLockRatio = f.get(Var.RUDDER_LOCK_RATIO, 0);
			break;
		case BAR_THROTTLE:
			int percent = (int) f.get(Var.THROTTLE, 0);
			throttle.update(percent, String.format("%3s", f.has(Var.THROTTLE) ? String.valueOf(percent) : "-"));
			throttle.setColor(preview ? Application.colorNum : percent > 100 ? Color.RED : Color.WHITE);
			break;
		case BAR_AOA:
			double margin = f.get(Var.AOA_MARGIN);
			// 没有 FM 时不知道临界攻角, 退而按 30 度画当前攻角; 直升机没有失速攻角, 不画
			value = !Double.isNaN(margin) ? margin : f.is(Var.HELICOPTER) ? 0 : f.get(Var.AOA, 0) / 30;
			aoaColor = !preview && margin < aoaWarnRatio ? Application.colorUnit : Application.colorNum;
			break;
		case BAR_MANEUVER:
			value = f.get(Var.FUEL_FRACTION, 0);
			break;
		default:
			double v = field == null || preview ? Double.NaN : field.read(f);
			value = Double.isNaN(v) ? min : v;
			break;
		}
	}

	@Override
	public void draw(Graphics2D g, int x, int y) {
		switch (source) {
		case BAR_FLAP_ANGLE:
			drawFlaps(g, x, y);
			break;
		case BAR_AOA:
			drawAoa(g, x, y);
			break;
		case BAR_MANEUVER:
			drawManeuver(g, x, y);
			break;
		case BAR_SPEED_RATIO:
			drawSpeedRatio(g, x, y);
			break;
		case BAR_THROTTLE:
			throttle.draw(g, x, y, height, ctx.barWidth, tickFont);
			break;
		default:
			drawField(g, x, y);
			break;
		}
	}

	/** 三段: 已放出、当前表速下还能放、不能再放 */
	private void drawFlaps(Graphics2D g, int x, int y) {
		int used = (int) (clamp(value / FLAP_MAX) * width);
		int safe = (int) (clamp(flapsLimit / FLAP_MAX) * width);
		int margin = value <= flapsLimit ? Math.max(0, safe - used) : 0;
		int over = Math.max(0, width - used - margin);
		g.setColor(Application.colorLabel);
		g.setStroke(THICK);
		for (int tick : FLAP_TICKS) {
			int tx = x + (int) (tick * width / (double) FLAP_MAX);
			int extend = tick == 100 ? height : height / 4;
			g.drawLine(tx, y - extend - 2, tx, y);
		}
		fill(g, Application.colorShadeShape, x, y, used, height);
		fill(g, Application.colorNum, x + used, y, margin, height);
		fill(g, Application.colorWarning, x + used + margin, y, over, height);
	}

	private void drawAoa(Graphics2D g, int x, int y) {
		int len = (int) (clamp(value) * width);
		if (len <= 0)
			return;
		int bx = x + width - len;
		g.setStroke(THIN);
		g.setColor(Application.colorShadeShape);
		g.drawRect(bx, y, len - 1, height - 1);
		fill(g, aoaColor, bx + 1, y + 1, len - 2, height - 2);
	}

	/** 从右往左画, 每过一档多亮一条刻度 */
	private void drawManeuver(Graphics2D g, int x, int y) {
		int right = x + width;
		int top = y + mainAscent + ctx.halfLine;
		g.setColor(Application.colorNum);
		for (int step = 1; step <= 5; step++) {
			if (step > 1 && value < (step - 1) / 10.0)
				break;
			int tx = right - (int) Math.round(step / 10.0 / MANEUVER_MAX * width);
			g.drawLine(tx, top + ctx.lineWidth * 2, tx, top);
		}
		int len = (int) Math.round(clamp(value / MANEUVER_MAX) * width);
		int ly = top + ctx.lineWidth;
		g.setStroke(ctx.strokeThick);
		g.setColor(Application.colorShadeShape);
		g.drawLine(right, ly, right - len, ly);
		g.setStroke(ctx.strokeThin);
		g.setColor(Application.colorNum);
		g.drawLine(right, ly, right - len, ly);
	}

	private void drawSpeedRatio(Graphics2D g, int x, int y) {
		int bottom = y + height;
		g.setStroke(THICK);
		g.setColor(Application.colorNum);
		// 左右两侧的短线: 副翼、方向舵开始锁舵的位置
		if (aileronLockRatio > 0 && aileronLockRatio < 1) {
			int ly = bottom - pixels(aileronLockRatio);
			g.drawLine(x - 4, ly, x + width / 2, ly);
		}
		if (rudderLockRatio > 0 && rudderLockRatio < 1) {
			int ly = bottom - pixels(rudderLockRatio);
			g.drawLine(x + width / 2, ly, x + width + 4, ly);
		}
		g.fillRect(x, y, width, height);
		int filled = pixels(clamp(value));
		fill(g, Application.colorShadeShape, x, bottom - filled, width, filled);

		int markY = bottom - filled;
		int textRight = x - 6;
		g.setStroke(THICK);
		g.setColor(Application.colorNum);
		g.drawLine(textRight - g.getFontMetrics(tickFont).stringWidth("888"), markY, x + width - 1, markY);
		String percent = String.valueOf(Math.round(value * 100));
		int textX = textRight - g.getFontMetrics(tickFont).stringWidth(percent);
		g.setFont(tickFont);
		g.setColor(Application.colorShadeShape);
		g.drawString(percent, textX + 1, markY - 2);
		g.setColor(Application.colorNum);
		g.drawString(percent, textX, markY - 3);

		int stall = pixels(clamp(stallRatio));
		int stallWidth = Math.max(2, width / 2);
		fill(g, Application.colorWarning, x + width - stallWidth, bottom - stall, stallWidth, stall);
		if (unitMachRatio > 0 && unitMachRatio < 1) {
			int ly = bottom - pixels(unitMachRatio);
			g.setColor(Application.colorWarning);
			g.drawLine(x, ly, x + width, ly);
		}
	}

	private int pixels(double ratio) {
		return Math.round((float) (height * ratio));
	}

	private void drawField(Graphics2D g, int x, int y) {
		double ratio = max > min ? clamp((value - min) / (max - min)) : 0;
		g.setColor(Application.colorShadeShape);
		g.drawRect(x, y, Math.max(1, width - 1), Math.max(1, height - 1));
		if (fieldVertical) {
			int filled = (int) Math.round(height * ratio);
			fill(g, Application.colorNum, x + 1, y + height - filled, Math.max(1, width - 2), filled);
		} else {
			fill(g, Application.colorNum, x + 1, y + 1, (int) Math.round(width * ratio), Math.max(1, height - 2));
		}
	}

	private static void fill(Graphics2D g, Color color, int x, int y, int w, int h) {
		if (w <= 0 || h <= 0)
			return;
		g.setColor(color);
		g.fillRect(x, y, w, h);
	}

	private static double clamp(double v) {
		return Math.max(0, Math.min(1, v));
	}
}
