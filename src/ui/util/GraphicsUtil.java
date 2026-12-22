package ui.util;

import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import prog.Application;

/** 自绘面板共用的绘图小工具 */
public final class GraphicsUtil {
	private static final Graphics2D OFF_SCREEN = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();

	private GraphicsUtil() {
	}

	/** 用户的抗锯齿设置, 加上偏向速度的混色选项 */
	public static void configureOverlayRendering(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, Application.graphAASetting);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, Application.textAASetting);
		g.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_SPEED);
		g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_SPEED);
	}

	/** 端点不外延的画笔。默认画笔会在两端各多画半个线宽, 需要与边界对齐时用这个 */
	public static BasicStroke createPreciseStroke(float width) {
		return new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER);
	}

	/** 排版时量文字用; 那时还没有真正的画布 */
	public static FontMetrics metrics(Font font) {
		return OFF_SCREEN.getFontMetrics(font);
	}
}
