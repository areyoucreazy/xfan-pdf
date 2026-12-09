#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""本地私有化 OCR 服务 —— 用 RapidOCR(PP-OCRv3) 做真识别。

对外暴露的契约跟 `mock_ocr_server.py` **完全一样**，所以 xfan-pdf 的
Java 侧一行都不用改，只是把 OCR 地址指过来：

    POST /api/recognize
    {"imageBase64": "<base64>", "format": "png"}
    → {"text": "识别出的全文", "lines": [{"text":..., "x":..., "y":..., "width":..., "height":...}]}

用法：

    # 1) 装（建议用独立 venv，装在 D 盘，别占 C 盘）
    python -m venv .ocr-venv
    .ocr-venv/Scripts/python.exe -m pip install rapidocr_onnxruntime

    # 2) 起服务
    .ocr-venv/Scripts/python.exe tools/rapid_ocr_server.py           # 监听 9000
    .ocr-venv/Scripts/python.exe tools/rapid_ocr_server.py 9005      # 换端口

    # 3) 指过去
    export OCR_PRIVATE_URL=http://localhost:9000/api/recognize
    java -jar target/xfan-pdf-demo-1.0.0.jar

实测性能（本机 i5-13500H / 16GB，纯 CPU 推理）：
    模型加载   0.27 秒
    单页识别   3.5 ~ 3.8 秒（3999x2250 @300DPI）
    常驻内存   约 110 MB

精度说明：PP-OCRv3 对中文印刷体够用，模糊件和生僻字比云端高精度版差一截。
生产环境建议用云端或内网高精度模型。
"""

import argparse
import base64
import io
import json
import os
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# 模型只加载一次，进程常驻 —— 加载要 0.3 秒，每请求加载一次就废了
_engine = None
_engine_lock = threading.Lock()

# 推理串行锁：onnxruntime 的 Run 本身线程安全，但并发跑会互相抢 CPU，
# 15 页并发时每页都要排队，实际比串行还慢，而且客户端的超时是按
# 「排队 + 推理」算的，很容易超时。串行反而更快更稳。
_infer_lock = threading.Lock()


def get_engine():
    global _engine
    if _engine is None:
        with _engine_lock:
            if _engine is None:
                try:
                    from rapidocr_onnxruntime import RapidOCR
                except ImportError:
                    print("[rapid-ocr] 错误：没装 rapidocr_onnxruntime")
                    print("         pip install rapidocr_onnxruntime")
                    print("         （建议用独立 venv：python -m venv .ocr-venv）")
                    sys.exit(1)
                print("[rapid-ocr] 加载模型…")
                t0 = time.time()
                _engine = RapidOCR()
                print("[rapid-ocr] 模型加载完成，耗时 %.2f 秒" % (time.time() - t0))
    return _engine


def extract_lines(result):
    """把 RapidOCR 的返回值整理成 [box, text, score] 的列表。

    RapidOCR 1.2.x 返回的是 [[box, text, score], ...]，
    box 是四个角点 [[x1,y1],[x2,y2],[x3,y3],[x4,y4]]。
    """
    items = result if isinstance(result, list) else []
    lines = []
    for it in items:
        if not isinstance(it, (list, tuple)) or len(it) < 2:
            continue
        box = it[0]
        text = it[1]
        if not isinstance(text, str):
            continue
        lines.append((box, text))
    return lines


def _downscale(array, factor):
    """按比例缩小图片（内存不够时的降级手段）。"""
    import numpy as np
    from PIL import Image
    h, w = array.shape[0], array.shape[1]
    small = Image.fromarray(array).resize((max(1, int(w * factor)), max(1, int(h * factor))))
    return np.array(small)


def box_to_rect(box):
    """四角点 → (x, y, width, height)。"""
    if not isinstance(box, (list, tuple)) or len(box) < 2:
        return 0, 0, 0, 0
    try:
        xs = [float(p[0]) for p in box]
        ys = [float(p[1]) for p in box]
    except (TypeError, ValueError, IndexError):
        return 0, 0, 0, 0
    x = int(min(xs))
    y = int(min(ys))
    return x, y, int(max(xs) - x), int(max(ys) - y)


class Handler(BaseHTTPRequestHandler):
    # 不要设 protocol_version = "HTTP/1.1"：
    # 开了 keep-alive 后，客户端（Java）超时断开时会留下半开连接，
    # 服务端 sendall 会抛 ConnectionAbortedError(10053)，日志一片噪音，
    # 而且单次请求的连接会被复用，排查问题时很误导。用默认的 HTTP/1.0 更省心。

    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length)

        image_b64 = ""
        try:
            body = json.loads(raw.decode("utf-8"))
            image_b64 = body.get("imageBase64", "")
        except Exception:
            self._send_json_error(400, "Invalid JSON body", "请求体不是合法 JSON")
            return

        if not image_b64:
            self._send_json_error(400, "Missing imageBase64", "缺少 imageBase64")
            return

        try:
            image_bytes = base64.b64decode(image_b64)
        except Exception:
            self._send_json_error(400, "Invalid base64", "imageBase64 解码失败")
            return

        t0 = time.time()
        try:
            engine = get_engine()
            import numpy as np
            from PIL import Image

            image = Image.open(io.BytesIO(image_bytes)).convert("RGB")
            array = np.array(image)
            t_decode = time.time() - t0
            # 模型推理本身是线程安全的，但并发跑会互相抢 CPU 反而更慢，
            # 而且客户端超时是按「排队 + 推理」算的。所以串行化，一次只处理一张。
            t_wait = time.time()
            with _infer_lock:
                t_lock = time.time()
                try:
                    out = engine(array)
                except Exception as e:
                    # 内存不够时 onnxruntime 报 "bad allocation"，
                    # 整页直接失败太浪费 —— 降到一半分辨率重试一次，
                    # 大字仍然能认出来，比整页丢失强。
                    if "bad allocation" in str(e).lower() or "memory" in str(e).lower():
                        print("[rapid-ocr] 内存不足，降到 50% 分辨率重试", flush=True)
                        small = _downscale(array, 0.5)
                        out = engine(small)
                        array = small
                    else:
                        raise
                t_infer = time.time() - t_lock
        except Exception as e:
            print("[rapid-ocr] 识别失败: %s" % e, flush=True)
            # 坑：send_error(code, message) 的 message 会被写进 HTTP 状态行，
            # 而状态行只能用 latin-1 编码 —— 传中文会让服务端自己再崩一次，
            # 结果响应根本没发出去，客户端只看到「连接被重置」，看不到真实原因。
            # 所以状态行只放 ASCII，详细原因放 body。
            self._send_json_error(500, "OCR inference failed", str(e))
            return

        elapsed = time.time() - t0
        print("[rapid-ocr] 耗时分解：解码 %.2fs + 排队 %.2fs + 推理 %.2fs = %.2fs（%dx%d）"
              % (t_decode, t_lock - t_wait, t_infer, elapsed,
                 array.shape[1], array.shape[0]), flush=True)
        result = out[0] if isinstance(out, tuple) else out
        pairs = extract_lines(result)

        texts = [t for _, t in pairs]
        full_text = "\n".join(texts)

        lines = []
        for box, text in pairs:
            x, y, w, h = box_to_rect(box)
            lines.append({"text": text, "x": x, "y": y, "width": w, "height": h})

        payload = {"text": full_text, "lines": lines}
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")

        try:
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Connection", "close")
            self.end_headers()
            self.wfile.write(data)
        except (BrokenPipeError, ConnectionAbortedError, ConnectionResetError):
            # 客户端超时断开了 —— 正常现象，不算错误
            print("[rapid-ocr] 客户端已断开（超时或取消）")

        print("[rapid-ocr] 识别完成 %.2f 秒，%d 行，%d 字"
              % (elapsed, len(lines), len(full_text)), flush=True)

    def log_message(self, fmt, *args):
        pass

    def _send_json_error(self, status, title, detail):
        """返回 JSON 错误。

        不用 BaseHTTPRequestHandler.send_error()：它的 message 参数会被写进
        HTTP 状态行，而状态行只能用 latin-1 编码 —— 传中文会让服务端自己抛
        UnicodeEncodeError，结果响应一个字节都发不出去，客户端只看到
        「Unexpected end of file」，完全不知道出了什么事。
        """
        payload = {"error": title, "detail": detail}
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        try:
            self.send_response_only(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Connection", "close")
            self.end_headers()
            self.wfile.write(data)
        except (BrokenPipeError, ConnectionAbortedError, ConnectionResetError):
            pass
        self.close_connection = True

    def do_GET(self):
        """自测端点：只测纯推理耗时，不走 HTTP body、不做 PNG 解码。

        用来区分「模型推理本身慢」和「HTTP/解码路径慢」。
        """
        if self.path != "/api/selftest":
            self.send_error(404)
            return
        try:
            engine = get_engine()
            import numpy as np

            # 用一张有字的合成图，尺寸接近真实场景
            img = np.zeros((2250, 3999, 3), dtype=np.uint8)
            img[100:400, 100:2000] = 255   # 几块白色方块，够跑满检测流程

            times = []
            for _ in range(3):
                t0 = time.time()
                with _infer_lock:
                    engine(img)
                times.append(time.time() - t0)
            payload = {"times": [round(t, 2) for t in times],
                       "best": round(min(times), 2)}
            data = json.dumps(payload).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
        except Exception as e:
            self.send_error(500, str(e))


def main():
    parser = argparse.ArgumentParser(description="本地 RapidOCR 服务（契约同 mock_ocr_server）")
    parser.add_argument("port", nargs="?", type=int, default=9000)
    parser.add_argument("host", nargs="?", default="127.0.0.1")
    args = parser.parse_args()

    # 预热：模型提前加载，第一个请求就不用等
    get_engine()

    server = ThreadingHTTPServer((args.host, args.port), Handler)
    print("[rapid-ocr] 监听 http://%s:%d/api/recognize" % (args.host, args.port))
    print("[rapid-ocr] Ctrl+C 退出")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n[rapid-ocr] 已停止")


if __name__ == "__main__":
    main()
