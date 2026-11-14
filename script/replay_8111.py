#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
回放 8111 抓包（由 script/capture_flow_8111.py 产生）。

用法:
  # 1. 先关掉游戏（8111/9222 要被回放服务占用）
  # 2. 起回放（默认同时监听 8111/9222，VoidMei 端口翻转也能接上）
  python script/replay_8111.py --capture build/flow_8111.jsonl.gz
  # 3. 正常启动 VoidMei；回放时间轴从第一个请求开始

抓包行格式:
  {"t":123,"ep":"/state","port":8111,"ok":true,"body":"..."}
  {"t":150,"ep":"/indicators","port":8111,"ok":false,"err":"fail"}
  {"t":900,"ep":"/map.img","port":8111,"ok":true,"b64":"..."}

- 时间轴：从第一个请求开始，按抓包里的 t（毫秒）推进；同一端点在两次抓包之间
  沿用上一条响应。
- 无数据时段：ok=false 的行在回放时直接断开连接，VoidMei 会看到和真机一致的
  “8111 不可用”；数据恢复后继续按抓包响应。
- 注意：回放服务自己也是 HTTP 服务，不要和真游戏同时占 8111。
"""

import argparse
import base64
import gzip
import json
import os
import socket
import sys
import threading
import time
from collections import defaultdict
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

STOP = threading.Event()


class Replay:
    def __init__(self, capture):
        self.by_ep = defaultdict(list)
        self.t0 = None
        self.lock = threading.Lock()
        opener = gzip.open if capture.lower().endswith(".gz") else open
        total = 0
        with opener(capture, "rt", encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                try:
                    rec = json.loads(line)
                except json.JSONDecodeError:
                    continue
                ep = rec.get("ep", "")
                if not ep.startswith("/"):
                    continue  # #start / #stop
                t = int(rec.get("t", 0))
                body = None
                if rec.get("ok"):
                    if "b64" in rec:
                        body = base64.b64decode(rec["b64"])
                    else:
                        body = rec.get("body", "").encode("utf-8")
                self.by_ep[ep].append((t, body))
                total += 1
        for v in self.by_ep.values():
            v.sort(key=lambda x: x[0])
        print("[replay] loaded %d records, endpoints=%s" % (total, sorted(self.by_ep)))

    def _elapsed_ms(self, now):
        with self.lock:
            if self.t0 is None:
                self.t0 = now
            return (now - self.t0) * 1000.0

    def body_at(self, ep, now):
        """返回该端点当前时刻的响应；None = 无 8111 数据（回放端断开连接）。"""
        t = self._elapsed_ms(now)
        recs = self.by_ep.get(ep)
        if not recs:
            return None
        lo, hi = 0, len(recs)
        while lo < hi:
            mid = (lo + hi) // 2
            if recs[mid][0] <= t:
                lo = mid + 1
            else:
                hi = mid
        if lo == 0:
            return None  # 该端点还没到第一条记录
        return recs[lo - 1][1]  # 可能是 None（失败行）


class Handler(BaseHTTPRequestHandler):
    replay = None
    verbose = False
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        if self.verbose:
            super().log_message(fmt, *args)

    def finish(self):
        # 无数据时段我们会主动关 socket；避免 finish() 再 flush 时打 traceback
        try:
            super().finish()
        except Exception:
            pass

    def do_GET(self):
        ep = urlsplit(self.path).path
        if ep == "/_mock/shutdown":
            STOP.set()
            self.send_response(200)
            self.send_header("Content-Length", "0")
            self.send_header("Connection", "close")
            self.end_headers()
            self.close_connection = True
            return

        body = self.replay.body_at(ep, time.monotonic())
        if body is None:
            # 模拟 8111 无数据：不发响应，直接断开
            self.close_connection = True
            try:
                self.connection.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass
            try:
                self.connection.close()
            except OSError:
                pass
            return

        try:
            self.send_response(200)
            if ep.lower().endswith(".img"):
                ctype = "image/png" if body[:8] == b"\x89PNG\r\n\x1a\n" else "image/jpeg"
            else:
                ctype = "application/json"
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Connection", "close")
            self.end_headers()
            self.wfile.write(body)
            self.wfile.flush()
        except (BrokenPipeError, ConnectionResetError):
            pass
        self.close_connection = True


class Server(ThreadingHTTPServer):
    allow_reuse_address = True
    daemon_threads = True

    def handle_error(self, request, client_address):
        et = sys.exc_info()[0]
        if et in (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            return
        super().handle_error(request, client_address)


def serve(port, replay, verbose):
    Handler.replay = replay
    Handler.verbose = verbose
    httpd = Server(("127.0.0.1", port), Handler)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    return httpd


def main():
    ap = argparse.ArgumentParser(description="回放 8111 抓包")
    ap.add_argument("--capture", required=True, help="capture_flow_8111.py 生成的 .jsonl / .jsonl.gz")
    ap.add_argument("--port", type=int, default=8111)
    ap.add_argument("--port-bkp", type=int, default=9222)
    ap.add_argument("--verbose", action="store_true")
    args = ap.parse_args()
    if not os.path.isfile(args.capture):
        print("[replay] 抓包文件不存在: %s" % args.capture)
        return 1

    replay = Replay(args.capture)
    ports = sorted({p for p in (args.port, args.port_bkp) if p})
    servers = []
    try:
        for p in ports:
            servers.append(serve(p, replay, args.verbose))
    except OSError as e:
        print("[replay] 绑定端口失败: %s" % e)
        print("[replay] 8111/9222 可能被游戏占用，请先完全退出游戏")
        for s in servers:
            s.server_close()
        return 1

    print("[replay] 监听 %s；时间轴从第一个请求开始。Ctrl+C 或 /_mock/shutdown 停止" % ports)
    try:
        while not STOP.is_set():
            time.sleep(0.2)
    except KeyboardInterrupt:
        pass
    for s in servers:
        s.shutdown()
        s.server_close()
    print("[replay] 已停止")
    return 0


if __name__ == "__main__":
    sys.exit(main())
