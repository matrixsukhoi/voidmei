# 设置面板布局（ui.layout）

本包只负责把 `ui_layout.cfg` 动态生成设置面板：`FlexGridLayout`/`ResponsiveGridLayout` + `renderer/` 下的行渲染器（switch/slider/combo/data 等）。

**MiniHUD 的 HUD 布局已不再使用本包**。MiniHUD 是自由画布：组件保存绝对坐标，没有父链/锚点/DAG；详见根 `CLAUDE.md`、`src/ui/overlay/CLAUDE.md`、`src/ui/component/CLAUDE.md`。

**HELP 行**（`HelpRowRenderer` + `ReplicaBuilder.createHelpItem`）用于只读功能说明列表：不绑定配置，悬浮显示 `:desc`/`:desc-img`；MiniHUD 设置页首个「功能列表」组用它。

**配置导入**：`ButtonRowRenderer` 的 `importConfig` 直接弹 `NativeFileDialog` 原生文件框，确认后调 `ConfigurationService.importConfig`。原 `ConfigImportDialog` 拖放弹窗已删除，不要重新引入。

## 常见坑

| 症状 | 原因 |
|---|---|
| 新行类型不显示 | 未在 `RowRendererRegistry` 注册 renderer |
| 设置改动不即时生效 | 配置键没进 `Controller` 对应 overlay 的 `.withInterest()` |
| hidden 行占位/崩溃 | hidden renderer 返回 null；动态页需容忍 null 组件 |
