import javax.swing.SwingUtilities;

import com.alee.laf.WebLookAndFeel;

import prog.OverlayManager;
import prog.config.ConfigProvider;
import prog.frame.Frame;
import prog.frame.Phase;
import ui.base.DraggableOverlay;

/** 切焦和热键之后, 窗口可见性必须与当前状态一致。用假窗口, 不会真的弹出来 */
public class TestOverlayVisibility {
	private static final String KEY = "panel";

	static class FakeOverlay extends DraggableOverlay {
		private static final long serialVersionUID = 1L;
		boolean shown;
		int switches;

		FakeOverlay() {
			super("fake");
		}

		@Override
		protected void build() {
		}

		@Override
		public void reinitConfig() {
		}

		@Override
		public boolean isVisible() {
			return shown;
		}

		@Override
		public void setVisible(boolean visible) {
			shown = visible;
			switches++;
		}
	}

	public static void main(String[] args) throws Exception {
		SwingUtilities.invokeAndWait(() -> {
			WebLookAndFeel.install();
			run();
		});
		System.out.println("Overlay visibility tests passed.");
		System.exit(0);
	}

	private static void run() {
		ConfigProvider config = new ConfigProvider() {
			public String getConfig(String key) {
				return "true";
			}

			public void setConfig(String key, String value) {
			}

			public boolean isFieldDisabled(String key) {
				return false;
			}
		};
		FakeOverlay window = new FakeOverlay();
		OverlayManager overlays = new OverlayManager(config);
		overlays.add(KEY, null, () -> window);

		overlays.tick(flying(), true);
		check(window.shown, "进入对局后应显示");
		for (int i = 0; i < 5; i++) {
			overlays.tick(flying(), false);
			check(!window.shown, "失焦应隐藏");
			overlays.tick(flying(), true);
			check(window.shown, "切回游戏应恢复显示");
		}

		int switches = window.switches;
		for (int i = 0; i < 10; i++)
			overlays.tick(flying(), true);
		check(window.switches == switches, "状态没变不应重复 setVisible");

		overlays.toggle(KEY);
		overlays.tick(flying(), true);
		check(!window.shown, "热键应隐藏");
		overlays.tick(flying(), false);
		overlays.tick(flying(), true);
		check(!window.shown, "用户隐藏的窗口不应因切焦又出现");

		overlays.tick(new Frame.Builder().build(), true);
		check(overlays.get(KEY) == null, "离开对局应关闭");
	}

	private static Frame flying() {
		Frame.Builder b = new Frame.Builder();
		b.phase = Phase.FLYING;
		return b.build();
	}

	private static void check(boolean ok, String message) {
		if (!ok)
			throw new AssertionError(message);
	}
}
