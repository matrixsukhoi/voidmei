package ui.util;

import java.awt.FileDialog;
import java.awt.Window;
import java.io.File;
import java.util.Locale;

import javax.swing.JFileChooser;
import javax.swing.filechooser.FileNameExtensionFilter;

import prog.util.Logger;

/**
 * 文件选择框：Windows 下用 IFileDialog 弹 Vista+ 系统原生对话框。
 *
 * <p>JFileChooser/WebFileChooser 都是 Swing 自绘；AWT FileDialog 虽然原生，
 * 但走的是 comdlg32 旧模板（“保存在(I):”那种上世纪的样式）。要资源管理器同款
 * 必须调 IFileDialog，见 {@link WindowsNativeFileDialog}。非 Windows 或 JNA/COM
 * 不可用时回退 JFileChooser。
 */
public final class NativeFileDialog {

	private NativeFileDialog() {
	}

	/** 选择已有文件；取消返回 null。 */
	public static File open(Window owner, String title, File initialDir, String initialName,
			String filterDesc, String... extensions) {
		return choose(owner, title, FileDialog.LOAD, initialDir, initialName, filterDesc, extensions);
	}

	/** 选择保存路径；取消返回 null。 */
	public static File save(Window owner, String title, File initialDir, String initialName,
			String filterDesc, String... extensions) {
		return choose(owner, title, FileDialog.SAVE, initialDir, initialName, filterDesc, extensions);
	}

	private static File choose(Window owner, String title, int mode, File initialDir, String initialName,
			String filterDesc, String... extensions) {
		if (isWindows()) {
			try {
				return WindowsDialogHolder.choose(owner, title, mode, initialDir, initialName,
						filterDesc, extensions);
			} catch (Exception | LinkageError e) {
				Logger.error("NativeFileDialog", "Windows 原生文件框失败，回退 Swing", e);
			}
		}
		return chooseSwing(owner, title, mode, initialDir, initialName, filterDesc, extensions);
	}

	private static boolean isWindows() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	}

	private static File chooseSwing(Window owner, String title, int mode, File initialDir, String initialName,
			String filterDesc, String... extensions) {
		JFileChooser chooser = new JFileChooser(initialDir);
		chooser.setDialogTitle(title);
		if (initialName != null && !initialName.isEmpty()) {
			chooser.setSelectedFile(initialDir != null ? new File(initialDir, initialName) : new File(initialName));
		}
		if (extensions != null && extensions.length > 0)
			chooser.setFileFilter(new FileNameExtensionFilter(filterDesc, extensions));
		int result = mode == FileDialog.SAVE ? chooser.showSaveDialog(owner) : chooser.showOpenDialog(owner);
		return result == JFileChooser.APPROVE_OPTION ? chooser.getSelectedFile() : null;
	}

	/** 延迟到真正调用时才加载 JNA/COM 相关类，非 Windows 平台完全不碰。 */
	private static final class WindowsDialogHolder {
		static File choose(Window owner, String title, int mode, File initialDir, String initialName,
				String filterDesc, String... extensions) {
			return WindowsNativeFileDialog.choose(owner, title, mode, initialDir, initialName,
					filterDesc, extensions);
		}
	}
}
