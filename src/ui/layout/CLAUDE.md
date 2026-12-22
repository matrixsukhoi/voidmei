# 设置面板布局（ui.layout）

本包只负责把 `ui_layout.cfg` 动态生成设置面板：`FlexGridLayout`/`ResponsiveGridLayout` + `renderer/` 下的行渲染器（switch/slider/combo/data 等）。

**MiniHUD 的 HUD 布局已不再使用本包**。MiniHUD 是自由画布：组件保存绝对坐标，没有父链/锚点/DAG；详见根 `CLAUDE.md`、`src/ui/overlay/CLAUDE.md`、`src/ui/component/CLAUDE.md`。

**HELP 行**（`HelpRowRenderer` + `ReplicaBuilder.createHelpItem`）用于只读功能说明列表：不绑定配置，悬浮显示 `:desc`/`:desc-img`；MiniHUD 设置页首个「功能列表」组用它。

**配置导入**：`ButtonRowRenderer` 的 `importConfig` 直接弹 `NativeFileDialog` 原生文件框，确认后调 `ConfigurationService.importConfig`。原 `ConfigImportDialog` 拖放弹窗已删除，不要重新引入。

**MiniHUD 关键设置行（`MINIHUD_KEY_SETTINGS`）**：`MiniHudKeySettingsRowRenderer` 读 `miniHudLayout` 文档，按可见组件实例生成两列扁平控件；渲染 `MiniHudKeySettings` 静态声明的关键设置（表速/马赫、雷达高度、随体/离体，以及机场面板的箭头/范围/最大显示数量/地图区域/告警距离/友军颜色/敌军颜色），支持 switch/combo/slider/spinner/color 控件（机场告警距离用 spinner，不要滑条），同名组件自动编号，隐藏组件跳过。值是布局文档里的组件属性，不是配置键；改完走 `context.syncStringToConfigService("miniHudLayout", ...)`（`markUiWrite`）+ `saveLayoutConfig()`：`setConfig` 发出的 `CONFIG_CHANGED("miniHudLayout")` 让 overlay 走 `withInterest` 重建，设置页则忽略自己的写入、不重建控件。**写前必须比较编码串，值没变就不写**：颜色框失焦等重复回调会形成“写入→页面重建→失焦→再写入”的循环。编辑器 `commitLayout` 的 `saveMiniHudLayout` 也会发同一个事件，设置页据此在增删/移动后重建显示。点击/拖动控件时按组件 id 重新读取最新文档再改，避免覆盖编辑器刚做的增删/移动。不要在这里自动发现组件属性。

## 常见坑

| 症状 | 原因 |
|---|---|
| 新行类型不显示 | 未在 `RowRendererRegistry` 注册 renderer |
| 设置改动不即时生效 | 配置键没进 `OverlayCatalog` 里对应面板的 `.withInterest()`（按前缀匹配） |
| hidden 行占位/崩溃 | hidden renderer 返回 null；动态页需容忍 null 组件 |
| 功能列表内容 2~3 次/秒闪烁 | HELP 行只有标签却挂了 `alignLabel`；`ResponsiveGridLayout.layoutContainer` 用标签当前 `getHeight()` 回写首选尺寸，形成“布局→改首选尺寸→再布局”振荡。HELP 行不要设 `alignLabel`；网格只强制宽度，高度用 UI 自然首选高度且等值才回写 |
