package ui.overlay;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.geom.AffineTransform;

import prog.Application;
import prog.frame.Frame;
import prog.frame.Var;
import ui.base.CanvasOverlay;

/** 地平仪: 地面多边形随俯仰横滚转动, 十字标出攻角和侧滑, 横线是机翼临界攻角 */
public class AttitudeOverlay extends CanvasOverlay {
	private static final long serialVersionUID = 1L;
	/** 半屏对应的角度: 竖向是攻角和俯仰, 横向是侧滑 */
	private static final int MAX_AOA = 30;
	private static final int MAX_AOS = 15;
	/** 俯仰刻度, 正负各一条 */
	private static final int[] TICKS = { 60, 30 };
	private static final int CIRCLE = 12;
	private static final int CROSS = 6;
	/** 画在窗口外, 等于不画 */
	private static final int OFF_SCREEN = -10;

	private int width;
	private int height;
	private boolean showDirection;
	private boolean showLimits;
	private long refreshMs;
	private long lastMs;

	/** 十字的位置 */
	private int crossX;
	private int crossY;
	private int limitHigh;
	private int limitLow;
	private int compassX;
	private int compassY;
	/** 前四个点围成地面, 之后每两个点是一条刻度 */
	private final Point[] shape = new Point[4 + TICKS.length * 4];
	/** 有的机型没有地平仪: 不画地面, 免得像是在平飞 */
	private boolean horizonKnown;

	public AttitudeOverlay() {
		super("地平仪");
	}

	@Override
	public void reinitConfig() {
		width = (int) Math.round(settings.getInt("attitudeIndicatorWidth", 150) * Application.dpiScale);
		height = (int) Math.round(settings.getInt("attitudeIndicatorHeight", 300) * Application.dpiScale);
		refreshMs = settings.getInt("attitudeIndicatorFreqMs", 40);
		showDirection = settings.getBool("attitudeIndicatorDisplayDirection", false);
		showLimits = settings.getBool("attitudeIndicatorDisplayAoALimits", true);
		lastMs = 0;
		for (int i = 0; i < shape.length; i++)
			shape[i] = new Point();
		int edge = showEdge("enableAttitudeIndicatorEdge");
		place(width + 4 + 2 * edge, height + 4 + 2 * edge);
	}

	@Override
	public void onFrame(Frame f) {
		if (f.timeMs - lastMs < refreshMs)
			return;
		lastMs = f.timeMs;

		crossX = (int) Math.round((MAX_AOS - f.get(Var.AOS, 0)) * width / (2 * MAX_AOS));
		crossY = toY(f.get(Var.AOA, 0));
		boolean limits = showLimits && f.fm.hasFM();
		limitHigh = limits ? toY(f.fm.blkx.NoFlapsWing.AoACritHigh) : OFF_SCREEN;
		limitLow = limits ? toY(f.fm.blkx.NoFlapsWing.AoACritLow) : OFF_SCREEN;
		double heading = Math.toRadians(f.get(Var.COMPASS, 0));
		compassX = (int) (width / 4 * Math.sin(heading));
		compassY = (int) (width / 4 * Math.cos(heading));
		horizonKnown = f.has(Var.HORIZON_PITCH);
		if (horizonKnown)
			turnGround(toY(-f.get(Var.HORIZON_PITCH)), f.get(Var.HORIZON_ROLL, 0));
		repaint();
	}

	/** 角度对应的纵坐标, 0 度在正中 */
	private int toY(double degrees) {
		return (int) Math.round((degrees + MAX_AOA) * height / (2 * MAX_AOA));
	}

	private void turnGround(int horizonY, double roll) {
		int bottom = 180 / MAX_AOA * height;
		shape[0].setLocation(-2 * width, 0);
		shape[1].setLocation(2 * width, 0);
		shape[2].setLocation(2 * width, bottom);
		shape[3].setLocation(-2 * width, bottom);
		int n = 4;
		for (int tick : TICKS) {
			for (int sign = -1; sign <= 1; sign += 2) {
				int y = (int) Math.round((double) sign * tick / (2 * MAX_AOA) * height);
				shape[n++].setLocation(-width, y);
				shape[n++].setLocation(width, y);
			}
		}
		for (Point p : shape)
			p.translate(width / 2, horizonY);
		AffineTransform.getRotateInstance(Math.toRadians(roll), width / 2, height / 2)
				.transform(shape, 0, shape, 0, shape.length);
	}

	@Override
	protected void draw(Graphics2D g) {
		int right = width - 1;
		int bottom = height - 1;
		int midX = width / 2;
		int midY = height / 2;

		if (horizonKnown) {
			Polygon ground = new Polygon();
			for (int i = 0; i < 4; i++)
				ground.addPoint(shape[i].x, shape[i].y);
			g.setColor(Application.colorUnit);
			g.fillPolygon(ground);
		}

		g.setStroke(new BasicStroke(1));
		g.setColor(Application.colorShadeShape);
		g.drawLine(0, 0, 0, height);
		g.drawLine(0, 0, width, 0);
		g.drawLine(0, bottom, right, bottom);
		g.drawLine(right, 0, right, bottom);
		for (int i = 4; horizonKnown && i < shape.length; i += 2)
			g.drawLine(shape[i].x, shape[i].y, shape[i + 1].x, shape[i + 1].y);

		// 固定的飞机符号
		int r = CIRCLE / 2;
		int bar = width / 8;
		g.setStroke(new BasicStroke(3));
		g.setColor(Application.colorNum);
		g.drawLine(midX - r - bar - 1, midY - 1, midX - r - 1, midY - 1);
		g.drawLine(midX + r, midY - 1, midX + r + bar - 1, midY - 1);
		g.drawLine(0, midY - 1, bar - 1, midY - 1);
		g.drawLine(width - bar + 1, midY - 1, width, midY - 1);
		g.drawArc(midX - r - 1, midY - r - 1, CIRCLE, CIRCLE, -180, 180);

		int arm = CROSS / 2;
		g.setStroke(new BasicStroke(2));
		g.drawLine(crossX - arm - 1, crossY - 1, crossX + arm - 1, crossY - 1);
		g.drawLine(crossX - 1, crossY - arm - 1, crossX - 1, crossY + arm - 1);

		g.setColor(Application.colorWarning);
		g.drawLine(0, limitHigh, right, limitHigh);
		g.drawLine(0, limitLow, right, limitLow);

		if (showDirection) {
			g.setColor(Application.colorNum);
			g.drawLine(midX, midY, midX + compassX, midY + compassY);
			g.setColor(Application.colorWarning);
			g.drawLine(midX, midY, midX - compassX, midY - compassY);
		}
	}
}
