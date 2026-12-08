# -*- coding: utf-8 -*-
"""LLM 后处理链路的连通性探测。

Key 只从 ~/.claude/settings.json 的 env 里读，**绝不打印**。
"""
import io
import json
import os
import sys
import urllib.request

SETTINGS = os.path.expanduser("~/.claude/settings.json")


def load_key():
    env = json.load(io.open(SETTINGS, encoding="utf-8")).get("env", {})
    for name in ("MINIMAX_API_KEY", "ANTHROPIC_AUTH_TOKEN"):
        value = env.get(name)
        if value and value.startswith("sk-"):
            return value
    return None


def probe(base_url, model, key):
    url = base_url.rstrip("/") + "/chat/completions"
    body = json.dumps({
        "model": model,
        "messages": [{"role": "user", "content": "说“好”两个字"}],
        "max_tokens": 2048,
        "temperature": 0.1,
        "reasoning_effort": "low",
    }).encode("utf-8")
    req = urllib.request.Request(url, data=body, method="POST")
    req.add_header("Content-Type", "application/json")
    req.add_header("Authorization", "Bearer " + key)
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            raw = resp.read().decode("utf-8", "replace")
        data = json.loads(raw)
        if "error" in data:
            return "ERROR " + json.dumps(data["error"], ensure_ascii=False)[:200]
        content = data["choices"][0]["message"].get("content")
        return "OK content=%r" % (content if content else "")
    except urllib.error.HTTPError as e:
        return "HTTP %s %s" % (e.code, e.read().decode("utf-8", "replace")[:200])
    except Exception as e:
        return "EXC %s: %s" % (type(e).__name__, e)


if __name__ == "__main__":
    key = load_key()
    if not key:
        print("no key found in settings.json env")
        sys.exit(1)
    targets = [
        ("https://api.minimax.io/v1", "MiniMax-M3.1-Flash"),
        ("https://api.minimaxi.com/v1", "MiniMax-M3.1-Flash"),
    ]
    for base, model in targets:
        print(base, "->", probe(base, model, key))
