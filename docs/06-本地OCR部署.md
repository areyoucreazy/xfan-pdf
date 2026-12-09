# 06 · 本地 OCR 部署指南

> 用 RapidOCR(PP-OCRv3) 在自己机器上跑真识别 —— **不注册任何账号、离线可用、不花钱**。
> 契约跟云端 OCR 完全一样，xfan-pdf 的 Java 侧一行都不用改。

---

## 一、一分钟跑起来

```bash
cd D:/workspace-self/demo-ai/xfan-pdf

# 装依赖（一次性，278 MB，装在 D 盘不占 C 盘）
export PIP_CACHE_DIR=D:/pipcache
pip install --target .ocr-libs rapidocr_onnxruntime

# 起 OCR 服务（9000）
PYTHONPATH=.ocr-libs python tools/rapid_ocr_server.py

# 另开一个窗口，起应用
export OCR_PRIVATE_URL=http://127.0.0.1:9000/api/recognize
export MINIMAX_API_KEY=sk-cp-xxx          # 字段核验要用
"/d/Program Files/Java/jdk-17.0.20.1+1/bin/java" -jar target/xfan-pdf-demo-1.0.0.jar
```

打开 **http://localhost:8082/api/**。

嫌麻烦就用一键脚本：

```bash
./start.sh                 # 本地 OCR + 大模型核验
./start.sh --mock          # 假 OCR，只验证链路，秒回
./start.sh --no-ocr        # 不起 OCR
./start.sh --port 8090     # 换端口
```

---

## 二、它是怎么工作的

```
Java 应用                          Python 服务
┌──────────────┐                 ┌────────────────────┐
│ 渲染 PDF 页   │                 │                    │
│ → PNG (300DPI)│                 │                    │
│     ↓        │  POST /api/     │  base64 解码        │
│  Base64 编码  │────recognize───→│  → PNG 解码         │
│     ↓        │                 │  → RapidOCR 推理    │
│  收到 JSON    │←────────────────│  → {"text","lines"} │
└──────────────┘                 └────────────────────┘
```

**契约跟 `mock_ocr_server.py` 完全一样**，所以切换 OCR 供应商只是换个地址：

```
POST {ocr.private.url}
Content-Type: application/json
{"imageBase64": "<base64>", "format": "png"}

→ {"text": "识别出的全文",
   "lines": [{"text":"第一行","x":10,"y":20,"width":300,"height":40}]}
```

字段名有容错 —— `text` / `fullText` / `content` 都认，`lines` 可以没有。

---

## 三、实测数据

本机 i5-13500H（12 核 16 线程）/ 16 GB 内存 / 无独显 / 纯 CPU 推理：

| 项 | 数字 |
|---|---|
| 安装体积 | **278 MB**（opencv 127 + onnxruntime 54 + numpy 55 + 模型 14） |
| 模型加载 | 0.27 秒 |
| 单页识别（3999×2250 @300DPI） | **11 ~ 19 秒** |
| 常驻内存 | 约 110 MB |
| 35 页文档端到端 | **200 ~ 285 秒**（15 个 OCR 页 + 20 页抽文字） |
| 识别质量 | 那份 35 页 PPT 的扫描页：78 行 1130 字，内容正确，坐标准确 |

### DPI 对耗时的影响

实测同一页：

| DPI | 耗时 | PNG 大小 | 识别字数 |
|---|---|---|---|
| 100 | 11.2 秒 | 240 KB | 1141 |
| 150 | 13.3 秒 | 491 KB | 1144 |
| 200 | 16.0 秒 | 837 KB | 1140 |
| 300 | 19.0 秒 | 1283 KB | 1130 |

**降 DPI 只快 30%，字数几乎不变** —— 因为耗时主要花在逐行识别（每行一次 rec 模型），
不是分辨率。所以：

- 一般文档：**用默认 300 DPI**，质量优先；
- 赶时间 / 机器吃力：**页面上把「DPI」覆盖成 150**，快 30% 且几乎不损质量；
- 扫描件字迹发虚：**DPI 调 400**（但更慢）。

---

## 四、坑（都踩过了）

### 坑 1：机器内存紧张会让 OCR 慢 5 倍

**现象**：同一张图，机器空闲时 3.5 秒，忙的时候 19 秒。
CPU 使用率却只有 14% —— **不是 CPU 竞争**。

**原因**：Windows 的**提交内存**接近上限时，会疯狂换页（page file）。
onnxruntime 推理要开几百 MB 激活值内存，一换页就是磁盘 IO，慢 5 倍。

实测这台机器：**提交 33.67 GB / 上限 36.22 GB（93%）**，其中剪映占 3.45 GB。

**怎么办**：
1. 跑之前关掉占内存的应用（剪映、Chrome、IDE）；
2. 降 DPI（减少推理时的内存占用）；
3. `start.sh` 启动时会做内存体检并给出提示。

### 坑 2：pip 在 venv 里装这个包会卡住

**现象**：`python -m venv .ocr-venv` 然后在里面 `pip install rapidocr_onnxruntime`，
跑了 40 多分钟只下了 45 MB 缓存，一直不动。

**原因**：venv 里要重装 numpy / opencv / onnxruntime 全套，
加上 pip 缓存默认写在 C 盘（只剩 6 GB），C 盘吃紧时 pip 反复重试。

**怎么办**：用 `--target` 直接装到项目目录，几分钟就完：

```bash
export PIP_CACHE_DIR=D:/pipcache
pip install --target .ocr-libs rapidocr_onnxruntime
```

用的时候 `PYTHONPATH=.ocr-libs` 指过去。
`.ocr-libs/` 和 `.ocr-venv/` 都要 gitignore（已加）。

### 坑 3：`python3` 可能是个假命令

**现象**：脚本里 `python3` 明明存在，跑起来却什么都没发生，日志是空的。

**原因**：Windows 上 `python3` 常命中 Microsoft Store 的**应用执行别名** ——
那是个 stub，不是真的 Python。执行不报错，也不干活。

**怎么办**：用 `python -c "import sys"` 验一下能不能真跑再采纳。
`start.sh` 已经这么做了。

### 坑 4：HTTP/1.1 keep-alive 导致日志刷 10053

**现象**：服务日志刷满 `ConnectionAbortedError: [WinError 10053]`。

**原因**：设了 `protocol_version = "HTTP/1.1"` 开 keep-alive，
但客户端（Java 侧）超时后会直接断开，服务端往半开连接写就抛异常。

**怎么办**：用默认的 HTTP/1.0，显式带 `Connection: close`，
捕获断连异常当成「客户端超时」的正常情况。

### 坑 5：OCR 超时不够会误触发熔断

**现象**：15 页只识别了 11 页，剩下 4 页全是「已跳过：OCR 服务不可用」。

**原因**：`ocr.private.timeout-seconds` 默认 30 秒。
本地 OCR 单页要 13~19 秒，机器吃紧时能到 30 秒以上，
**排队时间也算进超时**（服务端把推理串行化了，一次处理一张）。

**怎么办**：超时调大。

```bash
export OCR_PRIVATE_TIMEOUT=90
```

默认值已从 30 改成 60，云端 OCR 用 60 完全够。

### 坑 6：总时间预算不够，尾部几页被砍掉

**现象**：文档最后几页显示「已跳过：超过总时间预算（300 秒）」。

**原因**：本地 OCR 慢，15 页 × 19 秒 = 285 秒，撞上 300 秒的预算。

**怎么办**：默认预算已从 300 提到 **600 秒**。
用云端 OCR 可以调回小值：

```bash
export PDF_TOTAL_TIMEOUT=180
```

---

## 五、和云端 OCR 怎么选

| | 本地 RapidOCR | 百度云端高精度版 |
|---|---|---|
| 费用 | 0 | 免费 1000 次/月，之后 0.03 元/次 |
| 注册 | 不用 | 要实名认证 |
| 网络 | 不用，离线可用 | 必须联网 |
| 速度 | 13~19 秒/页（纯 CPU） | 1~3 秒/页 |
| 精度 | 印刷体够用，模糊件/生僻字弱 | 2w+ 字库，模糊倾斜更稳 |
| 隐私 | 图片不出本机 | 图片传出去 |
| 适合 | 演示、内网、量大不想花钱 | 生产、量大、要求精度 |

**建议**：演示和内部先用本地，量大了或者对精度有要求再切云端。
切换只改环境变量，代码不动：

```bash
# 切云端
export OCR_TYPE=cloud
export BAIDU_OCR_API_KEY=...
export BAIDU_OCR_SECRET_KEY=...
```

---

## 六、常见问题

**Q: 页面显示「OCR 服务不可达（连接被拒绝）」**
OCR 服务没起。检查 `target/ocr.log`，看端口 9000 有没有监听：
`netstat -ano | grep ':9000 '`

**Q: 页面显示「OCR 服务不可达（响应超时）」**
本地 OCR 单页 13~19 秒，`OCR_PRIVATE_TIMEOUT` 要 ≥ 60。
机器特别慢的话调到 90。

**Q: 扫描页全是「已跳过」**
两种可能：OCR 服务没起（看上面第一条），或者总预算不够（`PDF_TOTAL_TIMEOUT` 调大）。

**Q: 识别结果很慢**
先看内存：`start.sh` 启动时会提示。关掉剪映之类的大内存应用能快好几倍。

**Q: 识别出来的字有错**
本地 PP-OCRv3 对模糊件、生僻字弱一些。
两个办法：提高 DPI（页面上覆盖成 400），或者开「大模型后处理」让它纠错。

**Q: 能同时处理多页吗？**
服务端把推理串行化了（一次一张）。并发只会互相抢 CPU 反而更慢，
而且排队时间算进客户端超时。OCR 页是顺序处理的，整体速度一样。
