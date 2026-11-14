package ui.util;

import java.awt.FileDialog;
import java.awt.Window;
import java.io.File;

import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.COM.COMUtils;
import com.sun.jna.platform.win32.Guid;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.W32APIOptions;

/**
 * Windows Vista+ 原生文件对话框（IFileOpenDialog / IFileSaveDialog）。
 *
 * <p>AWT FileDialog 走的是 comdlg32 旧模板，外观还是上世纪的样式；
 * IFileDialog 才是资源管理器同款。JDK 8 标准版没有 Common Item Dialog
 * 开关，这里通过 JNA 直接调 COM 接口。仅在 Windows 分支加载。
 */
final class WindowsNativeFileDialog {

	// IFileDialog 的 vtable 下标：IUnknown 0-2，IModalWindow.Show=3，之后按声明顺序
	private static final int VT_SHOW = 3;
	private static final int VT_SET_FILE_TYPES = 4;
	private static final int VT_SET_OPTIONS = 9;
	private static final int VT_SET_FOLDER = 12;
	private static final int VT_SET_FILE_NAME = 15;
	private static final int VT_SET_TITLE = 17;
	private static final int VT_GET_RESULT = 20;
	private static final int VT_SET_DEFAULT_EXTENSION = 22;
	private static final int VT_RELEASE = 2;

	private static final int CLSCTX_INPROC_SERVER = 0x1;
	private static final int COINIT_APARTMENTTHREADED = 0x2;

	private static final int FOS_OVERWRITEPROMPT = 0x2;
	private static final int FOS_NOCHANGEDIR = 0x8;
	private static final int FOS_FORCEFILESYSTEM = 0x40;
	private static final int FOS_PATHMUSTEXIST = 0x800;
	private static final int FOS_FILEMUSTEXIST = 0x1000;

	// SIGDN_FILESYSPATH = 0x80058000，作为 32 位 DWORD 传入
	private static final int SIGDN_FILESYSPATH = 0x80058000;
	private static final int HR_CANCELLED = 0x800704C7;

	private static final String CLSID_FILE_OPEN = "{DC1C5A9C-E88A-4dde-A5A1-60F82A20AEF7}";
	private static final String IID_FILE_OPEN = "{d57c7288-d4ad-4768-be02-9d969532d960}";
	private static final String CLSID_FILE_SAVE = "{C0B4E2F3-BA21-4773-8DBA-335EC946EB8B}";
	private static final String IID_FILE_SAVE = "{84bccd23-5fde-4cdb-aea4-af64b83d78ab}";
	private static final String IID_SHELL_ITEM = "{43826d1e-e718-42ee-bc55-a1e261c37bfe}";

	private WindowsNativeFileDialog() {
	}

	/** 返回用户选择的文件；取消返回 null。COM 失败抛异常，由调用方决定回退。 */
	static File choose(Window owner, String title, int mode, File initialDir, String initialName,
			String filterDesc, String... extensions) {
		boolean comInitialized = initCom();
		try {
			return show(owner, title, mode, initialDir, initialName, filterDesc, extensions);
		} finally {
			if (comInitialized)
				Ole32.INSTANCE.CoUninitialize();
		}
	}

	private static boolean initCom() {
		WinNT.HRESULT hr = Ole32.INSTANCE.CoInitializeEx(null, COINIT_APARTMENTTHREADED);
		// S_OK/S_FALSE 都需要配一次 CoUninitialize；RPC_E_CHANGED_MODE 说明线程
		// 已经以别的套间初始化过，继续用但不配对释放
		if (COMUtils.SUCCEEDED(hr))
			return true;
		if (hr.intValue() == 0x80010106)
			return false;
		throw new IllegalStateException("CoInitializeEx failed: 0x"
				+ Integer.toHexString(hr.intValue()));
	}

	private static File show(Window owner, String title, int mode, File initialDir, String initialName,
			String filterDesc, String... extensions) {
		boolean save = mode == FileDialog.SAVE;
		PointerByReference pp = new PointerByReference();
		WinNT.HRESULT hr = Ole32.INSTANCE.CoCreateInstance(
				new Guid.GUID(save ? CLSID_FILE_SAVE : CLSID_FILE_OPEN), null, CLSCTX_INPROC_SERVER,
				new Guid.GUID(save ? IID_FILE_SAVE : IID_FILE_OPEN), pp);
		if (COMUtils.FAILED(hr) || pp.getValue() == null)
			throw new IllegalStateException("CoCreateInstance failed: 0x"
					+ Integer.toHexString(hr.intValue()));

		Pointer dialog = pp.getValue();
		try {
			int options = FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST;
			if (save)
				options |= FOS_OVERWRITEPROMPT | FOS_NOCHANGEDIR;
			else
				options |= FOS_FILEMUSTEXIST;
			callHr(dialog, VT_SET_OPTIONS, options);
			callHr(dialog, VT_SET_TITLE, new WString(title));
			if (initialName != null && !initialName.isEmpty())
				callHr(dialog, VT_SET_FILE_NAME, new WString(initialName));
			if (save && extensions != null && extensions.length > 0)
				callHr(dialog, VT_SET_DEFAULT_EXTENSION, new WString(extensions[0]));
			setFileTypes(dialog, filterDesc, extensions);
			setFolder(dialog, initialDir);

			hr = callHr(dialog, VT_SHOW, hwnd(owner));
			if (COMUtils.FAILED(hr)) {
				if (hr.intValue() == HR_CANCELLED)
					return null;
				throw new IllegalStateException("IFileDialog.Show failed: 0x"
						+ Integer.toHexString(hr.intValue()));
			}
			return readResult(dialog);
		} finally {
			release(dialog);
		}
	}

	private static void setFileTypes(Pointer dialog, String filterDesc, String... extensions) {
		if (extensions == null || extensions.length == 0)
			return;
		StringBuilder spec = new StringBuilder();
		for (String ext : extensions) {
			if (spec.length() > 0)
				spec.append(';');
			spec.append("*.").append(ext);
		}
		String desc = filterDesc == null || filterDesc.isEmpty() ? spec.toString() : filterDesc;
		// 单个结构体按引用传给 COMDLG_FILTERSPEC*；JNA 的 Structure[] 必需连续内存，
		// 这里不拼数组，避免 “bad backing address”
		FilterSpec filter = new FilterSpec(desc, spec.toString());
		filter.write();
		callHr(dialog, VT_SET_FILE_TYPES, 1, filter);
	}

	private static void setFolder(Pointer dialog, File dir) {
		if (dir == null || !dir.isDirectory())
			return;
		PointerByReference pp = new PointerByReference();
		WinNT.HRESULT hr = Shell32Ex.INSTANCE.SHCreateItemFromParsingName(
				new WString(dir.getAbsolutePath()), null, new Guid.GUID(IID_SHELL_ITEM), pp);
		if (COMUtils.FAILED(hr) || pp.getValue() == null)
			return;
		try {
			callHr(dialog, VT_SET_FOLDER, pp.getValue());
		} finally {
			release(pp.getValue());
		}
	}

	private static File readResult(Pointer dialog) {
		PointerByReference pp = new PointerByReference();
		if (COMUtils.FAILED(callHr(dialog, VT_GET_RESULT, pp)) || pp.getValue() == null)
			return null;
		Pointer item = pp.getValue();
		try {
			PointerByReference nameRef = new PointerByReference();
			if (COMUtils.FAILED(callHr(item, 5 /* IShellItem.GetDisplayName */, SIGDN_FILESYSPATH,
					nameRef)) || nameRef.getValue() == null)
				return null;
			Pointer p = nameRef.getValue();
			try {
				return new File(p.getWideString(0));
			} finally {
				Ole32.INSTANCE.CoTaskMemFree(p);
			}
		} finally {
			release(item);
		}
	}

	private static WinDef.HWND hwnd(Window owner) {
		if (owner == null || !owner.isDisplayable())
			return null;
		try {
			return new WinDef.HWND(Native.getWindowPointer(owner));
		} catch (Throwable ignored) {
			return null;
		}
	}

	/**
	 * 调用 COM vtable 方法。x86 下 COM 是 stdcall，必须用 ALT_CONVENTION；
	 * x64 只有一种调用约定，该标志无影响。
	 */
	private static Object invoke(Pointer self, int index, Class<?> returnType, Object... args) {
		Pointer vtable = self.getPointer(0);
		Pointer fn = vtable.getPointer((long) index * Native.POINTER_SIZE);
		Function func = Function.getFunction(fn, Function.ALT_CONVENTION);
		Object[] all = new Object[args.length + 1];
		all[0] = self;
		System.arraycopy(args, 0, all, 1, args.length);
		return func.invoke(returnType, all);
	}

	private static WinNT.HRESULT callHr(Pointer self, int index, Object... args) {
		return (WinNT.HRESULT) invoke(self, index, WinNT.HRESULT.class, args);
	}

	private static void release(Pointer self) {
		if (self == null)
			return;
		Pointer vtable = self.getPointer(0);
		Pointer fn = vtable.getPointer((long) VT_RELEASE * Native.POINTER_SIZE);
		Function.getFunction(fn, Function.ALT_CONVENTION).invokeInt(new Object[] { self });
	}

	@Structure.FieldOrder({ "pszName", "pszSpec" })
	public static class FilterSpec extends Structure {
		public WString pszName;
		public WString pszSpec;

		public FilterSpec() {
		}

		public FilterSpec(String name, String spec) {
			pszName = new WString(name);
			pszSpec = new WString(spec);
		}
	}

	private interface Shell32Ex extends Library {
		Shell32Ex INSTANCE = Native.load("shell32", Shell32Ex.class, W32APIOptions.DEFAULT_OPTIONS);

		WinNT.HRESULT SHCreateItemFromParsingName(WString pszPath, Pointer pbc, Guid.GUID riid,
				PointerByReference ppv);
	}
}
