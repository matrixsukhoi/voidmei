package ui.renderer;

import java.awt.Font;
import java.awt.Toolkit;

import prog.config.ConfigProvider;
import prog.config.OverlaySettings;
import prog.util.PropertyBinder;

/** 数据面板的字体与行列尺寸 */
public final class RenderContext {
	private static final int BASE_FONT_SIZE = 24;
	private static final int DEFAULT_COLUMNS = 3;

	public final Font numFont;
	public final Font labelFont;
	public final Font unitFont;
	public final int fontSize;
	public final int columnNum;
	public final int numHeight;

	private RenderContext(String numFontName, String labelFontName, int fontSize, int columnNum) {
		this.fontSize = fontSize;
		this.columnNum = columnNum;
		int half = Math.round(fontSize / 2.0f);
		numFont = new Font(numFontName, Font.BOLD, fontSize);
		labelFont = new Font(labelFontName, Font.BOLD, half);
		unitFont = new Font(numFontName, Font.PLAIN, half);
		// 窗口显示前 Component.getFontMetrics 不准
		numHeight = Toolkit.getDefaultToolkit().getFontMetrics(numFont).getHeight();
	}

	public static RenderContext of(OverlaySettings settings, ConfigProvider config, String numFontKey,
			String labelFontKey, String columnKey) {
		return new RenderContext(fontName(settings, numFontKey, settings.getNumFontName()),
				fontName(settings, labelFontKey, settings.getFontName()),
				BASE_FONT_SIZE + settings.getFontSizeAdd(), columns(config, columnKey));
	}

	/**
	 * 先看面板自己的同名属性, 再看面板里的配置行, 都没有才用通用字体 (issue #60)。
	 * 顺序不能换: 设置页写的是属性, 同名配置行会被别的面板的改动覆盖。
	 */
	private static String fontName(OverlaySettings settings, String key, String fallback) {
		String value = settings.getGroupConfig() == null ? null
				: PropertyBinder.getString(settings.getGroupConfig(), key, null);
		if (value == null || value.isEmpty())
			value = settings.getString(key, null);
		return value == null || value.isEmpty() ? fallback : value;
	}

	private static int columns(ConfigProvider config, String key) {
		try {
			return Integer.parseInt(config.getConfig(key));
		} catch (NumberFormatException e) {
			return DEFAULT_COLUMNS;
		}
	}

	public int getTotalWidth() {
		return (fontSize >> 1) + (int) ((columnNum + 0.5) * 5f * fontSize);
	}

	public int getTotalHeight(int fieldCount) {
		int rows = (fieldCount + columnNum - 1) / columnNum;
		return numHeight * (rows + 2);
	}
}
