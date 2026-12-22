package ui.base;

import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import com.alee.laf.rootpane.WebFrame;

import prog.AlwaysOnTopCoordinator;
import prog.Application;
import prog.config.ConfigProvider;
import prog.config.OverlaySettings;
import prog.fm.FMHandle;
import prog.frame.Frame;
import prog.util.Logger;
import ui.WebLafSettings;

/**
 * overlay 窗口的公共部分: 透明、置顶、不抢焦点, 预览时可拖动。
 * 只在 EDT 上使用。何时打开、何时可见由 {@link prog.OverlayManager} 决定, 子类不要自己 setVisible。
 */
public abstract class DraggableOverlay extends WebFrame {
	private static final long serialVersionUID = 1L;
	private static final int EDGE_WIDTH = 10;
	/** 100% 缩放、用户没调字号时的数字字号 */
	private static final int BASE_FONT_SIZE = 24;

	protected ConfigProvider config;
	protected OverlaySettings settings;
	/** 设置界面里的预览: 没有游戏数据, 只显示演示值 */
	protected boolean preview;

	protected DraggableOverlay(String title) {
		super();
		setTitle(title);
	}

	public final void open(ConfigProvider config, OverlaySettings settings, boolean preview) {
		this.config = config;
		this.settings = settings;
		this.preview = preview;
		WebLafSettings.setWindowOpaque(this);
		setShadeWidth(0);
		build();
		reinitConfig();
		if (preview)
			enablePreview();
	}

	/** 搭好窗口内容, 只调一次 */
	protected abstract void build();

	/** 按当前配置重算字体、尺寸和位置 */
	public abstract void reinitConfig();

	/** 游戏中每轮新数据调一次 */
	public void onFrame(Frame f) {
	}

	/** 预览打开或刷新后调一次, 给需要展示 FM 的面板用 */
	public void onPreview(FMHandle fm) {
	}

	protected void enablePreview() {
		showPreviewBackground();
		MouseAdapter drag = new MouseAdapter() {
			private MouseEvent start;

			@Override
			public void mousePressed(MouseEvent e) {
				start = e;
			}

			@Override
			public void mouseDragged(MouseEvent e) {
				if (start != null)
					setLocation(e.getXOnScreen() - start.getX(), e.getYOnScreen() - start.getY());
			}

			@Override
			public void mouseReleased(MouseEvent e) {
				start = null;
				saveCurrentPosition();
			}
		};
		addMouseListener(drag);
		addMouseMotionListener(drag);
	}

	protected final void showPreviewBackground() {
		getWebRootPaneUI().setMiddleBg(Application.previewColor);
		getWebRootPaneUI().setTopBg(Application.previewColor);
		setCursor(null);
	}

	public void saveCurrentPosition() {
		settings.saveWindowPosition(getX(), getY());
	}

	/** 开关玻璃边框, 返回边框宽度 */
	protected final int showEdge(String configKey) {
		int width = settings.getBool(configKey, false) ? EDGE_WIDTH : 0;
		setShadeWidth(width);
		return width;
	}

	/** 按用户字号和系统缩放算出的数字字号 */
	protected final int scaledFontSize() {
		return (int) Math.round((BASE_FONT_SIZE + settings.getFontSizeAdd()) * Application.dpiScale);
	}

	/** 名称、单位用的半号字 */
	protected static Font half(String name, int style, int fontSize) {
		return new Font(name, style, Math.round(fontSize / 2.0f));
	}

	@Override
	public void dispose() {
		// 不注销的话, 对话框关闭时会给已销毁的窗口恢复置顶
		AlwaysOnTopCoordinator.getInstance().unregisterOverlay(this);
		Logger.info("Overlay", "关闭 " + getTitle());
		super.dispose();
	}
}
