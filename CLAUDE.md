# *** 使用中文思考 ***
# 做完需求后和修复问题后, 要将对项目的理解和容易踩坑的地方更新到CLAUDE.md和相关文档里. 主要是记录high level的东西.
# *** fmdata在data下, 写需求时会依赖data下的各种飞机的数据; 对于做需求来说, 需求影响到的每一个飞机, 要列出一个列表确认. 每一个需求的测试也要遍历data的所有涉及的飞机 ***
# 如果子agent出现了没有读写权限的情况, 及时停止子agent
# 不要让测试假通过
# 代码里的注释要简洁精炼
# 写代码时, 关键的地方和问题修复一定要添加和补充中文注释
# 发布版本和发布tag时要更新版本更新文档, 不要忘了加入"FM文件更新到"
# 测试手册.md 由 agent 维护, 审美与规则见正文"测试手册"节; 每次做完特性或修完 bug 必须补充/更新场景并做纯审美审查, 真机验证后在测试版本列登记版本号
# commit 和 push 都需要用户的明确指令, 不能自行发起或扩大动作 (例如让你 commit 时不要自行切分支)
# 所有改动直推 master, 不走 PR、不切分支. commit要保持简洁. push前要尽量按照功能合并, 不要零零散散
# 你不用考虑什么时候打tag发版. 听用户的明确指令就行.
# 打tag发版时, 先去github的release里看上一个版本的版本号是什么. 版本号一定要严格根据github的release递增, 递增基准是已发布的 Latest,不是 tag/draft. 打tag和更新更新日志时不要立刻commit&push, 一步一步等用户指令
# 本地验证时可以写临时测试用例/脚本测试, 但是是否要保留并git提交最终一定要问用户! 很多测试用例是没有用的, 听用户的判断
# **测试用例不擅自新增**: agent 缺少用户手里的场景上下文, 场景理解不透时写出的测试牛头不对马嘴、分不清等价类 (2026-09-25 哨兵值场景测试返工: 同一数据形态在不同局被标成两个矛盾的场景, 五个资产只留空壳帧一个)。要加测试时等用户明确指示怎么加
# 历史上发现的容易踩坑的地方:
 - 直升机有的有可释放起落架, 有的是固定起落架
 - 战雷 8111 状态转换窗口的退化帧形态 (2026-09-25 真机抓包, f4u-4b): 选机/载入/RTB 期 state 发单键 `{"valid": false}` 空壳帧; 载入后有一段幽灵帧 (state 是上一局冻结的全量真数据, indicators 只剩 3 键 type=dummy_plane, 靠 DUMMY_PLANE 检查挡住); 空中出生从按出击到出生 ~17 秒是 27 键占位帧 (缺 AoA/AoS/Ny/水温, IAS=0/RPM=600, indicators 温度=-273.15 绝对零度); RTB 后 Ny/AoA/AoS 可单独缺失十几秒; J3 后 ~11 秒仍是真实值 (死亡回放, 油门残留/RPM 衰减), 哨兵守卫拦不住, 由死亡检测收口。防线: State/Indicators isSingleKeyFrame 丢弃空壳帧、playerLive 类判定用 >0、VoiceWarning 各告警消费原始字段前加哨兵守卫、formatDataAsStrings 哨兵显示 "-"。**已拍板不做**: 出生等待占位帧的整帧丢弃——"哪个机型在什么时机缺哪些键"是战雷侧实现行为, 无契约可依 (机型间也无等价类可言, 先例: P-63 无 RPM throttle 键), 抽样归纳不出可靠判据, 收益小不投入。新增消费 8111 原始字段的判断必须防哨兵值
 - 8111 每发字段的口径分两类, 需求/修复时先确认要哪一种: **推力、功率的面板合计 = 全部发动机合计** (`State.totalThr` / `Service.updateEngineState` 按 engineNum 累加); 逐台值也在 `State.thrust[]`/`State.power[]`（`thrust N, kgs`/`power N, hp`），动力信息分台显示走 `TelemetrySource.getEngineThrust/getEnginePower`；**转速、桨距角、进气压、水温、油温、油门、混合比、散热器、增压器 = 只解析 1 号机** (`State` 单值字段 + `RPM 1`/`manifold pressure 1`), 多发机型每个指标在 UI 上也只有一条。2026-12 修推力回归: v1.581 零GC绑定把原来的总量 `sTotalThr` 换成了单发 `thrust[0]`, 多发喷气只显示 1 号机推力 (v1.581~v1.587), 修复后 `getThrust()` = 全发合计。别照搬同类字段的来源
 - 语音告警的转速基准 `Service.maximumThrRPM` 不能只在 `getMaximumRPM=false` 时从 `FMManager.current()` 取一次：换机/进游戏时新 FM 是异步加载的，加载完成前 `current()` 仍是旧机句柄，会把旧机 maxRPM 锁死（实测 tempest 3701 残留到 f4u-4b 实际 2800；throttle 110 / RPM 2781 被算成 75% 低转速，warn_lowrpm 每 10 秒循环误报，8111 数据本身正常）。现在 FM 可用时每周期刷新；以后新增任何从 FM 派生的缓存值都不能用“只取一次”的锁，或者必须挂到 FM 句柄/名称上失效。

# CLAUDE.md

VoidMei 的开发指引。原则：只记录代码里看不出来的知识（命令、流程、契约、坑），不复述代码本身。

## 协作约定（硬性）

- **所有涉及 UI 的修改都必须先和用户对齐**：是否新面板、放进哪个已有面板、字段位置/标签/格式/交互/样式都先确认，不要自行新增独立面板或自创布局（2026-12 出生计时器返工：私自新增独立 overlay，被要求并回「飞行信息」）。

## 项目概览

Java 8 Swing 遥测悬浮窗（War Thunder HUD overlay）。轮询游戏本地 HTTP API（127.0.0.1:8111，~10Hz）解析实时飞行数据，结合离线拆包的 FM（.blkx）文件计算派生指标，以半透明 overlay 呈现。约 159 个 Java 文件。

**严格 Java 8**（1.8.x）：EXE 由 launch4j 强制 `maxVersion: 1.8.999`；JVM flags `-Dsun.java2d.uiScale=1 -Xms64m -Xmx320m`（见 voidmeil4j.xml）。

## 依赖策略

- **不再强制零依赖**（2026-11-14 用户拍板）：有成熟库优先用库，避免手写解析/协议实现。
- 现有 8111 手写 JSON 解析（`State`/`Indicators`/`MapObj`/`MapInfo`/`.wpr` meta）计划全量迁移到标准 JSON 库；这是本特性之后的**独立任务**，迁移前新代码优先用库，不要继续扩展手写解析。
- 新增依赖放 `dep/`（`build.py` 的 classpath 与 dist 已自动包含），注意 Java 8 兼容、GPL 兼容和分发包体积。

## 构建命令

统一入口 `python script/build.py`（Python 3.8+ 标准库，Windows/Linux/CI 行为一致）。版本号由 `VOIDMEI_VERSION` 环境变量注入（CI 从 git tag 提取，本地缺省 `dev`）。

```bash
python script/build.py compile   # 编译 src/ → bin/
python script/build.py run       # 本地运行 (bin/ 缺失自动编译)
python script/build.py test      # 全部单元测试; test <套件> 跑指定套件
                                #   (atmosphere/piston/visibility/voicepack/fmstore/fmpaths/fmhandle/real8111/e2e)
python script/build.py test spitfire  # 真机 FM 验证 (项目内 data/ 的 blkx, 无 data 自动跳过)
                                #   spitfire / tempest / fuzz-blkx (blkx 变异 fuzz)
python script/build.py jar       # 打 jar (MANIFEST 注入版本号)
python script/build.py exe       # 打 exe (launch4j)
python script/build.py dist      # 组装分发包 → dist/VoidMei_v*.zip (含裁剪版 data)
python script/build.py fmdata    # 游戏版本更新后: 解包并裁剪 FM 数据 (游戏目录自动探测, WT_GAME_DIR 可显式指定)
python script/build.py clean     # 清理构建产物

# mock server (模拟 8111 API, 场景 s1~s5 见 script/mock_scenarios/; snapshots/real_empty_shell
#   为真机抓包的空壳单键帧快照, 端点体按战雷单行原文保真存储, real8111 套件用)
python3 script/mock_8111.py serve --port 8111 --scenario s5_missing_fm

# FM 端到端回归 (起 mock + 应用跑 N 秒 + 日志断言 A1~A6)
python script/build.py test e2e          # 两场景 (s2/s5) 各 20 秒; 8111 被占自动跳过
bash script/e2e_fm.sh --scenario s5_missing_fm --duration 120   # 单场景长跑 (慢, 不进 test all)

# 8111 诊断抓包（高频 state/indicators；哨兵值/缺失字段/数值跳变）
python script/capture_8111.py --duration 60 --out build/diag_8111.jsonl
#   抓包期间终端回车输入文字可打时间标记；--only state|indicators；结束打印异常字段时间段
# 8111 全流程抓包（供 replay_8111.py 回放；含 map_obj/map_info/map.img 与无数据时段）
python script/capture_flow_8111.py --out build/flow_8111.jsonl.gz --port 8111
# 回放抓包（先完全退出游戏，回放占用 8111/9222；时间轴从第一个请求开始）
python script/replay_8111.py --capture build/flow_8111.jsonl.gz
```

**bin/ 被 IDE 污染**：Eclipse 自动构建默认输出 `bin/`，如果项目 JRE/编译器配成新版 JDK，会把改动的 class 编成 class version 69，Java 8 运行时报 `UnsupportedClassVersionError`。`build.py run/test/jar` 的 `ensure_compiled()` 会检测 `bin/` 中非 major 52 的 class 并自动重编；IDE 侧应把 Java Compiler/JRE 设为 1.8，或关闭自动构建/改输出目录。

**两个抓包工具不要混用**：

- `capture_8111.py`：**诊断用**。固定抓 `state`/`indicators`（默认 10Hz），解析 JSON 后统计 `-65535` 哨兵、字段缺失和异常时段，支持回车打时间标记；输出 `{"ts":epoch,"ep":...,"body":<parsed JSON>}`，不能直接喂 `replay_8111.py`。它会自动探测 `/state.json` 与 `/state` 两种路径，并显式禁用系统代理。
- `capture_flow_8111.py`：**全流程回放用**。`/state`/`/indicators` 20Hz + `/map_obj.json`/`/map_info.json` 2Hz + `/map.img` 每张地图一次；输出 `{"t":ms,"ep":...,"port":8111,"ok":true,"body":"..."}`（`/map.img` 用 `b64`），请求失败/8111 不可用记 `ok:false`。回放端对 `ok:false` 直接断开连接，从而还原“没有 8111 数据”的时段；同一端点在两次抓包之间沿用上一条响应。

### 运行中 JVM 状态探针（只读排障）

8111 只反映接口原始值；要确认 VoidMei 自己**实际消费/缓存的值**（例如告警用的 `Service.maximumThrRPM`、`getMaximumRPM`、`playerLive`、`playerDeadOnMap`、`sState` 字段，`FMManager.current()` 的句柄/`blkx.maxRPM`，以及 `OverlayManager.entries["enableVoiceWarn"]` 里各 `VoiceAlert` 的 `isAct`/`lastTimePlay`），用 JDK8 Attach API 把只读 agent 挂到运行中的 JVM。工具在 `script/live_probe/`（`AttachProbe.java` + `LiveProbe.java` + `MANIFEST.MF`），只反射读字段，不改程序状态；输出追加到指定的 dump 文件，可隔几秒再挂一次对比 `lastTimePlay` 是否在推进。

项目根目录下 PowerShell 流程（`$jdk` 是 javac 所在 JDK，需有 `lib/tools.jar`）：

```powershell
$jdk = Split-Path (Split-Path (Get-Command javac).Source)
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Select-Object ProcessId,CommandLine   # 确认是 prog.Launcher 的 PID
javac -encoding UTF-8 -cp "bin;dep/*" -d build/live_probe/classes script/live_probe/LiveProbe.java
javac -encoding UTF-8 -cp "$jdk/lib/tools.jar" -d build/live_probe/classes script/live_probe/AttachProbe.java
jar cfm build/live_probe/liveprobe.jar script/live_probe/MANIFEST.MF -C build/live_probe/classes LiveProbe.class
java -cp "build/live_probe/classes;$jdk/lib/tools.jar" AttachProbe <PID> build/live_probe/liveprobe.jar build/live_probe/dump.txt
Get-Content build/live_probe/dump.txt -Encoding UTF8
```

坑：

- 目标 JVM 按 **Agent-Class 类名**缓存已加载的 agent 类；改了 `LiveProbe.java` 后再挂同名 agent 不会重载新代码。必须复制一份换新类名（连同 `MANIFEST.MF` 的 `Agent-Class` 重打 jar）或重启目标进程，再 attach。
- PowerShell 5 别用 `Set-Content -Encoding UTF8` 生成 Java 源（带 BOM，javac 报非法字符 `\ufeff`）；用 `[IO.File]::WriteAllText(..., (New-Object Text.UTF8Encoding($false)))` 或直接写文件。命令行里的 `-Dfile.encoding=UTF-8` 要整体加引号，否则 PowerShell 会把它拆成主类名。
- agent 依赖运行中程序的字段名（`Application.ctr → Controller.S`、`Service.httpClient/sState/sIndic`、`OverlayManager.entries` 的 `OverlayEntry.instance`、`VoiceWarning.alerts` 等）；字段改名/私有化后探针会打印 `<no field>`/`PROBE ERROR`，按当前源码调整探针而不是改被测逻辑。
- 探针只用于观察；验证源码修复要重新编译并**重启 VoidMei** 载入新 `bin/`（正在运行的 JVM 不会因为磁盘 class 变了而更新）。

## 目录职责（单一来源架构）

| 路径 | 角色 |
|------|------|
| 项目根 | 唯一源 + 本地运行工作区（git 跟踪源码/资源 + gitignore 的本地 data/、运行时生成物） |
| `dist/` | 构建产物（gitignore） |
| GitHub `v*` Release | 唯一分发渠道（CI 自动构建） |
| GitHub `data` prerelease | fmdata 云端存储层（CI 组包 + **客户端自动更新源**：`FMDataUpdater` 启动静默检查/下载/替换/即时生效；`--prerelease` 保证 `checkUpdate()` 看不到，release 直链匿名可下） |

**资源管理（按"丢了怎么恢复"分类）**：源码+自有资产进 git；`data/` 是派生数据不进 git（wt_ext_cli 从游戏客户端再生成）；运行时数据（records/ config/ ui_layout.user.cfg）gitignore。`fonts/DIN Pro 400.otf` 为商业字体，gitignore 排除、不分发。

## 发版流程

**版本号单一来源 = git tag**（规范 `1.590`，纯数字三段、**无 v 前缀**——沿用仓库历史惯例，也是 scoop autoupdate 模板 `download/$version/` 的依赖；fmdata 更新也占正常版本号如 `1.591`）。**不要用四段号** `1.590.1`——`checkUpdate()` 的正则会截断成 `1.590`，用户收不到更新提示。更新日志.txt 里的版本行**带 v**（`v1.590`，面向用户显示格式，`release_notes.py` 内部做转换）。

**更新记录唯一来源 = `更新日志.txt`**（人手写，git 跟踪；CI 对它只读不改）。CHANGELOG.md 已废除。

**日常发版（全自动）**：
1. `更新日志.txt` 顶部（TODO 注释块之后）插入新版本块：`____分隔线 / v1.590 / 一行一条改动`——只写用户可感知的改动
2. 代码改动直接 commit 到 master 后 push（不走 PR，不切分支）；**攒若干 commit 后一起 push**，按功能合并，不要零零散散
3. 更新日志同样直推 master
4. 在 master 最新 commit 上 `git tag 1.590 && git push origin 1.590` ← 触发 CI。**tag 是发版运维动作直推**（版本号由 tag 驱动，必须打在已 push 的 commit 上）
5. CI（release.yml）：checkout tag 的 commit → 从 `data` prerelease 拉 FM 数据 → `build.py dist` → 从更新日志提取该版本条目作 Release body → 创建 **draft** Release
6. 测试同学验证 draft 附件 → 人工点 "Publish release" 转正

**游戏版本更新后（fmdata，纯运维）**：
```bash
python script/build.py fmdata
python script/build.py fmdata-upload
# fmdata-upload: 以 dist/data_manifest.json 为真相源选包上传到 data prerelease,
#                复查线上资产确认成功后自动删除旧版本 zip (防多版本并存时 CI 选错包)
# 然后更新 更新日志.txt (直推 master) → 在 master 上打新 tag (如 1.591), 由人拍板
# 注意: 客户端 FMDataUpdater 会在用户下次启动时自动拉取新 data (无需发版即生效,
#       但要不要发版/打 tag 仍由人拍板, 流程不变)
# data/aces/version(WT 版本号) + data/aces/date(打包日期) 两个标记文件:
#       build.py fmdata 写入, FMDataUpdater 更新后对 date 兜底补写, 设置面板版本信息行显示
```

**灰度测试**：push 正式 tag → CI 建 draft（公众不可见，`checkUpdate()` 不弹）→ 测试同学下载验证 → Publish 转正。不通过即删 draft + 删 tag 重来。测试与发布共用同一份产物。**版本号不用 `-rc`/`-test` 后缀**——发布状态由 draft/published 表达。

**纯构建核验**：Actions 页手动触发 `release` workflow 填 version + 勾 dry-run → 只产出 artifact，不创建 Release。

**原则**：发版永远是显式动作（人工 Publish；tag 触发的只是构建）；旧版本 Release 一经发布不再改动。

## 测试手册

`测试手册.md` 是全场景手动测试的唯一真相源, 由 agent 维护。审美一句话：**把关键点和操作放到一起, 没用的不要有**。

- **结构**：顶层"预览模式 (主窗与所见即所得)"两列表（操作|测试版本）+ "游戏模式 (真机飞行)"三列表（机型|操作|测试版本），两种模式都按面板名分小节，同名小节两两对应
- **操作列文体**："动作, 看什么; 动作, 听什么"的流水句，真实最短路径。标杆：`试飞并摔死重生, 没问题; 然后重新试飞, 没问题`（一句覆盖冷启动/连接/异常退出/幂等）。"没问题"就够了；只在**不直观的回归点**写具体预期（如"直升机不出现失速红区"）
- **机型列**：具体机型（一般检查用 f4u-4b），前提括号跟在机型后（`mi-24a (带起落架)`、`he51a1 (无罗盘仪表)`），不同前提拆行；禁止"任意机型/—/临时选"占位
- **等价类收敛**：普适特性（所见即所得/拖拽/持久化）和设置生效类（字体/边框/开关）拿飞行信息测一个例子；出过问题的项（字体大小, v1.585）补第二个面板做双份（现 MiniHUD）；后续某面板出新问题再照此补双份，不逐面板列等价类
- **收录门槛**：只收**用户可感知**且有出错空间的场景（复杂算法/长传递链/机型前提分支），纯透传显示不收，纯系统层指标（如 TCP 连接数/TIME_WAIT——用户看不到，回归靠 mock/e2e 白盒覆盖）不收；**测试同学必须能自行触发**（依赖"云端发新数据"之类前置不受控的场景不收——agent 用 mock+改本地数据验证一次即可，不进手册）；预期必须可判定，"合理/正常/随x变化"这类看不出错的措辞不要
- **禁止进手册**：场景编号、数据依赖字段名、实现细节（类名/配置键）、操作列里的版本备注、规则解释与元信息（"双份"）——这些只写在 CLAUDE.md。版本号只出现在测试版本列，且只填真机验证过的
- **写完必须做纯审美审查**（重点，单独一步）：只对照上面的文体标准逐行过——"正常/合理"改"没问题"或删、空话（"试XX功能"）、冗余副词、元信息、占位机型、表格断裂。**这一步不做事实正确性核查**（机型文件是否存在/代码行为/配置项），内容对错是另一回事
- **改完代码更新手册时必须做影响面审视**：除新增/修改的场景外，还要列出本次改动波及的**既有场景**并明确告知用户哪些需要重测——状态流/生命周期类改动（数据无效跳过计算、跳过发事件）要追所有仍在运行的消费者（告警独立循环/事件订阅者/记录器），"生产者停摆"必然带来"消费者状态冻结"风险，必须预判并提示验证（2026-09-25 教训: else 分支停算后增压器告警冻结循环响，手册没提示重测，用户靠耳朵发现回归）
- **待测试标记**：新版本需要测试的场景（新增 + 被改动波及的既有），在测试版本列标 **`待测试`**；用户真机验证后把标记替换为版本号。版本列空 = 未波及或未登记的历史场景，`待测试` = 本次改动后需要过一遍

## 架构

### 包一览（src/）

- **`prog/`** 内核：`Launcher`（GPU 兼容 JVM 属性，须在 AWT 加载前设置）→ `Application` → `Controller`（生命周期/overlay 协调）→ `Service`（HTTP 轮询+计算后台线程，最大文件）；`OverlayManager`（overlay 可见性，方法须 synchronized）；`AlwaysOnTopCoordinator`（单例 z-order/对话框协调，WeakReference）；`FocusMonitor`（游戏失焦自动隐藏，复用 Service 轮询）；`fm/`（FM 单一真相源：`FMManager` 单例 identify/负缓存/FM_CHANGED 广播，`dataUpdated()` 供热替换后清负缓存强制重载；`FMLoader` 项目内唯一 `new Blkx` 点，全程 catch(Throwable)→READY/MISSING/CORRUPT；`FMDataUpdater` FM 数据在线自动更新一条链（检查→下载→sha256→解压→rename 替换→`dataUpdated()` 生效，`-Dvoidmei.fmdata.update=force/off` 开发与 e2e 用）；`FMHandle` 不可变句柄；`FMDataPaths` 路径唯一来源）；`config/`、`audio/`、`util/`、`hotkey/`、`i18n/`、`model/`、`event/`（`UIStateBus`/`FlightDataBus`）
- **`parser/`** 数据摄取：`State`/`Indicators`（8111 JSON）、`Blkx`（FM .blk 解析）、`record/`（`.wpr` 飞行记录容器 + ACMI/CSV 导出）等
- **`ui/`** 界面：`MainForm`（设置窗）、`overlay/`（各 HUD overlay：MiniHUD 与准星已拆为独立窗 + `logic/HUDCalculator` + `model/HUDData`）、`minihud/`（MiniHUD 自由画布布局与编辑器）、`layout/`（ui_layout.cfg 动态生成设置面板 + 17 种 renderer）、`component/`（HUD 原子部件）、`base/`（`DraggableOverlay`/`FieldOverlay`）、`model/`（`TelemetrySource` 等）、`replica/`、`util/`、`window/comparison/`（飞机对比）

### 数据流

```
8111 HTTP API (~10Hz) → Service 线程: 解析 JSON → FMManager.identify → FMLoader (后台线程)
  → 预计算 HUDData (降低 EDT 延迟 ~40-60ms) → FlightDataBus 发布 FlightDataEvent
  → 各 overlay (FlightDataListener) → SwingUtilities.invokeLater → EDT 渲染
```

- **HUDData 预计算**：计算在 Service 线程完成，EDT 只消费 `event.getHudData()`；overlay 内 dirty check（值变才重绘）
- **FM 加载**：Service 每轮 `identify(sIndic.type)`（同目标零成本），计算取 `FMManager.current()` 快照；无 FM 时相关指标按 0/上次值/MAX_VALUE 降级，UI 配合 visible-when 隐藏。**EDT 上不允许 new Blkx / FMLoader.load**（R3 规则）
- **引擎类型过滤**：Service 按引擎类型将无关指标置 0（喷气：进气压/水温；活塞：推力），配合隐藏逻辑

### 飞行记录（v1.588+）

- **生命周期**：`Controller.openpad()` 创建 `prog.recording.FlightRecorder`；`Service` 地图轮询（约 2Hz）调 `onMapTick`。只有 `playerLive && !playerDeadOnMap && 坐标有效 && map_info.grid_size>0` 的帧才写入；连续无效 4 个轮询（约 2 秒）收尾，换机型立即收尾并开新。**一个连续在场周期 = 一个 `.wpr`**（死亡/退局收尾，重生开新）。
- **默认开启**：配置键 `flightRecording`（不是旧的 `enableLogging`，旧键在模板合并时消失）。记录期间只写内存，收尾一次编码落盘；`FlightRecorder` 静态 shutdown hook 覆盖托盘/主窗 `System.exit`，但 `taskkill /F` 仍会丢当前未收尾的一份（这是已知边界）。
- **格式**：`.wpr` v2 与 wp8f 完全互通（`WPR1` + meta JSON + 组 0 CSV + `/map.img` 底图）。43 列的表头/小数位定义在 `parser/record/RecordFrame`，改列必须同步 wp8f 规范。**组 0 只记玩家**，不记录其他飞机。
- **地图尺度坑**：`.wpr` meta 的 `width_m/height_m` 用 `map_max-map_min`（wp8f 铺底图口径）；VoidMei 导出 ACMI/CSV 的距离用额外字段 `grid_size_x/grid_size_y`（真机物理米数）。两者真机不相等，**不要混用**；wp8f 的 serde 会忽略额外字段。
- **底图**：`MapImageCache` 异步拉 `/map.img`（`OneShotHttp.getBytes`，支持 Content-Length/chunked）；拉不到就写无底图记录，不影响轨迹。底图只在记录开始/收尾各尝试一次，失败 30 秒内不重试。
- **导出**：设置页「飞行记录 → 选择记录下拉 + 导出记录」（下拉按修改时间从新到旧，默认最新一条；可选 records/ 下任意 `.wpr`），支持 TacView ACMI 2.2、TacView Real-life CSV、FlatCSV。ACMI/CSV 的 Time 都按首帧归零（ACMI 用秒、TacView CSV 用带 3 位小数的秒）；零点经纬度可配，8111 没有真实经纬度，导出的是局部坐标。**不做回放 UI**——用 TacView 或 wp8f 控制台看。
- **哨兵值**：`aviahorizon_*`/`compass`/`radio_altitude` 等字段缺失是 -65535，`FlightRecorder` 统一按 0 记录；无姿态仪机型回放姿态为 0，但轨迹/高度仍正确。死亡回放期 `playerLive` 可能仍为 true，靠 `playerDeadOnMap` 收口。
- **旧功能已删除**：`FlightLog`/`FlightAnalyzer`/`DrawFrame`/`DrawFrameSimpl` 及 `records/*.csv`、爬升/滚转/过载分析图全部移除。不要重新引入父子/曲线窗。
- **已做离线端到端验证（2026-11-14 jf_17 全流程抓包，74s）**：`capture_flow_8111.py` 抓包 → `replay_8111.py` 回放 → 真实 `OneShotHttp`/`State`/`Indicators`/`MapInfo`/`MapObj` + `FlightRecorder` 无 GUI 驱动。菜单/坦克/无数据/阵亡期不写帧；阵亡 ~2s 收尾、重生开新；94 帧的 x/y、高度、IAS/TAS、姿态、舵面、油门、燃油等与抓包逐字段一致；`.wpr` 内嵌 1024×1024 底图与抓包字节一致；ACMI/CSV/FlatCSV 导出正确。真机 App 的 `calculate()` FM 派生列未完全覆盖（本地 `jf_17` 物理 FM 解析 NPE）。

### 出生计时器（2026-12）

- **在已有「飞行信息」面板里，不是独立 overlay**（用户明确要求）：`ui_layout.cfg` 的飞行信息「数据开关」组末尾加了一行 `数据`：「出生计时」→ `getSpawnTimerSeconds`，格式 `TIME_MM_SS`（显示 `MM'SS`，未出生/重置为 `--'--`），无单位，默认开、可随飞行信息一起开关；预览值 `14'37`。行数据来自 `Service`（实现 `TelemetrySource.getSpawnTimerSeconds()`，未出生/已重置返回 -1）。**不要为它再加独立面板/独立开关键**。
- 计时口径是**存活时间**：第一次出生开始，同一局内一直累计，直到阵亡或 J3 退局才归 0，重生重新起点。**机场维修、加油、补弹、停机等待不重置**（用户 2026-12-20 明确）。实现上 `Service.updateSpawnTimer()` 只看 `spawnAliveOnMap`——只在 map poll 里由 `MapObj.isPlayerDead` 的结果更新；**不能复用 `playerLive`/`playerDeadOnMap`**：机场补给会触发 `resetvaria()` 清掉它们，停机也可能被 crash/stop 启发式判死，都会把维修中的计时误清零。计时起点 `spawnTimerStartNanos` 用 `System.nanoTime()` 单调时钟，地图 Player 图标确认最多带来一个地图轮询周期的滞后。出生判定不要自行加「占位帧/字段存在性」启发式（上文已拍板 8111 占位帧规则）。
- 飞行信息是事件驱动的（`FlightDataBus`），而无效帧期间不发布事件：只靠事件会在阵亡/退局时把出生计时冻结在旧值。所以 `FlightInfoOverlay` 另有一个 EDT 上的 `javax.swing.Timer`（200ms，开始/停止随 init/dispose），通过 `FieldOverlay.refreshBoundField(key)` 用同一套零 GC 字段求值/格式化逻辑重算这一个字段，整数秒变化才 repaint；`reinitConfig()` 重建字段后会重置秒数缓存并立即刷新一次（否则刚从开关打开/重新绑定会停在预览值 14'37）。`onFlightData` 仍走 `FieldOverlay.updateBoundField()`，两者共用同一实现，不要复制格式化逻辑。
- MiniHUD 的自定义数据段也直接反射读取 `TelemetrySource`。它原本只在 `FlightDataEvent` 中刷新；用户把出生计时放进自定义数据段时，阵亡/退局后的无效帧没有事件，字段会冻结在旧值。`MiniHUDOverlay` 现在用独立的 200ms EDT timer 调 `MiniHudScene.updateFieldData()`，只补刷自定义字段；普通 HUD 数据仍由事件驱动。新增自定义字段不要假设事件一定持续。

### 线程与窗口规则

- **EDT 规则**：Swing 组件更新必须 `SwingUtilities.invokeLater`；事件可能在后台线程回调
- **阵亡语音告警抑制**：死亡回放期 `playerLive` 可能仍为 true，不能只用它判断；`Service.playerDeadOnMap` 由 map_obj 的 Player 图标判定（无图标/坐标越界），VoiceWarning 每轮检查该标志，阵亡后不跑告警检测、清 `fatalWarn`、并 `stopPlayback()` 停止仍在播放的 clip；重生找到 Player 图标后自动恢复
- **退出契约（2026-12 修）**：`Controller.stop()` 必须先 `S.requestStop()` 再 `S=null`/`S1.interrupt()`；`Service.run` 以 `stopRequested` 为循环退出条件，**恢复分支的 sleep 不得吞 interrupt**——旧实现吞掉后线程一直活着，退出后每秒在 `closepad()` 对已置 null 的 S 解引用刷 NPE、进程不退出。触发场景是**游戏模式中左键点托盘**（`Application` 调 `ctr.stop()` 后重建 Controller），旧 Service 线程没停干净。`S4toS1()` / `closepad()` 必须容忍 `S==null`（Service 线程可能比 stop() 晚一轮进入）
- **僵尸窗口防护**：注册进 `AlwaysOnTopCoordinator` 的窗口必须在 `dispose()` 中 `unregisterOverlay(this)`，否则 `FocusMonitor.showAllOverlays()` 会复活已销毁窗口
- **焦点抢占防护**：`setFocusable(false)` 必须在 `registerOverlay()` 之前；对话框用 `dialogWillShow()`/`dialogDidDismiss()` 挂起/恢复 alwaysOnTop
- **失焦显隐是异步 EDT 操作**：`FocusMonitor` 在 Service 线程触发 overlay 隐藏/恢复，EDT 队列可能积压；`AlwaysOnTopCoordinator` 用 generation 丢弃过期显隐任务，不能改回无版本校验的 `invokeLater(setVisible)`。快速切焦时旧 hide 晚于新 show 会让事件驱动面板（飞行信息/动力信息）永久不可见；回归用 `python script/build.py test overlay-visibility`。
- **游戏态 overlay 鼠标穿透**：`setFocusableWindowState(false)` 只防抢焦点，窗口矩形仍会吞鼠标；`OverlayManager.open()` 给游戏态窗口加 `WS_EX_TRANSPARENT`（`ui.util.NativeWindowStyle`，JNA），点击/滚轮才会落到游戏。预览态窗口不走 `open()`，保持可拖拽；`BaseOverlay.run` 异步首次显示由 `componentShown` 兜底，失焦隐藏/恢复无需重设（样式跟随 HWND）。非 Windows no-op
- **托盘点击防重**：`Application` 用 `AtomicBoolean` CAS 防重复创建 Controller；`Controller.stop()` 清理顺序：关 overlay→退订事件→dispose MainForm→停 Service→存配置
- **预览过期回调**：`Controller` 用 `AtomicLong previewGeneration` 防切换游戏模式后旧 EDT 回调复活预览 overlay
- **预览 FM 回退**：预览模式走 `Controller.detectAndIdentify()`——先探测 8111 live 机型，拿不到回退配置的默认飞机，统一交 `FMManager.identify()`；仅 PREVIEW 状态触发

### GPU 兼容 / DPI / 失焦检测

| 机制 | 要点 |
|------|------|
| GPU 兼容 | `Launcher`（无 AWT import）在 AWT 加载**前**设 `sun.java2d.*` 属性关硬件加速；状态存 `gpu_compat.properties`（必须早于 ui_layout.cfg 可读，故独立文件）；`gpuCompatibilityMode` 配置键在 SwitchRowRenderer 有特殊处理 |
| DPI 缩放 | `DPIHelper` 经 `GraphicsConfiguration.getDefaultTransform()` 探测，暴露 `Application.dpiScale`（2.0=200%）与 `logicalWidth/Height`；字体/尺寸计算一律乘 dpiScale，屏幕定位用 logical 尺寸不用 `Toolkit.getScreenSize()`（那是物理像素） |
| 失焦自动隐藏 | **默认开启**（`autoHideOnFocusLoss`）。`FocusMonitor`(200ms 节流)+`FocusDetector`（Windows: PowerShell 查 `aces` 进程；Linux: xdotool；macOS: AppleScript）；无新线程。**overlay 的 run 循环和热键 toggle 必须尊重 `AlwaysOnTopCoordinator.isOverlaysHidden()`**：BaseOverlay 每 200ms 会 `setVisible(true)` 复活自己，P 键的 FM 拆包面板因此会在失焦隐藏后又被唤出；游戏态 `isPreview` 例外。**`showAllOverlays()` 只能恢复失焦前本来就可见的窗口**（coordinator 用 `previouslyVisibleOverlays` 记录），不能无差别 `setVisible(true)`，否则用户关掉的 FM 拆包面板会在 Alt+Tab 回游戏时闪现一下 |
| 网络代理 | **代理只作用于 HttpURLConnection（GitHub 更新检查/FM 数据下载），绝不全局生效**。`Launcher` 设 `http(s).proxyHost/Port`，来源优先级 `-D` > `HTTPS_PROXY/HTTP_PROXY` 环境变量（仅终端启动可见，GUI 双击无 shell 环境）> Windows 系统代理注册表（`SystemProxyResolver` 读 `HKCU\...\Internet Settings`，Clash/v2rayN 写这里；支持 `host:port` 与协议列表两种 ProxyServer 形式）。**禁止设 `java.net.useSystemProxies=true`**（1.586 线上回归根因）：JDK 8 裸 Socket（`SocksSocketImpl.connect`）每个连接都查 ProxySelector，系统代理为 `host:port` 简写时 JDK 原生实现把它当 SOCKS 返回 → 连 `127.0.0.1:8111` 都进代理隧道；系统代理分支不检查默认 nonProxyHosts，ProxyOverride 又只做字符串前缀匹配（`127.*` 匹配不到 `127.0.0.1`，只有 `localhost` 命中）。8111 的裸 Socket 一律 `new Socket(Proxy.NO_PROXY)`（OneShotHttp/OtherService/fmCmd），本地流量永不经过代理。**不做端口扫描探测**（用户拍板）：只开本地端口没开系统代理的工具属于用户侧开关没开，不代猜 |

### 工具类去向（禁止自写）

| 需求 | 用 |
|------|-----|
| 物理常数 | `PhysicsConstants`（`g`/`G` 等）——**永不硬编码** `9.78f`/`9.80` |
| 插值 | `Interpolation`（`lerp`/`interp1d`/`interp2d`/`interpSweepLevel`） |
| 大气 | `AtmosphereModel`（`pressure`/`density`/`iasToTas`/`tasToIas`/`ramEffectAltitude`） |
| 活塞功率 | `PistonPowerModel`（详见 `src/prog/util/CLAUDE.md`） |
| 颜色 | `ColorHelper`（`parseColor` 收 hex `#RRGGBBAA` 或十进制 `R,G,B,A`；存储用十进制保兼容） |
| 异常 | `ExceptionHelper`（`sleepQuietly`/`logAndContinue`/`closeQuietly`）——禁止空 catch 块 |
| 日志 | `Logger`（TRACE/DEBUG/INFO/WARN/ERROR，默认 INFO） |
| UI 样式/滑条/绘图/常量 | `OverlayStyleHelper`/`SliderHelper`/`GraphicsUtil`/`UIConstants`（详见 `src/ui/util/CLAUDE.md`） |
| 文件打开/保存框 | `NativeFileDialog`（Windows 用 JNA 调 `IFileOpenDialog`/`IFileSaveDialog`，资源管理器同款；`AWT FileDialog` 是 comdlg32 旧模板，`JFileChooser`/`WebFileChooser` 是 Swing 自绘，都不要直接用。JNA 已在 `dep/`） |

### ConfigProvider 解耦

**Controller 不实现 ConfigProvider**。overlay 组件职责分离：

| 字段 | 用途 |
|------|------|
| `config`（`ConfigProvider`） | 配置读写，`init()` 时 `c.getConfigProvider()` 获取 |
| `controller` | 生命周期/刷新协作（FM 数据统一走 `FMManager.getInstance().current()`） |
| `overlaySettings` / `hudSettings` | 通过 `init()` 参数传入；位置保存用 `OverlaySettings.saveWindowPosition()` |

禁止运行时从 Controller 取 configService、禁止把 config 强转 Controller（ClassCastException）。

### 常见改动路径

**新增配置开关**：① `ui_layout.cfg` 加 `(item ... :type switch :target "myKey")` → ② `HUDSettings`/`OverlaySettings` 加接口方法 → ③ `ConfigurationService` 实现（`getBool("myKey", def)`）→ ④ 目标 overlay 用配置控制行为 → ⑤ `Controller` 把键加进 `.withInterest()`（WYSIWYG 实时预览）。注意 RowConfig 新字段有强制检查点，见 `src/prog/config/CLAUDE.md`。

**新增 overlay**：继承 `BaseOverlay`（列表型）或 `DraggableOverlay`（自绘），实现 `init()`/`initPreview()`/`reinitConfig()`/`dispose()`（**必须**注销 FlightDataBus 与 AlwaysOnTopCoordinator），在 `Controller.registerGameModeOverlays()` 用 `registerWithPreview(...).withInterest(...)` 注册 + ui_layout.cfg 加开关。

**新增 HUD 原子组件**：实现 `HUDComponent`，尺寸一律基于 `ctx.hudFontSize`（禁硬编码像素），`draw()` 零分配，在 MiniHUD 组件注册表登记类型；不要再做“复合行”类型。详见 `src/ui/component/CLAUDE.md`。

### MiniHUD 自定义布局

- 布局模型是**自由画布**：所有组件都是原子组件，保存画布绝对坐标（单位 = 基准行高），没有父级/锚点/隐式依赖；拖动谁只改谁。窗口跟随内容包围盒，游戏态紧贴内容，编辑态额外留工作区余量。
- 不存“复合组件”：文本组件只表达一个读数或一段静态文本，条/仪表只画自己的表盘。编辑器里的“行/预设”是一次性创建多个原子组件并成组的宏，不是组件类型；插入后与手摆组件完全等价，可解组、单删、单改。
- 分组是显式的选择/移动集合，不是坐标父级；双击组件可选中同组。窗口位置按画布原点锚定保存（编辑工作区不落盘），内容增删/字体变化时 HUD 不整体漂移。
- 不要再把父子/九宫格/锚点带回来：分组一旦参与坐标换算，就会重新出现“拖一个动一片”。窗口只按可见内容包围盒贴合；编辑态额外留工作区余量。
- 界面分**预览（只读）**和**编辑**：默认只读，点「编辑」才能多选、拖动、缩放、右键增删/改属性；编辑态显示边界框、图层、撤销/重做；游戏内始终只读。拖动中不写盘，松手后保存。
- 所有“怎么显示”都是组件实例属性：表速还是马赫、标签文字、自动/气压/雷达高度、罗盘随体/离体；不存在全局显示方式开关。襟翼条与数据区襟翼文字互相独立。
- **关键设置按组件实例声明**：表速/马赫、雷达高度、随体/离体，以及机场面板的六项配置，都由 `MiniHudKeySettings` 静态声明（按组件类型 + 当前来源判断，**不要改成反射/自动发现**），设置页用 `minihud-key-settings` 行按可见组件动态生成 switch/combo/slider/spinner/color 控件，值直接写 `miniHudLayout`。新增这类设置只改 `MiniHudKeySettings` 静态声明和 renderer 的控件分支，不要加全局配置键；刷新走 `miniHudLayout` 自身的 `CONFIG_CHANGED`（已在 MiniHUD 的 `withInterest` 里），设置页写入用 `markUiWrite` 路径，避免自己的写入触发整页重建。机场旧全局键由 `ConfigManager.seedAirfieldSettings()` 一次性迁入布局文档。组件属性对话框只留格式/外观和身份（来源/字段）。
- 预览态显示值也归组件：`preview` 是组件自己的演示文本，`template` 只负责宽度防抖；预览时文本组件不被全局演示数据覆盖。
- 出厂默认：**SPD/高度/SEP 标签全关**；Mach 的 `M` 不是“标签”，始终显示。右列按 3.5 行高；旧版默认预览是 `α 20`、`0/100`、数据区不显示襟翼文字但显示 `BRK/GEA`。不要把 SPD、ALT/SEP 标签带进默认布局；导入旧配置时才按旧 `disableHUD*Label` 开关还原标签偏好，表速侧的 SPD 偏好存在 `iasLabel` 属性里。
- 老用户升级时，旧逐项开关会一次性换算成等价布局；窗口位置/字体/大小等偏好不动；旧开关随后消失。旧版三个标签全关时右列会收窄到 3.5 行高，迁移/默认布局必须按标签状态选几何，不能只改 label 文本。未发布的相对父子布局（V1）会提取标签/可见性偏好后重建为自由画布。
- MiniHUD 设置页首个组是「功能列表」：用只读 `help` 行逐项列出画布组件，悬浮复用 `:desc`/`:desc-img` 显示说明与旧版示意图；`help` 行不绑配置、不参与 `withInterest`，一行用 `:column 4` 放多个。新增组件时同步补一条。
- **机场距离面板是普通画布组件**：`MiniHudWidgets` 注册 `airfield` 类型，`AirfieldWidget` 包住 `MiniHudAirfieldPanel`；进入 `miniHudLayout`/`scene`，可选中、拖动、缩放、调图层、撤销与持久化。**不要再为单个面板开 overlay 原生特例**（早期把机场面板放在 `MiniHUDOverlay` 里特殊定位，导致编辑器无法拖动，已改正）。默认布局在内容右侧放一个机场组件；V2 布局加载时由 `MiniHUDOverlay` 一次性补组件并落盘为 V3，V3 文档里用户删除后不会自动重现。机场数据由 `Service` 每 10 个轮询周期从 `/map_obj.json` 解析（`MapObj.parseAirfields` + `resolveAirfields`），归一化坐标 × `/map_info.json` 的 `grid_size` 得米数；**不要用 `cmapmaxsize`（map_max-map_min）代替 `grid_size`**，真机快照两者不相等。只显示跑道 >600m 的机场，blink≠0 或红色系判敌军，按距离升序。`Airfield` 还携带世界方位（箭头方向 = 方位 - 当前航向）和地图网格（与玩家 mapGrid 同一公式）。配置是**机场组件自己的关键设置**（箭头指向/全部或最近/最大显示数量/地图区域/告警距离/友军颜色/敌军颜色），在 MiniHUD 设置页「组件设置」里按组件实例调整；旧全局键 `miniHudAirfield*` 由 `ConfigManager.seedAirfieldSettings()` 在升级合并时一次性写进布局文档，**不要再加回全局配置键**。**只有敌军机场会告警**，告警时文字颜色不变、整行琥珀色方框按 400ms 闪烁。设置页/编辑器都通过 `miniHudLayout` 配置事件刷新 overlay；设置页自己的写入走 `markUiWrite`，不会因此重建整页。阵亡/观战/过渡帧没有 Player 图标或玩家非活动时，`Service` 清空机场列表——地图此时仍会返回整图机场，坐标不可信；阵亡判定统一走公共 `MapObj.isPlayerDead(json[, loc])`（无 Player 图标或坐标越界），不要在调用方重复实现。死亡检测要先于 `formatDataAsStrings()` 清空，否则本帧事件会把旧列表推给 EDT。机场行数/宽度变化时组件首选尺寸变化，EDT 用 `scene.syncPreferredSizes()` 触发重新适配（拖动中冻结）。
- 改渲染/布局后先用离屏快照 + 基线对比确认（工具在本地 `build/`，不进 git），不要只看编译，也不要把效果验证全推给测试同学。

### 子模块文档

| 模块 | 文档 |
|------|------|
| Parser（FM/遥测） | [`src/parser/CLAUDE.md`](src/parser/CLAUDE.md) |
| 配置系统 | [`src/prog/config/CLAUDE.md`](src/prog/config/CLAUDE.md) |
| 工具类 | [`src/prog/util/CLAUDE.md`](src/prog/util/CLAUDE.md) |
| UI 工具 | [`src/ui/util/CLAUDE.md`](src/ui/util/CLAUDE.md) |
| Overlay 开发 | [`src/ui/overlay/CLAUDE.md`](src/ui/overlay/CLAUDE.md) |
| HUD 布局引擎 | [`src/ui/layout/CLAUDE.md`](src/ui/layout/CLAUDE.md) |
| UI 模型 / TelemetrySource | [`src/ui/model/CLAUDE.md`](src/ui/model/CLAUDE.md) |
| HUD 组件 | [`src/ui/component/CLAUDE.md`](src/ui/component/CLAUDE.md) |
| FM 对比规则 | [`src/ui/window/comparison/CLAUDE.md`](src/ui/window/comparison/CLAUDE.md) |
