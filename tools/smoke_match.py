# -*- coding: utf-8 -*-
"""字段核验的冒烟测试。

打 SSE 端点，带上 matchFields，打印核验结果。
"""
import io
import json
import sys
import time
import urllib.request
import uuid

PORT = sys.argv[1] if len(sys.argv) > 1 else "8097"
PDF = "D:\\file\\清华DeepSeek如何赋能职场应用.pdf"

# 第二个字段故意填错，用来验证「不匹配」也能给出实际值
FIELDS = [
    {"name": "文档标题", "expected": "DeepSeek如何赋能职场应用"},
    {"name": "作者单位", "expected": "清华大学"},
    {"name": "不存在的字段", "expected": "绝不会出现在文档里的字符串"},
]


def multipart(fields):
    boundary = "----XfanPdf" + uuid.uuid4().hex
    buf = io.BytesIO()
    for name, value in fields.items():
        buf.write(("--" + boundary + "\r\n").encode())
        buf.write(('Content-Disposition: form-data; name="%s"\r\n\r\n' % name).encode())
        buf.write(value.encode("utf-8"))
        buf.write(b"\r\n")
    buf.write(("--" + boundary + "--\r\n").encode())
    return buf.getvalue(), "multipart/form-data; boundary=" + boundary


def main():
    body, ctype = multipart({
        "filePath": PDF,
        "enableLlm": "true",
        "matchFields": json.dumps(FIELDS, ensure_ascii=False),
    })
    req = urllib.request.Request(
        "http://127.0.0.1:%s/api/pdf/recognize/stream" % PORT, data=body, method="POST")
    req.add_header("Content-Type", ctype)

    t0 = time.time()
    result = None
    with urllib.request.urlopen(req, timeout=600) as resp:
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
    print("elapsed=%.1fs" % (time.time() - t0))
    if not result:
        print("no result")
        return 1
    d = result.get("data") or result
    print("matchPassed=%s" % d.get("matchPassed"))
    for r in d.get("matchResults") or []:
        print("---")
        print("  字段: %s" % r.get("field"))
        print("  预期: %s" % r.get("expected"))
        print("  实际: %s" % r.get("actual"))
        print("  匹配: %s  方式: %s  页码: %s  置信度: %s"
              % (r.get("matched"), r.get("mode"), r.get("pageNumber"), r.get("confidence")))
        print("  说明: %s" % r.get("reason"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
