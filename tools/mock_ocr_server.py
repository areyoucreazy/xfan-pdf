#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""私有化 OCR 服务的假实现 —— 只用来验证链路，不做真实识别。

没有私有化 OCR 环境、也没百度云端 key 的时候，用它把
「页面渲染 → OCR 调用 → 结果解析 → 大模型后处理」整条链路先跑通。

    python tools/mock_ocr_server.py            # 监听 9000
    python tools/mock_ocr_server.py 18080      # 换端口

然后：

    export OCR_TYPE=private
    export OCR_PRIVATE_URL=http://localhost:9000/api/recognize
    java -jar target/xfan-pdf-demo-1.0.0.jar

注意：它返回的是固定文本，识别结果是假的，只证明流程通。
"""

import argparse
import base64
import json
from http.server import BaseHTTPRequestHandler, HTTPServer

FIXED_TEXT = (
    "【Mock OCR 识别结果】\n"
    "这是一段由 mock_ocr_server.py 返回的固定文本。\n"
    "它的作用是验证链路：页面渲染 → OCR 调用 → 结果解析 → 大模型后处理。\n"
    "要用真实识别，请接入私有化 OCR 服务或配置百度云端 OCR。"
)


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length)

        image_b64 = ""
        try:
            body = json.loads(raw.decode("utf-8"))
            image_b64 = body.get("imageBase64", "")
        except Exception:
            # 非 JSON 请求（比如 multipart），只看有没有内容
            image_b64 = "<raw %d bytes>" % len(raw)

        payload = {
            "text": FIXED_TEXT,
            "lines": [
                {"text": "【Mock OCR 识别结果】", "x": 60, "y": 80, "width": 420, "height": 32},
                {"text": "这是一段由 mock_ocr_server.py 返回的固定文本。",
                 "x": 60, "y": 130, "width": 460, "height": 28},
                {"text": "它的作用是验证链路：页面渲染 → OCR 调用 → 结果解析 → 大模型后处理。",
                 "x": 60, "y": 175, "width": 480, "height": 28},
                {"text": "要用真实识别，请接入私有化 OCR 服务或配置百度云端 OCR。",
                 "x": 60, "y": 220, "width": 460, "height": 28},
            ],
        }
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")

        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

        print("[mock-ocr] 处理了一张图片（base64 长度 %d）" % len(image_b64))

    def log_message(self, fmt, *args):
        print("[mock-ocr] " + fmt % args)


def main():
    parser = argparse.ArgumentParser(description="私有化 OCR 服务的假实现")
    parser.add_argument("port", nargs="?", type=int, default=9000)
    parser.add_argument("host", nargs="?", default="127.0.0.1")
    args = parser.parse_args()

    server = HTTPServer((args.host, args.port), Handler)
    print("[mock-ocr] 监听 http://%s:%d/api/recognize" % (args.host, args.port))
    print("[mock-ocr] Ctrl+C 退出")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n[mock-ocr] 已停止")


if __name__ == "__main__":
    main()
