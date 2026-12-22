package ui.component;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;

/** 矢量准星: 圆圈加四条臂, 先画影子再画本体 */
public final class CrosshairGauge {
	private static final Color SHADOW = new Color(0, 0, 0, 75);
	private static final Color FOREGROUND = new Color(255, 215, 8, 255);

	private CrosshairGauge() {
	}

	/** @param size 圆的直径, 也是每条臂从中心伸出的长度 */
	public static void draw(Graphics2D g, int cx, int cy, int size) {
		int stroke = Math.max(size / 30, 2);
		drawShape(g, cx, cy, size, stroke + 1, SHADOW);
		drawShape(g, cx, cy, size, stroke, FOREGROUND);
	}

	private static void drawShape(Graphics2D g, int cx, int cy, int size, int stroke, Color color) {
		int radius = size / 2;
		int gap = size / 4;
		g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(color);
		g.drawOval(cx - radius, cy - radius, radius * 2, radius * 2);
		g.drawLine(cx - size, cy, cx - gap, cy);
		g.drawLine(cx + gap, cy, cx + size, cy);
		g.drawLine(cx, cy - size, cx, cy - gap);
		g.drawLine(cx, cy + gap, cx, cy + size);
	}
}
