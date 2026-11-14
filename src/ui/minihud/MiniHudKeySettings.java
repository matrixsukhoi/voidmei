package ui.minihud;

import java.awt.Color;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

import prog.util.ColorHelper;

/**
 * MiniHUD 组件向设置页声明的“关键设置”。
 *
 * 关键设置在这里按组件类型 + 当前来源静态声明，不做反射/自动发现；
 * 只放会改变读数/面板含义的项，格式/外观仍留在组件属性对话框。
 * 值直接读写布局文档，组件实例就是单一真相源，不新增全局配置键。
 */
public final class MiniHudKeySettings {
    private MiniHudKeySettings() {
    }

    public enum Control {
        SWITCH, COMBO, SLIDER, SPINNER, COLOR
    }

    /** 一条静态声明的关键设置。 */
    public static final class Setting {
        public final String id;
        public final String label;
        public final String desc;
        public final Control control;
        /** 布局文档里的属性键；特殊设置（表速/高度/坐标）为 null。 */
        public final String prop;
        /** 旧全局配置键，仅机场面板迁移用。 */
        public final String legacyKey;
        public final String defaultValue;
        public final String[] options;
        public final int min;
        public final int max;
        public final String unit;

        private final Function<MiniHudWidget, String> reader;
        private final BiConsumer<MiniHudWidget, String> writer;

        private Setting(String id, String label, String desc, Control control, String prop, String legacyKey,
                String defaultValue, String[] options, int min, int max, String unit,
                Function<MiniHudWidget, String> reader, BiConsumer<MiniHudWidget, String> writer) {
            this.id = id;
            this.label = label;
            this.desc = desc;
            this.control = control;
            this.prop = prop;
            this.legacyKey = legacyKey;
            this.defaultValue = defaultValue;
            this.options = options;
            this.min = min;
            this.max = max;
            this.unit = unit;
            this.reader = reader;
            this.writer = writer;
        }

        public String get(MiniHudWidget w) {
            return reader.apply(w);
        }

        public void set(MiniHudWidget w, String value) {
            writer.accept(w, value);
        }

        public boolean isOn(MiniHudWidget w) {
            return isTrue(get(w));
        }
    }

    // === 静态声明 ===

    public static final Setting SPEED_MODE = new Setting(
            "speedMode", "表速更换马赫数", "开启时速度读数显示马赫数(Ma)，关闭时显示表速(IAS)",
            Control.SWITCH, null, null, "1", null, 0, 0, null,
            w -> MiniHudProps.SRC_MACH.equals(w.get(MiniHudProps.SOURCE, MiniHudProps.SRC_MACH)) ? "1" : "0",
            (w, v) -> applySpeedMode(w, isTrue(v)));

    public static final Setting ALT_SOURCE = new Setting(
            "altSource", "始终显示雷达高度", "关闭时仅在雷达高度<=500m时显示雷达高度(R前缀)；开启时始终显示雷达高度",
            Control.SWITCH, null, null, "0", null, 0, 0, null,
            w -> MiniHudProps.ALT_RADAR.equals(w.get(MiniHudProps.ALT_SOURCE, MiniHudProps.ALT_AUTO)) ? "1" : "0",
            (w, v) -> applyAltSource(w, isTrue(v)));

    public static final Setting COORDINATE_MODE = new Setting(
            "coordinateMode", "离体坐标", "开启：离体，北向固定、飞机指针旋转；关闭：随体，飞机固定、北向旋转",
            Control.SWITCH, null, null, "0", null, 0, 0, null,
            w -> MiniHudProps.MODE_INERTIAL.equals(
                    w.get(MiniHudProps.COORDINATE_MODE, MiniHudProps.MODE_BODY)) ? "1" : "0",
            (w, v) -> w.set(MiniHudProps.COORDINATE_MODE,
                    isTrue(v) ? MiniHudProps.MODE_INERTIAL : MiniHudProps.MODE_BODY));

    public static final Setting AIRFIELD_ARROW = propSwitch(
            "airfieldArrow", "箭头指向", "在机场距离前绘制指向该机场的箭头，箭头随航向实时旋转",
            MiniHudProps.AIRFIELD_ARROW, "miniHudAirfieldArrow", true);

    public static final Setting AIRFIELD_RANGE = propCombo(
            "airfieldRange", "显示范围", "全部：显示所有 600m 以上跑道的机场；最近：只显示距离最近的一个",
            MiniHudProps.AIRFIELD_RANGE, "miniHudAirfieldRange", MiniHudProps.AIRFIELD_RANGE_ALL,
            new String[] { MiniHudProps.AIRFIELD_RANGE_ALL, MiniHudProps.AIRFIELD_RANGE_NEAREST });

    public static final Setting AIRFIELD_MAX_COUNT = propCombo(
            "airfieldMaxCount", "最大显示数量", "最多显示最近 N 个机场；全部表示不限制",
            MiniHudProps.AIRFIELD_MAX_COUNT, null, MiniHudProps.AIRFIELD_RANGE_ALL,
            maxCountOptions());

    public static final Setting AIRFIELD_GRID = propSwitch(
            "airfieldGrid", "显示地图区域", "在距离后显示机场所在的地图网格，如 C4",
            MiniHudProps.AIRFIELD_GRID, "miniHudAirfieldShowGrid", true);

    public static final Setting AIRFIELD_WARN_KM = propSpinner(
            "airfieldWarnKm", "告警距离", "敌军机场距离小于该值时整行闪烁方框告警；友军不告警，0 表示关闭",
            MiniHudProps.AIRFIELD_WARN_KM, "miniHudAirfieldWarnKm", 5, 0, 50, "km");

    public static final Setting AIRFIELD_FRIENDLY_COLOR = propColor(
            "airfieldFriendlyColor", "友军颜色", "友军机场距离的显示颜色",
            MiniHudProps.AIRFIELD_FRIENDLY_COLOR, "miniHudAirfieldFriendlyColor", "#1BFF80F0");

    public static final Setting AIRFIELD_ENEMY_COLOR = propColor(
            "airfieldEnemyColor", "敌军颜色", "敌军机场距离的显示颜色",
            MiniHudProps.AIRFIELD_ENEMY_COLOR, "miniHudAirfieldEnemyColor", "#FF4444F0");

    private static final List<Setting> SPEED_SETTINGS = Collections.singletonList(SPEED_MODE);
    private static final List<Setting> ALT_SETTINGS = Collections.singletonList(ALT_SOURCE);
    private static final List<Setting> COORDINATE_SETTINGS = Collections.singletonList(COORDINATE_MODE);
    private static final List<Setting> AIRFIELD_SETTINGS = Collections.unmodifiableList(Arrays.asList(
            AIRFIELD_ARROW, AIRFIELD_RANGE, AIRFIELD_MAX_COUNT, AIRFIELD_GRID,
            AIRFIELD_WARN_KM, AIRFIELD_FRIENDLY_COLOR, AIRFIELD_ENEMY_COLOR));

    /** 组件当前需要展示的关键设置；按类型和当前来源静态判断。 */
    public static List<Setting> forWidget(MiniHudWidget w) {
        if (w == null)
            return Collections.emptyList();
        switch (w.type) {
            case MiniHudProps.TYPE_TEXT:
                String src = w.get(MiniHudProps.SOURCE, "");
                if (MiniHudProps.SRC_IAS.equals(src) || MiniHudProps.SRC_MACH.equals(src))
                    return SPEED_SETTINGS;
                if (MiniHudProps.SRC_ALTITUDE.equals(src))
                    return ALT_SETTINGS;
                return Collections.emptyList();
            case MiniHudProps.TYPE_COMPASS:
            case MiniHudProps.TYPE_ATTITUDE:
                return COORDINATE_SETTINGS;
            case MiniHudProps.TYPE_AIRFIELD:
                return AIRFIELD_SETTINGS;
            default:
                return Collections.emptyList();
        }
    }

    /** 设置页上的组件名；同名实例由调用方补序号。 */
    public static String widgetName(MiniHudWidget w) {
        if (w == null)
            return "";
        switch (w.type) {
            case MiniHudProps.TYPE_TEXT:
                String src = w.get(MiniHudProps.SOURCE, "");
                if (MiniHudProps.SRC_IAS.equals(src) || MiniHudProps.SRC_MACH.equals(src))
                    return "速度读数";
                if (MiniHudProps.SRC_ALTITUDE.equals(src))
                    return "高度读数";
                return "文本";
            case MiniHudProps.TYPE_COMPASS:
                return "罗盘";
            case MiniHudProps.TYPE_ATTITUDE:
                return "姿态仪";
            case MiniHudProps.TYPE_AIRFIELD:
                return "机场距离";
            default:
                return w.type;
        }
    }

    // === 机场面板旧全局键 → 组件属性的一次性迁移 ===

    /** 旧机场配置里是否有非默认值（决定空布局是否要物化默认布局来承接）。 */
    public static boolean hasNonDefaultAirfieldSettings(Function<String, String> legacyValue) {
        for (Setting s : AIRFIELD_SETTINGS) {
            if (s.legacyKey == null)
                continue;
            String v = legacyValue.apply(s.legacyKey);
            if (v != null && !v.isEmpty() && !equalsDefault(s, v))
                return true;
        }
        return false;
    }

    /**
     * 把旧全局机场设置写进文档里的每个机场组件（仅缺该属性时）。
     * 只写非默认值；默认值交给组件运行时兜底，避免把默认布局无谓物化。
     */
    public static boolean seedAirfieldSettings(MiniHudDocument doc, Function<String, String> legacyValue) {
        boolean changed = false;
        for (MiniHudWidget w : doc.widgets) {
            if (!MiniHudProps.TYPE_AIRFIELD.equals(w.type))
                continue;
            for (Setting s : AIRFIELD_SETTINGS) {
                if (s.prop == null || s.legacyKey == null || w.props.containsKey(s.prop))
                    continue;
                String v = legacyValue.apply(s.legacyKey);
                if (v == null || v.isEmpty() || equalsDefault(s, v))
                    continue;
                w.set(s.prop, normalize(s, v));
                changed = true;
            }
        }
        return changed;
    }

    // === 工厂 ===

    private static Setting propSwitch(String id, String label, String desc, String prop, String legacyKey,
            boolean def) {
        String defText = def ? "1" : "0";
        return new Setting(id, label, desc, Control.SWITCH, prop, legacyKey, defText, null, 0, 0, null,
                w -> w.getBool(prop, def) ? "1" : "0",
                (w, v) -> w.set(prop, isTrue(v) ? "1" : "0"));
    }

    private static Setting propCombo(String id, String label, String desc, String prop, String legacyKey,
            String def, String[] options) {
        return new Setting(id, label, desc, Control.COMBO, prop, legacyKey, def, options, 0, 0, null,
                w -> w.get(prop, def),
                (w, v) -> w.set(prop, v));
    }

    private static Setting propSlider(String id, String label, String desc, String prop, String legacyKey,
            int def, int min, int max, String unit) {
        return new Setting(id, label, desc, Control.SLIDER, prop, legacyKey, Integer.toString(def), null, min, max, unit,
                w -> Integer.toString(clamp(parseInt(w.get(prop, Integer.toString(def)), def), min, max)),
                (w, v) -> w.set(prop, Integer.toString(clamp(parseInt(v, def), min, max))));
    }

    private static Setting propSpinner(String id, String label, String desc, String prop, String legacyKey,
            int def, int min, int max, String unit) {
        return new Setting(id, label, desc, Control.SPINNER, prop, legacyKey, Integer.toString(def), null,
                min, max, unit,
                w -> Integer.toString(clamp(parseInt(w.get(prop, Integer.toString(def)), def), min, max)),
                (w, v) -> w.set(prop, Integer.toString(clamp(parseInt(v, def), min, max))));
    }

    private static String[] maxCountOptions() {
        String[] options = new String[11];
        options[0] = MiniHudProps.AIRFIELD_RANGE_ALL;
        for (int i = 1; i <= 10; i++)
            options[i] = Integer.toString(i);
        return options;
    }

    private static Setting propColor(String id, String label, String desc, String prop, String legacyKey,
            String def) {
        return new Setting(id, label, desc, Control.COLOR, prop, legacyKey, def, null, 0, 0, null,
                w -> w.get(prop, def),
                (w, v) -> w.set(prop, v));
    }

    // === 特殊设置写回 ===

    /** 速度读数：旧版切 Ma/IAS 会连带换 M/SPD 标签和宽度模板。 */
    private static void applySpeedMode(MiniHudWidget w, boolean mach) {
        String oldSource = w.get(MiniHudProps.SOURCE, MiniHudProps.SRC_MACH);
        boolean oldMach = MiniHudProps.SRC_MACH.equals(oldSource);
        if (oldMach == mach)
            return;

        String oldLabel = w.get(MiniHudProps.LABEL, oldMach ? "M" : "");
        String oldTemplate = w.get(MiniHudProps.TEMPLATE, "");
        String oldPreview = w.get(MiniHudProps.PREVIEW, "");

        String newLabel;
        if (mach) {
            // 表速 → Mach：记住表速侧的标签偏好（SPD 或自定义），Mach 始终显示 M
            w.set(MiniHudProps.IAS_LABEL, oldLabel);
            newLabel = "M";
        } else {
            // Mach → 表速：恢复迁移/用户保存的标签；没有就无标签
            newLabel = w.get(MiniHudProps.IAS_LABEL, "");
        }

        // 只改旧版标准模板；用户自定义的标签/模板不动
        String oldCanonical = oldLabel + (oldMach ? " 0.85" : "  360");
        String newCanonical = newLabel + (mach ? " 0.85" : "  360");

        w.set(MiniHudProps.SOURCE, mach ? MiniHudProps.SRC_MACH : MiniHudProps.SRC_IAS);
        w.set(MiniHudProps.LABEL, newLabel);
        if (oldTemplate.equals(oldCanonical))
            w.set(MiniHudProps.TEMPLATE, newCanonical);
        if (oldPreview.equals(oldCanonical))
            w.set(MiniHudProps.PREVIEW, newCanonical);
    }

    /** 高度读数：R 前缀由 TextWidget 自动加，这里只切来源并同步旧版模板宽度。 */
    private static void applyAltSource(MiniHudWidget w, boolean radar) {
        String old = w.get(MiniHudProps.ALT_SOURCE, MiniHudProps.ALT_AUTO);
        boolean oldRadar = MiniHudProps.ALT_RADAR.equals(old);
        if (oldRadar == radar)
            return;

        String label = w.get(MiniHudProps.LABEL, "ALT");
        String oldCanonical = label + (oldRadar ? "R 1024" : "  1024");
        String newCanonical = label + (radar ? "R 1024" : "  1024");
        String oldTemplate = w.get(MiniHudProps.TEMPLATE, "");
        String oldPreview = w.get(MiniHudProps.PREVIEW, "");

        w.set(MiniHudProps.ALT_SOURCE, radar ? MiniHudProps.ALT_RADAR : MiniHudProps.ALT_AUTO);
        if (oldTemplate.equals(oldCanonical))
            w.set(MiniHudProps.TEMPLATE, newCanonical);
        if (oldPreview.equals(oldCanonical))
            w.set(MiniHudProps.PREVIEW, newCanonical);
    }

    // === 小工具 ===

    private static boolean isTrue(String v) {
        return "1".equals(v) || "true".equalsIgnoreCase(v);
    }

    private static int parseInt(String v, int def) {
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String normalize(Setting s, String v) {
        switch (s.control) {
            case SWITCH:
                return isTrue(v) ? "1" : "0";
            case SLIDER:
            case SPINNER:
                return Integer.toString(clamp(parseInt(v, parseInt(s.defaultValue, 0)), s.min, s.max));
            default:
                return v;
        }
    }

    private static boolean equalsDefault(Setting s, String v) {
        switch (s.control) {
            case SWITCH:
                return isTrue(v) == isTrue(s.defaultValue);
            case SLIDER:
            case SPINNER:
                return parseInt(v, 0) == parseInt(s.defaultValue, 0);
            case COLOR:
                Color def = ColorHelper.parseColor(s.defaultValue, Color.WHITE);
                return ColorHelper.parseColor(v, def).equals(def);
            default:
                return s.defaultValue.equals(v);
        }
    }
}
