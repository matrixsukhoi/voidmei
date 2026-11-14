package ui.layout.renderer;

import java.awt.Color;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.JComponent;

import com.alee.extended.button.WebSwitch;
import com.alee.laf.combobox.WebComboBox;
import com.alee.laf.label.WebLabel;
import com.alee.laf.panel.WebPanel;
import com.alee.laf.spinner.WebSpinner;
import com.alee.laf.text.WebTextField;

import prog.Application;
import prog.config.ConfigLoader.GroupConfig;
import prog.config.ConfigLoader.RowConfig;
import prog.util.ColorHelper;
import prog.util.Logger;
import ui.layout.ResponsiveGridLayout;
import ui.minihud.MiniHudDefaultLayout;
import ui.minihud.MiniHudDocument;
import ui.minihud.MiniHudKeySettings;
import ui.minihud.MiniHudKeySettings.Control;
import ui.minihud.MiniHudKeySettings.Setting;
import ui.minihud.MiniHudLayoutCodec;
import ui.minihud.MiniHudLegacyMigrator;
import ui.minihud.MiniHudWidget;
import ui.replica.ReplicaBuilder;

/**
 * 按 MiniHUD 布局文档里的组件实例生成关键设置控件。
 * 只渲染 MiniHudKeySettings 静态声明的项；值直接写布局文档，不新增全局配置键。
 */
public class MiniHudKeySettingsRowRenderer implements RowRenderer {
    private static final String LAYOUT_KEY = "miniHudLayout";

    @Override
    public WebPanel render(RowConfig row, GroupConfig groupConfig, RenderContext context) {
        // 关键设置两列排布（与面板其他网格一致）
        WebPanel panel = new WebPanel(new ResponsiveGridLayout(2, 10, 5));
        panel.setOpaque(false);

        MiniHudDocument doc = loadDoc(context);
        List<Target> targets = collectTargets(doc);
        if (targets.isEmpty()) {
            WebLabel empty = new WebLabel("当前布局没有关键设置可调");
            empty.setFont(Application.defaultFontSmall);
            empty.setForeground(new Color(130, 130, 130));
            panel.add(empty);
            return panel;
        }

        for (Target t : targets) {
            for (Setting setting : MiniHudKeySettings.forWidget(t.widget)) {
                WebPanel item = createItem(context, t, setting);
                if (item != null)
                    panel.add(item);
            }
        }
        return panel;
    }

    private WebPanel createItem(RenderContext context, Target t, Setting setting) {
        String label = t.name + " · " + setting.label;
        switch (setting.control) {
            case SWITCH:
                return createSwitch(context, t, setting, label);
            case COMBO:
                return createCombo(context, t, setting, label);
            case SLIDER:
                return createSlider(context, t, setting, label);
            case SPINNER:
                return createSpinner(context, t, setting, label);
            case COLOR:
                return createColor(context, t, setting, label);
            default:
                return null;
        }
    }

    private WebPanel createSwitch(RenderContext context, Target t, Setting setting, String label) {
        WebPanel item = ReplicaBuilder.createSwitchItem(label, setting.isOn(t.widget), false,
                setting.desc, null);
        WebSwitch sw = ReplicaBuilder.getSwitch(item);
        if (sw != null) {
            sw.addActionListener(e -> applyValue(context, t.widget.id, setting, sw.isSelected() ? "1" : "0"));
        }
        return item;
    }

    private WebPanel createCombo(RenderContext context, Target t, Setting setting, String label) {
        WebPanel item = ReplicaBuilder.createDropdownItem(label, setting.options, setting.desc);
        WebComboBox combo = ReplicaBuilder.getComboBox(item);
        if (combo != null) {
            ReplicaBuilder.registerComboBox(combo);
            String current = setting.get(t.widget);
            if (current != null && Arrays.asList(setting.options).contains(current)) {
                combo.setSelectedItem(current);
            } else if (setting.options.length > 0) {
                combo.setSelectedIndex(0);
            }
            combo.addActionListener(e -> {
                Object selected = combo.getSelectedItem();
                if (selected != null)
                    applyValue(context, t.widget.id, setting, selected.toString());
            });
        }
        return item;
    }

    private WebPanel createSlider(RenderContext context, Target t, Setting setting, String label) {
        int current = parseClamp(setting.get(t.widget), setting);
        WebPanel item = ReplicaBuilder.createSliderItem(label, setting.min, setting.max, current,
                140, setting.desc, null, setting.unit);
        WebSpinner spinner = ReplicaBuilder.getSpinner(item);
        if (spinner != null) {
            spinner.addChangeListener(e -> {
                Object value = spinner.getValue();
                if (value != null)
                    applyValue(context, t.widget.id, setting, value.toString());
            });
        }
        return item;
    }

    private WebPanel createSpinner(RenderContext context, Target t, Setting setting, String label) {
        int current = parseClamp(setting.get(t.widget), setting);
        WebPanel item = ReplicaBuilder.createSpinnerItem(label, current, setting.min, setting.max, 1,
                setting.desc, null, setting.unit);
        WebSpinner spinner = ReplicaBuilder.getSpinner(item);
        if (spinner != null) {
            spinner.addChangeListener(e -> {
                Object value = spinner.getValue();
                if (value != null)
                    applyValue(context, t.widget.id, setting, value.toString());
            });
        }
        return item;
    }

    private WebPanel createColor(RenderContext context, Target t, Setting setting, String label) {
        Color defaultColor = ColorHelper.parseColor(setting.defaultValue, Color.WHITE);
        Color initial = ColorHelper.parseColor(setting.get(t.widget), defaultColor);
        String hex = ColorHelper.toHexString(initial, true);
        WebPanel item = ReplicaBuilder.createColorField(label, hex, initial, setting.desc, null);
        WebTextField field = ReplicaBuilder.getColorField(item);
        WebPanel swatch = ReplicaBuilder.getColorSwatch(item);
        WebLabel dropdown = ReplicaBuilder.getColorDropdown(item);

        Runnable applyFromField = () -> {
            Color c = ColorHelper.parseColor(field.getText(), initial);
            if (swatch != null)
                swatch.setBackground(c);
            applyValue(context, t.widget.id, setting, ColorHelper.toHexString(c, true));
        };
        if (field != null) {
            field.addActionListener(e -> applyFromField.run());
            field.addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    applyFromField.run();
                }
            });
        }

        Consumer<JComponent> showPicker = anchor -> {
            Color current = ColorHelper.parseColor(field.getText(), initial);
            ColorPickerPopup popup = new ColorPickerPopup(anchor, current, selected -> {
                String selectedHex = ColorHelper.toHexString(selected, true);
                field.setText(selectedHex);
                if (swatch != null)
                    swatch.setBackground(selected);
                applyValue(context, t.widget.id, setting, selectedHex);
            });
            // 构造只准备内容，必须显式 show() 才会弹出（与 ColorRowRenderer 一致）
            popup.show();
        };
        MouseAdapter openPicker = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                showPicker.accept((JComponent) e.getSource());
            }
        };
        if (swatch != null)
            swatch.addMouseListener(openPicker);
        if (dropdown != null)
            dropdown.addMouseListener(openPicker);
        return item;
    }

    private void applyValue(RenderContext context, String widgetId, Setting setting, String value) {
        if (context.isUpdating())
            return;
        // 控件渲染后编辑器可能已增删/移动/改来源：按 id 重新加载最新文档再改，
        // 不能用渲染时的旧 doc，否则会把编辑器的删除/移动覆盖掉。
        MiniHudDocument fresh = loadDoc(context);
        MiniHudWidget target = fresh.find(widgetId);
        if (target == null || !target.visible
                || !MiniHudKeySettings.forWidget(target).contains(setting))
            return;
        setting.set(target, value);
        persist(context, fresh);
    }

    private MiniHudDocument loadDoc(RenderContext context) {
        String encoded = context.getStringFromConfigService(LAYOUT_KEY, "");
        MiniHudDocument doc = MiniHudLayoutCodec.decode(encoded);
        if (doc == null && encoded != null && encoded.startsWith("V1;"))
            doc = MiniHudLegacyMigrator.fromV1(encoded);
        if (doc == null)
            doc = MiniHudDefaultLayout.create();
        // V2 → V3：与 MiniHUDOverlay 一致，先补机场组件再落盘，避免设置页把旧布局存成缺组件的 V3
        if (doc.version < MiniHudDocument.VERSION) {
            MiniHudDefaultLayout.ensureAirfieldWidget(doc);
            doc.version = MiniHudDocument.VERSION;
        }
        return doc;
    }

    /** 先统计同名组件数量，再给重复实例编号；隐藏组件不参与。 */
    private List<Target> collectTargets(MiniHudDocument doc) {
        Map<String, Integer> totals = new LinkedHashMap<>();
        for (MiniHudWidget w : doc.widgets) {
            if (!w.visible || MiniHudKeySettings.forWidget(w).isEmpty())
                continue;
            String name = MiniHudKeySettings.widgetName(w);
            totals.put(name, totals.getOrDefault(name, 0) + 1);
        }

        Map<String, Integer> seen = new LinkedHashMap<>();
        List<Target> out = new ArrayList<>();
        for (MiniHudWidget w : doc.widgets) {
            if (!w.visible || MiniHudKeySettings.forWidget(w).isEmpty())
                continue;
            String name = MiniHudKeySettings.widgetName(w);
            int index = seen.getOrDefault(name, 0) + 1;
            seen.put(name, index);
            String display = totals.get(name) > 1 ? name + " " + index : name;
            out.add(new Target(w, display));
        }
        return out;
    }

    private void persist(RenderContext context, MiniHudDocument doc) {
        try {
            String encoded = MiniHudLayoutCodec.encode(doc);
            String current = context.getStringFromConfigService(LAYOUT_KEY, "");
            // 值没变就不要写盘：颜色框失焦等重复回调会触发自身重建循环
            if (encoded.equals(current))
                return;
            // 走 UI 写入路径（markUiWrite）：setConfig 会发 miniHudLayout，
            // Controller 据此刷新 overlay，但设置页会忽略自己写入的事件、不重建控件
            context.syncStringToConfigService(LAYOUT_KEY, encoded);
            Application.ctr.getConfigService().saveLayoutConfig();
        } catch (Exception e) {
            Logger.error("MiniHudKeySettings", "保存 MiniHUD 关键设置失败", e);
        }
    }

    private static int parseClamp(String value, Setting setting) {
        try {
            return Math.max(setting.min, Math.min(setting.max, Integer.parseInt(value.trim())));
        } catch (Exception e) {
            return setting.min;
        }
    }

    private static final class Target {
        final MiniHudWidget widget;
        final String name;

        Target(MiniHudWidget widget, String name) {
            this.widget = widget;
            this.name = name;
        }
    }
}
