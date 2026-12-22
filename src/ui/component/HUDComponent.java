package ui.component;

import java.awt.Dimension;
import java.awt.Graphics2D;

import prog.frame.Frame;

/** MiniHUD 画布上的一个原子组件 */
public abstract class HUDComponent {
	private boolean visible = true;

	public abstract Dimension getPreferredSize();

	public abstract void draw(Graphics2D g, int x, int y);

	/** 游戏中每轮新数据调一次; 预览时只在搭建时喂一份演示数据 */
	public void onFrame(Frame f) {
	}

	public boolean isVisible() {
		return visible;
	}

	public void setVisible(boolean visible) {
		this.visible = visible;
	}
}
