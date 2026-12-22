package ui.base;

import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import prog.config.ConfigLoader.GroupConfig;
import prog.config.FieldDef;
import prog.frame.Frame;
import ui.model.FieldText;
import ui.renderer.BOSStyleRenderer;
import ui.renderer.RenderContext;

/** 数据面板: 逐格显示 cfg 分组里打开的 data 行。 */
public class FieldOverlay extends CanvasOverlay {
	private static final long serialVersionUID = 1L;

	private final String numFontKey;
	private final String labelFontKey;
	private final String columnKey;
	private final String edgeKey;

	private final List<FieldText> fields = new ArrayList<>();
	private RenderContext renderContext;

	public FieldOverlay(String title, String numFontKey, String labelFontKey, String columnKey, String edgeKey) {
		super(title);
		this.numFontKey = numFontKey;
		this.labelFontKey = labelFontKey;
		this.columnKey = columnKey;
		this.edgeKey = edgeKey;
	}

	/** 要显示的字段, 从左到右、从上到下 */
	protected List<FieldDef> fieldDefs() {
		GroupConfig group = settings.getGroupConfig();
		return group == null ? Collections.emptyList() : FieldDef.listEnabled(group.rows, group.title);
	}

	@Override
	public void reinitConfig() {
		renderContext = RenderContext.of(settings, config, numFontKey, labelFontKey, columnKey);
		showEdge(edgeKey);
		rebuildFields();
	}

	protected final void rebuildFields() {
		fields.clear();
		for (FieldDef def : fieldDefs())
			fields.add(new FieldText(def));
		place(renderContext.getTotalWidth(), renderContext.getTotalHeight(fields.size()));
	}

	@Override
	public void onFrame(Frame f) {
		boolean changed = false;
		for (FieldText field : fields)
			changed |= field.update(f);
		if (changed)
			repaint();
	}

	@Override
	protected void draw(Graphics2D g) {
		BOSStyleRenderer.render(g, fields, renderContext);
	}
}
