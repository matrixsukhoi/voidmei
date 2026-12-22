# UI 工具（ui.util）

可复用 UI 工具类，静态方法、零分配、线程安全。每个都为收敛 3+ 处重复代码而生。

| 类 | 职责 / 关键方法 |
|----|----------------|
| `GraphicsUtil` | `configureOverlayRendering`（统一抗锯齿设置）、`createPreciseStroke`（端点精确的画笔）、`metrics(Font)`（离屏量字宽） |
| `HudPainter` | HUD 的基本笔画：带描边的 `text`、名称+单位的 `reading`、`hBar`/`vBar` |
| `NativeWindowStyle` | 鼠标穿透（`WS_EX_TRANSPARENT`），由 `OverlayManager` 统一调用 |
| `FastNumberFormatter` | 零分配数字格式化到 `char[]` 缓冲（int/带小数），HUD 行/表盘热路径用 |
| `DialogService` | 对话框显示（`showDialog`/`showColorChooser`），与 AlwaysOnTopCoordinator 协调保证对话框浮于游戏 overlay 之上 |
| `NativeFileDialog` | 文件打开/保存框：Windows 用 JNA 调 `IFileOpenDialog`/`IFileSaveDialog`（资源管理器同款），其他平台或 COM 失败回退 `JFileChooser`。**AWT `FileDialog` 是 comdlg32 旧模板，不要用**；JDK 8 标准版也没有 `sun.awt.windows.useCommonItemDialog`（只有 JetBrains Runtime 有）。`WindowsNativeFileDialog` 里的 vtable 下标是手写的 COM 签名，改动时必须对照 FileKit/JNA 的 IFileDialog 定义；JNA 的 `Structure[]` 必须连续内存，单 filter 传单个结构体即可 |
| `Toast` | **项目唯一通知库**（原 WebLaF NotificationManager 系与自绘 toast 已全部退役，`NotificationService` 已删除）：`show(text)`(默认 5s) / `show(text, ms)` / `show(text, ms, icon)`（左侧图标，about 用）定时通知；`showProgress(text, Action...)` 返回 `Progress` 句柄（update 确定进度/stage 不定模式/close 销毁/dismiss 收起——任务继续、后续更新静默）。`Action(label, onClick)` 通知上的平面文字按钮（EDT 回调）。自绘 per-pixel 透明窗+圆角卡片+假阴影+细自绘进度条（折返式扫描）；多条自动垂直堆叠；任意线程安全；headless 全链 no-op。视觉常量集中类头。**已知边界**：per-pixel 透明在 GPU 兼容模式（软件渲染）+ 部分老驱动可能异常，改视觉时真机验一轮 |

新增工具的门槛：模式在 3+ 文件重复才建类；静态方法+清晰参数名；迁移存量代码。
