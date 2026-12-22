# Overlay 开发（ui.overlay）

## 文件与继承层级

```
DraggableOverlay (ui/base/, WebLaF 可拖拽窗)
  ├─ BaseOverlay (列表型: dataPanel + 可插拔 OverlayRenderer/ZebraListRenderer, 后台线程轮 dataSupplier)
  │    └─ FlightInfoOverlay / PowerInfoOverlay / GearFlapsOverlay / FMUnpackedDataOverlay
  ├─ MiniHUDOverlay (组件化自绘, 非 BaseOverlay)
  ├─ CrosshairOverlay (独立准星, 纯静态绘制, 无 FlightDataBus 订阅)
  └─ AttitudeOverlay / EngineControlOverlay / ControlSurfacesOverlay (自绘)
```

另有：`MinimalHUDContext`（MiniHUD 不可变配置快照）、`logic/HUDCalculator`（纯计算）、`model/HUDData`、`SituationAware`。

## 生命周期契约

| 方法 | 时机 | 要点 |
|------|------|------|
| `init(Controller, Service, OverlaySettings)` | 进游戏模式 | 注册 FlightDataBus，产线样式 |
| `initPreview(Controller, OverlaySettings)` | 设置界面预览 | **无 Service**，用静态演示数据；可拖拽；预览样式 |
| `reinitConfig()` | interest 键变化（WYSIWYG） | EDT 上原地更新外观，**不重建** overlay |
| `dispose()` | 退出/关闭预览 | **必须**注销 `FlightDataBus.unregister` **和** `AlwaysOnTopCoordinator.unregisterOverlay`（防僵尸监听/僵尸窗口） |

**游戏态鼠标穿透是统一契约**：`OverlayManager.open()` 对游戏态窗口调 `ui.util.NativeWindowStyle.setClickThrough(window, true)`（`WS_EX_TRANSPARENT`，JNA）。`setFocusableWindowState(false)` 只防抢焦点，**不能**让点击落到游戏。预览态窗口不走 `open()`，保持可拖拽；不要在各 overlay 的 `init()` 里自行设置，也不要把预览窗设为穿透。异步首次显示（`BaseOverlay.run`）由 `componentShown` 兜底。

## 注册（Controller.registerGameModeOverlays）

`overlayManager.registerWithPreview(配置开关键, 工厂, 游戏态init, 预览init, reinitConfig, previewEnabled).withInterest("key1", "key2")`——interest 列表内的配置键变化才触发 `reinitConfig()`，新配置键记得加。复杂可见性条件用 `ActivationStrategy`（`config("key").and(gameModeOnly()/jetOnly()/propOnly())`）。

## 线程与数据访问

- UI 更新一律 `SwingUtilities.invokeLater`；长操作（HTTP/IO）放后台；脏检查后才 repaint
- **数据访问渠道**：高频数值走 `TelemetrySource`（`getAoA()`/`getIAS()` 等）；低频标志走 `event.getPayload()`（isJet/fatalWarn/mapGrid）；FM 配置直接读 `Blkx`（经 `FMManager.getInstance().current()`）
- 配置经 `c.getConfigProvider()`，位置保存经 `OverlaySettings.saveWindowPosition()`；禁止把 config 强转 Controller

## 动力信息推力/功率分台显示（PowerInfoOverlay）

- 两个独立开关（面板「显示设置」分组，默认都关）：`perEnginePower`「功率分台显示」、`perEngineThrust`「推力分台显示」。开启后按 8111 实报台数（`TelemetrySource.getEngineCount()`）把对应的「推力」/「功率」合计行**原地**换成「推力1..N」/「功率1..N」：在 `getFieldDefinitions()` 里按 key 替换，字段位置保持原处（推力留在功率下面），**不要追加到字段列表末尾**。另一个合计行及实功率等其它字段完全不动；单发机型（<2 台）不拆台。**设置页开关顺序要和面板数据行顺序一致：功率在前、推力在后**。
- **行数不要写进 ui_layout.cfg 静态 item**：字段数一旦固定，开关关闭时面板底部会永久留空行，多发动机机型也放不下。台数变化（换机型/退局）由 `onFlightData` 比对 `builtEngineCount` 触发 `reinitConfig()` 重算窗口高度，只在台数真的变了时重建（任一开关开着都要检查）。
- 8111 的逐台数据：推力 `thrust N, kgs` → `State.thrust[]` → `TelemetrySource.getEngineThrust(index)`；功率 `power N, hp` → `State.power[]` → `TelemetrySource.getEnginePower(index)`。转速、桨距、进气压、温度等仍只有 1 号机或合计，不要假装有分台数据。
- 逐台功率行沿用原「功率」行的 `:visible-when` / `:na-when`（从 `groupConfig.rows` 里按 `getHorsePower` 找到原行后在 `bindPerEngineFields()` 里绑定）：喷气机仍隐藏、`<=0` 或哨兵值显示 "-"。新增分台字段时别漏了这层口径。
- 预览态没有 Service：`perEngineRowCount()` 固定按 2 台演示，靠 `previewValue` 显示演示值（分台推力 500、分台功率 600）。

## MiniHUD 特有架构

组件化而非列表渲染：`MinimalHUDContext`（不可变快照，reinitConfig 时重建）+ `HUDCalculator`（Service 线程预计算 HUDData）+ 自由画布场景 + 原子 `HUDComponent[]`。HUDData 在 Service 线程预计算后才发布事件，EDT 只消费（降延迟 40-60ms）。组件细节见 `../component/CLAUDE.md`。

**自由画布（v1.587+）**：MiniHUD 的内容/位置由用户布局决定，旧 `showHUD*` 开关已删除。所有组件保存画布绝对坐标，没有父子/锚点；窗口跟随内容包围盒，保存画布原点的屏幕锚点，内容增删或字体变化时其他组件不漂。**不要改回保存窗口左上角**：内容包围盒一变，整个 HUD 会跟着漂。

**窗口位置持久化口径（关键）**：面板 x/y 只是「画布锚点」的等价存储，保存与还原必须用同一套**与运行时显隐无关**的静态基准：`scene.bounds(true)`（含隐藏组件）+ `getStaticMaxDrawPadLeft()`；`layoutAndFit()` 还原锚点、`saveCurrentPosition()` 落盘两端严格互逆。**不要用 `bounds(false)` 或按可见性过滤的 padLeft**：机场面板、襟翼条等运行时显隐会让同一个存储值每次进出游戏/预览换算成不同锚点，表现为 HUD 持续漂移（2026-11-15 真机复现：机场面板在布局最上方，进游戏初始化时机场列表为空被隐藏，飞行结束关闭时可见，每轮上移约 2.1 行高；预览态则因编辑工作区 margin 每轮下移）。仅设置窗预览态可编辑：**默认只读（只显示「编辑」按钮）**，点「编辑」后才能多选、拖动、缩放、右键增删/改属性；编辑态显示边界框、图层、撤销/重做，游戏态只读。布局存在 MiniHUD 面板的隐藏配置项里，随配置合并/导入/出厂一起走；老配置升级时一次性换算，窗口位置/字体等偏好不动。所有显示方式（表速/马赫、标签、高度来源、随体/离体）都是组件属性，无全局开关；襟翼条与数据区独立。其中表速/马赫、雷达高度、随体/离体三类是关键设置，由 `MiniHudKeySettings` 静态声明并在 MiniHUD 设置页按可见组件实例生成开关（见 `ui.layout` 的 `MINIHUD_KEY_SETTINGS` 行），值直接写 `miniHudLayout`。组件扩展与原子类型约定见 `../component/CLAUDE.md`。

**机场面板（画布组件，v1.587+）**：`airfield` 组件由 `AirfieldWidget` 包住 `MiniHudAirfieldPanel`，和普通组件一样进入 `miniHudLayout`/`scene`，可拖动、缩放、调图层、撤销与持久化；**不要再把面板放回 `MiniHUDOverlay` 特殊定位**。机场数据来自 `Service.airfields`（`MapObj` 每 10 个轮询周期解析 map_obj，按 `grid_size` 换算米制，过滤 600m 以下跑道），通过 `WidgetBuildContext.airfields` 注入；行数/宽度变化时组件首选尺寸变化，EDT 用 `scene.syncPreferredSizes()` 触发 `layoutAndFit()`，不要每帧重建字符串或重排窗口。配置项（箭头/全部或最近/最大显示数量/地图区域/友敌颜色/告警距离）是**该组件实例的布局属性**（`MiniHudProps.AIRFIELD_*`），`AirfieldWidget` 构造时从 `c.widget` 读取后传给 `configure()`；不要再从 `HUDSettings` 的全局键读。旧全局键由 `ConfigManager.seedAirfieldSettings()` 升级时迁入布局文档。预览态用 `MiniHudPreviewData` 演示行，游戏态用 `Service.airfields`。箭头是矢量绘制，不依赖字体含箭头字形；**必须用浮点 `Path2D` 画柄和三角**，整数坐标四舍五入会让箭头底边中点偏离柄轴线，出现“头歪一点”的像素错位。**只有敌军机场告警**：文字颜色保持不变，整行画琥珀色方框并按系统时钟 400ms 相位闪烁。`Service.airfields` 在阵亡/观战/无 Player 图标时会被清空，组件随下一次数据更新隐藏。

准星已拆为独立 `CrosshairOverlay`（配置面板「准星」）。它的面板 x/y 表示**窗口中心**（不是左上角），改大小时围绕中心缩放；`saveCurrentPosition()` 也存中心点。`CrosshairGauge` 矢量臂自然外接 `2×width`，开窗按此留 padding。「准星设置」里的「居中到屏幕中心」按钮（`ButtonRowRenderer` 的 `centerCrosshair`）把相对坐标写回 (0.5, 0.5)，再对活动实例调 `reinitConfig()`；准星未启用没有实例时只落盘位置、下次显示生效。这个按钮不新增配置键，**不要**给它加 `.withInterest()` 键。

**飞行信息 · 出生计时（2026-12）**：按用户要求，出生计时**只作为「飞行信息」面板内的一行数据**（`ui_layout.cfg` 数据开关组，`getSpawnTimerSeconds`，`TIME_MM_SS`），**不要再做独立 overlay/独立面板**。`FlightInfoOverlay` 的 `onFlightData` 仍走 `FieldOverlay.updateBoundField()`；另外它有一个 EDT 上的 `javax.swing.Timer`（200ms，`dispose()` 必停）调用 `FieldOverlay.refreshBoundField(key)` 只重算这个字段——无效帧期间没有 FlightDataEvent，纯事件驱动会让阵亡/退局后的出生计时冻结在旧值。`reinitConfig()` 重建字段后要重置秒数缓存并立即刷新一次，否则无事件时停在新字段的预览值。预览无 Service，保留配置里的 previewValue（`14'37`）；游戏态未出生/重置由 `formatTime(-1)` 显示 `--'--`。

**MiniHUD 自定义数据字段刷新**：自定义数据段里的字段同样反射读取 `TelemetrySource`，不能只依赖 `FlightDataEvent`。`MiniHUDOverlay` 通过 200ms EDT timer 调 `MiniHudScene.updateFieldData()`，因此出生计时放进 MiniHUD 后，在阵亡/退局或发动机停转导致事件暂停时仍会从旧值更新为 `--'--`。timer 必须在 `dispose()` 停止；普通 HUD 数据仍走事件回调。

## 性能

paint/draw 零分配（Color/Font 缓存）；模板宽度防抖；脏检查。窗口样式/滑条/绘图配置统一用 `ui.util` 的 Helper（见 `../util/CLAUDE.md`）。

## DPI

字体/尺寸乘 `Application.dpiScale`（在 `reinitConfig()` 里做，预览同步生效）；屏幕定位用 `Application.logicalWidth/Height`（逻辑像素），不用 `Toolkit.getScreenSize()`（物理像素）；MiniHUD 经 `MinimalHUDContext.create()` 自动级联缩放；`BaseOverlay` 的 scaleFactor 已含 DPI。100%/200% 两档都要验证。

## 常见坑

| 症状 | 原因 |
|------|------|
| 关闭后泄漏/崩溃 | dispose 未注销 FlightDataBus |
| Alt+Tab 后销毁窗口复活 | dispose 未注销 AlwaysOnTopCoordinator |
| UI 随机损坏/冻结 | EDT 违规（未 invokeLater / EDT 阻塞操作） |
| WYSIWYG 不刷新 | 配置键没进 `.withInterest()` |
| 预览 NPE | initPreview 没有 Service，未用演示数据 |
| 卡顿掉帧 | paint 分配对象 / 未脏检查 |
| 失焦隐藏后按 P/FM 热键又冒出来 | BaseOverlay.run 每 200ms `setVisible(true)` 复活窗口；`isVisibleNow()` 和热键 toggle 都要检查 `AlwaysOnTopCoordinator.isOverlaysHidden()` |
| Alt+Tab 回游戏时已关闭的面板闪一下 | `showAllOverlays()` 无差别 `setVisible(true)`；coordinator 只应恢复失焦前本来可见的窗口 |
| 高分屏过大过小 | 未乘 dpiScale / 用了物理像素 |
| 每次进游戏/预览 MiniHUD 整体漂移 | 位置持久化用了动态包围盒或可见性过滤的 padLeft；保存与还原必须都用 `bounds(true)` + 静态 padLeft |
| 游戏里点 HUD 区域没反应/鼠标被吞 | 窗口只有 `setFocusableWindowState(false)`，还缺 `WS_EX_TRANSPARENT`（由 `OverlayManager.open()` 统一加） |
