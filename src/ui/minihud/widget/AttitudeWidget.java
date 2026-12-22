package ui.minihud.widget;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;

import prog.Application;
import prog.frame.Frame;
import prog.frame.Var;
import ui.util.HudPainter;
import ui.component.HUDComponent;
import ui.minihud.MiniHudProps;
import ui.minihud.WidgetBuildContext;
import ui.overlay.MinimalHUDContext;

/** 姿态仪: 符号随俯仰上下、随侧滑左右移动, 并按横滚角转动。离体时方向全部相反。 */
public final class AttitudeWidget extends HUDComponent {
	private final MinimalHUDContext ctx;
	private final Font font;
	private final BasicStroke thick;
	private final BasicStroke thin;
	private final boolean inertial;

	/** 机头朝上为负, 与座舱地平仪的读数相反 */
	private double pitch;
	private double roll;
	private int slipX;
	private int pitchSign;
	private String pitchText = "";
	private int slipSign;
	private String slipText = "";

	public AttitudeWidget(WidgetBuildContext c) {
		ctx = c.ctx;
		font = ctx.drawFontSmall;
		thick = new BasicStroke(ctx.lineWidth + 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
		thin = new BasicStroke(ctx.lineWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
		inertial = MiniHudProps.MODE_INERTIAL
				.equals(c.widget.get(MiniHudProps.COORDINATE_MODE, MiniHudProps.MODE_BODY));
	}

	@Override
	public Dimension getPreferredSize() {
		return new Dimension(ctx.compassDiameter, ctx.compassDiameter);
	}

	@Override
	public void onFrame(Frame f) {
		pitch = -f.get(Var.HORIZON_PITCH, 0);
		roll = -f.get(Var.HORIZON_ROLL, 0);
		double slip = f.get(Var.AOS, 0);
		slipX = (int) (-slip * 4 * font.getSize() / 30);

		// 没有地平仪的机型不写俯仰数字
		long degrees = Math.round(pitch);
		pitchSign = degrees >= 0 ? 1 : -1;
		pitchText = f.has(Var.HORIZON_PITCH) ? String.format("%3d", Math.abs(degrees)) : "";
		double rounded = Math.round(slip * 10) / 10.0;
		slipSign = rounded >= 0 ? 1 : -1;
		slipText = String.format("%-4.1f", Math.abs(rounded));
	}

	@Override
	public void draw(Graphics2D g, int x, int y) {
		int sign = inertial ? 1 : -1;
		int cx = x + ctx.compassDiameter / 2;
		int cy = y + ctx.compassDiameter / 2;
		int tx = cx + sign * slipX * 3 / 2;
		int ty = cy + sign * (int) (pitch / 2);

		g.setStroke(thick);
		g.setColor(Application.colorShadeShape);
		g.drawLine(cx, cy, tx, ty);
		g.setStroke(thin);
		g.setColor(Application.colorLabel);
		g.drawLine(cx, cy, tx, ty);

		AffineTransform before = g.getTransform();
		// 目视对齐: 圆弧中心落在引线末端
		g.translate(-2, -2);
		g.rotate(Math.toRadians(-sign * roll), tx, ty);
		g.setStroke(thick);
		g.setColor(Application.colorShadeShape);
		drawSymbol(g, tx, ty);
		g.setStroke(thin);
		g.setColor(Application.colorNum);
		drawSymbol(g, tx, ty);
		g.setTransform(before);

		int gap = font.getSize() / 4;
		HudPainter.text(g, tx + gap, ty - 1, pitchText, font, color(pitchSign));
		int slipWidth = g.getFontMetrics(font).stringWidth("888");
		HudPainter.text(g, tx - gap - slipWidth, ty - 1, slipText, font, color(slipSign));
	}

	private static Color color(int sign) {
		return sign >= 0 ? Application.colorNum : Application.colorUnit;
	}

	/** 下半圆加三根朝内的短线 */
	private void drawSymbol(Graphics2D g, int x, int y) {
		int r = ctx.compassRadius;
		int inner = ctx.compassInnerMarkRadius;
		int cx = x + ctx.halfLine + 1;
		int cy = y + ctx.halfLine + 1;
		g.drawArc(cx - r, cy - r, ctx.compassDiameter, ctx.compassDiameter, -180, 180);
		g.drawLine(cx, cy - r / 2, cx, cy - inner);
		g.drawLine(cx + r, cy, cx + inner, cy);
		g.drawLine(cx - r, cy, cx - inner, cy);
	}
}
