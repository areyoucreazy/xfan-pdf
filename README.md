# xfan-pdf

> PDF 智能识别服务 —— 按页判定「原生文本 / 扫描图片 / 混合版式」，不同类型走最优链路。

原生文本页用 PDFBox 直接抽文字层（准确率 100%、零算力）；扫描页渲染成图后走 OCR，
再按需用大模型做纠错与版式还原。OCR 与大模型都是策略模式，换厂商不改主流程。

方案出处：仓库根目录的 `pdf-design.md`。

## 技术栈

| 组件 | 版本 | 说明 |
|---|---|---|
| Spring Boot | 3.2.5 | 与 xfan-rag / xfan-agent 同款 |
| JDK | 17 | |
| Apache PDFBox | 3.0.3 | 加载解密、抽文字层、页面渲染 |
| OCR | 私有化 HTTP / 百度智能云 | 策略模式，`ocr.type` 切换 |
| 大模型 | MiniMax（OpenAI 兼容协议） | 换 DeepSeek / 千问只改 base-url |

除 PDFBox 外没有别的三方依赖，OCR 和大模型都走 HTTP。

## 快速开始

```bash
cd xfan-pdf
mvn clean package -DskipTests

# 生成演示样例 PDF（文本页 / 扫描件 / 混合页 / 加密页）
mvn dependency:build-classpath -Dmdep.outputFile=target/cp.txt
"$JAVA_HOME/bin/java" -cp "$(cat target/cp.txt)" tools/SamplePdfGenerator.java samples

# 启动
"$JAVA_HOME/bin/java" -jar target/xfan-pdf-demo-1.0.0.jar
```

> `tools/SamplePdfGenerator.java` 用的是 JDK 11+ 的单文件源码启动模式，
> 本机 PATH 上的 `java` 是 JDK 8，要用 `$JAVA_HOME/bin/java`（JDK 17）。

服务端口 `8082`，context-path `/api`。

### 一键启动（推荐）

```bash
./start.sh                 # 本地 OCR + 大模型核验（自动装依赖、自动体检内存）
./start.sh --mock          # 假 OCR，只验证链路，秒回
./start.sh --no-ocr        # 不起 OCR（只有原生文本页能识别）
./start.sh --port 8090     # 换端口
```

脚本会自动：找 JDK 17 → 装本地 OCR 依赖（没有的话）→ 起 OCR 服务 → 起应用 → 体检内存。

### 接 OCR（扫描页要 OCR 才出文字）

三选一：

| 方案 | 步骤 | 说明 |
|---|---|---|
| **本地 RapidOCR** | `pip install --target .ocr-libs rapidocr_onnxruntime`<br>`PYTHONPATH=.ocr-libs python tools/rapid_ocr_server.py` | **不用注册、离线、免费**。278 MB，单页 13~19 秒 |
| 百度云端 | `export OCR_TYPE=cloud`<br>`export BAIDU_OCR_API_KEY=... BAIDU_OCR_SECRET_KEY=...` | 免费 1000 次/月，单页 1~3 秒，精度更高 |
| 内网私有化 | `export OCR_PRIVATE_URL=http://内网地址/api/recognize` | 生产用，契约见下 |

本地 OCR 的完整说明（性能数据、六个坑、怎么调优）见 **`docs/06-本地OCR部署.md`**。

### 接大模型（字段核验要用）

```bash
export MINIMAX_API_KEY=sk-cp-xxx
```

> ⚠️ `llm.base-url` 默认是 `https://api.minimaxi.com/v1`。
> `api.minimax.io`（少个 i）会返回 401「invalid api key」—— 实际是域名错了。

没配也能跑，只是字段核验会退化成「全文查找比对」（不依赖大模型）。

### 测试页面

启动后直接打开 **http://localhost:8082/api/** —— 有一个零依赖的单文件测试台：

- 上传文件或填服务器路径都能提交
- 密码、`enableLlm`、三个阈值都能在页面上改，阈值改动会当场反映到结果的「阈值」提示里
- **实时进度**：识别过程中显示「第 8/35 页 · OCR 识别中」和百分比进度条
- **字段核验**：填几个预期值（比如公司名称），识别完告诉你文档里的实际值是什么、对不对得上、在第几页
- 结果按页展开：页面类型徽章（原生文本页 / 扫描图片页 / 混合版式页）、OCR 与大模型标记、失败原因
- 统计条显示总页数 / 三类页数 / OCR 页数 / 大模型页数 / 耗时
- 一键复制全文、下载 txt
- 内置四个样例按钮，点一下就填进路径框

页面是 `src/main/resources/static/index.html`，Spring Boot 直接发，不需要 npm、不需要构建。

## 接口

| 接口 | 方法 | 说明 |
|---|---|---|
| `/api/pdf/recognize` | POST | 全量识别，返回逐页结构化结果 |
| `/api/pdf/recognize/stream` | POST | 同上，但用 SSE 实时推进度，**页面走的是这个** |
| `/api/pdf/fulltext` | POST | 全文提取，只返回拼接后的纯文本 |

两个接口都用 `multipart/form-data`：

| 参数 | 必填 | 说明 |
|---|---|---|
| `file` | 二选一 | 上传的 PDF 文件 |
| `filePath` | 二选一 | 服务器本地路径 |
| `password` | 否 | 加密 PDF 的密码 |
| `enableLlm` | 否 | 是否开启大模型后处理，默认 false |
| `minChars` | 否 | 覆盖有效字符数阈值 |
| `imageRatioThreshold` | 否 | 覆盖图像占比阈值 |
| `renderDpi` | 否 | 覆盖渲染 DPI |
| `matchFields` | 否 | 待核验字段，JSON 字符串 |

```bash
curl -X POST http://localhost:8082/api/pdf/recognize \
     -F "file=@samples/01-text.pdf"

curl -X POST http://localhost:8082/api/pdf/recognize \
     -F "file=@samples/04-encrypted.pdf" -F "password=demo123"

# 带字段核验
curl -X POST http://localhost:8082/api/pdf/recognize \
     -F "file=@samples/01-text.pdf" \
     -F 'matchFields=[{"name":"公司名称","expected":"北京星尘科技有限公司"}]'
```

## 字段核验

除了把文字读出来，还能核对「文档里的这个字段，跟我预期的是不是同一个」。

```json
{
  "matchPassed": false,
  "matchResults": [
    {
      "field": "作者单位",
      "expected": "清华大学",
      "actual": "中央民族大学 新闻与传播学院",
      "matched": false,
      "mode": "LLM",
      "pageNumber": 1,
      "confidence": 0.96,
      "reason": "第 1 页抽到的值是「中央民族大学 新闻与传播学院」，与预期的「清华大学」不一致（置信度 0.96）"
    }
  ]
}
```

**关键在 `actual` 和 `pageNumber`** —— 只说「不匹配」没用，
得告诉你文档里到底是什么、在第几页。

判定走三条路径，能用好的用好的：

| 路径 | 说明 |
|---|---|
| 大模型抽取比对 | 把全文一次丢给模型抽字段（1 次调用），能处理「简称 vs 全称」 |
| 全文查找比对 | 归一化后在原文里找，不依赖大模型 |
| 未核验 | 都没找到 |

比对前会做归一化：去掉所有空白（含 OCR 的字间空格）、全角转半角。
所以 `北 京 星 尘` 和 `北京星尘` 算同一个；
但**差一个字不算**（「星尘科技」和「星尘信息科技」是两个主体，宁严勿松）。

详细设计见 `docs/04-落地方案.md` §4。

返回：

```json
{
  "ok": true,
  "message": "ok",
  "data": {
    "fileName": "01-text.pdf",
    "totalPages": 2,
    "textBasedPages": 2,
    "imageBasedPages": 0,
    "mixedPages": 0,
    "ocrPages": 0,
    "llmPages": 0,
    "elapsedMs": 96,
    "pages": [
      {
        "pageNum": 1,
        "pageType": "TEXT_BASED",
        "pageTypeDesc": "原生文本页",
        "content": "Chapter 1 - Native text page ...",
        "ocrUsed": false,
        "llmEnhanced": false
      }
    ],
    "fullText": "..."
  }
}
```

## 页面类型怎么判的

双维度组合判定，**按页**做，不整本一刀切：

| 维度 | 怎么算 | 阈值 |
|---|---|---|
| 有效文本量 | 抽文字层，剔除空白与控制字符后数长度 | 默认 30 |
| 图像占比 | 页面上最大单张图片占页面面积的比例 | 默认 0.8 |

- 文本充足 + 无整页大图 → `TEXT_BASED`，直接抽文字层
- 文本极少 + 有整页大图 → `IMAGE_BASED`，走 OCR
- 其余 → `MIXED`，默认也走 OCR，保证内容不丢失

图像占比不是拿图片像素除页面尺寸（像素和点差一个 DPI 假设，算不准），
而是解析页面内容流，跟踪每张图绘制时的变换矩阵，算它实际铺了页面多少面积。
实现见 `util/ImageAreaScanner.java`。

## 配置

关键配置在 `application.yml`，密钥一律从环境变量读，不进仓库：

```yaml
pdf:
  recognition:
    min-chars: 30               # 票据/表单调小到 15~20，书籍/论文调大到 50
    image-ratio-threshold: 0.8
    render-dpi: 300             # 模糊件调 400
    mode: auto                  # auto / text-first / ocr-first
    total-timeout-seconds: 300  # 单次识别的总时间预算，0 = 不限

ocr:
  type: private                 # private 私有化（生产）/ cloud 百度云端（Demo）
  private:
    url: http://localhost:9000/api/recognize
    timeout-seconds: 30         # 单次 OCR 调用超时
  baidu:
    api-key: ${BAIDU_OCR_API_KEY:}
    secret-key: ${BAIDU_OCR_SECRET_KEY:}

llm:
  enabled: true                 # 总开关，false = 彻底不调大模型
  api-key: ${MINIMAX_API_KEY:}
  base-url: ${MINIMAX_BASE_URL:https://api.minimaxi.com/v1}
  chat-model: ${MINIMAX_MODEL:MiniMax-M3.1-Flash}
  reasoning-effort: low         # 不压低的话正文会被推理吃光
```

完整清单见 `docs/02-接口说明.md` 第七节。

环境变量：

| 变量 | 用途 |
|---|---|
| `OCR_TYPE` | `private` / `cloud` |
| `OCR_PRIVATE_URL` | 私有化 OCR 服务地址 |
| `BAIDU_OCR_API_KEY` / `BAIDU_OCR_SECRET_KEY` | 百度云端 OCR |
| `MINIMAX_API_KEY` / `MINIMAX_BASE_URL` / `MINIMAX_MODEL` | 大模型 |
| `LLM_ENABLED` | 大模型总开关 |

> **`ocr.private.url` 这个名字不是随便写的** —— Spring 的绑定名来自 JavaBean 属性名，
> 字段叫 `privateConfig` 的话绑定名就成了 `private-config`，配置项会**静默失效**。
> 改属性名时记得连配置一起改，见 `docs/03-踩坑清单.md` 第 14 条。

### 接一个自己的私有化 OCR 服务

约定一个极简契约（字段名有容错，`text`/`fullText`/`content` 都认）：

```
POST {ocr.private.url}
{"imageBase64": "<base64>", "format": "png"}

→ {"text": "识别出的全文", "lines": [{"text": "第一行", "x": 10, "y": 20, "width": 300, "height": 40}]}
```

没有真实 OCR 服务时，可以用 `tools/mock_ocr_server.py` 起一个假的服务，
先把链路跑通（它只回固定文本，验证流程用，不能当真识别）。

## 目录结构

```
xfan-pdf/
├── pom.xml
├── start.sh             一键启动（起本地 OCR + 应用 + 体检内存）
├── src/main/java/com/xfan/pdf/
│   ├── XfanPdfApplication.java
│   ├── controller/     PdfController、ApiExceptionHandler
│   ├── service/        PdfRecognitionService（编排）、MatchService（核验）、SseProgressListener
│   │   ├── ocr/        OcrService + 私有化 / 百度两个实现
│   │   └── llm/        LlmService + MiniMax 实现、FieldExtractService（字段抽取）
│   ├── common/         BoundedCall（业务层超时）、RemoteFailureClassifier、OcrException
│   ├── util/           PdfLoader、PdfTypeDetector、ImageAreaScanner、PdfTextExtractor、PdfImageRenderer、TextNormalizer
│   ├── config/         配置项
│   ├── dto/            请求响应模型、ProgressEvent（SSE 事件）、MatchField/MatchResult
│   └── model/          PdfPageType、RecognizeMode
├── src/test/java/      42 个用例，PDF 全部在内存里现造
├── src/main/resources/static/index.html   测试页面（零依赖，Spring Boot 直接发）
├── tools/
│   ├── SamplePdfGenerator.java     生成演示样例
│   ├── mock_ocr_server.py          假 OCR（只验证链路）
│   ├── rapid_ocr_server.py         本地真 OCR（RapidOCR）
│   ├── smoke_recognize.py          识别冒烟测试
│   ├── smoke_match.py              核验冒烟测试
│   ├── llm_probe.py / llm_smoke.py 大模型连通性 / 全链路
│   └── make-zip.py                 打包发给别人
├── docs/
│   ├── 01-架构与实现说明.md        每个设计决定是怎么来的
│   ├── 02-接口说明.md              接口契约
│   ├── 03-踩坑清单.md              18 个坑（现象 → 原因 → 怎么办）
│   ├── 04-落地方案.md              架构说明（本次新增）
│   ├── 05-产品使用说明.md          产品说明（本次新增）
│   └── 06-本地OCR部署.md           本地 OCR 部署（本次新增）
└── samples/            演示用样例 PDF
```

## 测试

```bash
mvn test
```

24 个用例，不依赖外部服务：文字页/扫描页/混合页判定、图像占比计算、
加密 PDF 解密、编排逻辑（跳过 OCR、OCR 失败降级、大模型失败降级、
连接级失败熔断）、配置绑定、**写阻塞超时打断**（真实复现 socket 黑洞）。

### 冒烟测试（需要真服务）

```bash
python tools/mock_ocr_server.py 9000       # 假 OCR 服务
python tools/smoke_recognize.py 8090 path  # 打 SSE 端点，打印统计
```

`tools/llm_probe.py` 探大模型连通性，`tools/llm_smoke.py` 跑一遍带大模型的完整识别
（key 只从 `~/.claude/settings.json` 的 env 里读进环境变量，不落盘、不打印）。
