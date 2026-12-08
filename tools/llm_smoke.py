# -*- coding: utf-8 -*-
"""跑一次带大模型后处理的识别，验证 LLM 链路。

Key 只从 ~/.claude/settings.json 的 env 里读进环境变量，**绝不打印**。
"""
import io
import json
import os
import subprocess
import sys
import time
import urllib.request

SETTINGS = os.path.expanduser("~/.claude/settings.json")
JAVA = r"D:\Program Files\Java\jdk-17.0.20.1+1\bin\java"
CP = "target/classes;" + io.open("target/cp.txt", encoding="utf-8").read().strip()
PORT = sys.argv[1] if len(sys.argv) > 1 else "8091"


def load_key():
    env = json.load(io.open(SETTINGS, encoding="utf-8")).get("env", {})
    for name in ("MINIMAX_API_KEY", "ANTHROPIC_AUTH_TOKEN"):
        value = env.get(name)
        if value and value.startswith("sk-"):
            return value
    return None


def main():
    key = load_key()
    if not key:
        print("no key")
        return 1

    env = dict(os.environ)
    env["MINIMAX_API_KEY"] = key
    env["LLM_ENABLED"] = os.environ.get("SMOKE_LLM_ENABLED", "true")
    log = open("target/llm-smoke.log", "wb")
    proc = subprocess.Popen(
        [JAVA, "-cp", CP, "com.xfan.pdf.XfanPdfApplication", "--server.port=" + PORT],
        stdout=log, stderr=subprocess.STDOUT, env=env)
    try:
        for _ in range(40):
            time.sleep(1)
            try:
                urllib.request.urlopen("http://127.0.0.1:%s/api/pdf/recognize" % PORT, timeout=3)
            except urllib.error.HTTPError:
                break          # 服务起来了（400/405 都算活着）
            except Exception:
                continue
        rc = subprocess.call([sys.executable, "tools/smoke_recognize.py", PORT, "path", "llm"])
        return rc
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=10)
        except Exception:
            proc.kill()
        log.close()


if __name__ == "__main__":
    sys.exit(main())
