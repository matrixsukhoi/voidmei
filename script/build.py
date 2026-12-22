#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""VoidMei 统一构建脚本 —— 唯一构建入口。

只依赖 Python 3.8+ 标准库; cmd / PowerShell / git-bash / CI 行为一致,
无 shell 环境差异问题 (PATH/CRLF/工具集版本)。外部命令仅依赖 JDK。

用法:
  python script/build.py compile            编译 src/ -> bin/
  python script/build.py test [suite]       编译并运行单元测试
                                           (suite: atmosphere|piston|spitfire|tempest|visibility|voicepack|all)
  python script/build.py jar                打 VoidMei.jar (版本号注入 MANIFEST)
  python script/build.py exe                launch4j 打 VoidMei.exe (版本号注入 EXE 资源)
  python script/build.py dist               jar+exe 后组装完整分发包 -> dist/VoidMei_v*.zip
  python script/build.py fmdata             从 War Thunder 客户端解包并裁剪 FM 数据 (游戏版本更新后执行)
  python script/build.py fmdata-upload      上传 dist 的 data zip+manifest 到 data prerelease, 成功后清理旧版
  python script/build.py clean              清理 bin/ build/ dist/

环境变量:
  VOIDMEI_VERSION    版本号 (CI 从 git tag 注入, 如 1.590; 缺省 dev)
  VOIDMEI_FMDATA_ZIP dist 使用的现成裁剪版 data zip (CI 从 data prerelease 下载; 缺省用项目内 ./data)
  VOIDMEI_LAUNCH4J   launch4j 可执行文件或 launch4j.jar 的路径 (缺省从 PATH 及常见位置查找)
  WT_GAME_DIR        fmdata 子命令: War Thunder 游戏安装目录
                     (缺省自动探测: 注册表 > Steam 库 > 常见路径, 命中后缓存 .wt_game_dir)
  VOIDMEI_WT_EXT_CLI fmdata 子命令: wt_ext_cli 可执行文件路径 (缺省自动探测)
"""

import json
import os
import re
import shutil
import subprocess
import sys
import zipfile
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime
from pathlib import Path

# Windows 控制台 (GBK codepage) 下防止中文输出乱码/报错
for _s in (sys.stdout, sys.stderr):
    try:
        if _s.encoding and _s.encoding.lower() not in ("utf-8", "utf8"):
            _s.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

ROOT = Path(__file__).resolve().parent.parent
os.chdir(ROOT)  # 所有相对路径以项目根为基准 (repo 即工作区)

SCRIPT = ROOT / "script"
BIN = ROOT / "bin"
BUILD = ROOT / "build"
DIST = ROOT / "dist"
DATA = ROOT / "data"

VERSION = os.environ.get("VOIDMEI_VERSION", "dev")
GAME_DIR_CACHE = ROOT / ".wt_game_dir"


def log(msg):  print("[build] " + msg)
def warn(msg): print("[warn ] " + msg, file=sys.stderr)
def err(msg):  print("[error] " + msg, file=sys.stderr)


def run(cmd, **kw):
    """subprocess.run 封装: 失败即终止 (等价 bash set -e)。"""
    cmd = [str(c) for c in cmd]
    return subprocess.run(cmd, check=True, **kw)


def run_ok(cmd):
    """静默运行, 返回是否成功 (探测类调用)。"""
    try:
        return subprocess.run([str(c) for c in cmd], capture_output=True).returncode == 0
    except Exception:
        return False


def capture(cmd):
    """捕获 stdout (utf-8 容错), 失败返回 ''。"""
    try:
        r = subprocess.run([str(c) for c in cmd], capture_output=True)
        return r.stdout.decode("utf-8", errors="replace")
    except Exception:
        return ""


def rmtree(path):
    if Path(path).exists():
        shutil.rmtree(path)


def copytree(src, dst, ignore=None):
    shutil.copytree(src, dst, dirs_exist_ok=True, ignore=ignore)


def sha256_of(path):
    import hashlib
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def zip_tree(src_dir, zip_path, arc_root):
    """把 src_dir 整棵目录打包进 zip, zip 内顶层目录名为 arc_root。

    保留文件原始字节 (不做行尾转换); Windows 路径分隔由 zipfile 自动归一为 /。
    """
    src_dir = Path(src_dir)
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as zf:
        files = sorted(p for p in src_dir.rglob("*") if p.is_file())
        for p in files:
            zf.write(p, str(Path(arc_root) / p.relative_to(src_dir)))


# ---------- compile: 编译 ----------
def cmd_compile():
    log("编译 src/ -> bin/ ...")
    rmtree(BIN)
    BIN.mkdir(parents=True)
    sources = [str(p).replace("\\", "/") for p in (ROOT / "src").rglob("*.java")]
    if not sources:
        err("src/ 下没有找到 java 源文件")
        sys.exit(1)
    listfile = BUILD / "sources.txt"
    BUILD.mkdir(exist_ok=True)
    listfile.write_text("\n".join(sources), encoding="utf-8")
    run(["javac", "-encoding", "UTF-8", "-d", "bin", "-classpath", "dep/*", "@" + str(listfile)])
    log("编译完成")


def bin_is_java8():
    """检查 bin/ 里所有 class 都是 Java 8 (major 52)。

    IDE (如 Eclipse) 的自动构建可能把 output 指到 bin/, 且用新 JDK 编出
    class version 69, JRE 8 启动时直接 UnsupportedClassVersionError。
    """
    for p in BIN.rglob("*.class"):
        try:
            head = p.read_bytes()[:8]
        except OSError:
            return False
        if len(head) < 8 or head[:4] != b"\xca\xfe\xba\xbe":
            return False
        if ((head[6] << 8) | head[7]) != 52:
            return False
    return True


def ensure_compiled():
    if not (BIN / "prog").is_dir():
        cmd_compile()
    elif not bin_is_java8():
        log("检测到 bin/ 中有非 Java 8 class (IDE 用新 JDK 编译?)，重新编译 ...")
        cmd_compile()


# ---------- run: 本地运行 ----------
def cmd_run():
    # 开发循环: 编译后从 bin/ 直跑, 免打 jar。
    # 入口与 MANIFEST 一致走 prog.Launcher —— 它在 AWT 加载前设置 GPU 兼容属性;
    # classpath 模式下 MANIFEST 不生效, 版本号显示 dev (Application.readVersion 回退, 符合预期)
    ensure_compiled()
    cp = os.pathsep.join(["bin", "dep/*"])
    log("运行 VoidMei (classpath 模式, 入口 prog.Launcher) ...")
    run(["java", "-classpath", cp, "prog.Launcher"])


# ---------- test: 单元测试 ----------
SUITES = [
    ("atmosphere", "AtmosphereModel Tests", "TestAtmosphereModel"),
    ("piston", "PistonPowerModel Tests", "TestPistonPowerModel"),
    ("visibility", "VisibilityExpressionEvaluator Tests", "TestVisibilityExpressionEvaluator"),
    ("voicepack", "VoicePackConfig Tests", "TestVoicePackConfig"),
    ("fmstore", "FM Manager Store Tests", "TestFMStore"),
    ("fmpaths", "FM Data Paths Tests", "TestFMDataPaths"),
    ("fmhandle", "FM Handle Tests", "TestFMHandle"),
    # 真机 8111 退化帧场景 (2026-09-25 抓包快照): 空壳单键/部分缺失/indicators 残帧的防御行为
    ("real8111", "Real 8111 Scenario Tests", "TestReal8111Scenarios"),
    ("overlay-visibility", "Overlay Visibility Race Tests", "TestOverlayVisibilityRace"),
]
SUITE_ALIASES = {"atm": "atmosphere", "power": "piston", "vis": "visibility", "voice": "voicepack"}
# 真机 FM 端到端验证套件 (用项目内 data/ 的真实 blkx 跑功率曲线核对): 名 -> (label, 测试类, 机型)
# data/ 不进 git (CI 无数据时自动跳过, 本地跑过 fmdata 即有)
FM_SUITES = {
    "spitfire": ("Spitfire F24 Tests", "TestSpitfireF24Power", "spitfire_f24"),
    "tempest": ("Tempest Mk V Tests", "TestTempestMk5Power", "tempest_mkv"),
    # 全量真机 FM 边界普查 (检视反馈): 遍历 fm/ 全部文件断言引擎数/档位极值不触防御护栏,
    # 解析零异常, invalid 仅限空文件。机型参数为 "*" 表示遍历模式 (不传单机型路径)
    "fm-all": ("FM All-Data Boundary Scan", "TestFMAllBoundaries", "*"),
    # 襟翼控制开关解析: 遍历 fm/ 全部文件, 解析 false 集合与文本显式 false 集合对拍,
    # 代表机型硬断言 (f_16xl 无襟翼 / p-51d-5 有襟翼), 字段缺失机降级 true
    "flaps-ctrl": ("HasFlapsControl Parsing Tests", "TestHasFlapsControl", "*"),
    # 直升机判别解析: 遍历 fm/ 全部文件, 解析直升机集合与文本非零 VortexRingVFlowMult 集合对拍,
    # 代表机型硬断言 (mi_24a/ka_50/uh_1b 直升机 / spitfire_f24/a6m2/f_16 固定翼)
    "heli-detect": ("IsHelicopter Parsing Tests", "TestIsHelicopter", "*"),
    # blkx 文本变异 fuzz (P6): 种子 bf-109e-4 的真机物理 FM (中等体积且含 PASSPORT 曲线块,
    # 覆盖 getAllplotdata 路径; spitfire_f24 无 PASSPORT 块不适用), data 缺失自动跳过 (同上)
    "fuzz-blkx": ("Blkx Parser Fuzz Tests", "FMParserFuzzer", "bf-109e-4"),
}
FM_SUITE_ALIASES = {"f24": "spitfire", "mkv": "tempest"}


def cmd_test(suite="all"):
    ensure_compiled()
    log("编译测试代码 test/ ...")
    tests = [str(p).replace("\\", "/") for p in (ROOT / "test").glob("*.java")]
    run(["javac", "-encoding", "UTF-8", "-d", "bin", "-classpath", "bin"] + tests)

    passed = failed = 0
    jobs = []  # (label, cls, extra_args); 套件互不依赖, 攒齐后并行跑

    def run_one(label, cls, extra_args=()):
        jobs.append((label, cls, list(extra_args)))

    def flush_jobs():
        nonlocal passed, failed
        # classpath 与生产一致 (bin + dep): 套件引用链可能触达第三方库类
        cp = os.pathsep.join(["bin", "dep/*"])

        def launch(job):
            return subprocess.run(["java", "-classpath", cp, job[1]] + job[2], capture_output=True)

        # 并行度封顶 4: fm-all / fuzz 各自吃满一个核, 再多只会互相拖慢
        with ThreadPoolExecutor(max_workers=min(4, os.cpu_count() or 1)) as pool:
            for (label, _, _), r in zip(jobs, pool.map(launch, jobs)):
                if r.returncode == 0:
                    print("%s: PASSED" % label)
                    passed += 1
                    continue
                print("%s: FAILED" % label, file=sys.stderr)
                # 失败时透传测试输出 (断言明细) —— 吞掉输出会导致 CI 失败无从诊断
                for data, stream in ((r.stdout, sys.stdout), (r.stderr, sys.stderr)):
                    text = data.decode("utf-8", errors="replace")
                    if text.strip():
                        print(text, file=stream, end="" if text.endswith("\n") else "\n")
                failed += 1

    def run_fm_test(label, cls, plane):
        # 真机 FM 验证: 文件取自项目内 data/ (自己解包的 fmdata), 缺失则跳过 (不计失败)
        fm_root = DATA / "aces" / "gamedata" / "flightmodels"
        if plane == "*":
            # 遍历模式: 测试类自己扫描 fm/ 目录, 只检查目录存在
            if not (fm_root / "fm").is_dir():
                warn("跳过 %s: 项目内 data/ 缺少 fmdata (先运行 python script/build.py fmdata)" % label)
                return
            run_one(label, cls)
            return
        central = fm_root / (plane + ".blkx")
        fmfile = fm_root / "fm" / (plane + ".blkx")
        if not (central.is_file() and fmfile.is_file()):
            warn("跳过 %s: 项目内 data/ 缺少 %s 的 FM 文件 (先运行 python script/build.py fmdata)" % (label, plane))
            return
        run_one(label, cls, ["--central", str(central), "--fm", str(fmfile)])

    def run_e2e_suite():
        """端到端套件: 核心场景 (正常 / FM 缺失), 复用 e2e_fm.sh 全套编排
        (起 mock -> 翻转 autoStartGameMode 起真实应用 -> 计时 -> 断言 A1~A6 -> 清理还原)"""
        nonlocal passed, failed

        # 端口占用前置检查: 游戏在跑或残留 mock 时跳过整个 e2e (环境不可用, 不计失败)
        import socket
        probe = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        probe.settimeout(0.5)
        busy = probe.connect_ex(("127.0.0.1", 8111)) == 0
        probe.close()
        if busy:
            warn("跳过 e2e 套件: 端口 8111 已被占用 (游戏在运行或残留 mock 进程?)")
            return

        # duration 定档依据 (检视反馈 "30 秒太长"): 目标行为均在启动后 ~10 秒内发生
        # (死循环特征每 50ms 一周期, 10 秒 = 200 个轮询周期); 下限受断言器归一化约束 ——
        # A1 阈值 2x窗口分钟+0.5, 15 秒窗口才不会把正常的 1 次加载误判为高频。
        scenarios = [
            ("s2_preview_live", 20, "E2E 正常场景 (实时机型供数)"),
            ("s5_missing_fm", 20, "E2E FM 缺失场景 (issue #55 复现)"),
        ]
        for sc, dur, label in scenarios:
            print("Running %s ..." % label)
            if run_ok(["bash", str(ROOT / "script" / "e2e_fm.sh"),
                       "--scenario", sc, "--duration", str(dur)]):
                print("%s: PASSED" % label)
                passed += 1
            else:
                print("%s: FAILED" % label, file=sys.stderr)
                failed += 1


    suite = SUITE_ALIASES.get(suite, suite)
    suite = FM_SUITE_ALIASES.get(suite, suite)
    if suite == "all":
        for _, label, cls in SUITES:
            run_one(label, cls)
        for label, cls, plane in FM_SUITES.values():
            run_fm_test(label, cls, plane)
    elif suite in dict((s[0], s) for s in SUITES):
        _, label, cls = next(s for s in SUITES if s[0] == suite)
        run_one(label, cls)
    elif suite == "e2e":
        # 端到端套件 (检视反馈接入): 起真实应用连 mock_8111 场景, 断言器 A1~A6 判定。
        # 刻意不进 "test all" —— 需真实 Swing 进程 (CI 无 display 会挂)、单场景数十秒、
        # 且 e2e_fm.sh 会临时翻转 ui_layout.user.cfg 的 autoStartGameMode (退出还原)。
        # 显式 `python script/build.py test e2e` 触发
        run_e2e_suite()
    elif suite in FM_SUITES:
        label, cls, plane = FM_SUITES[suite]
        run_fm_test(label, cls, plane)
    else:
        err("未知测试套件: %s (可选: all/e2e/%s/%s)" % (
            suite, "/".join(s[0] for s in SUITES), "/".join(sorted(FM_SUITES))))
        sys.exit(1)
    flush_jobs()

    print("")
    print("Test suites passed: %d  failed: %d" % (passed, failed))
    if failed:
        err("存在失败的测试!")
        sys.exit(1)
    log("全部测试通过")


# ---------- jar: 打包 (版本号注入 MANIFEST) ----------
def cmd_jar():
    ensure_compiled()
    # 生成带版本号的 MANIFEST 副本: Application.readVersion() 运行时从
    # Implementation-Version 读取版本号 (本地未打 jar 直接跑时回退 "dev")
    # 注意: MANIFEST 规范要求末尾换行, 追加前先确保
    data = (ROOT / "MANIFEST.MF").read_bytes()
    if data and not data.endswith(b"\n"):
        data += b"\n"
    data += ("Implementation-Version: %s\n" % VERSION).encode("utf-8")
    gen = BUILD / "MANIFEST.gen"
    gen.write_bytes(data)
    run(["jar", "cfm", "VoidMei.jar", gen, "-C", "bin", "."])
    log("打包完成: VoidMei.jar (版本: %s)" % VERSION)


# ---------- exe: launch4j 打包 ----------
def find_launch4j():
    """查找 launch4j: 环境变量 -> PATH -> Windows 常见安装位置。"""
    env = os.environ.get("VOIDMEI_LAUNCH4J", "")
    if env and Path(env).exists():
        return Path(env)
    which = shutil.which("launch4jc")
    if which:
        return Path(which)
    for c in [r"C:\Program Files (x86)\Launch4j\launch4jc.exe",
              r"C:\Program Files\Launch4j\launch4jc.exe",
              "/usr/local/bin/launch4j",
              "/opt/launch4j/launch4j"]:
        if Path(c).exists():
            return Path(c)
    return None


def cmd_exe():
    if not (ROOT / "VoidMei.jar").is_file():
        cmd_jar()
    l4j = find_launch4j()
    if not l4j:
        warn("未找到 launch4j (可设置 VOIDMEI_LAUNCH4J 指向 launch4jc 或 launch4j.jar), 跳过 EXE 生成")
        warn("CI 环境会自动下载 launch4j Linux 发行包; 本地缺失仅影响 exe, 不影响 jar")
        return
    # EXE 版本资源: fileVersion 必须四段式 (1.590 -> 1.590.0.0); dev 版用 0.0.0.0
    v4 = VERSION + ".0.0" if re.fullmatch(r"[0-9]+(\.[0-9]+)?", VERSION) else "0.0.0.0"
    # 由模板生成临时配置 (生成到 script/ 下, 保证 icon 等相对路径与原配置一致)
    xml = (SCRIPT / "voidmeil4j.xml").read_text(encoding="utf-8")
    xml = xml.replace("@VERSION@", VERSION).replace("@VERSION4@", v4)
    cfg = SCRIPT / "voidmeil4j.gen.xml"
    cfg.write_text(xml, encoding="utf-8")
    if l4j.suffix == ".jar":
        # headless: CI (ubuntu, 无显示) 下避免 AWT 初始化失败
        run(["java", "-Djava.awt.headless=true", "-jar", l4j, cfg])
    else:
        run([l4j, cfg])
    log("EXE 打包完成: VoidMei.exe (版本: %s)" % VERSION)


# ---------- dist: 组装完整分发包 ----------
def stage_data(stage_dir):
    """data 源解析: VOIDMEI_FMDATA_ZIP (CI, 优先) -> 项目内 ./data (本地默认)。

    程序只读 data/aces/version 与 data/aces/gamedata/flightmodels 子树。
    """
    data_dir = Path(stage_dir) / "data"
    data_dir.mkdir(parents=True, exist_ok=True)
    zip_env = os.environ.get("VOIDMEI_FMDATA_ZIP", "")
    if zip_env:
        src = Path(zip_env).resolve()
        if not src.is_file():
            err("VOIDMEI_FMDATA_ZIP 不存在: %s" % src)
            sys.exit(1)
        with zipfile.ZipFile(src) as zf:
            zf.extractall(str(stage_dir))  # zip 顶层为 data/
        if not (data_dir / "aces" / "gamedata" / "flightmodels").is_dir():
            err("data zip 内容异常: 缺少 data/aces/gamedata/flightmodels")
            sys.exit(1)
    elif (DATA / "aces" / "gamedata" / "flightmodels").is_dir():
        # 本地: 从项目内 ./data 裁剪
        (data_dir / "aces" / "gamedata").mkdir(parents=True, exist_ok=True)
        ver = DATA / "aces" / "version"
        if ver.is_file():
            shutil.copy2(ver, data_dir / "aces" / "version")
        copytree(DATA / "aces" / "gamedata" / "flightmodels",
                 data_dir / "aces" / "gamedata" / "flightmodels")
    else:
        err("缺少 FM 数据: 请先运行 python script/build.py fmdata 生成项目内 data/, 或设置 VOIDMEI_FMDATA_ZIP")
        sys.exit(1)


def git_short():
    r = capture(["git", "rev-parse", "--short", "HEAD"])
    return r.strip() or "nogit"


def cmd_dist():
    cmd_jar()
    cmd_exe()

    # zip 命名: 正式版 VoidMei_v1_590.zip (版本号 . 换 _, 与历史分发包一致,
    # 亦为 Lutra-Fs/scoop-bucket autoupdate 模板 $underscoreVersion 所需); 本地 dev 版带 commit hash 与日期
    if VERSION == "dev":
        zipname = "VoidMei_dev_%s_%s" % (git_short(), datetime.now().strftime("%Y%m%d"))
    else:
        zipname = "VoidMei_v%s" % VERSION.replace(".", "_")

    stage = DIST / "stage" / zipname
    rmtree(stage)
    stage.mkdir(parents=True)

    log("组装分发包: %s ..." % zipname)
    # --- 程序本体 ---
    shutil.copy2(ROOT / "VoidMei.jar", stage / "VoidMei.jar")
    shutil.copy2(ROOT / "VoidMei.bat", stage / "VoidMei.bat")
    if (ROOT / "VoidMei.exe").is_file():
        shutil.copy2(ROOT / "VoidMei.exe", stage / "VoidMei.exe")
    # --- 依赖与资源 (白名单复制, 天然排除 records/ config/ ui_layout.user.cfg 等用户数据) ---
    for d in ("dep", "fonts", "image", "voice"):
        copytree(ROOT / d, stage / d)
    (stage / "lang").mkdir()
    shutil.copy2(ROOT / "lang" / "cur.properties", stage / "lang" / "cur.properties")
    shutil.copy2(ROOT / "ui_layout.cfg", stage / "ui_layout.cfg")
    for txt in ("使用说明.txt", "快速使用说明.txt", "更新日志.txt"):
        if (ROOT / txt).is_file():
            shutil.copy2(ROOT / txt, stage / txt)
    # --- FM 数据 (裁剪版) ---
    stage_data(stage)

    # 提示: 本地 fonts/ 可能含未入库的商业字体 (CI 构建的包不含)
    if (ROOT / "fonts" / "DIN Pro 400.otf").is_file():
        warn("本地 fonts/ 含 DIN Pro 400.otf (商业字体, 未入库), 本地打的包将携带该字体; 正式发布请使用 CI 产物")

    zip_path = DIST / (zipname + ".zip")
    zip_tree(stage, zip_path, zipname)
    rmtree(DIST / "stage")
    # sha256 文件与 sha256sum 命令输出格式一致 ("<hash>  <name>")
    (DIST / (zipname + ".zip.sha256")).write_text(
        "%s  %s\n" % (sha256_of(zip_path), zipname + ".zip"), encoding="utf-8")
    log("分发包完成: dist/%s.zip (%.1f MB)" % (zipname, zip_path.stat().st_size / (1 << 20)))


# ---------- fmdata: 解包并裁剪 FM 数据 ----------
def has_vromfs(d):
    return (Path(d) / "aces.vromfs.bin_gz").is_file() or (Path(d) / "aces.vromfs.bin").is_file()


def find_game_dir():
    """探测 War Thunder 安装目录: 注册表 -> Steam 库 (vdf, 兼容多盘) -> 常见路径。"""
    candidates = []

    # 1. 注册表: Gaijin Net Launcher 记录的游戏工作目录 (仅 Windows; Steam 版无此键, 失败静默)
    if os.name == "nt" and shutil.which("reg"):
        out = capture(["reg", "query",
                       r"HKCU\Software\Gaijin\NetLauncher\Launchers\warthunder",
                       "/v", "WorkingDir"])
        m = re.search(r"WorkingDir\s+REG_SZ\s+(.*)", out, re.IGNORECASE)
        if m and m.group(1).strip():
            candidates.append(Path(m.group(1).strip()))

    # 2. Steam 库: vdf 枚举所有库路径 (含其他盘的 SteamLibrary); 每个入口兜底 common 默认路径
    steam_roots = [r"C:\Program Files (x86)\Steam", r"D:\Steam", r"E:\Steam",
                   r"D:\Program Files (x86)\Steam",
                   Path.home() / ".steam" / "steam",
                   Path.home() / ".local" / "share" / "Steam"]
    for sr in steam_roots:
        sr = Path(sr)
        if not sr.is_dir():
            continue
        vdf = sr / "steamapps" / "libraryfolders.vdf"
        if vdf.is_file():
            text = vdf.read_text(encoding="utf-8", errors="replace")
            for m in re.finditer(r'"path"\s*"([^"]*)"', text):
                # vdf 中盘符路径为双反斜杠转义
                candidates.append(Path(m.group(1).replace("\\\\", "\\")) / "steamapps" / "common" / "War Thunder")
        candidates.append(sr / "steamapps" / "common" / "War Thunder")

    # 3. Gaijin 启动器直装/其他常见位置
    candidates += [Path(p) for p in (
        r"C:\Games\War Thunder", r"D:\Games\War Thunder", r"E:\Games\War Thunder",
        r"C:\Program Files (x86)\War Thunder", r"D:\Program Files (x86)\War Thunder")]

    for d in candidates:
        if has_vromfs(d):
            return d
    return None


def resolve_game_dir():
    """游戏目录解析: WT_GAME_DIR 显式指定 > 上次探测缓存 > 自动探测。

    缓存 .wt_game_dir 由本脚本维护; 旧 bash 版写入的 posix 格式 (/c/...) 直接作废重探。
    """
    explicit = os.environ.get("WT_GAME_DIR", "")
    if explicit:
        return Path(explicit)
    if GAME_DIR_CACHE.is_file():
        cached = GAME_DIR_CACHE.read_text(encoding="utf-8").strip()
        if cached and not cached.startswith("/") and Path(cached).is_dir():
            log("使用缓存的游戏目录: %s (删除 .wt_game_dir 可重新探测)" % cached)
            return Path(cached)
        if cached:
            warn("缓存的游戏目录已失效或为旧格式: %s, 重新探测" % cached)
            GAME_DIR_CACHE.unlink()
    found = find_game_dir()
    if found:
        GAME_DIR_CACHE.write_text(str(found) + "\n", encoding="utf-8")
        log("自动探测到 War Thunder 安装目录: %s (已缓存到 .wt_game_dir)" % found)
        return found
    err("未找到 War Thunder 安装目录, 请显式指定, 例:")
    err(r'  set WT_GAME_DIR=C:\Program Files (x86)\Steam\steamapps\common\War Thunder')
    err("  python script/build.py fmdata")
    sys.exit(1)


def find_wt_ext_cli():
    env = os.environ.get("VOIDMEI_WT_EXT_CLI", "")
    if env and Path(env).exists():
        return Path(env)
    downloads = Path.home() / "Downloads"
    for pat in ("wt_ext_cli-*/wt_ext_cli.exe", "wt_ext_cli-*/wt_ext_cli"):
        for m in downloads.glob(pat):
            return m
    return None


def diff_tree(old_dir, new_dir, exclude=("weaponpresets",)):
    """按相对路径 + SHA256 对比两棵目录树, 返回 (added, removed, changed) 有序相对路径列表。

    exclude 按路径段匹配且对两侧对称生效 —— 与 copytree 的 ignore_patterns 语义一致,
    防止 weaponpresets (~9800 个文件, 仅新解包侧存在) 产生虚假 diff。
    """
    def scan(root):
        # 收集 {相对路径: 文件大小}; 目录不存在 (首次构建) 返回空集
        files = {}
        root = Path(root)
        if not root.is_dir():
            return files
        for p in root.rglob("*"):
            rel = p.relative_to(root)
            if not p.is_file() or any(part in exclude for part in rel.parts):
                continue
            files[rel] = p.stat().st_size
        return files

    old_files, new_files = scan(old_dir), scan(new_dir)
    added = sorted(set(new_files) - set(old_files))
    removed = sorted(set(old_files) - set(new_files))
    changed = []
    for rel in sorted(set(old_files) & set(new_files)):
        # size 异 -> 内容必异, 免双侧全量 hash (blkx 更新常伴随 size 变化, 剪枝命中率高)
        if old_files[rel] != new_files[rel]:
            changed.append(rel)
        elif sha256_of(Path(old_dir) / rel) != sha256_of(Path(new_dir) / rel):
            changed.append(rel)
    return added, removed, changed


def version_desc(old, new):
    """版本对比描述: 供最终汇总行复用。"""
    if not new:
        return "unknown"
    if not old:
        return "%s (首次)" % new
    return "%s -> %s" % (old, new) if old != new else "%s (未变)" % new


def cmd_fmdata():
    game_dir = resolve_game_dir()
    log("游戏目录: %s" % game_dir)

    # 定位 vromfs 包 (WT 客户端为 gzip 压缩格式 _gz)
    vromfs = None
    for name in ("aces.vromfs.bin_gz", "aces.vromfs.bin"):
        p = game_dir / name
        if p.is_file():
            vromfs = p
            break
    if not vromfs:
        err("在 %s 下未找到 aces.vromfs.bin_gz / aces.vromfs.bin" % game_dir)
        sys.exit(1)

    # 定位 wt_ext_cli 解包工具
    wtcli = find_wt_ext_cli()
    if not wtcli:
        err("未找到 wt_ext_cli (设置 VOIDMEI_WT_EXT_CLI 指向其可执行文件)")
        err("工具主页: https://github.com/Warthunder-Open-Source-Foundation/wt_ext_cli")
        sys.exit(1)

    # 读版本提前到解包前: vromf_version 直读 vromfs 二进制头, 不依赖解包结果,
    # 耗时解包开始前即可看到版本结论 (行为不变: 版本未变仍照常重建)
    # 优先 WT_VERSION 显式指定; 缺省用 wt_ext_cli vromf_version 从 vromfs 二进制头读取
    wtver = os.environ.get("WT_VERSION", "")
    if not wtver:
        out = capture([wtcli, "vromf_version", "-i", vromfs, "-f", "plain"])
        wtver = out.strip().splitlines()[0].strip() if out.strip() else ""
    # 旧版本必须在裁剪覆盖前读 (data/aces/version 是项目内 data 唯一版本标记)
    old_ver_file = DATA / "aces" / "version"
    old_wtver = old_ver_file.read_text(encoding="utf-8").strip() if old_ver_file.is_file() else ""
    if not wtver:
        warn("未读到游戏版本号 (建议设置 WT_VERSION 显式指定), data/aces/version 将不生成 (程序可容错运行)")
    elif old_wtver and wtver != old_wtver:
        log("游戏版本: %s -> %s (有更新)" % (old_wtver, wtver))
    elif old_wtver:
        log("游戏版本: %s (与项目内 data/ 相同, 仍照常重建)" % wtver)
    else:
        log("游戏版本: %s (首次构建, 项目内暂无 data/aces/version)" % wtver)

    # wt_ext_cli 解包 (仅 flightmodels 子树, 数秒完成)
    # --format BlkText: 输出 "名字:类型 = 值" 文本格式; --blk_extension blkx: 程序主加载路径
    # 生产加载路径硬编码查找 .blkx 扩展名, 缺省的 .blk 不兼容
    # --folder: 只解 vromfs 内的 gamedata/flightmodels 子树, 实际输出到
    # <output>/aces.vromfs.bin_u/gamedata/flightmodels
    log("wt_ext_cli 解包 flightmodels 子树 ...")
    unpack_tmp = BUILD / "fmdata_unpack"
    rmtree(unpack_tmp)
    run([wtcli, "unpack_vromf", "-i", vromfs, "-o", unpack_tmp,
         "--format", "BlkText", "--blk_extension", "blkx",
         "--folder", "gamedata/flightmodels", "--continue", "Quiet"])
    unpack_root = unpack_tmp / "aces.vromfs.bin_u"

    fm_dir = unpack_root / "gamedata" / "flightmodels"
    if not fm_dir.is_dir():
        err("解包结果异常: 缺少 gamedata/flightmodels "
            "(wt_ext_cli 版本可能滞后于游戏格式, 请检查其 releases)")
        sys.exit(1)

    # diff 必须在 rmtree 覆盖旧 data 之前做 (旧内容此后不复存在)
    log("对比项目内旧 data/ 与新解包结果 (相对路径 + SHA256) ...")
    added, removed, changed = diff_tree(DATA / "aces" / "gamedata" / "flightmodels", fm_dir)
    log("对比旧 data/: 新增 %d / 删除 %d / 修改 %d 个文件" % (len(added), len(removed), len(changed)))
    # 样例帮助定位游戏更新动了哪些机型 (运维写更新日志时关心), 每类最多 3 个防刷屏
    for label, lst in (("新增", added), ("删除", removed), ("修改", changed)):
        if lst:
            log("  %s样例: %s%s" % (label, ", ".join(str(p) for p in lst[:3]),
                                    " ..." if len(lst) > 3 else ""))

    # 裁剪更新项目内 ./data —— 单一来源, 本地即刻可用
    # weaponpresets (每机型每挂载一个 blkx, ~9800 个文件) 程序零引用, 裁掉:
    # zip 省 ~11% 但文件数砍七成 (解压/杀软扫描/遍历都轻); 需要时重跑 fmdata 即可再生
    log("裁剪并更新项目内 data/ (仅 version + flightmodels, 程序只读这两处) ...")
    target = DATA / "aces" / "gamedata" / "flightmodels"
    rmtree(target)
    target.mkdir(parents=True)
    copytree(fm_dir, target, ignore=shutil.ignore_patterns("weaponpresets"))

    # 生成 version/date 文件 (version 供 Blkx.getVersion() 显示; date 为打包日期,
    # 供设置面板 FM 数据版本信息行显示); wtver 已在解包前读好。
    # 仅在数据成功落地后写入 —— 解包失败 exit 时不写, 行为与重排前一致
    date = datetime.now().strftime("%Y%m%d")
    if wtver:
        (DATA / "aces" / "version").write_text(wtver + "\n", encoding="utf-8")
        (DATA / "aces" / "date").write_text(date + "\n", encoding="utf-8")

    # 统计并产出上传用的 data zip + manifest
    blkx_count = sum(1 for _ in target.rglob("*.blkx"))
    file_count = sum(1 for _ in DATA.rglob("*") if _.is_file())
    total_bytes = sum(f.stat().st_size for f in DATA.rglob("*") if f.is_file())

    DIST.mkdir(exist_ok=True)
    for old in DIST.glob("VoidMei_data_*.zip"):
        old.unlink()
    # zip 名只带游戏版本号 (同版本重跑直接覆盖, 无需日期; 日期记录在 manifest)
    data_zip = DIST / ("VoidMei_data_%s.zip" % (wtver or "unknown"))
    zip_tree(DATA, data_zip, "data")

    manifest = {
        "wt_version": wtver or "unknown",
        "prev_wt_version": old_wtver or None,   # 本次更新来源版本; 首次为 null (键常在, schema 稳定)
        "date": date,
        "blkx_count": blkx_count,
        "file_count": file_count,
        "total_bytes": total_bytes,
        "diff": {"added": len(added), "removed": len(removed), "changed": len(changed)},
        "zip": data_zip.name,
        "sha256": sha256_of(data_zip),
    }
    (DIST / "data_manifest.json").write_text(
        json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    rmtree(unpack_tmp)
    log("fmdata 更新完成: %s (%.1f MB, %d 个 blkx)" % (
        data_zip, data_zip.stat().st_size / (1 << 20), blkx_count))
    # 汇总: 把只在 manifest 里的统计补上屏, 一行看全 (zip MB 为压缩后, total_bytes 为原始)
    log("数据: %d 个文件 / %.1f MB | 版本 %s | 对比旧 data: +%d / -%d / ~%d" % (
        file_count, total_bytes / (1 << 20), version_desc(old_wtver, wtver),
        len(added), len(removed), len(changed)))
    log("上传到 data 存储 (供 CI 组包): python script/build.py fmdata-upload")


# ---------- fmdata-upload: 上传 FM 数据到 data prerelease ----------
DATA_RELEASE = "data"


def gh_assets(release):
    """gh release view 取资产列表 [{name,size}]; release 不存在返回 None, 其他失败终止。"""
    r = subprocess.run(["gh", "release", "view", release, "--json", "assets"],
                       capture_output=True)
    if r.returncode == 0:
        return json.loads(r.stdout.decode("utf-8", errors="replace"))["assets"]
    msg = r.stderr.decode("utf-8", errors="replace")
    if "not found" in msg.lower() or "404" in msg:
        return None
    err("gh release view %s 失败: %s" % (release, msg.strip()))
    sys.exit(1)


def cmd_fmdata_upload(dry_run=False):
    """上传 dist/ 的 data zip + manifest 到 data prerelease, 确认成功后清理旧版本 zip。

    以 dist/data_manifest.json 为单一真相源选包 (与 CI 组包逻辑一致, 避免 glob 选错旧包);
    删除不可逆 —— 必须复查线上资产 (存在且 size 一致) 确认上传成功后才清理。
    """
    # 读 manifest (单一真相源) + 本地完整性校验: sha256 复核防上传过期/半成品
    manifest_path = DIST / "data_manifest.json"
    if not manifest_path.is_file():
        err("缺少 %s (先运行 python script/build.py fmdata)" % manifest_path)
        sys.exit(1)
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    zip_name = manifest.get("zip", "")
    data_zip = DIST / zip_name
    if not zip_name or not data_zip.is_file():
        err("manifest 指定的 zip 不存在: %s (重跑 fmdata)" % data_zip)
        sys.exit(1)
    if sha256_of(data_zip) != manifest.get("sha256"):
        err("%s 与 manifest 的 sha256 不一致 (dist 产物过期, 重跑 fmdata)" % zip_name)
        sys.exit(1)
    log("上传: %s (%.1f MB) + data_manifest.json (wt_version=%s)" % (
        zip_name, data_zip.stat().st_size / (1 << 20), manifest.get("wt_version")))

    assets = gh_assets(DATA_RELEASE)
    if assets is None:
        # release 尚不存在: 创建 prerelease 并完成首次上传 (--prerelease 保证 checkUpdate() 看不到)
        if dry_run:
            log("[dry-run] release '%s' 不存在, 将创建 prerelease 并上传" % DATA_RELEASE)
            return
        run(["gh", "release", "create", DATA_RELEASE, data_zip, manifest_path,
             "--prerelease", "--title", DATA_RELEASE,
             "--notes", "FM 数据云端存储 (CI 组包用, prerelease 对用户不可见)"])
        log("已创建 prerelease '%s' 并上传完成 (首次, 无旧资产需清理)" % DATA_RELEASE)
        return

    # 旧版本 zip = 线上存在的 VoidMei_data_*.zip 中非本次的 (manifest 由 --clobber 覆盖, 无需单独删)
    old_zips = [a["name"] for a in assets
                if a["name"].startswith("VoidMei_data_") and a["name"] != zip_name]

    if dry_run:
        log("[dry-run] 将上传: %s, data_manifest.json (--clobber 覆盖)" % zip_name)
        for name in old_zips:
            log("[dry-run] 将删除旧资产: %s" % name)
        if not old_zips:
            log("[dry-run] 无旧版本 zip 需清理")
        return

    run(["gh", "release", "upload", DATA_RELEASE, data_zip, manifest_path, "--clobber"])

    # 复查线上资产: 存在且 size 一致才算上传成功, 否则绝不删旧
    assets = gh_assets(DATA_RELEASE)
    uploaded = next((a for a in assets or [] if a["name"] == zip_name), None)
    if not uploaded or uploaded.get("size") != data_zip.stat().st_size:
        err("上传后复核失败: 线上未找到 %s 或大小不一致, 不清理旧资产 (请手动检查)" % zip_name)
        sys.exit(1)
    log("上传确认 OK: %s (%d 字节)" % (zip_name, uploaded["size"]))

    for name in old_zips:
        run(["gh", "release", "delete-asset", DATA_RELEASE, name, "--yes"])
        log("已删除旧资产: %s" % name)
    if not old_zips:
        log("无旧版本 zip 需清理")
    log("fmdata 上传完成: %s" % zip_name)


# ---------- clean ----------
def cmd_clean():
    for d in (BIN, BUILD, DIST):
        rmtree(d)
    log("已清理 bin/ build/ dist/")


def main():
    import argparse
    parser = argparse.ArgumentParser(prog="build.py", description="VoidMei 统一构建脚本")
    sub = parser.add_subparsers(dest="cmd", required=True)
    sub.add_parser("compile", help="编译 src/ -> bin/")
    sub.add_parser("run", help="编译并本地运行 (classpath 模式, 版本号 dev)")
    p_test = sub.add_parser("test", help="编译并运行单元测试")
    p_test.add_argument("suite", nargs="?", default="all")
    sub.add_parser("jar", help="打 VoidMei.jar (版本号注入 MANIFEST)")
    sub.add_parser("exe", help="launch4j 打 VoidMei.exe")
    sub.add_parser("dist", help="组装完整分发包")
    sub.add_parser("fmdata", help="解包并裁剪 FM 数据")
    p_up = sub.add_parser("fmdata-upload", help="上传 data zip+manifest 到 data prerelease, 成功后清理旧版")
    p_up.add_argument("--dry-run", action="store_true", help="只打印将上传/删除的清单, 不执行")
    sub.add_parser("clean", help="清理构建产物")
    args = parser.parse_args()

    if args.cmd == "compile":
        cmd_compile()
    elif args.cmd == "run":
        cmd_run()
    elif args.cmd == "test":
        cmd_test(args.suite)
    elif args.cmd == "jar":
        cmd_jar()
    elif args.cmd == "exe":
        cmd_exe()
    elif args.cmd == "dist":
        cmd_dist()
    elif args.cmd == "fmdata":
        cmd_fmdata()
    elif args.cmd == "fmdata-upload":
        cmd_fmdata_upload(args.dry_run)
    elif args.cmd == "clean":
        cmd_clean()


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as e:
        err("命令失败 (exit %s): %s" % (e.returncode, " ".join(str(c) for c in e.cmd)))
        sys.exit(1)
