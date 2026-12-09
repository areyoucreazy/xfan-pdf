package com.xfan.pdf.service;

import com.xfan.pdf.common.OcrException;
import com.xfan.pdf.common.PdfRecognitionException;
import com.xfan.pdf.config.PdfRecognitionProperties;
import com.xfan.pdf.dto.FullTextResponse;
import com.xfan.pdf.dto.OcrResult;
import com.xfan.pdf.dto.PdfPageResult;
import com.xfan.pdf.dto.RecognizeRequest;
import com.xfan.pdf.dto.RecognizeResponse;
import com.xfan.pdf.model.PdfPageType;
import com.xfan.pdf.model.RecognizeMode;
import com.xfan.pdf.service.llm.LlmService;
import com.xfan.pdf.service.ocr.OcrService;
import com.xfan.pdf.util.PdfImageRenderer;
import com.xfan.pdf.util.PdfLoader;
import com.xfan.pdf.util.PdfTextExtractor;
import com.xfan.pdf.util.PdfTypeDetector;
import org.apache.commons.lang3.StringUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 核心编排服务。
 *
 * <p>对应设计文档 §5.3。职责：加载解密 → 逐页判定类型 → 按类型分发到
 * 文本提取 / OCR 链路 → 可选大模型后处理 → 按页聚合结果。</p>
 *
 * <p>三条设计原则：</p>
 * <ol>
 *   <li><b>单页失败不拖垮整份文档</b>：某一页 OCR 挂了，就把错误写进这一页的 error 字段，
 *       继续处理后面的页；</li>
 *   <li><b>大模型是锦上添花</b>：调用失败或返回空，一律回退到原始 OCR 文本；</li>
 *   <li><b>服务连不上就别再试</b>：OCR 出现连接级失败（服务没起 / 网络不通）时熔断，
 *       剩余页直接跳过 —— 否则每一页都要白等一个超时周期，
 *       35 页的文档能把调用方吊死好几分钟。</li>
 * </ol>
 */
@Service
public class PdfRecognitionService {

    private static final Logger log = LoggerFactory.getLogger(PdfRecognitionService.class);

    private final PdfRecognitionProperties properties;
    private final ObjectProvider<OcrService> ocrServiceProvider;
    private final ObjectProvider<LlmService> llmServiceProvider;
    private final MatchService matchService;

    public PdfRecognitionService(PdfRecognitionProperties properties,
                                 ObjectProvider<OcrService> ocrServiceProvider,
                                 ObjectProvider<LlmService> llmServiceProvider,
                                 MatchService matchService) {
        this.properties = properties;
        this.ocrServiceProvider = ocrServiceProvider;
        this.llmServiceProvider = llmServiceProvider;
        this.matchService = matchService;
    }

    /**
     * 从磁盘文件识别。
     */
    public RecognizeResponse recognizeFile(File file, RecognizeRequest request) throws IOException {
        return recognizeFile(file, request, ProgressListener.noop());
    }

    public RecognizeResponse recognizeFile(File file, RecognizeRequest request,
                                           ProgressListener listener) throws IOException {
        long start = System.currentTimeMillis();
        try (PDDocument document = PdfLoader.loadDecryptedDocument(file.getAbsolutePath(), request.getPassword())) {
            return process(document, file.getName(), request, start, listener);
        }
    }

    /**
     * 从字节流识别（上传文件的场景）。
     */
    public RecognizeResponse recognizeBytes(byte[] bytes, String fileName, RecognizeRequest request) throws IOException {
        return recognizeBytes(bytes, fileName, request, ProgressListener.noop());
    }

    public RecognizeResponse recognizeBytes(byte[] bytes, String fileName, RecognizeRequest request,
                                            ProgressListener listener) throws IOException {
        long start = System.currentTimeMillis();
        try (PDDocument document = PdfLoader.loadDecryptedDocument(bytes, request.getPassword())) {
            return process(document, fileName, request, start, listener);
        }
    }

    /**
     * 只取全文，不返回逐页明细。
     */
    public FullTextResponse extractFullText(File file, RecognizeRequest request) throws IOException {
        long start = System.currentTimeMillis();
        try (PDDocument document = PdfLoader.loadDecryptedDocument(file.getAbsolutePath(), request.getPassword())) {
            RecognizeResponse response = process(document, file.getName(), request, start, ProgressListener.noop());
            return new FullTextResponse(response.getFileName(), response.getTotalPages(),
                    response.getElapsedMs(), response.getFullText());
        }
    }

    private RecognizeResponse process(PDDocument document, String fileName,
                                       RecognizeRequest request, long start,
                                       ProgressListener listener) throws IOException {
        int minChars = request.getMinChars() != null ? request.getMinChars() : properties.getMinChars();
        double ratioThreshold = request.getImageRatioThreshold() != null
                ? request.getImageRatioThreshold() : properties.getImageRatioThreshold();
        int dpi = request.getRenderDpi() != null ? request.getRenderDpi() : properties.getRenderDpi();
        RecognizeMode mode = properties.getMode();
        boolean enableLlm = request.isEnableLlm() || properties.isLlmEnabledByDefault();

        int totalPages = document.getNumberOfPages();
        log.info("[识别] 开始处理 {}，共 {} 页，阈值 字符数>={} 图像占比>={} DPI={} 大模型={}",
                fileName, totalPages, minChars, ratioThreshold, dpi, enableLlm);

        List<PdfPageResult> pages = new ArrayList<>();
        StringBuilder fullText = new StringBuilder();
        int textBased = 0;
        int imageBased = 0;
        int mixed = 0;
        int ocrPages = 0;
        int llmPages = 0;

        // OCR 熔断状态：一旦连不上，后面的页不再尝试 OCR
        String ocrBrokenReason = null;
        int skippedPages = 0;

        // 总时间预算：超了就停，把已识别的内容先交出去
        int totalBudget = properties.getTotalTimeoutSeconds();
        long deadline = totalBudget > 0 ? start + totalBudget * 1000L : Long.MAX_VALUE;
        boolean budgetExceeded = false;

        // 渲染器跟文档绑定，只在真的需要 OCR 时才创建
        PdfImageRenderer renderer = null;

        for (int i = 0; i < totalPages; i++) {
            PdfPageResult pageResult = new PdfPageResult(i + 1, PdfPageType.TEXT_BASED);
            listener.onPage(i + 1, totalPages, null, "判定页面类型");

            PdfPageType pageType = PdfTypeDetector.detectPageType(
                    document, i, minChars, ratioThreshold, mode);
            pageResult.setPageType(pageType);

            switch (pageType) {
                case TEXT_BASED:
                    textBased++;
                    try {
                        pageResult.setContent(PdfTextExtractor.extractPageText(document, i));
                    } catch (IOException e) {
                        pageResult.setError("文本提取失败: " + e.getMessage());
                        log.warn("[识别] 第 {} 页文本提取失败", i + 1, e);
                    }
                    break;
                case IMAGE_BASED:
                case MIXED:
                default:
                    if (pageType == PdfPageType.IMAGE_BASED) {
                        imageBased++;
                    } else {
                        mixed++;
                    }
                    if (ocrBrokenReason != null) {
                        // 熔断中：不浪费时间在注定失败的调用上
                        skippedPages++;
                        pageResult.setError("已跳过：OCR 服务不可用（" + ocrBrokenReason + "）");
                        listener.onPage(i + 1, totalPages, pageType, "已跳过（OCR 不可用）");
                        pages.add(pageResult);
                        continue;
                    }
                    if (budgetExceeded) {
                        // 总预算用尽：这一页不做了，但已识别的内容照常返回
                        skippedPages++;
                        pageResult.setError("已跳过：超过总时间预算（" + totalBudget + " 秒）");
                        listener.onPage(i + 1, totalPages, pageType, "已跳过（超出时间预算）");
                        pages.add(pageResult);
                        continue;
                    }
                    if (renderer == null) {
                        renderer = new PdfImageRenderer(document);
                    }
                    listener.onPage(i + 1, totalPages, pageType, "OCR 识别中");
                    boolean broke = recognizePage(renderer, i, dpi, enableLlm, pageResult);
                    if (broke) {
                        ocrBrokenReason = pageResult.getError();
                        log.warn("[识别] OCR 服务不可达，熔断后续页：{}", ocrBrokenReason);
                        listener.onOcrUnavailable(i + 1, totalPages, ocrBrokenReason);
                    }
                    if (pageResult.isOcrUsed()) {
                        ocrPages++;
                    }
                    if (pageResult.isLlmEnhanced()) {
                        llmPages++;
                    }
                    if (System.currentTimeMillis() > deadline) {
                        budgetExceeded = true;
                        log.warn("[识别] 超过总时间预算 {} 秒，停止后续页处理", totalBudget);
                    }
                    break;
            }

            if (StringUtils.isNotBlank(pageResult.getContent())) {
                if (fullText.length() > 0) {
                    fullText.append("\n\n");
                }
                fullText.append(pageResult.getContent());
            }
            pages.add(pageResult);
            listener.onPage(i + 1, totalPages, pageType, "完成");
        }

        RecognizeResponse response = new RecognizeResponse();
        response.setFileName(fileName);
        response.setTotalPages(totalPages);
        response.setTextBasedPages(textBased);
        response.setImageBasedPages(imageBased);
        response.setMixedPages(mixed);
        response.setOcrPages(ocrPages);
        response.setLlmPages(llmPages);
        response.setPages(pages);
        response.setFullText(fullText.toString());
        response.setMinChars(minChars);
        response.setImageRatioThreshold(ratioThreshold);
        response.setRenderDpi(dpi);
        response.setMode(mode.name());
        response.setOcrUnavailable(ocrBrokenReason != null);
        response.setOcrUnavailableReason(ocrBrokenReason);
        response.setSkippedPages(skippedPages);

        // 字段核验：只在用户填了预期值时才做
        // 核验失败绝不能影响识别结果 —— 识别好的内容照常返回
        try {
            List<com.xfan.pdf.dto.MatchResult> matchResults =
                    matchService.match(request.getMatchFields(), pages);
            response.setMatchResults(matchResults);
            boolean passed = true;
            for (com.xfan.pdf.dto.MatchResult result : matchResults) {
                if (!result.isMatched()) {
                    passed = false;
                    break;
                }
            }
            response.setMatchPassed(passed);
            if (!matchResults.isEmpty()) {
                log.info("[核验] 共 {} 个字段，通过 {}", matchResults.size(), passed);
            }
        } catch (Exception e) {
            log.warn("[核验] 核验过程出错，忽略（识别结果不受影响）: {}", e.getMessage());
        }

        response.setElapsedMs(System.currentTimeMillis() - start);
        log.info("[识别] {} 处理完成，耗时 {} ms，文本页 {} 扫描页 {} 混合页 {} 跳过 {}",
                fileName, response.getElapsedMs(), textBased, imageBased, mixed, skippedPages);
        return response;
    }

    /**
     * 扫描页 / 混合页：渲染 → OCR →（可选）大模型后处理。
     *
     * @return true 表示遇到了连接级失败（服务不可达），调用方应熔断
     */
    private boolean recognizePage(PdfImageRenderer renderer, int pageIndex, int dpi,
                                  boolean enableLlm, PdfPageResult pageResult) {
        try {
            OcrService ocrService = ocrServiceProvider.getIfAvailable();
            if (ocrService == null) {
                throw new OcrException("没有可用的 OCR 实现，请检查配置 ocr.type");
            }
            byte[] imageBytes = renderer.renderPageToBytes(pageIndex, dpi);
            OcrResult ocrResult = ocrService.recognize(imageBytes);
            String content = ocrResult == null ? null : ocrResult.getFullText();
            pageResult.setContent(content == null ? "" : content);
            pageResult.setOcrUsed(true);

            if (enableLlm && StringUtils.isNotBlank(content)) {
                LlmService llmService = llmServiceProvider.getIfAvailable();
                if (llmService == null) {
                    log.warn("[识别] 第 {} 页没有可用的 LLM 实现，跳过后处理", pageIndex + 1);
                } else {
                    String polished = llmService.polishOcrText(content);
                    // 降级点：大模型失败返回 null，此时保留原始 OCR 文本
                    if (StringUtils.isNotBlank(polished)) {
                        pageResult.setContent(polished);
                        pageResult.setLlmEnhanced(true);
                    }
                }
            }
            return false;
        } catch (OcrException e) {
            pageResult.setError(e.getMessage());
            log.warn("[识别] 第 {} 页识别失败: {}", pageIndex + 1, e.getMessage());
            return e.isConnectionLevel();
        } catch (Exception e) {
            pageResult.setError("识别失败: " + e.getMessage());
            log.warn("[识别] 第 {} 页识别失败", pageIndex + 1, e);
            return false;
        }
    }
}
