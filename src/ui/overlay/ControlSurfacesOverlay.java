package ui.overlay;

import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.Arrays;

import prog.Application;
import prog.frame.Frame;
import prog.frame.Var;
import prog.i18n.Lang;
import ui.util.HudPainter;
import ui.base.CanvasOverlay;

/** 舵面值: 方框里的十字是副翼和升降舵, 下方横条是方向舵, 右侧是读数 */
public class ControlSurfacesOverlay extends CanvasOverlay {
	private static final long serialVersionUID = 1L;
	private static final int ELEVATOR = 0;
	private static final int AILERON = 1;
	private static final int RUDDER = 2;
	private static final int SWEEP = 3;

	private int fontSize;
	private Font fontNum;
	private Font fontLabel;
	private Font fontUnit;
	/** 方框边长 */
	private int box;

	private double[] values;
	/** 预览时读数统一写 50, 但十字留在正中 */
	private int crossX;
	private int crossY;

	public ControlSurfacesOverlay() {
		super("舵面值");
	}

	@Override
	public void reinitConfig() {
		fontSize = scaledFontSize();
		fontNum = new Font(settings.getNumFontName(), Font.BOLD, fontSize);
		fontLabel = half(settings.getFontName(), Font.BOLD, fontSize);
		fontUnit = half(settings.getNumFontName(), Font.PLAIN, fontSize);
		box = 6 * fontSize;
		values = new double[] { 50, 50, 50, 50 };
		crossX = crossY = box / 2;
		int edge = showEdge("enableAxisEdge");
		place(box + 4 * fontSize + 2 * edge, (int) (box + 1.5 * fontSize) + 2 * edge);
	}

	@Override
	public void onFrame(Frame f) {
		// 固定翼没有后掠角数据, 沿用一直以来的写法显示 0
		double[] now = { f.get(Var.ELEVATOR), f.get(Var.AILERON), f.get(Var.RUDDER),
				f.get(Var.WING_SWEEP, 0) * 100 };
		if (Arrays.equals(now, values))
			return;
		values = now;
		crossX = position(AILERON);
		crossY = position(ELEVATOR);
		repaint();
	}

	/** -100~100 对应方框的两边, 缺失时居中 */
	private int position(int axis) {
		return (100 + (int) values[axis]) * box / 200;
	}

	private String text(int axis) {
		return Double.isNaN(values[axis]) ? "-" : String.valueOf((int) values[axis]);
	}

	@Override
	protected void draw(Graphics2D g) {
		drawCross(g);
		int y = fontSize >> 1;
		int step = (int) (1.5 * fontSize);
		drawValue(g, y, ELEVATOR, Lang.vElevator);
		drawValue(g, y + step, AILERON, Lang.vAileron);
		drawValue(g, y + 2 * step, RUDDER, Lang.vRudder);
		drawValue(g, y + 3 * step, SWEEP, Lang.vVarioW);
		HudPainter.hBar(g, 0, box, box, fontSize >> 1, position(RUDDER), text(RUDDER), fontLabel);
	}

	private void drawValue(Graphics2D g, int y, int axis, String label) {
		HudPainter.reading(g, box, y, 9, text(axis), fontNum, label, fontLabel, "%", fontUnit);
	}

	private void drawCross(Graphics2D g) {
		int last = box - 1;
		g.setStroke(new BasicStroke(1));
		g.setColor(Application.colorShadeShape);
		g.drawLine(0, 0, 0, box);
		g.drawLine(0, 0, box, 0);
		g.drawLine(0, last, last, last);
		g.drawLine(last, 0, last, last);

		int arm = box / 30 / 2;
		g.setStroke(new BasicStroke(box / 60));
		g.drawLine(crossX - arm, crossY, crossX + arm, crossY);
		g.drawLine(crossX, crossY - arm, crossX, crossY + arm);
		g.setColor(Application.colorNum);
		g.drawLine(crossX - arm - 1, crossY - 1, crossX + arm - 1, crossY - 1);
		g.drawLine(crossX - 1, crossY - arm - 1, crossX - 1, crossY + arm - 1);
	}
}
