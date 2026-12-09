package com.xfan.pdf.controller;

import com.xfan.pdf.common.PdfRecognitionException;
import com.xfan.pdf.dto.ApiResponse;
import com.xfan.pdf.dto.FullTextResponse;
import com.xfan.pdf.dto.MatchField;
import com.xfan.pdf.dto.ProgressEvent;
import com.xfan.pdf.dto.RecognizeRequest;
import com.xfan.pdf.dto.RecognizeResponse;
import com.xfan.pdf.service.PdfRecognitionService;
import com.xfan.pdf.service.SseProgressListener;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * 对外接口。
 *
 * <p>对应设计文档 §7.3。context-path 是 {@code /api}，
 * 所以实际路径是 {@code /api/pdf/recognize} 与 {@code /api/pdf/fulltext}。</p>
 *
 * <p>两种输入方式：</p>
 * <ul>
 *   <li>上传文件：multipart 的 {@code file} 字段；</li>
 *   <li>服务器本地路径：{@code filePath} 参数（适合服务端批量处理）。</li>
 * </ul>
 */
@RestController
@RequestMapping("/pdf")
public class PdfController {

    private static final Logger log = LoggerFactory.getLogger(PdfController.class);

    private final PdfRecognitionService recognitionService;

    public PdfController(PdfRecognitionService recognitionService) {
        this.recognitionService = recognitionService;
    }

    /**
     * 全量识别：返回按页结构化结果，含页面类型、内容、增强标记。
     */
    @PostMapping(value = "/recognize", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<RecognizeResponse> recognize(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "filePath", required = false) String filePath,
            @RequestParam(value = "password", required = false) String password,
            @RequestParam(value = "enableLlm", defaultValue = "false") boolean enableLlm,
            @RequestParam(value = "minChars", required = false) Integer minChars,
            @RequestParam(value = "imageRatioThreshold", required = false) Double imageRatioThreshold,
            @RequestParam(value = "renderDpi", required = false) Integer renderDpi,
            @RequestParam(value = "matchFields", required = false) String matchFields) throws IOException {

        RecognizeRequest request = buildRequest(password, enableLlm, minChars, imageRatioThreshold, renderDpi);
        request.setMatchFields(parseMatchFields(matchFields));

        RecognizeResponse response;
        if (file != null && !file.isEmpty()) {
            response = recognitionService.recognizeBytes(file.getBytes(), file.getOriginalFilename(), request);
        } else if (StringUtils.isNotBlank(filePath)) {
            response = recognitionService.recognizeFile(new File(filePath), request);
        } else {
            throw new PdfRecognitionException("请提供 file（上传文件）或 filePath（服务器本地路径）");
        }
        return ApiResponse.ok(response);
    }

    /**
     * 全文提取：直接返回拼接后的纯文本。
     */
    @PostMapping(value = "/fulltext", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<FullTextResponse> fulltext(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "filePath", required = false) String filePath,
            @RequestParam(value = "password", required = false) String password,
            @RequestParam(value = "enableLlm", defaultValue = "false") boolean enableLlm,
            @RequestParam(value = "minChars", required = false) Integer minChars,
            @RequestParam(value = "imageRatioThreshold", required = false) Double imageRatioThreshold,
            @RequestParam(value = "renderDpi", required = false) Integer renderDpi) throws IOException {

        RecognizeRequest request = buildRequest(password, enableLlm, minChars, imageRatioThreshold, renderDpi);

        FullTextResponse response;
        if (file != null && !file.isEmpty()) {
            RecognizeResponse full = recognitionService.recognizeBytes(
                    file.getBytes(), file.getOriginalFilename(), request);
            response = new FullTextResponse(full.getFileName(), full.getTotalPages(),
                    full.getElapsedMs(), full.getFullText());
        } else if (StringUtils.isNotBlank(filePath)) {
            response = recognitionService.extractFullText(new File(filePath), request);
        } else {
            throw new PdfRecognitionException("请提供 file（上传文件）或 filePath（服务器本地路径）");
        }
        return ApiResponse.ok(response);
    }

    /**
     * 带进度的识别：SSE 推进度，最后一条事件带完整结果。
     *
     * <p>同步的 {@code /pdf/recognize} 在几十页文档上会跑很久，浏览器只能干等，
     * 看着像卡死。这个端点把过程实时推给前端，页面能显示「第 12/35 页 · OCR 中」。</p>
     *
     * <p>入参和 {@code /pdf/recognize} 完全一样，只是产出形式不同。</p>
     */
    @PostMapping(value = "/recognize/stream", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter recognizeStream(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "filePath", required = false) String filePath,
            @RequestParam(value = "password", required = false) String password,
            @RequestParam(value = "enableLlm", defaultValue = "false") boolean enableLlm,
            @RequestParam(value = "minChars", required = false) Integer minChars,
            @RequestParam(value = "imageRatioThreshold", required = false) Double imageRatioThreshold,
            @RequestParam(value = "renderDpi", required = false) Integer renderDpi,
            @RequestParam(value = "matchFields", required = false) String matchFields) {

        SseEmitter emitter = new SseEmitter(0L);   // 0 = 不设超时，靠识别侧的总预算兜底
        RecognizeRequest request = buildRequest(password, enableLlm, minChars, imageRatioThreshold, renderDpi);
        request.setMatchFields(parseMatchFields(matchFields));

        // 识别放到独立线程：SSE 连接要能一直保持，识别不能占着请求线程
        Thread worker = new Thread(() -> {
            try {
                SseProgressListener listener = new SseProgressListener(emitter);
                RecognizeResponse response;
                if (file != null && !file.isEmpty()) {
                    response = recognitionService.recognizeBytes(
                            file.getBytes(), file.getOriginalFilename(), request, listener);
                } else if (StringUtils.isNotBlank(filePath)) {
                    response = recognitionService.recognizeFile(new File(filePath), request, listener);
                } else {
                    throw new PdfRecognitionException("请提供 file（上传文件）或 filePath（服务器本地路径）");
                }
                emitter.send(SseEmitter.event().name("result")
                        .data(ProgressEvent.result(response)));
                emitter.complete();
            } catch (Exception e) {
                log.warn("[接口] 流式识别失败: {}", e.getMessage());
                try {
                    emitter.send(SseEmitter.event().name("error")
                            .data(ProgressEvent.error(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())));
                    emitter.complete();
                } catch (Exception ignored) {
                    // 客户端已经断了
                    emitter.complete();
                }
            }
        }, "pdf-recognize-stream");
        worker.setDaemon(true);
        worker.start();

        return emitter;
    }

    private RecognizeRequest buildRequest(String password, boolean enableLlm, Integer minChars,
                                          Double imageRatioThreshold, Integer renderDpi) {
        RecognizeRequest request = new RecognizeRequest();
        request.setPassword(password);
        request.setEnableLlm(enableLlm);
        request.setMinChars(minChars);
        request.setImageRatioThreshold(imageRatioThreshold);
        request.setRenderDpi(renderDpi);
        return request;
    }

    /**
     * 解析待核验字段。
     *
     * <p>表单里传的是 JSON 字符串（multipart 表单不方便传数组）：</p>
     * <pre>[{"name":"公司名称","expected":"北京星尘科技有限公司"}]</pre>
     *
     * <p>解析失败不能把整个请求带崩 —— 核验是可选功能，
     * 传错了就当没填，识别照常做。</p>
     */
    private List<MatchField> parseMatchFields(String json) {
        if (StringUtils.isBlank(json)) {
            return null;
        }
        try {
            List<MatchField> fields = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readValue(json, new com.fasterxml.jackson.core.type.TypeReference<List<MatchField>>() {});
            return (fields == null || fields.isEmpty()) ? null : fields;
        } catch (Exception e) {
            log.warn("[接口] matchFields 解析失败，本次不做核验: {}", e.getMessage());
            return null;
        }
    }
}
