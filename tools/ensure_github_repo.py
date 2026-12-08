# -*- coding: utf-8 -*-
"""确保 GitHub 上有 xfan-pdf 仓库。

用本机 git credential manager 里已存的 GitHub 凭据调 API，
**凭据绝不打印**。
"""
import json
import subprocess
import sys
import urllib.error
import urllib.request

REPO = "xfan-pdf"
OWNER = "areyoucreazy"


def get_credential():
    out = subprocess.run(
        ["git", "credential", "fill"],
        input="protocol=https\nhost=github.com\n\n",
        capture_output=True, text=True, encoding="utf-8")
    creds = {}
    for line in out.stdout.splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            creds[k] = v
    return creds.get("username"), creds.get("password")


def api(method, url, token, payload=None):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("Authorization", "Bearer " + token)
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    if data:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8", "replace") or "{}")
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode("utf-8", "replace") or "{}")


def main():
    user, token = get_credential()
    if not token:
        print("NO_CREDENTIAL")
        return 1
    print("user=%s token_present=%s" % (user, bool(token)))

    status, body = api("GET", "https://api.github.com/user", token)
    print("GET /user ->", status, body.get("login", body.get("message")))

    status, body = api("GET", "https://api.github.com/repos/%s/%s" % (OWNER, REPO), token)
    print("GET repo ->", status, body.get("full_name", body.get("message")))
    if status == 200:
        print("ALREADY_EXISTS")
        return 0

    status, body = api("POST", "https://api.github.com/user/repos", token, {
        "name": REPO,
        "description": "Spring Boot 3 + PDFBox 3 智能 PDF 识别：按页判定原生文本/扫描/混合，扫描页走 OCR + 大模型后处理",
        "private": False,
        "auto_init": False,
    })
    print("POST create ->", status, body.get("full_name", body.get("message")))
    return 0 if status == 201 else 1


if __name__ == "__main__":
    sys.exit(main())
