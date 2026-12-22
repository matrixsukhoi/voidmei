package prog.config;

import java.util.ArrayList;
import java.util.List;

import prog.config.ConfigLoader.RowConfig;
import prog.config.SExpParser.SExp;

/** cfg 里一条 data 行描述的字段: 叫什么、取哪个变量、怎么显示。面板与 MiniHUD 共用。 */
public final class FieldDef {
	/** 变量名, 可带倍率, 如 "getWingSweep * 100" */
	public final String key;
	public final String label;
	/** 来源面板的标题, 右键菜单按它分组 */
	public final String group;
	public final String unit;
	public final int precision;
	public final String previewValue;
	public final String format;
	public final String unitSource;
	public final String precisionSource;
	public final SExp visibleWhen;
	public final SExp naWhen;

	private FieldDef(String key, String label, String group, String unit, int precision, String previewValue,
			String format, String unitSource, String precisionSource, SExp visibleWhen, SExp naWhen) {
		this.key = key;
		this.label = label;
		this.group = group;
		this.unit = unit == null ? "" : unit;
		this.precision = precision;
		this.previewValue = previewValue;
		this.format = format;
		this.unitSource = unitSource;
		this.precisionSource = precisionSource;
		this.visibleWhen = visibleWhen;
		this.naWhen = naWhen;
	}

	/** 目录里没有的字段: 名称就用变量名, 其余取默认 */
	public static FieldDef unlisted(String key) {
		return new FieldDef(key, key, "", "", 2, null, null, null, null, null, null);
	}

	/** 不是 data 行时返回 null */
	private static FieldDef of(RowConfig r, String group) {
		if (!"DATA".equals(r.type) || r.property == null || r.property.isEmpty())
			return null;
		String label = r.targetName != null && !r.targetName.isEmpty() ? r.targetName : r.label;
		return new FieldDef(r.property, label, group, r.unit, r.precision, r.previewValue, r.format, r.unitSource,
				r.precisionSource, r.visibleWhen, r.naWhen);
	}

	/** 按 cfg 顺序列出全部 data 行, 含嵌套分组 */
	public static List<FieldDef> listAll(List<RowConfig> rows, String group) {
		return collect(rows, group, false, new ArrayList<>());
	}

	/** 同上, 只要用户打开了的 */
	public static List<FieldDef> listEnabled(List<RowConfig> rows, String group) {
		return collect(rows, group, true, new ArrayList<>());
	}

	private static List<FieldDef> collect(List<RowConfig> rows, String group, boolean enabledOnly,
			List<FieldDef> out) {
		if (rows == null)
			return out;
		for (RowConfig r : rows) {
			FieldDef def = of(r, group);
			if (def != null && (!enabledOnly || r.getBool()))
				out.add(def);
			collect(r.children, group, enabledOnly, out);
		}
		return out;
	}

	/** 换一个来源和名称, 显示条件与单位照旧; 分台显示用 */
	public FieldDef retarget(String newKey, String newLabel, String newPreview) {
		return new FieldDef(newKey, newLabel, group, unit, precision, newPreview, format, unitSource,
				precisionSource, visibleWhen, naWhen);
	}

	public FieldDef withStyle(String newUnit, int newPrecision) {
		return new FieldDef(key, label, group, newUnit, newPrecision, previewValue, format, unitSource,
				precisionSource, visibleWhen, naWhen);
	}
}
