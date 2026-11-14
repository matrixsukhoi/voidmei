#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
独立的 8111 全流程抓包工具（不依赖 VoidMei）。

用法:
  # 默认抓 /state /indicators 20Hz、/map_obj.json /map_info.json 2Hz、/map.img 每张地图一次
  python script/capture_flow_8111.py --out build/flow_8111.jsonl.gz --port 8111

  # 固定时长（秒）后自动停止；0 = 一直抓到 Ctrl+C
  python script/capture_flow_8111.py --out build/flow.jsonl.gz --duration 600

流程建议:
  1. 先启动本工具（开始记录“游戏未启动/8111 不可用”的时段）
  2. 启动游戏，进一局，正常飞一段
  3. 退出对局、完全退出游戏
  4. 再等几秒，Ctrl+C 停止（写入 #stop）

输出 JSONL（--out 以 .gz 结尾自动 gzip）:
  {"t":123,"ep":"/state","port":8111,"ok":true,"body":"..."}
  {"t":150,"ep":"/indicators","port":8111,"ok":false,"err":"ConnectionRefusedError"}
  {"t":900,"ep":"/map.img","port":8111,"ok":true,"b64":"..."}

回放: python script/replay_8111.py --capture <file>
诊断哨兵值/缺失字段用 capture_8111.py（本工具不做字段级分析）。
"""

import argparse
import base64
import gzip
import http.client
import json
import os
import signal
import sys
import threading
import time


class Capture:
    def __init__(self, path):
        self.path = path
        self.start = time.monotonic()
        self.start_wall = int(time.time() * 1000)
        # close() 持锁时会再调 _write，必须用可重入锁
        self.lock = threading.RLock()
        self.closed = False
        parent = os.path.dirname(os.path.abspath(path))
        if parent:
            os.makedirs(parent, exist_ok=True)
        if path.lower().endswith(".gz"):
            self.f = gzip.open(path, "wt", encoding="utf-8")
        else:
            self.f = open(path, "w", encoding="utf-8")
        self._write({"t": 0, "ep": "#start", "wall": self.start_wall})

    def _write(self, obj):
        with self.lock:
            if self.closed:
                return
            self.f.write(json.dumps(obj, ensure_ascii=False) + "\n")
            self.f.flush()

    def record(self, ep, port, ok, body=None, status=None, err=None):
        rec = {
            "t": int((time.monotonic() - self.start) * 1000),
            "ep": ep,
            "port": port,
            "ok": ok,
        }
        if status is not None:
            rec["status"] = status
        if not ok:
            rec["err"] = err or "fail"
        elif ep.lower().endswith(".img"):
            rec["b64"] = base64.b64encode(body or b"").decode("ascii")
        else:
            rec["body"] = (body or b"").decode("utf-8", "replace")
        self._write(rec)

    def close(self):
        with self.lock:
            if self.closed:
                return
            self._write({"t": int((time.monotonic() - self.start) * 1000), "ep": "#stop"})
            self.f.close()
            self.closed = True


def fetch(port, path, timeout):
    """返回 (status, body, error)；error 非空表示这次没有 8111 数据。"""
    conn = None
    try:
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=timeout)
        conn.request("GET", path, headers={"Cache-Control": "no-cache", "Connection": "close"})
        resp = conn.getresponse()
        body = resp.read()
        return resp.status, body, None
    except Exception as e:
        return None, None, type(e).__name__
    finally:
        if conn is not None:
            try:
                conn.close()
            except Exception:
                pass


def capture_one(cap, port, path, timeout):
    status, body, err = fetch(port, path, timeout)
    ok = err is None and status is not None and 200 <= status < 300
    cap.record(path, port, ok, body=body, status=status, err=err or ("HTTP %s" % status))
    return status, body


def fast_loop(cap, port, hz, timeout, stop):
    period = 1.0 / max(hz, 0.1)
    next_t = time.monotonic()
    while not stop.is_set():
        now = time.monotonic()
        if now < next_t:
            time.sleep(min(next_t - now, 0.02))
            continue
        capture_one(cap, port, "/state", timeout)
        capture_one(cap, port, "/indicators", timeout)
        next_t += period
        if next_t < now:
            next_t = now  # 落后太多就不补发，避免瞬间爆发


def map_generation(body):
    if not body:
        return None
    try:
        return json.loads(body.decode("utf-8", "replace")).get("map_generation")
    except Exception:
        return None


def map_loop(cap, port, hz, timeout, want_img, stop):
    period = 1.0 / max(hz, 0.1)
    next_t = time.monotonic()
    last_gen = object()
    while not stop.is_set():
        now = time.monotonic()
        if now < next_t:
            time.sleep(min(next_t - now, 0.02))
            continue
        capture_one(cap, port, "/map_obj.json", timeout)
        status, mi_body = capture_one(cap, port, "/map_info.json", timeout)
        gen = map_generation(mi_body) if status == 200 else None
        # map_generation 解析不出来时用固定 key，避免每拍都重拉底图
        key = gen if gen is not None else "__unknown__"
        if want_img and status == 200 and key != last_gen:
            capture_one(cap, port, "/map.img", timeout)
            last_gen = key
        next_t += period
        if next_t < now:
            next_t = now


def main():
    ap = argparse.ArgumentParser(description="独立的 8111 全流程抓包工具")
    ap.add_argument("--out", required=True, help="输出 JSONL；以 .gz 结尾自动 gzip")
    ap.add_argument("--port", type=int, default=8111, help="8111 端口（默认 8111）")
    ap.add_argument("--hz", type=float, default=20.0, help="/state /indicators 采样率（默认 20）")
    ap.add_argument("--map-hz", type=float, default=2.0, help="/map_obj /map_info 采样率（默认 2）")
    ap.add_argument("--duration", type=float, default=0.0, help="抓取秒数；0 = 直到 Ctrl+C")
    ap.add_argument("--timeout", type=float, default=1.0, help="单请求超时秒数（默认 1）")
    ap.add_argument("--no-map-img", action="store_true", help="不抓 /map.img 底图")
    args = ap.parse_args()

    cap = Capture(args.out)
    stop = threading.Event()

    def on_signal(signum, frame):
        stop.set()

    signal.signal(signal.SIGINT, on_signal)
    signal.signal(signal.SIGTERM, on_signal)

    print("[capture] 输出: %s" % args.out)
    print("[capture] 8111:%d  state/indicators=%.1fHz  map=%.1fHz  map.img=%s"
          % (args.port, args.hz, args.map_hz, "off" if args.no_map_img else "on"))
    print("[capture] 开始记录；Ctrl+C 停止")

    t1 = threading.Thread(target=fast_loop, args=(cap, args.port, args.hz, args.timeout, stop), daemon=True)
    t2 = threading.Thread(target=map_loop, args=(cap, args.port, args.map_hz, args.timeout,
                                                 not args.no_map_img, stop), daemon=True)
    t1.start()
    t2.start()
    deadline = time.monotonic() + args.duration if args.duration > 0 else None
    try:
        while not stop.is_set():
            if deadline is not None and time.monotonic() >= deadline:
                break
            time.sleep(0.1)
    except KeyboardInterrupt:
        pass
    stop.set()
    t1.join(timeout=2)
    t2.join(timeout=2)
    cap.close()
    print("[capture] 已停止，写入 %s" % args.out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
