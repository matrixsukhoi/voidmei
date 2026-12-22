package ui.base;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;

import com.alee.laf.panel.WebPanel;

import ui.util.GraphicsUtil;

/** 整个窗口就是一块自绘画布的面板 */
public abstract class CanvasOverlay extends DraggableOverlay {
	private static final long serialVersionUID = 1L;

	protected WebPanel canvas;

	protected CanvasOverlay(String title) {
		super(title);
	}

	@Override
	protected void build() {
		canvas = new WebPanel() {
			private static final long serialVersionUID = 1L;

			@Override
			public void paintComponent(Graphics g) {
				Graphics2D g2d = (Graphics2D) g;
				g2d.setPaintMode();
				GraphicsUtil.configureOverlayRendering(g2d);
				draw(g2d);
			}
		};
		canvas.setOpaque(false);
		canvas.setWebColoredBackground(false);
		canvas.setBackground(new Color(0, 0, 0, 0));
		add(canvas);
	}

	protected abstract void draw(Graphics2D g);

	/** 按尺寸和用户保存的位置摆放窗口 */
	protected final void place(int width, int height) {
		setBounds(settings.getWindowX(width), settings.getWindowY(height), width, height);
		repaint();
	}
}
