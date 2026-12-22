package ui.minihud.widget;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;

import prog.Application;
import prog.frame.Frame;
import prog.frame.Var;
import ui.util.HudPainter;
import ui.component.HUDComponent;
import ui.minihud.MiniHudProps;
import ui.minihud.WidgetBuildContext;
import ui.overlay.MinimalHUDContext;

/** 罗盘。随体: 飞机固定朝上, 北向三角转; 离体: 北固定朝上, 飞机转。 */
public final class CompassWidget extends HUDComponent {
	private static final BasicStroke OUTLINE = new BasicStroke(1);

	private final int radius;
	private final int lineWidth;
	private final int fontSize;
	private final int smallFontSize;
	private final Font font;
	private final BasicStroke outer;
	private final BasicStroke inner;
	private final boolean inertial;

	private double heading;
	private String headingText = "";
	private String grid = "";

	public CompassWidget(WidgetBuildContext c) {
		MinimalHUDContext ctx = c.ctx;
		radius = ctx.roundCompass;
		lineWidth = ctx.lineWidth;
		fontSize = ctx.hudFontSize;
		smallFontSize = ctx.hudFontSizeSmall;
		font = ctx.drawFontSmall;
		outer = new BasicStroke(lineWidth + 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
		inner = new BasicStroke(lineWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
		inertial = MiniHudProps.MODE_INERTIAL
				.equals(c.widget.get(MiniHudProps.COORDINATE_MODE, MiniHudProps.MODE_BODY));
	}

	@Override
	public Dimension getPreferredSize() {
		return new Dimension(radius * 2, radius * 2);
	}

	@Override
	public void onFrame(Frame f) {
		heading = Math.toRadians(f.get(Var.COMPASS, 0));
		headingText = f.has(Var.COMPASS) ? String.format("%3.0f", f.get(Var.COMPASS)) : "  -";
		grid = f.mapGrid;
	}

	@Override
	public void draw(Graphics2D g, int x, int y) {
		int cx = x + radius;
		int cy = y + radius;
		drawNorth(g, cx, cy, inertial ? 0 : -heading);

		g.setStroke(outer);
		g.setColor(Application.colorShadeShape);
		g.drawOval(x, y, radius * 2, radius * 2);
		g.setStroke(inner);
		g.setColor(Application.colorNum);
		g.drawOval(x, y, radius * 2, radius * 2);

		double plane = inertial ? heading : 0;
		int x1 = cx + (int) (0.618 * radius * Math.sin(plane));
		int y1 = cy - (int) (0.618 * radius * Math.cos(plane));
		int x2 = cx + (int) (radius * 1.3f * Math.sin(plane));
		int y2 = cy - (int) (radius * 1.3f * Math.cos(plane));
		g.setStroke(outer);
		g.setColor(Application.colorShadeShape);
		g.drawLine(x1, y1, x2, y2);
		g.setStroke(inner);
		g.setColor(Application.colorNum);
		g.drawLine(x1, y1, x2, y2);

		int textX = x + lineWidth + 3;
		HudPainter.text(g, textX, y + fontSize - (radius - fontSize) / 2, headingText, font, Application.colorNum);
		HudPainter.text(g, textX, y + radius + smallFontSize / 2 + fontSize, grid, font, Application.colorNum);
	}

	/** 底边贴着圆周、尖端朝外的三角 */
	private void drawNorth(Graphics2D g, int cx, int cy, double angle) {
		double sin = Math.sin(angle);
		double cos = Math.cos(angle);
		int tip = radius + (int) (radius * 0.35);
		int half = (int) (radius * 0.30);
		int baseX = cx + (int) (radius * sin);
		int baseY = cy - (int) (radius * cos);
		int dx = (int) (half * cos);
		int dy = (int) (half * sin);
		Polygon triangle = new Polygon();
		triangle.addPoint(cx + (int) (tip * sin), cy - (int) (tip * cos));
		triangle.addPoint(baseX + dx, baseY + dy);
		triangle.addPoint(baseX - dx, baseY - dy);
		g.setColor(Application.colorUnit);
		g.fillPolygon(triangle);
		g.setColor(Application.colorShadeShape);
		g.setStroke(OUTLINE);
		g.drawPolygon(triangle);
	}
}
