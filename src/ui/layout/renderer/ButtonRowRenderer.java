package ui.layout.renderer;

import com.alee.laf.button.WebButton;
import com.alee.laf.panel.WebPanel;
import com.alee.extended.layout.VerticalFlowLayout;

import java.awt.Window;
import java.awt.event.ActionListener;
import java.awt.event.ActionEvent;
import java.io.File;

import prog.AlwaysOnTopCoordinator;
import prog.Application;
import prog.config.ConfigLoader;
import prog.config.ConfigLoader.RowConfig;
import prog.i18n.Lang;
import prog.recording.RecordStore;
import ui.overlay.CrosshairOverlay;
import ui.replica.ReplicaBuilder;
import ui.util.DialogService;
import ui.util.NativeFileDialog;
import ui.window.record.RecordExportDialog;

public class ButtonRowRenderer implements RowRenderer {

    @Override
    public WebPanel render(RowConfig row, ConfigLoader.GroupConfig group, RenderContext ctx) {
        WebPanel p = new WebPanel(new VerticalFlowLayout(0, 5));
        p.setOpaque(false);

        WebButton btn = new WebButton(row.label);
        btn.setFont(Application.defaultFont);
        btn.setFocusable(false);
        if ((row.desc != null && !row.desc.isEmpty()) || (row.descImg != null && !row.descImg.isEmpty())) {
            // Re-using applyStylizedTooltip, casting button to WebLabel as it likely works
            // but WebButton might need its own if it doesn't extend properly.
            // Actually WebButton inherits from WebLabel in some LAF versions, but let's
            // check.
            // If it doesn't, we might need a custom one. For now let's try standard.
            ReplicaBuilder.applyStylizedTooltip(btn, row.desc, row.descImg);
        }

        // Handle Action
        if ("resetConfig".equals(row.property)) {
            btn.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    // Dismiss any open tooltips before showing dialog
                    ReplicaBuilder.disposeAllPopovers();

                    // Show confirmation dialog (using DialogService to avoid overlay blocking)
                    int result = DialogService.showConfirmDialog(
                            p,
                            prog.i18n.Lang.mResetConfirmContent,
                            prog.i18n.Lang.mResetConfirmTitle,
                            com.alee.laf.optionpane.WebOptionPane.YES_NO_OPTION,
                            com.alee.laf.optionpane.WebOptionPane.WARNING_MESSAGE);

                    if (result == com.alee.laf.optionpane.WebOptionPane.YES_OPTION) {
                        // Publish request to reset configs (EDA implementation)
                        prog.event.UIStateBus.getInstance().publish(
                                prog.event.UIStateEvents.CONFIG_CHANGED,
                                "ButtonRowRenderer",
                                prog.event.UIStateEvents.ACTION_RESET_REQUEST);
                    }
                }
            });
        }

        if ("openComparison".equals(row.property)) {
            btn.addActionListener(e -> {
                // Dismiss any open tooltips before showing window
                ReplicaBuilder.disposeAllPopovers();

                String fm0 = ctx.getStringFromConfigService("selectedFM0", "a_4h");
                String fm1 = ctx.getStringFromConfigService("selectedFM1", "a6m5_zero");

                java.awt.Window parent = javax.swing.SwingUtilities.getWindowAncestor(p);
                ui.window.comparison.CompactComparisonWindow win = new ui.window.comparison.CompactComparisonWindow(
                        parent, Application.ctr, fm0, fm1);
                win.setVisible(true);
            });
        }

        if ("openPowerCurve".equals(row.property)) {
            btn.addActionListener(e -> {
                // Dismiss any open tooltips before showing window
                ReplicaBuilder.disposeAllPopovers();

                // Read configuration for both FMs
                String fm0Name = ctx.getStringFromConfigService("selectedFM0", "bf-109f-4");
                String fm1Name = ctx.getStringFromConfigService("selectedFM1", "");

                // Parse speed from string config
                int speed = 0;
                try {
                    String speedStr = ctx.getStringFromConfigService("powerCurveSpeed", "0");
                    speed = Integer.parseInt(speedStr);
                } catch (Exception ex) {
                    speed = 0;
                }

                // Parse WEP mode from boolean config
                boolean wep = ctx.getFromConfigService("powerCurveWep", false);

                // Open power curve window with both FMs
                java.awt.Window parent = javax.swing.SwingUtilities.getWindowAncestor(p);
                ui.window.comparison.PowerCurveWindow win =
                    new ui.window.comparison.PowerCurveWindow(parent, fm0Name, fm1Name, speed, wep);
                win.setVisible(true);
            });
        }

        // 一键把准星中心对准屏幕中心：全真头瞄依赖准星的精确居中，手动拖拽有像素误差
        if ("centerCrosshair".equals(row.property)) {
            btn.addActionListener(e -> {
                ReplicaBuilder.disposeAllPopovers();
                // 位置以屏幕相对坐标持久化（准星面板的 x/y 语义是窗口中心）
                Application.ctr.getConfigService().getOverlaySettings("准星")
                        .saveWindowPosition(Application.screenWidth / 2.0, Application.screenHeight / 2.0);
                // 准星可能未启用（无实例），此时只保存位置，下次显示时生效
                Object overlay = Application.ctr.getOverlayManager().get("displayCrosshair");
                if (overlay instanceof CrosshairOverlay)
                    ((CrosshairOverlay) overlay).reinitConfig();
            });
        }

        // Handle import config button - 直接弹系统原生文件框，不再走拖放弹窗
        if ("importConfig".equals(row.property)) {
            btn.addActionListener(e -> {
                // 关闭所有打开的 tooltip/popover，防止被对话框覆盖
                ReplicaBuilder.disposeAllPopovers();

                Window owner = javax.swing.SwingUtilities.getWindowAncestor(btn);
                AlwaysOnTopCoordinator coordinator = AlwaysOnTopCoordinator.getInstance();
                coordinator.dialogWillShow();
                File file;
                try {
                    file = NativeFileDialog.open(owner, Lang.mImportConfigTitle, null, null,
                            "VoidMei 配置 (*.user.cfg, *.user.cfg.bak*)", "user.cfg", "user.cfg.bak*");
                } finally {
                    coordinator.dialogDidDismiss();
                }
                if (file == null)
                    return;
                if (!isValidConfigFile(file)) {
                    DialogService.showMessageDialog(p, Lang.mImportInvalidFile, Lang.mImportFailTitle,
                            com.alee.laf.optionpane.WebOptionPane.WARNING_MESSAGE);
                    return;
                }
                handleConfigImport(p, file);
            });
        }

        // Handle factory reset button
        if ("factoryReset".equals(row.property)) {
            btn.addActionListener(e -> {
                // Dismiss any open tooltips before showing dialog
                ReplicaBuilder.disposeAllPopovers();

                // Show confirmation dialog (using DialogService to avoid overlay blocking)
                int result = DialogService.showConfirmDialog(
                        p,
                        Lang.mFactoryResetConfirmContent,
                        Lang.mFactoryResetConfirmTitle,
                        com.alee.laf.optionpane.WebOptionPane.YES_NO_OPTION,
                        com.alee.laf.optionpane.WebOptionPane.WARNING_MESSAGE);

                if (result == com.alee.laf.optionpane.WebOptionPane.YES_OPTION) {
                    // Perform factory reset - hot reload happens via CONFIG_CHANGED event
                    boolean success = Application.ctr.getConfigService().resetToFactory();
                    if (!success) {
                        DialogService.showMessageDialog(
                                p,
                                Lang.mFactoryResetFailContent,
                                Lang.mFactoryResetFailTitle,
                                com.alee.laf.optionpane.WebOptionPane.ERROR_MESSAGE);
                    }
                }
            });
        }

        // Handle FM data update check button - 手动入口(关闭自动更新后仍可检查);
        // 按钮下方常显当前 FM 数据版本与打包日期, 检查完成后即时刷新
        if ("checkFmDataUpdate".equals(row.property)) {
            com.alee.laf.label.WebLabel info = new com.alee.laf.label.WebLabel(fmDataInfoText());
            info.setFont(Application.defaultFontSmall);
            info.setForeground(new java.awt.Color(130, 130, 130));
            info.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 4, 0, 0));
            // 打开面板时若更新正在进行, 按钮直接渲染为"正在检查..."禁用态;
            // 轮询恢复(该次渲染没有挂 onDone 回调, 不轮询会永久停在禁用态)
            if (prog.fm.FMDataUpdater.getInstance().isRunning()) {
                btn.setEnabled(false);
                btn.setText(Lang.fmDataCheckRunning);
                javax.swing.Timer t = new javax.swing.Timer(500, ev -> {
                    if (!prog.fm.FMDataUpdater.getInstance().isRunning()) {
                        ((javax.swing.Timer) ev.getSource()).stop();
                        btn.setEnabled(true);
                        btn.setText(row.label);
                        info.setText(fmDataInfoText());
                    }
                });
                t.start();
            }
            btn.addActionListener(e -> {
                ReplicaBuilder.disposeAllPopovers();
                // 检查期间按钮禁用防重复; 进度与结果统一由 ProgressToast/toast 反馈
                btn.setEnabled(false);
                btn.setText(Lang.fmDataCheckRunning);
                prog.fm.FMDataUpdater.getInstance().checkAndApplyAsync(true,
                        () -> javax.swing.SwingUtilities.invokeLater(() -> {
                            btn.setEnabled(true);
                            btn.setText(row.label);
                            info.setText(fmDataInfoText());
                        }));
            });
            p.add(btn);
            p.add(info);
            return p;
        }

        // 飞行记录：打开目录 / 选择任意 .wpr 导出（无回放界面，导出后用 TacView 查看）
        if ("openRecordDir".equals(row.property)) {
            btn.addActionListener(e -> {
                ReplicaBuilder.disposeAllPopovers();
                try {
                    java.io.File dir = RecordStore.recordsDir();
                    if (!dir.exists())
                        dir.mkdirs();
                    if (!java.awt.Desktop.isDesktopSupported()
                            || !java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
                        DialogService.showMessageDialog(p, "当前系统不支持打开文件夹，请手动打开:\n" + dir.getAbsolutePath(),
                                "飞行记录", com.alee.laf.optionpane.WebOptionPane.INFORMATION_MESSAGE);
                        return;
                    }
                    java.awt.Desktop.getDesktop().open(dir);
                } catch (Exception ex) {
                    DialogService.showMessageDialog(p, "打开记录目录失败:\n" + ex.getMessage(),
                            "飞行记录", com.alee.laf.optionpane.WebOptionPane.ERROR_MESSAGE);
                }
            });
        }

        if ("exportRecord".equals(row.property)) {
            btn.addActionListener(e -> {
                ReplicaBuilder.disposeAllPopovers();
                java.awt.Window parent = javax.swing.SwingUtilities.getWindowAncestor(p);
                String lat = ctx.getStringFromConfigService("recordOriginLat", "55.7558");
                String lon = ctx.getStringFromConfigService("recordOriginLon", "37.6173");
                String name = ctx.getStringFromConfigService("selectedRecord", "");
                // 下拉框未选/记录已删时回退到最新一条；都没有则在弹窗里提示
                File wpr = RecordStore.resolveRecord(name);
                if (wpr == null)
                    wpr = RecordStore.latestRecord();
                RecordExportDialog.show(parent, wpr, lat, lon);
            });
        }

        if (row.fgColor != null) {
            java.awt.Color color = parseColor(row.fgColor);
            if (color != null) {
                btn.setForeground(color);
            }
        }

        p.add(btn);
        return p;
    }

    /** 原生框允许手输文件名，导入前再校验一次扩展名。 */
    private static boolean isValidConfigFile(File file) {
        if (file == null || !file.isFile())
            return false;
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".user.cfg")
                || name.matches(".*\\.user\\.cfg\\.bak(\\.[0-9_]+)?");
    }

    /**
     * 处理配置文件导入逻辑
     *
     * @param parentPanel 父面板，用于显示对话框
     * @param file        要导入的配置文件
     */
    private void handleConfigImport(WebPanel parentPanel, File file) {
        // 显示确认对话框 (使用 DialogService 避免 overlay 遮挡问题)
        int confirmResult = DialogService.showConfirmDialog(
                parentPanel,
                Lang.mImportConfirmContent,
                Lang.mImportConfirmTitle,
                com.alee.laf.optionpane.WebOptionPane.YES_NO_OPTION,
                com.alee.laf.optionpane.WebOptionPane.WARNING_MESSAGE);

        if (confirmResult == com.alee.laf.optionpane.WebOptionPane.YES_OPTION) {
            // 执行导入 - 热重载通过 CONFIG_CHANGED 事件触发
            boolean success = Application.ctr.getConfigService().importConfig(file.getAbsolutePath());
            if (!success) {
                DialogService.showMessageDialog(
                        parentPanel,
                        Lang.mImportFailContent,
                        Lang.mImportFailTitle,
                        com.alee.laf.optionpane.WebOptionPane.ERROR_MESSAGE);
            }
        }
    }

    /**
     * 版本信息行文案: "FM 数据: 2.59.0.28 (2026-09-23, 1 天前)" ——
     * 版本缺失显示 "-", 打包日期缺失(旧版 data 无 date 文件)省略括号段
     */
    private static String fmDataInfoText() {
        String ver = prog.fm.FMDataUpdater.readLocalVersion();
        String date = prog.fm.FMDataUpdater.readLocalDate();
        String dd = prog.fm.FMDataUpdater.displayDate(date);
        String rel = prog.fm.FMDataUpdater.relativeDays(date);
        String d = dd != null ? " (" + dd + (rel != null ? ", " + rel : "") + ")" : "";
        return String.format(Lang.fmDataInfoLine, ver != null ? ver : "-", d);
    }

    private java.awt.Color parseColor(String s) {
        if (s == null)
            return null;
        try {
            String[] p = s.split(",");
            if (p.length >= 3) {
                return new java.awt.Color(
                        Integer.parseInt(p[0].trim()),
                        Integer.parseInt(p[1].trim()),
                        Integer.parseInt(p[2].trim()));
            }
        } catch (Exception e) {
        }
        return null;
    }
}
