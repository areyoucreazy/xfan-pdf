# -*- coding: utf-8 -*-
"""识别接口的冒烟测试：走 SSE 流式端点，把结果统计打出来。

    python tools/smoke_recognize.py [端口] [upload|path]
"""
import io
import json
import sys
import time
import urllib.request
import uuid

PORT = sys.argv[1] if len(sys.argv) > 1 else "8090"
MODE = sys.argv[2] if len(sys.argv) > 2 else "path"
ENABLE_LLM = (len(sys.argv) > 3 and sys.argv[3] == "llm")
PDF = "D:\\file\\清华DeepSeek如何赋能职场应用.pdf"
URL = "http://127.0.0.1:%s/api/pdf/recognize/stream" % PORT


def multipart(fields, filename=None, filedata=None):
    boundary = "----XfanPdf" + uuid.uuid4().hex
    buf = io.BytesIO()
    for name, value in fields.items():
        buf.write(("--" + boundary + "\r\n").encode())
        buf.write(('Content-Disposition: form-data; name="%s"\r\n\r\n' % name).encode())
        buf.write(value.encode("utf-8"))
        buf.write(b"\r\n")
    if filename:
        buf.write(("--" + boundary + "\r\n").encode())
        buf.write(('Content-Disposition: form-data; name="file"; filename="%s"\r\n' % filename).encode())
        buf.write(b"Content-Type: application/pdf\r\n\r\n")
        buf.write(filedata)
        buf.write(b"\r\n")
    buf.write(("--" + boundary + "--\r\n").encode())
    return buf.getvalue(), "multipart/form-data; boundary=" + boundary


def build_body():
    fields = {}
    if ENABLE_LLM:
        fields["enableLlm"] = "true"
    if MODE == "upload":
        with open(PDF, "rb") as f:
            return multipart(fields, "test.pdf", f.read())
    fields["filePath"] = PDF
    return multipart(fields)


def main():
    body, ctype = build_body()
    req = urllib.request.Request(URL, data=body, method="POST")
    req.add_header("Content-Type", ctype)

    t0 = time.time()
    events, result, err = [], None, None
    with urllib.request.urlopen(req, timeout=400) as resp:
        buf = b""
        while True:
            chunk = resp.read(1)
            if not chunk:
                break
            buf += chunk
            while b"\n\n" in buf:
                block, buf = buf.split(b"\n\n", 1)
                name, data = "", ""
                for line in block.decode("utf-8", "replace").split("\n"):
                    if line.startswith("event:"):
                        name = line[6:].strip()
                    elif line.startswith("data:"):
                        data += line[5:].strip()
                if name == "result":
                    result = json.loads(data)
                elif name == "error":
                    err = data
                else:
                    events.append((name, data))
    elapsed = time.time() - t0

    print("elapsed=%.1fs  progress_events=%d" % (elapsed, len(events)))
    for name, data in events[:3]:
        print("  evt", name, data[:150])
    if err:
        print("ERROR EVENT:", err[:400])
    if result:
        r = result.get("data") or result
        print("totalPages=%s text=%s image=%s mixed=%s ocrPages=%s llmPages=%s skipped=%s ocrUnavailable=%s" % (
            r.get("totalPages"), r.get("textBasedPages"), r.get("imageBasedPages"), r.get("mixedPages"),
            r.get("ocrPages"), r.get("llmPages"), r.get("skippedPages"), r.get("ocrUnavailable")))
        full = r.get("fullText") or ""
        print("fullText len=%d, mock_text_present=%s" % (len(full), "Mock OCR" in full))
        if r.get("ocrUnavailableReason"):
            print("ocrUnavailableReason:", r["ocrUnavailableReason"])
        for p in r.get("pages", []):
            if p.get("error"):
                print("  page %s %s err=%s" % (p.get("pageNumber"), p.get("pageType"), p.get("error")[:120]))


if __name__ == "__main__":
    main()
