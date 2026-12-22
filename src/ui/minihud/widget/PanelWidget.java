package ui.minihud.widget;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;

import prog.util.ColorHelper;
import ui.component.HUDComponent;
import ui.minihud.MiniHudProps;
import ui.minihud.WidgetBuildContext;

/** 背景板: 一块圆角矩形 */
public final class PanelWidget extends HUDComponent {
	private final int width;
	private final int height;
	private final int radius;
	private final Color color;

	public PanelWidget(WidgetBuildContext c) {
		width = Math.max(1, pixels(c, MiniHudProps.WIDTH_UNITS, 6.0));
		height = Math.max(1, pixels(c, MiniHudProps.HEIGHT_UNITS, 3.0));
		radius = Math.max(0, pixels(c, MiniHudProps.RADIUS_UNITS, 0.25));
		color = ColorHelper.parseColor(c.widget.get(MiniHudProps.PANEL_COLOR, "#00000000"), new Color(0, 0, 0, 0));
	}

	private static int pixels(WidgetBuildContext c, String key, double fallback) {
		return (int) Math.round(c.widget.getDouble(key, fallback) * c.ctx.hudFontSize);
	}

	@Override
	public Dimension getPreferredSize() {
		return new Dimension(width, height);
	}

	@Override
	public void draw(Graphics2D g, int x, int y) {
		g.setColor(color);
		g.fillRoundRect(x, y, width, height, radius, radius);
	}
}
