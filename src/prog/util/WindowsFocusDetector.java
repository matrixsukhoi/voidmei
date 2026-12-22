package prog.util;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;

/** 判断前台窗口是否属于 War Thunder。拿不准时一律当作是, 不误藏 HUD。只在 EDT 上使用。 */
public final class WindowsFocusDetector {
	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("win");
	/** 查进程名所需的最小权限 */
	private static final int PROCESS_QUERY_LIMITED_INFORMATION = 0x1000;
	private static final int MAX_PATH = 260;

	/** 前台程序不常变, 记住上一个就不用每次打开进程查名字 */
	private static int cachedPid;
	private static boolean cachedIsGame;

	private WindowsFocusDetector() {
	}

	public static boolean isWarThunderFocused() {
		if (!WINDOWS)
			return true;
		try {
			WinDef.HWND hwnd = User32.INSTANCE.GetForegroundWindow();
			if (hwnd == null)
				return true;
			IntByReference pidRef = new IntByReference();
			User32.INSTANCE.GetWindowThreadProcessId(hwnd, pidRef);
			int pid = pidRef.getValue();
			// 0 和 4 是系统进程, 说明正处在窗口切换的间隙
			if (pid == 0 || pid == 4)
				return true;
			if (pid == cachedPid)
				return cachedIsGame;
			String name = processName(pid);
			if (name == null)
				return true;
			cachedPid = pid;
			cachedIsGame = "aces.exe".equalsIgnoreCase(name);
			return cachedIsGame;
		} catch (RuntimeException | LinkageError e) {
			return true;
		}
	}

	/** 没有权限等原因取不到时返回 null */
	private static String processName(int pid) {
		WinNT.HANDLE process = Kernel32.INSTANCE.OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid);
		if (process == null)
			return null;
		try {
			char[] buffer = new char[MAX_PATH];
			IntByReference size = new IntByReference(buffer.length);
			if (!Kernel32.INSTANCE.QueryFullProcessImageName(process, 0, buffer, size))
				return null;
			String path = new String(buffer, 0, size.getValue());
			return path.substring(path.lastIndexOf('\\') + 1);
		} finally {
			Kernel32.INSTANCE.CloseHandle(process);
		}
	}
}
