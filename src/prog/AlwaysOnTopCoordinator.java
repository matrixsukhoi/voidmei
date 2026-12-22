package prog;

import java.awt.Window;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import ui.replica.ReplicaBuilder;

/**
 * 让对话框不被 HUD 盖住: 有对话框时所有 overlay 取消置顶, 最后一个关闭后恢复。
 * 对话框期间新开的 overlay 也会等到那时才置顶。
 */
public final class AlwaysOnTopCoordinator {
	private static final AlwaysOnTopCoordinator INSTANCE = new AlwaysOnTopCoordinator();

	private final List<Window> overlays = new ArrayList<>();
	private int dialogs;

	private AlwaysOnTopCoordinator() {
	}

	public static AlwaysOnTopCoordinator getInstance() {
		return INSTANCE;
	}

	/** 窗口销毁时必须注销 */
	public synchronized void registerOverlay(Window window) {
		if (overlays.contains(window))
			return;
		overlays.add(window);
		if (dialogs == 0)
			setOnTop(window, true);
	}

	public synchronized void unregisterOverlay(Window window) {
		overlays.remove(window);
	}

	public synchronized void dialogWillShow() {
		dialogs++;
		ReplicaBuilder.disposeAllPopovers();
		for (Window w : overlays)
			setOnTop(w, false);
	}

	public synchronized void dialogDidDismiss() {
		dialogs = Math.max(0, dialogs - 1);
		if (dialogs == 0)
			for (Window w : overlays)
				setOnTop(w, true);
	}

	private static void setOnTop(Window window, boolean onTop) {
		if (SwingUtilities.isEventDispatchThread())
			window.setAlwaysOnTop(onTop);
		else
			SwingUtilities.invokeLater(() -> window.setAlwaysOnTop(onTop));
	}
}
