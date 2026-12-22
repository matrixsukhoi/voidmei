package ui.minihud;

import prog.config.HUDSettings;
import prog.config.MiniHudFieldCatalog;
import ui.overlay.MinimalHUDContext;

/** 搭建一个组件需要的全部输入。ctx 已按组件自己的缩放换算过。 */
public final class WidgetBuildContext {
	public final MinimalHUDContext ctx;
	public final HUDSettings settings;
	public final MiniHudWidget widget;
	public final boolean preview;
	public final MiniHudFieldCatalog catalog;

	public WidgetBuildContext(MinimalHUDContext ctx, HUDSettings settings, MiniHudWidget widget, boolean preview,
			MiniHudFieldCatalog catalog) {
		this.ctx = ctx;
		this.settings = settings;
		this.widget = widget;
		this.preview = preview;
		this.catalog = catalog;
	}
}
