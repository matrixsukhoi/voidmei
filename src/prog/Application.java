package prog;

import prog.i18n.Lang;
import prog.util.DPIHelper;
import prog.util.ExceptionHelper;
import prog.util.HttpHelper;
import prog.util.Logger;

import java.awt.AWTException;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.Point;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.Toolkit;
import java.awt.TrayIcon;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.JEditorPane;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;

import ui.util.DialogService;
import com.alee.laf.optionpane.WebOptionPane;
import com.alee.global.StyleConstants;
import com.alee.laf.WebLookAndFeel;
import com.github.kwhat.jnativehook.GlobalScreen;

public class Application {
	public static final int DEFAULT_PORT = 8111;
	/** 打开详细日志: java -Dvoidmei.debug=true */
	public static final boolean debug = Boolean.getBoolean("voidmei.debug");

	/** 用于检查最新版本 */
	public static final String owner = "matrixsukhoi";
	public static final String repository = "voidmei";
	// 版本号由构建时注入: build.py jar 将 VOIDMEI_VERSION (CI 从 git tag 提取) 写入
	// MANIFEST 的 Implementation-Version, 此处运行时读取
	public static final String version = readVersion();
	public static String appName;

	public static String defaultNumfontName = "Roboto";
	public static String defaultFontName = "Microsoft YaHei UI";
	public static int defaultFontsize = 12;
	public static Font defaultFont;
	public static Font defaultFontBig;
	public static Font defaultFontSmall;
	private static Set<String> installedFonts;

	public static int voiceVolumn = 100;
	public static Object textAASetting = RenderingHints.VALUE_TEXT_ANTIALIAS_GASP;
	public static Object graphAASetting = RenderingHints.VALUE_ANTIALIAS_ON;

	public static final Color previewColor = new Color(0, 0, 0, 10);
	public static Color colorWarning = new Color(216, 33, 13, 100);
	public static Color colorShadeShape = new Color(0, 0, 0, 42);
	public static Color colorUnit = new Color(166, 166, 166, 220);
	public static Color colorLabel = new Color(27, 255, 128, 166);
	public static Color colorNum = new Color(27, 255, 128, 240);

	/** 游戏的主端口和备用端口 */
	public static SocketAddress requestDest;
	public static SocketAddress requestDestBkp;

	public static int screenWidth;
	public static int screenHeight;
	// DPI-aware logical screen dimensions (what Swing sees)
	public static int logicalWidth;
	public static int logicalHeight;
	// DPI scale factor (1.0 = 100%, 2.0 = 200%)
	public static double dpiScale = 1.0;
	/** 空鼠标指针 */
	public static final Cursor blankCursor = Toolkit.getDefaultToolkit().createCustomCursor(
			new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), new Point(0, 0), "blank cursor");

	public static Controller ctr;
	public static ExecutorService threadPool;
	// 防止快速重复点击任务栏图标导致多次创建Controller/Overlay
	private static final AtomicBoolean trayClickProcessing = new AtomicBoolean(false);

	public static void initSystemTray() {
		if (SystemTray.isSupported()) {
			SystemTray tray = SystemTray.getSystemTray();
			Image image = Toolkit.getDefaultToolkit().getImage("image/16x16.png");
			TrayIcon icon = new TrayIcon(image);
			// 悬浮提示携带版本号, 与主窗口标题格式一致; dev 构建显示 "VoidMei vdev"
			icon.setToolTip(appName + " v" + version);
			PopupMenu p = new PopupMenu("");
			MenuItem close = new MenuItem(Lang.close);
			MenuItem about = new MenuItem(Lang.about);
			close.setFont(defaultFont);
			about.setFont(defaultFont);
			p.setFont(defaultFont);
			close.addActionListener(new ActionListener() {

				public void actionPerformed(ActionEvent e) {
					tray.remove(icon);
					System.exit(0);
				}
			});
			about.addActionListener(new ActionListener() {

				public void actionPerformed(ActionEvent e) {
					// Controller.s
					// 托盘 about 三连弹: 带 fubuki 图标 (Toast 白卡片左侧)
					java.awt.Image aboutIcon = java.awt.Toolkit.getDefaultToolkit().createImage("image/fubuki.jpg");
					ui.util.Toast.show(Lang.aboutcontentsub2, 24000, aboutIcon);
					ui.util.Toast.show(Lang.aboutcontentsub1, 16000, aboutIcon);
					ui.util.Toast.show(Lang.aboutcontent, 8000, aboutIcon);

				}
			});
			p.add(about);
			p.add(close);
			icon.setPopupMenu(p);

			// left click
			icon.addMouseListener(new MouseAdapter() {
				@Override
				public void mouseClicked(MouseEvent e) {
					if (e.getButton() == MouseEvent.BUTTON1) {
						// 使用CAS操作防止快速重复点击导致多次创建Controller
						// compareAndSet: 如果当前值为false则设为true并返回true，否则返回false
						if (!trayClickProcessing.compareAndSet(false, true)) {
							Logger.info("Application", "Ignoring duplicate tray click");
							return;
						}
						try {
							Logger.info("Application", "--------------------------------------------------");
							Logger.info("Application", "ACTION: Tray Icon Clicked. Restoring MainForm...");
							Logger.info("Application", "--------------------------------------------------");
							ctr.stop();
							ctr = new Controller();
						} finally {
							// 无论成功或异常都重置标志，允许下一次点击
							trayClickProcessing.set(false);
						}
					}
				}
			});

			try {
				tray.add(icon);
			} catch (AWTException e1) {
				// 添加到系统托盘失败，记录警告
				ExceptionHelper.logAndContinue(e1, "系统托盘");
				Logger.warn("Application", Lang.failaddtoTray);
			}
		}
	}

	/** 注册 fonts/ 里的字体并列出系统全部字体。较慢, 只做一次 */
	private static Set<String> installedFonts() {
		if (installedFonts != null)
			return installedFonts;
		GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
		File[] bundled = new File("fonts").listFiles();
		if (bundled != null) {
			for (File file : bundled) {
				try {
					env.registerFont(Font.createFont(Font.TRUETYPE_FONT, file));
				} catch (IOException | FontFormatException e) {
					ExceptionHelper.logAndContinue(e, "字体 " + file.getName());
				}
			}
		}
		installedFonts = new HashSet<>(Arrays.asList(env.getAvailableFontFamilyNames()));
		return installedFonts;
	}

	/** 按当前字体名重建界面字体 */
	public static void initFont() {
		if (!installedFonts().contains(defaultFontName)) {
			Logger.warn("Application", "找不到字体 " + defaultFontName);
			defaultFontName = defaultFontName.equals("Microsoft YaHei UI") ? "宋体" : "Arial";
		}
		defaultFont = new Font(defaultFontName, Font.PLAIN, defaultFontsize);
		defaultFontBig = new Font(defaultFontName, Font.PLAIN, defaultFontsize + 2);
		defaultFontSmall = new Font(defaultFontName, Font.PLAIN, defaultFontsize - 2);
	}

	/** 游戏端口; 备用端口固定差 1111 (8111 -> 9222) */
	public static void setGamePort(int port) {
		requestDest = new InetSocketAddress(Lang.httpIp, port);
		requestDestBkp = new InetSocketAddress(Lang.httpIp, port + 1111);
	}

	public static void getScreenSize() {
		screenWidth = Toolkit.getDefaultToolkit().getScreenSize().width;
		screenHeight = Toolkit.getDefaultToolkit().getScreenSize().height;

		// Initialize DPI detection and set logical dimensions
		DPIHelper.init();
		dpiScale = DPIHelper.getScale();
		logicalWidth = DPIHelper.getLogicalScreenWidth();
		logicalHeight = DPIHelper.getLogicalScreenHeight();
	}

	public static void setUTF8() {
		if (!System.getProperty("file.encoding").equals("UTF-8")) {

			Logger.debug("Charset", "Default Charset=" + Charset.defaultCharset());
			Logger.debug("Charset", "file.encoding=" + System.getProperty("file.encoding"));
			Logger.debug("Charset", "Default Charset=" + Charset.defaultCharset());
			System.setProperty("file.encoding", "UTF-8");
			Field charset;
			try {
				charset = Charset.class.getDeclaredField("defaultCharset");

				charset.setAccessible(true);
				charset.set(null, null);
			} catch (NoSuchFieldException | SecurityException | IllegalArgumentException | IllegalAccessException e) {
				// 反射设置字符集失败，使用统一异常处理
				ExceptionHelper.logAndContinue(e, "字符集设置");
			}
		}
	}

	private static final String RELEASE_URL = "https://github.com/matrixsukhoi/voidmei/releases";

	/**
	 * Shows the version update dialog with a clickable hyperlink.
	 * Must be called on the EDT.
	 */
	private static void showUpdateDialog(String latestVersion) {
		String messageText = String.format(Lang.mUpdateAvailableContent, latestVersion, version);
		String html = "<html><body style='font-family: " + defaultFontName + "; font-size: " + defaultFontsize + "pt;'>"
				+ messageText
				+ "<br><a href=\"" + RELEASE_URL + "\">" + Lang.mUpdateAvailableLinkText + "</a>"
				+ "</body></html>";

		JEditorPane editorPane = new JEditorPane("text/html", html);
		editorPane.setEditable(false);
		editorPane.setOpaque(false);
		editorPane.addHyperlinkListener(e -> {
			if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
				try {
					Desktop.getDesktop().browse(new URI(RELEASE_URL));
				} catch (Exception ex) {
					Logger.warn("Update", "Failed to open browser: " + ex.getMessage());
				}
			}
		});

		DialogService.showMessageDialog(
			null,
			editorPane,
			Lang.mUpdateAvailableTitle,
			WebOptionPane.INFORMATION_MESSAGE
		);
	}

	/**
	 * 从 jar 的 MANIFEST 读取构建时注入的版本号 (Implementation-Version)。
	 * 本地未打 jar 直接运行 (java -cp bin) 时返回 "dev"。
	 */
	private static String readVersion() {
		try {
			String v = Application.class.getPackage().getImplementationVersion();
			return v != null ? v : "dev";
		} catch (Exception e) {
			return "dev";
		}
	}

	public static void checkUpdate() {
		// dev 版 (本地未打 jar) 无版本号可比, 跳过更新检查, 避免 Double.parseDouble 崩溃
		if ("dev".equals(version)) {
			return;
		}
		HttpHelper httpClient = new HttpHelper();
		try {
			/* 异步请求 */
			threadPool.submit(() -> {
				try {
					String res;
					res = httpClient
							.sendGetURL("https://api.github.com/repos/" + owner + "/" + repository + "/releases/latest");
					// debugPrint(res);
					/* 截取tag_name */
					int sidx = res.indexOf("tag_name");
					int eidx = res.indexOf(",", sidx);
					res = res.substring(sidx, eidx);
					/* 正则匹配版本号 */
					Pattern pt = Pattern.compile("[0-9].([0-9])*");
					Matcher m = pt.matcher(res);
					if (m.find()) {
						String latestVersion = m.group(0);
						Logger.info("Update", "Latest remote version: " + latestVersion);
						if (Double.parseDouble(version) < Double.parseDouble(latestVersion)) {
							SwingUtilities.invokeLater(() -> showUpdateDialog(latestVersion));
						}
					}
				} catch (Exception e) {
					// 修复: lambda 内异常(网络失败/解析失败)曾被丢弃的 Future 吞掉且无日志
					Logger.warn("Update", "检查更新失败: " + e);
				}
				return null;
			});

		} catch (Exception e) {
			// 检查更新失败，使用统一异常处理
			ExceptionHelper.logAndContinue(e, "检查更新");
		}

	}

	public static void silenceNativeHookLogger() {
		// 禁用 JNativeHook 的日志输出 (Disable JNativeHook logging)
		java.util.logging.Logger logger = java.util.logging.Logger.getLogger(GlobalScreen.class.getPackage().getName());
		logger.setLevel(java.util.logging.Level.OFF);
		logger.setUseParentHandlers(false);
	}

	public static void initGlobalFont(Font font) {
		javax.swing.plaf.FontUIResource fontResource = new javax.swing.plaf.FontUIResource(font);
		for (java.util.Enumeration<Object> keys = javax.swing.UIManager.getDefaults().keys(); keys.hasMoreElements();) {
			Object key = keys.nextElement();
			Object value = javax.swing.UIManager.get(key);
			if (value instanceof javax.swing.plaf.FontUIResource) {
				javax.swing.UIManager.put(key, fontResource);
			}
		}
	}

	public static void updateWebLafFonts() {
		WebLookAndFeel.globalControlFont = defaultFont;
		WebLookAndFeel.globalTooltipFont = defaultFont;
		WebLookAndFeel.globalAlertFont = defaultFont;
		WebLookAndFeel.globalMenuFont = defaultFont;
		WebLookAndFeel.globalAcceleratorFont = defaultFont;
		WebLookAndFeel.globalTitleFont = defaultFont;
		WebLookAndFeel.globalTextFont = defaultFont;

	}

	public static void initWebLaf() {
		initGlobalFont(defaultFont);
		WebLookAndFeel.install();

		StyleConstants.textRenderingHints = new RenderingHints(RenderingHints.KEY_TEXT_ANTIALIASING,
				RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

		updateWebLafFonts();

		WebLookAndFeel.setDecorateFrames(true);
		WebLookAndFeel.setDecorateAllWindows(true);

		WebLookAndFeel.setAllowLinuxTransparency(true);
	}

	public static void main(String[] args) {

		// set output stream
		setUTF8();

		// Initialize new Logger
		Logger.setMinLevel(debug ? Logger.Level.DEBUG : Logger.Level.INFO);

		Logger.info("Application", "Java version: " + System.getProperty("java.version"));
		if (System.getProperty("java.version").indexOf("1.8.0") == -1) {
			Logger.warn("App", "Non-Java 1.8 version detected, application might not work correctly");
		}

		Lang.initLang();
		silenceNativeHookLogger();

		setGamePort(DEFAULT_PORT);

		// 相关变量初始化
		appName = Lang.appName;
		defaultFontName = Lang.lanuageConfig.getValue("defaultFontName");
		defaultFontsize = Integer.parseInt(Lang.lanuageConfig.getValue("defaultFontSize"));

		// 线程池
		threadPool = Executors.newCachedThreadPool();

		initFont();
		getScreenSize();

		// System.setProperty("awt.useSystemAAFontSettings", "on");

		initSystemTray();

		SwingUtilities.invokeLater(new Runnable() {
			public void run() {
				// Install WebLaF as application L&F
				initWebLaf();
				ctr = new Controller(true);  // Initial launch - respect autoStartGameMode

				// Check for updates after Controller creation.
				// AlwaysOnTopCoordinator handles dialog/overlay z-order coordination,
				// so update dialogs will properly suspend any overlays that exist.
				checkUpdate();

				// FM 数据在线更新: 与程序更新检查并列(后台静默)。
				// 比的是 data 版本与 app 版本无关, dev 构建不跳过——本地可真链验证
				prog.fm.FMDataUpdater.getInstance().checkAndApplyAsync(false, null);

				if (System.getProperty("java.version").indexOf("1.8") == -1) {
					ui.util.Toast.show(
							String.format("Detected current Java version %s. Java 1.8 is needed.",
									System.getProperty("java.version")),
							3000,
							java.awt.Toolkit.getDefaultToolkit().createImage("image/fubuki.jpg"));
				}
			}
		});

	}

}
