package ui.overlay;

import java.util.ArrayList;
import java.util.List;

import prog.config.FieldDef;
import prog.frame.Frame;
import prog.frame.Var;
import ui.base.FieldOverlay;

/** 动力信息。多发机型可以把推力、功率的合计行原地换成逐台的几行, 其余字段不动。 */
public class PowerInfoOverlay extends FieldOverlay {
	private static final long serialVersionUID = 1L;
	/** 预览没有真实台数, 按双发演示 */
	private static final int PREVIEW_ENGINES = 2;

	/** 现有的行是按几台发动机排的 */
	private int engines;

	public PowerInfoOverlay() {
		super("动力信息", "GlobalNumFont", "fontName", "hudColumns", "engineInfoEdge");
	}

	@Override
	protected void build() {
		engines = preview ? PREVIEW_ENGINES : 0;
		super.build();
	}

	@Override
	public void onFrame(Frame f) {
		int count = (int) f.get(Var.ENGINE_COUNT, 0);
		if (count != engines) {
			engines = count;
			if (perEngine("perEngineThrust") || perEngine("perEnginePower"))
				rebuildFields();
		}
		super.onFrame(f);
	}

	private boolean perEngine(String configKey) {
		return settings.getBool(configKey, false);
	}

	@Override
	protected List<FieldDef> fieldDefs() {
		List<FieldDef> defs = new ArrayList<>();
		for (FieldDef def : super.fieldDefs()) {
			if ("getThrust".equals(def.key) && perEngine("perEngineThrust"))
				split(def, "推力", Var.ENGINE_THRUST, "500", defs);
			else if ("getHorsePower".equals(def.key) && perEngine("perEnginePower"))
				split(def, "功率", Var.ENGINE_POWER, "600", defs);
			else
				defs.add(def);
		}
		return defs;
	}

	/** 单发机型分台没有意义, 保持合计行 */
	private void split(FieldDef total, String name, Var source, String sample, List<FieldDef> out) {
		if (engines < 2) {
			out.add(total);
			return;
		}
		for (int no = 1; no <= engines; no++)
			out.add(total.retarget(source.id + "[" + no + "]", name + no, sample));
	}
}
