package ui.component;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;

import prog.Application;

/** 线性条: 刻度线和读数随数值移动, 名称写在读数前面 */
public class LinearGauge {
	private static final BasicStroke THIN = new BasicStroke(1, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final int TEXT_GAP = 2;

	private final String label;
	private final boolean vertical;
	protected int max;
	protected int value;
	private String text = "";
	/** 刻度线和读数的颜色; null 跟随数字颜色 */
	private Color color;

	/** @param label 没有名称就传空串 */
	public LinearGauge(String label, int max, boolean vertical) {
		this.label = label;
		this.max = max;
		this.vertical = vertical;
	}

	/** @return 画出来的内容有没有变 */
	public boolean update(int value, String text) {
		boolean changed = value != this.value || !text.equals(this.text);
		this.value = value;
		this.text = text;
		return changed;
	}

	public void setColor(Color color) {
		this.color = color;
	}

	public void draw(Graphics2D g, int x, int y, int length, int thickness, Font font) {
		int filled = max > 0 ? Math.round((float) value * length / max) : 0;
		Color c = color != null ? color : Application.colorNum;
		if (vertical)
			drawVertical(g, x, y, length, thickness, filled, font, c);
		else
			drawHorizontal(g, x, y, length, thickness, filled, font, c);
	}

	private void drawVertical(Graphics2D g, int x, int y, int length, int thickness, int filled, Font font, Color c) {
		int textWidth = g.getFontMetrics(font).stringWidth(label + text);
		int barX = x + textWidth + TEXT_GAP;
		g.setStroke(THIN);
		g.setColor(Application.colorShadeShape);
		g.drawRect(barX, y, thickness - 1, length - 1);
		int h = Math.min(filled, length);
		if (h >= 0) {
			g.setColor(Application.colorNum);
			g.fillRect(barX + 1, y + length - 1 - h, thickness - 2, h);
		}
		int markY = y + length - 1 - filled;
		int markWidth = textWidth + TEXT_GAP + thickness;
		g.setColor(Application.colorShadeShape);
		g.drawRect(x, markY, markWidth - 1, 2);
		g.setColor(c);
		g.fillRect(x + 1, markY + 1, markWidth - 2, 1);
		drawText(g, x, markY - 1, font, c);
	}

	private void drawHorizontal(Graphics2D g, int x, int y, int length, int thickness, int filled, Font font,
			Color c) {
		g.setColor(Application.colorShadeShape);
		g.drawRect(x, y, length - 1, thickness - 1);
		int w = Math.min(filled, length);
		if (w >= 0) {
			g.setColor(Application.colorNum);
			g.fillRect(x + 1, y + 1, w - 2, thickness - 2);
		}
		drawHorizontalMark(g, x + filled, y, thickness, font, c);
	}

	protected final void drawHorizontalMark(Graphics2D g, int x, int y, int thickness, Font font, Color c) {
		int bottom = y + thickness + font.getSize() + 2;
		g.setColor(Application.colorShadeShape);
		g.drawLine(x + 1, y, x + 1, bottom);
		g.setColor(c);
		g.drawLine(x, y, x, bottom);
		drawText(g, x, y + thickness + font.getSize(), font, c);
	}

	private void drawText(Graphics2D g, int x, int y, Font font, Color c) {
		int textX = x + g.getFontMetrics(font).stringWidth(label);
		g.setFont(font);
		g.setColor(Application.colorShadeShape);
		g.drawString(label, x + 1, y + 1);
		g.setColor(c);
		g.drawString(label, x, y);
		g.setColor(Application.colorShadeShape);
		g.drawString(text, textX + 1, y + 1);
		g.setColor(c);
		g.drawString(text, textX, y);
	}
}
