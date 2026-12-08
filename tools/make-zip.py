#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""打包脚本：把可运行的 jar + 样例 + 文档打成 zip，方便发给别人。

    python tools/make-zip.py
    # 或指定版本号
    python tools/make-zip.py 1.0.0
"""

import os
import shutil
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
VERSION = sys.argv[1] if len(sys.argv) > 1 else "1.0.0"
JAR = os.path.join(ROOT, "target", "xfan-pdf-demo-%s.jar" % VERSION)
OUT = os.path.join(ROOT, "xfan-pdf-v%s.zip" % VERSION)

INCLUDES = ["README.md", "docs", "samples", "tools"]
EXCLUDES = {".git", "target", "__pycache__"}


def add(zf, path, arcname):
    if os.path.isdir(path):
        for name in sorted(os.listdir(path)):
            if name in EXCLUDES:
                continue
            add(zf, os.path.join(path, name), os.path.join(arcname, name))
    elif os.path.isfile(path):
        zf.write(path, arcname)


def main():
    if not os.path.isfile(JAR):
        print("找不到 jar: %s" % JAR)
        print("先跑 mvn clean package -DskipTests")
        sys.exit(1)

    if os.path.exists(OUT):
        os.remove(OUT)

    with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED) as zf:
        zf.write(JAR, os.path.basename(JAR))
        for item in INCLUDES:
            path = os.path.join(ROOT, item)
            if os.path.exists(path):
                add(zf, path, item)

    size = os.path.getsize(OUT) / 1024.0 / 1024.0
    print("已生成 %s (%.1f MB)" % (os.path.basename(OUT), size))


if __name__ == "__main__":
    main()
