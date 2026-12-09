#!/usr/bin/env bash
# xfan-pdf 一键启动脚本
#
#     ./start.sh              # 本地 OCR + 大模型核验（推荐）
#     ./start.sh --mock       # 用假 OCR（只验证链路，秒回）
#     ./start.sh --no-ocr     # 不起 OCR，只有原生文本页能识别
#     ./start.sh --port 8090  # 换端口
#
# 依赖：
#   - JDK 17（脚本会自动找，找不到就报错退出）
#   - Python 3（起本地 OCR 服务用）
#
# 大模型 Key 从环境变量读（MINIMAX_API_KEY 或 DEEPSEEK_API_KEY）。
# 没配也能跑，只是字段核验会退化成「全文查找比对」。

set -euo pipefail

cd "$(dirname "$0")"

# ── 参数 ────────────────────────────────────────────────────────────
PORT=8082
USE_MOCK=0
START_OCR=1

while [ $# -gt 0 ]; do
  case "$1" in
    --mock)    USE_MOCK=1 ;;
    --no-ocr)  START_OCR=0 ;;
    --port)    PORT="$2"; shift ;;
    -h|--help) sed -n '2,12p' "$0"; exit 0 ;;
    *) echo "未知参数: $1（用 --help 看用法）"; exit 1 ;;
  esac
  shift
done

# ── 找 JDK 17 ──────────────────────────────────────────────────────
# 坑：本机 PATH 上的 java 是 JDK 8，跑不了 Spring Boot 3，必须用 17
find_java() {
  if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    if "$JAVA_HOME/bin/java" -version 2>&1 | grep -q 'version "1[7-9]\|version "[2-9]'; then
      echo "$JAVA_HOME/bin/java"; return
    fi
  fi
  for candidate in \
    "/d/Program Files/Java/jdk-17.0.20.1+1/bin/java" \
    "/c/Program Files/Java/jdk-17/bin/java" \
    "/usr/lib/jvm/java-17-openjdk/bin/java" \
    "$(command -v java 2>/dev/null || true)"
  do
    if [ -x "$candidate" ] && "$candidate" -version 2>&1 | grep -q 'version "1[7-9]\|version "[2-9]'; then
      echo "$candidate"; return
    fi
  done
  echo ""
}

JAVA_BIN="$(find_java)"
if [ -z "$JAVA_BIN" ]; then
  echo "✗ 找不到 JDK 17。"
  echo "  本机 PATH 上的 java 是 JDK 8，跑不了 Spring Boot 3。"
  echo "  装一个 JDK 17，然后设 JAVA_HOME 指向它，或者改脚本里的候选路径。"
  exit 1
fi

PYTHON_BIN=""
# 坑：Windows 上 `python3` 常命中 Microsoft Store 的「应用执行别名」——
# 那是个 stub，不是真的 Python，跑起来没反应也不报错。
# 所以要先用 `-c "import sys"` 验一下能不能真跑，再采纳。
for p in "/d/Program Files/python3/python.exe" python3 python; do
  if command -v "$p" >/dev/null 2>&1 && "$p" -c "import sys" >/dev/null 2>&1; then
    PYTHON_BIN="$p"; break
  fi
done
if [ -z "$PYTHON_BIN" ]; then
  echo "✗ 找不到可用的 Python 3（起本地 OCR 服务需要）。"
  echo "  装 Python 3，或者用 ./start.sh --mock 起假 OCR 服务。"
  exit 1
fi

echo "═══════════════════════════════════════════════"
echo " xfan-pdf 启动"
echo "═══════════════════════════════════════════════"
echo " JDK    : $JAVA_BIN"
echo " 端口   : $PORT"
echo " OCR    : $([ $START_OCR -eq 0 ] && echo '不启动（只有原生文本页能识别）' || ([ $USE_MOCK -eq 1 ] && echo 'mock（假数据，只验证链路）' || echo '本地 RapidOCR（真识别）'))"

# ── 准备 jar ────────────────────────────────────────────────────────
JAR="target/xfan-pdf-demo-1.0.0.jar"
if [ ! -f "$JAR" ]; then
  echo ""
  echo "▸ 没找到 jar，开始打包…"
  if command -v mvn >/dev/null 2>&1; then
    JAVA_HOME="$(dirname "$(dirname "$JAVA_BIN")")" mvn -o clean package -DskipTests
  else
    echo "✗ 没装 maven，且 target/ 里没有 jar。请先跑 mvn clean package -DskipTests"
    exit 1
  fi
fi

# ── 起 OCR 服务 ─────────────────────────────────────────────────────
OCR_PID=""
cleanup() {
  echo ""
  echo "▸ 停止服务…"
  [ -n "$OCR_PID" ] && kill "$OCR_PID" 2>/dev/null || true
  [ -n "$APP_PID" ] && kill "$APP_PID" 2>/dev/null || true
  wait 2>/dev/null || true
  echo "✓ 已停止"
}
trap cleanup EXIT INT TERM

if [ $START_OCR -eq 1 ]; then
  echo ""
  if [ $USE_MOCK -eq 1 ]; then
    echo "▸ 启动 mock OCR 服务（9000）…"
    "$PYTHON_BIN" tools/mock_ocr_server.py 9000 > target/ocr.log 2>&1 &
    OCR_PID=$!
  else
    if [ ! -d ".ocr-libs" ]; then
      echo "▸ 没装本地 OCR 依赖，开始安装（约 278 MB，需要几分钟）…"
      echo "  装到 .ocr-libs/（D 盘，不污染系统 Python）"
      export PIP_CACHE_DIR="${PIP_CACHE_DIR:-D:/pipcache}"
      "$PYTHON_BIN" -m pip install --target .ocr-libs rapidocr_onnxruntime
    fi
    echo "▸ 启动本地 RapidOCR 服务（9000）…"
    # PYTHONUNBUFFERED=1：不缓冲 stdout，日志能实时看到，
    # 不然进程跑着的时候日志一直是空的，排查时抓瞎。
    # PYTHONIOENCODING=utf-8：Windows 重定向 stdout 默认用 GBK，
    # 日志存下来是乱码，grep 中文根本匹配不上。
    PYTHONUNBUFFERED=1 PYTHONIOENCODING=utf-8 PYTHONPATH=".ocr-libs" \
      "$PYTHON_BIN" tools/rapid_ocr_server.py 9000 > target/ocr.log 2>&1 &
    OCR_PID=$!
  fi

  # 等 OCR 端口就绪
  for i in $(seq 1 60); do
    if (echo > /dev/tcp/127.0.0.1/9000) >/dev/null 2>&1; then
      echo "  ✓ OCR 服务已就绪"
      break
    fi
    # 进程死了就别等了 —— 干等 60 秒然后报「未就绪」纯属浪费
    if ! kill -0 "$OCR_PID" 2>/dev/null; then
      echo "✗ OCR 服务启动失败，日志末尾："
      tail -20 target/ocr.log
      exit 1
    fi
    sleep 1
    [ "$i" = "60" ] && echo "  ⚠ OCR 服务 60 秒还没起来，看 target/ocr.log"
  done
  export OCR_PRIVATE_URL="http://127.0.0.1:9000/api/recognize"
  # 本地 OCR 单页 3.5~4 秒，机器忙时更慢 —— 超时给够，别误触发熔断
  export OCR_PRIVATE_TIMEOUT="${OCR_PRIVATE_TIMEOUT:-90}"
fi

# ── 起应用 ──────────────────────────────────────────────────────────
echo ""
echo "▸ 启动 xfan-pdf（$PORT）…"
"$JAVA_BIN" -jar "$JAR" --server.port="$PORT" > target/app.log 2>&1 &
APP_PID=$!

for i in $(seq 1 60); do
  if (echo > /dev/tcp/127.0.0.1/$PORT) >/dev/null 2>&1; then
    echo "  ✓ 已就绪"
    break
  fi
  if ! kill -0 "$APP_PID" 2>/dev/null; then
    echo "✗ 应用启动失败，日志末尾："
    tail -20 target/app.log
    exit 1
  fi
  sleep 1
done

echo ""
echo "═══════════════════════════════════════════════"
echo " 打开   http://localhost:$PORT/api/"
echo " 日志   target/app.log（应用） target/ocr.log（OCR）"
echo " 停止   Ctrl+C"
echo "═══════════════════════════════════════════════"

if [ -n "${MINIMAX_API_KEY:-}" ] || [ -n "${DEEPSEEK_API_KEY:-}" ]; then
  echo " ✓ 大模型 Key 已配置，字段核验走「模型抽取比对」"
else
  echo " ⚠ 没配大模型 Key，字段核验会退化成「全文查找比对」"
  echo "   export MINIMAX_API_KEY=sk-cp-xxx"
fi

# ── 环境体检 ────────────────────────────────────────────────────────
# 本地 OCR 吃内存吃 CPU。机器内存紧张时（提交内存接近上限 → 疯狂换页）
# 推理会慢 5 倍以上，35 页文档直接撞总预算。
# 这里提前看一眼，省得跑一半才发现。
if [ $START_OCR -eq 1 ] && [ $USE_MOCK -eq 0 ]; then
  echo ""
  MEM_INFO=$(powershell -NoProfile -Command "
    \$os = Get-CimInstance Win32_OperatingSystem
    \$free = [math]::Round(\$os.FreePhysicalMemory/1KB)
    \$commit = [math]::Round((Get-Counter '\Memory\Committed Bytes').CounterSamples[0].CookedValue/1GB,1)
    \$limit = [math]::Round((Get-Counter '\Memory\Commit Limit').CounterSamples[0].CookedValue/1GB,1)
    Write-Output \"\$free \$commit \$limit\"" 2>/dev/null || echo "")
  if [ -n "$MEM_INFO" ]; then
    FREE=$(echo "$MEM_INFO" | awk '{print $1}')
    COMMIT=$(echo "$MEM_INFO" | awk '{print $2}')
    LIMIT=$(echo "$MEM_INFO" | awk '{print $3}')
    PCT=$(echo "$COMMIT $LIMIT" | awk '{if ($2>0) printf "%d", $1/$2*100; else print 0}')
    echo " 内存可用 ${FREE} MB，提交量 ${COMMIT}/${LIMIT} GB（${PCT}%）"
    if [ "$FREE" -lt 1500 ] || [ "$PCT" -gt 85 ]; then
      echo " ⚠ 内存紧张！本地 OCR 会因换页慢好几倍，文档可能跑不完。"
      echo "   建议：关掉占内存的应用（剪映/Chrome 等），或降 DPI："
      echo "   在页面的「阈值覆盖」里把 DPI 填 150，能快 30%。"
    fi
  fi
fi
echo ""

wait $APP_PID
