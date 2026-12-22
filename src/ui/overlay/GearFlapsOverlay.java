package ui.overlay;

import java.awt.Font;
import java.awt.Graphics2D;

import prog.Application;
import prog.frame.Frame;
import prog.frame.Var;
import prog.i18n.Lang;
import ui.util.HudPainter;
import ui.base.CanvasOverlay;

/** 起落襟翼: 襟翼竖条, 旁边写起落架和减速板的状态 */
public class GearFlapsOverlay extends CanvasOverlay {
	private static final long serialVersionUID = 1L;

	private int fontSize;
	private Font fontNum;
	private Font fontLabel;

	/** 没有襟翼的机型不画竖条 */
	private boolean hasFlaps;
	/** 缺失是 NaN */
	private double flaps;
	private String status;
	private boolean warn;

	public GearFlapsOverlay() {
		super("起落襟翼");
	}

	@Override
	public void reinitConfig() {
		fontSize = scaledFontSize();
		fontNum = new Font(settings.getNumFontName(), Font.BOLD, fontSize);
		fontLabel = half(settings.getFontName(), Font.BOLD, fontSize);
		set(true, 50, "", false);
		int edge = showEdge("enablegearAndFlapsEdge");
		place(6 * fontSize + 2 * edge, 5 * fontSize + 2 * edge);
	}

	@Override
	public void onFrame(Frame f) {
		double gear = f.get(Var.GEAR, 0);
		boolean moving = gear != 0 && gear != 100;
		String text = gear == 0 ? "" : moving ? Lang.gGearDown : Lang.gGear;
		boolean brake = f.get(Var.AIRBRAKE) > 0;
		set(f.is(Var.HAS_FLAPS), f.get(Var.FLAPS), brake ? text + " " + Lang.gBrake : text, moving || brake);
	}

	private void set(boolean hasFlaps, double flaps, String status, boolean warn) {
		if (hasFlaps != this.hasFlaps || Double.compare(flaps, this.flaps) != 0 || warn != this.warn || !status.equals(this.status))
			repaint();
		this.hasFlaps = hasFlaps;
		this.flaps = flaps;
		this.status = status;
		this.warn = warn;
	}

	@Override
	protected void draw(Graphics2D g) {
		int barWidth = fontSize >> 1;
		int barHeight = 4 * fontSize;
		if (hasFlaps)
			HudPainter.vBar(g, 0, (fontSize >> 1) + barHeight, barWidth, barHeight, (int) flaps * barHeight / 100,
					String.format("F%3s", Double.isNaN(flaps) ? "-" : String.valueOf((int) flaps)), fontLabel);
		g.setColor(warn ? Application.colorWarning : Application.colorNum);
		g.setFont(fontLabel);
		g.drawString(status, 2 * fontSize, fontSize);
	}
}
