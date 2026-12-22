package ui.util;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;

import prog.Application;

/** HUD 共用的画法: 文字带 1 像素阴影, 条带 1 像素深色边框 */
public final class HudPainter {
	private static final BasicStroke THIN = new BasicStroke(1, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

	private HudPainter() {
	}

	/** @param y 基线 */
	public static void text(Graphics2D g, int x, int y, String s, Font font, Color color) {
		g.setFont(font);
		g.setColor(Application.colorShadeShape);
		g.drawString(s, x + 1, y + 1);
		g.setColor(color);
		g.drawString(s, x, y);
	}

	/** 大号数字, 右侧上下叠放名称和单位。width4 是数字区宽度, 以 1/4 字号计 */
	public static void reading(Graphics2D g, int x, int y, int width4, String value, Font valueFont,
			String label, Font labelFont, String unit, Font unitFont) {
		int labelX = x + ((width4 * valueFont.getSize()) >> 2);
		// 数字与右边两行居中对齐
		text(g, x, (y + y + labelFont.getSize() + unitFont.getSize()) >> 1, value, valueFont, Application.colorNum);
		text(g, labelX, y, label, labelFont, Application.colorLabel);
		text(g, labelX, y + labelFont.getSize(), unit, unitFont, Application.colorUnit);
	}

	/** 从左往右填的横条, 游标下方标数值 */
	public static void hBar(Graphics2D g, int x, int y, int width, int height, int filled, String value, Font font) {
		filled = Math.min(filled, width);
		frame(g, x, y, width, height);
		g.setColor(Application.colorNum);
		g.fillRect(x + 1, y + 1, filled - 2, height - 2);
		box(g, x + filled - 2, y, 3, height + font.getSize(), Application.colorLabel);
		text(g, x + filled, y + height + font.getSize(), value, font, Application.colorLabel);
	}

	/** 从下往上填的竖条, y 是底边, 游标右侧标数值 */
	public static void vBar(Graphics2D g, int x, int y, int width, int height, int filled, String value, Font font) {
		filled = Math.min(filled, height);
		frame(g, x, y - height, width, height);
		g.setColor(Application.colorNum);
		g.fillRect(x + 1, y + 1 - filled, width - 2, filled - 2);
		box(g, x, y - filled - 1, width + 3 * font.getSize(), 3, Application.colorLabel);
		text(g, x + width, y - filled - 2, value, font, Application.colorLabel);
	}

	private static void box(Graphics2D g, int x, int y, int width, int height, Color fill) {
		frame(g, x, y, width, height);
		g.setColor(fill);
		g.fillRect(x + 1, y + 1, width - 2, height - 2);
	}

	private static void frame(Graphics2D g, int x, int y, int width, int height) {
		g.setStroke(THIN);
		g.setColor(Application.colorShadeShape);
		g.drawRect(x, y, width - 1, height - 1);
	}
}
