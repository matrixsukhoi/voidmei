package ui.component;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;

import prog.Application;
import prog.frame.Frame;
import prog.frame.Var;
import prog.util.PistonPowerModel.CompressorStageParams;
import ui.util.GraphicsUtil;

/** 增压器档位条, 多画一条最佳档位的标线 */
public final class StageGauge extends LinearGauge {
	private static final BasicStroke MARK = GraphicsUtil.createPreciseStroke(2);
	private static final BasicStroke BORDER = GraphicsUtil.createPreciseStroke(1);

	/** 最佳档位在条上的位置 (0~1), NaN 不画。默认值供预览演示 */
	private double optimal = 0.5;

	public StageGauge(String label) {
		super(label, 1, false);
	}

	/** @param stage 当前档位, 从 1 起 */
	public boolean update(int stage, Frame f) {
		CompressorStageParams[] stages = f.fm.compressorStages;
		max = stages != null && stages.length > 1 ? stages.length - 1 : 1;
		double mark = f.get(Var.COMPRESSOR_OPTIMAL) / max;
		boolean moved = Double.compare(mark, optimal) != 0;
		optimal = mark;
		return update(stage - 1, String.valueOf(stage)) | moved;
	}

	@Override
	public void draw(Graphics2D g, int x, int y, int length, int thickness, Font font) {
		int filled = Math.max(0, Math.min(length, Math.round((float) value * length / max)));
		Color c = Application.colorNum;
		g.setColor(c);
		g.fillRect(x, y, filled, thickness);
		if (!Double.isNaN(optimal)) {
			int markX = x + (int) (length * optimal);
			g.setStroke(MARK);
			g.setColor(Application.colorWarning);
			g.drawLine(markX, y, markX, y + thickness);
		}
		drawHorizontalMark(g, x + filled, y, thickness, font, c);
		g.setStroke(BORDER);
		g.setColor(Application.colorShadeShape);
		g.drawRect(x, y, length - 1, thickness - 1);
	}
}
