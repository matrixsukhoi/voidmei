package ui.overlay;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

import javax.imageio.ImageIO;

import prog.Application;
import prog.util.Logger;
import ui.base.CanvasOverlay;
import ui.component.CrosshairGauge;

/** 独立准星。配置里的位置是窗口中心而不是左上角, 这样改大小时中心不动。 */
public class CrosshairOverlay extends CanvasOverlay {
	private static final long serialVersionUID = 1L;
	private static final String VECTOR = "软件渲染准星";

	private int size;
	private int pad;
	/** 没选贴图或贴图缺失时为 null, 改画矢量准星 */
	private BufferedImage texture;
	private String textureKey;

	public CrosshairOverlay() {
		super("准星");
	}

	@Override
	public void reinitConfig() {
		size = Math.max(1, (int) Math.round(Math.max(1, settings.getInt("crosshairSize", 113)) * Application.dpiScale));
		pad = Math.max(2, size / 30);
		loadTexture(settings.getString("crosshairName", VECTOR), size * 2);
		int window = size * 2 + pad * 2;
		setBounds(settings.getWindowX(window) - window / 2, settings.getWindowY(window) - window / 2, window, window);
		repaint();
	}

	@Override
	public void saveCurrentPosition() {
		settings.saveWindowPosition(getX() + getWidth() / 2.0, getY() + getHeight() / 2.0);
	}

	@Override
	protected void draw(Graphics2D g) {
		if (texture != null) {
			g.drawImage(texture, pad, pad, null);
			return;
		}
		// 奇数尺寸时向上取整, 交点才落在窗口正中
		int center = pad + (size + 1) / 2 + size / 2;
		CrosshairGauge.draw(g, center, center, size);
	}

	/** 按名称和尺寸缓存, 改其他设置时不重复读盘 */
	private void loadTexture(String name, int side) {
		name = name == null ? "" : name.trim();
		String key = name + "@" + side;
		if (key.equals(textureKey))
			return;
		textureKey = key;
		texture = null;
		File file = new File("image/gunsight/" + name + ".png");
		if (name.isEmpty() || VECTOR.equalsIgnoreCase(name) || !file.exists())
			return;
		try {
			BufferedImage raw = ImageIO.read(file);
			if (raw != null)
				texture = scale(raw, side);
		} catch (IOException e) {
			Logger.warn("Crosshair", "准星贴图读取失败: " + file + " " + e.getMessage());
		}
	}

	private static BufferedImage scale(BufferedImage raw, int side) {
		BufferedImage scaled = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = scaled.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(raw, 0, 0, side, side, null);
		g.dispose();
		return scaled;
	}
}
