package ui.renderer;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.List;

import prog.Application;
import ui.model.FieldText;

/** 仿 BOS 的多列排版: 大号数值, 右侧上下叠放名称与单位。 */
public final class BOSStyleRenderer {

	private BOSStyleRenderer() {
	}

	public static void render(Graphics2D g, List<FieldText> fields, RenderContext ctx) {
		// 隐藏的字段不占格, 后面的自动补位
		int cell = 0;
		int margin = ctx.fontSize >> 1;
		for (FieldText field : fields) {
			if (!field.visible())
				continue;
			int x = margin + cell % ctx.columnNum * 5 * ctx.fontSize;
			int y = margin + cell / ctx.columnNum * ctx.numHeight;
			drawCell(g, field, x, y, ctx);
			cell++;
		}
	}

	private static void drawCell(Graphics2D g, FieldText field, int x, int y, RenderContext ctx) {
		int labelX = x + ((13 * ctx.fontSize) >> 2);
		int labelSize = ctx.labelFont.getSize();
		int valueWidth = g.getFontMetrics(ctx.numFont).charsWidth(field.chars(), 0, field.length());
		int valueX = labelX - valueWidth - Math.max(4, ctx.fontSize / 4);
		int valueY = (y + y + labelSize + ctx.unitFont.getSize()) >> 1;

		g.setFont(ctx.numFont);
		g.setColor(Application.colorShadeShape);
		g.drawChars(field.chars(), 0, field.length(), valueX + 1, valueY + 1);
		g.setColor(Application.colorNum);
		g.drawChars(field.chars(), 0, field.length(), valueX, valueY);

		drawText(g, field.label, labelX, y, ctx.labelFont, Application.colorLabel);
		drawText(g, field.unit(), labelX, y + labelSize, ctx.unitFont, Application.colorUnit);
	}

	private static void drawText(Graphics2D g, String s, int x, int y, Font font, Color color) {
		g.setFont(font);
		g.setColor(Application.colorShadeShape);
		g.drawString(s, x + 1, y + 1);
		g.setColor(color);
		g.drawString(s, x, y);
	}
}
