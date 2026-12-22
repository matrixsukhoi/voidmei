# Overlay 开发（ui.overlay）

## 继承层级

```
DraggableOverlay (ui/base/, 无边框窗口: 打开、预览拖动、位置保存)
  ├─ CanvasOverlay (一块自绘画布)
  │    ├─ FieldOverlay (按 cfg 数据行排版; 飞行信息直接用它) → PowerInfoOverlay
  │    ├─ EngineControl / ControlSurfaces / Attitude / GearFlaps / Crosshair
  │    └─ MiniHUDOverlay
  └─ FMUnpackedDataOverlay (文字列表)
```

## 生命周期

| 方法 | 时机 |
|------|------|
| `open(config, settings, preview)` | 打开；依次调 `build()`（只一次）、`reinitConfig()` |
| `reinitConfig()` | 打开时和配置变化后：重算字体、尺寸、位置，不重建窗口 |
| `onFrame(Frame)` | 游戏中每份新数据一次。`DEAD`（阵亡、观战、刚出生还没被地图确认）时也会来：仪表数据照旧，但没有坐标、机场、出生计时和告警 |
| `onPreview(FMHandle)` | 预览打开或换机型后 |
| `dispose()` | 关闭；已注销置顶，子类一般不用重写 |

全部在 EDT 上。面板不决定自己该不该显示，不开线程、不用定时器、不订阅事件；数据只取自传进来的 Frame。显隐、鼠标穿透、出错隔离都在 `OverlayManager`。

登记在 `prog.OverlayCatalog`：`overlays.add(开关键, 配置分组, 工厂).withInterest(键前缀...)`。

## 动力信息分台显示（PowerInfoOverlay）

- 两个独立开关，默认都关：`perEnginePower`、`perEngineThrust`。开启后把合计行**原地**换成「推力1..N」/「功率1..N」，不要追加到末尾；单发机型不拆。**设置页开关顺序与面板数据行一致：功率在前、推力在后**。
- **行数不要写进 ui_layout.cfg**：否则开关关闭时面板底部会永久留空行，多发机型也放不下。台数变了才重排。
- 逐台行沿用原行的 `:visible-when` / `:na-when`（喷气机不显示功率、`<=0` 显示 "-"）。其余发动机数据只有 1 号机，不要假装有分台数据。
- 预览按 2 台演示。

## MiniHUD 特有架构

`MinimalHUDContext`（配置快照，`reinitConfig()` 时重建）+ 自由画布场景 + 原子组件。组件细节见 `../component/CLAUDE.md`。

**自由画布（v1.587+）**：MiniHUD 的内容/位置由用户布局决定，旧 `showHUD*` 开关已删除。所有组件保存画布绝对坐标，没有父子/锚点；窗口跟随内容包围盒，保存画布原点的屏幕锚点，内容增删或字体变化时其他组件不漂。**不要改回保存窗口左上角**：内容包围盒一变，整个 HUD 会跟着漂。

**窗口位置持久化口径（关键）**：面板 x/y 只是「画布锚点」的等价存储，保存与还原必须用同一套**与运行时显隐无关**的静态基准：`scene.bounds(true)`（含隐藏组件）+ `getStaticMaxDrawPadLeft()`；`layoutAndFit()` 还原锚点、`saveCurrentPosition()` 落盘两端严格互逆。**不要用 `bounds(false)` 或按可见性过滤的 padLeft**：机场面板、襟翼条等运行时显隐会让同一个存储值每次进出游戏/预览换算成不同锚点，表现为 HUD 持续漂移（2026-11-15 真机复现：机场面板在布局最上方，进游戏初始化时机场列表为空被隐藏，飞行结束关闭时可见，每轮上移约 2.1 行高；预览态则因编辑工作区 margin 每轮下移）。仅设置窗预览态可编辑：**默认只读（只显示「编辑」按钮）**，点「编辑」后才能多选、拖动、缩放、右键增删/改属性；编辑态显示边界框、图层、撤销/重做，游戏态只读。布局存在 MiniHUD 面板的隐藏配置项里，随配置合并/导入/出厂一起走；老配置升级时一次性换算，窗口位置/字体等偏好不动。所有显示方式（表速/马赫、标签、高度来源、随体/离体）都是组件属性，无全局开关；襟翼条与数据区独立。其中表速/马赫、雷达高度、随体/离体三类是关键设置，由 `MiniHudKeySettings` 静态声明并在 MiniHUD 设置页按可见组件实例生成开关（见 `ui.layout` 的 `MINIHUD_KEY_SETTINGS` 行），值直接写 `miniHudLayout`。组件扩展与原子类型约定见 `../component/CLAUDE.md`。

**机场面板（画布组件，v1.587+）**：`airfield` 组件由 `AirfieldWidget` 包住 `MiniHudAirfieldPanel`，和普通组件一样进入 `miniHudLayout`/`scene`，可拖动、缩放、调图层、撤销与持久化；**不要再把面板放回 `MiniHUDOverlay` 特殊定位**。机场数据来自 `Frame.airfields`（每 10 个轮询周期解析一次 map_obj，按 `grid_size` 换算米制，过滤 600m 以下跑道）；行数/宽度变化时组件首选尺寸变化，EDT 用 `scene.syncPreferredSizes()` 触发 `layoutAndFit()`，不要每帧重建字符串或重排窗口。配置项（箭头/全部或最近/最大显示数量/地图区域/友敌颜色/告警距离）是**该组件实例的布局属性**（`MiniHudProps.AIRFIELD_*`），`AirfieldWidget` 构造时从 `c.widget` 读取后传给 `configure()`；不要再从 `HUDSettings` 的全局键读。旧全局键由 `ConfigManager.seedAirfieldSettings()` 升级时迁入布局文档。预览态用 `MiniHudPreviewData` 演示行，游戏态用 Frame。箭头是矢量绘制，不依赖字体含箭头字形；**必须用浮点 `Path2D` 画柄和三角**，整数坐标四舍五入会让箭头底边中点偏离柄轴线，出现“头歪一点”的像素错位。**只有敌军机场告警**：文字颜色保持不变，整行画琥珀色方框并按系统时钟 400ms 相位闪烁。阵亡/观战时 Frame 不带机场，组件随之隐藏。

准星已拆为独立 `CrosshairOverlay`（配置面板「准星」）。它的面板 x/y 表示**窗口中心**（不是左上角），改大小时围绕中心缩放；`saveCurrentPosition()` 也存中心点。`CrosshairGauge` 矢量臂自然外接 `2×width`，开窗按此留 padding。「准星设置」里的「居中到屏幕中心」按钮（`ButtonRowRenderer` 的 `centerCrosshair`）把相对坐标写回 (0.5, 0.5)，再对活动实例调 `reinitConfig()`；准星未启用没有实例时只落盘位置、下次显示生效。这个按钮不新增配置键，**不要**给它加 `.withInterest()` 键。

**出生计时**：只作为「飞行信息」面板内的一行（用户要求），不要再做独立 overlay；预览显示 `14'37`，未出生显示 `--'--`。

## 性能

paint/draw 零分配（Color/Font 缓存）；模板宽度防抖；值没变不重画。绘图统一用 `ui.util` 的 `GraphicsUtil`/`HudPainter`。

## DPI

字体/尺寸乘 `Application.dpiScale`（在 `reinitConfig()` 里做，预览同步生效）；屏幕定位用 `Application.logicalWidth/Height`（逻辑像素），不用 `Toolkit.getScreenSize()`（物理像素）；MiniHUD 经 `MinimalHUDContext.create()` 自动级联缩放；其他面板用 `scaledFontSize()`。100%/200% 两档都要验证。

## 常见坑

| 症状 | 原因 |
|------|------|
| 改设置预览不刷新 | 配置键没进 `OverlayCatalog` 的 `.withInterest()`（按前缀匹配） |
| 某项一直显示 "-" | 日志里找“没有这个数据”：cfg 的变量名写错；否则是该机型 8111 没有这个字段 |
| 卡顿掉帧 | paint 分配对象，或反复 `setVisible`（issue #54） |
| 高分屏过大过小 | 未乘 dpiScale / 用了物理像素 |
| 每次进游戏/预览 MiniHUD 整体漂移 | 位置持久化用了动态包围盒或可见性过滤的 padLeft；保存与还原必须都用 `bounds(true)` + 静态 padLeft |
| 游戏里点 HUD 区域没反应/鼠标被吞 | 窗口只有 `setFocusableWindowState(false)`，还缺 `WS_EX_TRANSPARENT`（由 `OverlayManager.open()` 统一加） |
