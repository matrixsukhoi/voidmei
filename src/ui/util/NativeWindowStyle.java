package ui.util;

import java.awt.Window;
import java.util.Locale;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;

import prog.util.Logger;

/**
 * Windows 顶层窗口扩展样式工具（JNA）。
 *
 * <p>AWT 的 {@code setFocusableWindowState(false)} 只保证不抢焦点，窗口矩形仍会吃掉
 * 鼠标命中：HUD 下面的游戏收不到点击。游戏态 overlay 需要 {@code WS_EX_TRANSPARENT}
 * 才能把点击真正交给下层窗口。预览态 overlay 必须保持拖拽/交互，不要对它们开启穿透。
 */
public final class NativeWindowStyle {

    /** GWL_EXSTYLE 在 64 位上仍是 32 位值，用非 Ptr 版本即可。 */
    private static final int GWL_EXSTYLE = -20;
    private static final boolean IS_WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private NativeWindowStyle() {
    }

    /**
     * 设置或取消整窗鼠标穿透。
     *
     * <p>窗口尚未显示（无 HWND）时静默跳过；扩展样式跟随窗口句柄保留，
     * 隐藏后再显示不需要重设。非 Windows 平台 no-op。
     */
    public static void setClickThrough(Window window, boolean enabled) {
        if (!IS_WINDOWS || window == null || !window.isDisplayable())
            return;
        try {
            Pointer peer = Native.getWindowPointer(window);
            if (peer == null)
                return;
            WinDef.HWND hwnd = new WinDef.HWND(peer);
            int exStyle = User32.INSTANCE.GetWindowLong(hwnd, GWL_EXSTYLE);
            int wanted = enabled
                    ? exStyle | WinUser.WS_EX_TRANSPARENT
                    : exStyle & ~WinUser.WS_EX_TRANSPARENT;
            if (wanted == exStyle)
                return;
            // 命中测试按需读取扩展样式，不需要 SetWindowPos/重算边框
            User32.INSTANCE.SetWindowLong(hwnd, GWL_EXSTYLE, wanted);
            Logger.info("NativeWindowStyle",
                    (enabled ? "启用" : "取消") + "鼠标穿透: " + window.getClass().getSimpleName());
        } catch (Throwable t) {
            // JNA 链接失败/窗口销毁竞态不应影响 HUD 主流程
            Logger.warn("NativeWindowStyle", "设置鼠标穿透失败: " + t);
        }
    }
}
