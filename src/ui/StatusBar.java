package ui;

import java.awt.Color;
import java.awt.Font;
import java.io.FileNotFoundException;

import javax.swing.Icon;
import javax.swing.SwingConstants;

import com.alee.graphics.image.gif.GifIcon;
import com.alee.laf.label.WebLabel;
import com.alee.laf.rootpane.WebFrame;

import prog.AlwaysOnTopCoordinator;
import prog.Application;
import prog.config.ConfigurationService;
import prog.config.OverlaySettings;
import prog.frame.Phase;
import prog.i18n.Lang;
import prog.util.ExceptionHelper;

/** 连接状态提示。进入对局几秒后隐藏, 离局再出现。只在 EDT 上使用 */
public final class StatusBar {
	private static final int WIDTH = 250;
	private static final int HEIGHT = 80;
	private static final long LINGER_MS = 3000;

	private final OverlaySettings settings;
	private final boolean enabled;
	private WebFrame window;
	private WebLabel label;
	/** 进入对局的时刻, 0 = 不在局内 */
	private long enteredMs;

	public StatusBar(ConfigurationService config) {
		settings = config.getOverlaySettings("StatusBar");
		String on = config.getConfig("enableStatusBar");
		enabled = on.isEmpty() || Boolean.parseBoolean(on);
	}

	public void update(Phase phase, long nowMs) {
		if (!enabled)
			return;
		if (!phase.inSession())
			enteredMs = 0;
		else if (enteredMs == 0)
			enteredMs = nowMs;

		boolean visible = enteredMs == 0 || nowMs - enteredMs < LINGER_MS;
		if (visible && window == null)
			open();
		if (window == null)
			return;
		if (visible) {
			label.setText(phase == Phase.OFFLINE ? Lang.sWait : phase == Phase.WAITING ? Lang.sEnter : Lang.sCheck);
			// 动图要靠重绘才会动
			label.repaint();
		}
		if (window.isVisible() != visible)
			window.setVisible(visible);
	}

	public void close() {
		if (window == null)
			return;
		AlwaysOnTopCoordinator.getInstance().unregisterOverlay(window);
		window.dispose();
		window = null;
	}

	private void open() {
		window = new WebFrame();
		window.setTitle(Lang.sTitle);
		WebLafSettings.setWindowOpaque(window);
		window.setBounds(settings.getWindowX(WIDTH), settings.getWindowY(HEIGHT), WIDTH, HEIGHT);

		String fontName = settings.getString("flightInfoFontC", "");
		label = new WebLabel("", spinner());
		label.setHorizontalAlignment(SwingConstants.CENTER);
		label.setDrawShade(true);
		label.setForeground(new Color(245, 248, 250, 240));
		label.setShadeColor(Application.colorShadeShape);
		label.setFont(fontName.isEmpty() ? Application.defaultFont : new Font(fontName, Font.PLAIN, 14));
		label.setIconTextGap(3);
		window.add(label);
	}

	private static Icon spinner() {
		try {
			return new GifIcon("image/facebook.gif");
		} catch (FileNotFoundException e) {
			ExceptionHelper.logAndContinue(e, "状态栏图标");
			return null;
		}
	}
}
