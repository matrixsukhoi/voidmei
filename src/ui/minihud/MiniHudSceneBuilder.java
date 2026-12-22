package ui.minihud;

import prog.config.HUDSettings;
import prog.config.MiniHudFieldCatalog;
import ui.component.HUDComponent;
import ui.overlay.MinimalHUDContext;

/** 布局文档 → 组件实例 + 像素矩形 */
public final class MiniHudSceneBuilder {

	private MiniHudSceneBuilder() {
	}

	public static MiniHudScene build(MiniHudDocument doc, MinimalHUDContext baseCtx, HUDSettings settings,
			MiniHudFieldCatalog catalog, boolean preview) {
		MiniHudWidgets.registerDefaults();
		doc.validate();
		MiniHudScene scene = new MiniHudScene(doc, baseCtx);
		for (MiniHudWidget w : doc.widgets) {
			HUDComponent component = MiniHudWidgets.create(
					new WidgetBuildContext(baseCtx.withScale(w.scale), settings, w, preview, catalog));
			component.setVisible(w.visible);
			scene.add(w, component);
		}
		if (preview)
			for (MiniHudScene.Runtime r : scene.runtimes)
				r.component.onFrame(MiniHudPreviewData.FRAME);
		scene.layout();
		return scene;
	}
}
