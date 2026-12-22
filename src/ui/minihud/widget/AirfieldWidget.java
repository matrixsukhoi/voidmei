package ui.minihud.widget;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;

import prog.frame.Frame;
import prog.frame.Var;
import prog.util.ColorHelper;
import ui.component.HUDComponent;
import ui.minihud.MiniHudAirfieldPanel;
import ui.minihud.MiniHudProps;
import ui.minihud.WidgetBuildContext;

/**
 * 机场距离面板的画布组件。
 * 把原来的原生面板纳入 scene，使其支持选中、拖动、图层与持久化。
 */
public final class AirfieldWidget extends HUDComponent {

    private final MiniHudAirfieldPanel panel = new MiniHudAirfieldPanel();

    public AirfieldWidget(WidgetBuildContext c) {
        // 机场配置跟着组件实例走；旧全局键由 ConfigManager 一次性迁入
        panel.configure(c.ctx,
                c.widget.getBool(MiniHudProps.AIRFIELD_ARROW, true),
                !MiniHudProps.AIRFIELD_RANGE_NEAREST.equals(
                        c.widget.get(MiniHudProps.AIRFIELD_RANGE, MiniHudProps.AIRFIELD_RANGE_ALL)),
                parseMaxCount(c.widget.get(MiniHudProps.AIRFIELD_MAX_COUNT, MiniHudProps.AIRFIELD_RANGE_ALL)),
                c.widget.getBool(MiniHudProps.AIRFIELD_GRID, true),
                ColorHelper.parseColor(
                        c.widget.get(MiniHudProps.AIRFIELD_FRIENDLY_COLOR, "#1BFF80F0"),
                        new Color(27, 255, 128, 240)),
                ColorHelper.parseColor(
                        c.widget.get(MiniHudProps.AIRFIELD_ENEMY_COLOR, "#FF4444F0"),
                        new Color(255, 68, 68, 240)),
                parseWarn(c.widget.get(MiniHudProps.AIRFIELD_WARN_KM, "5")));
    }

    private static int parseMaxCount(String value) {
        if (value == null || value.isEmpty() || MiniHudProps.AIRFIELD_RANGE_ALL.equals(value))
            return 0;
        try {
            return Math.max(0, Math.min(10, Integer.parseInt(value.trim())));
        } catch (Exception e) {
            return 0;
        }
    }

    private static double parseWarn(String value) {
        try {
            return Math.max(0, Math.min(50, Double.parseDouble(value.trim())));
        } catch (Exception e) {
            return 5;
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(panel.getPanelWidth(), panel.getPanelHeight());
    }

    @Override
    public void draw(Graphics2D g2d, int x, int y) {
        panel.paint(g2d, x, y);
    }

    @Override
    public boolean isVisible() {
        return super.isVisible() && panel.isVisible();
    }

    @Override
    public void onFrame(Frame f) {
        panel.update(f.airfields, f.get(Var.COMPASS, 0));
    }
}
