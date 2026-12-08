package com.xfan.pdf.service;

import com.xfan.pdf.common.OcrException;
import com.xfan.pdf.dto.OcrResult;
import com.xfan.pdf.dto.RecognizeRequest;
import com.xfan.pdf.dto.RecognizeResponse;
import com.xfan.pdf.model.PdfPageType;
import com.xfan.pdf.service.llm.LlmService;
import com.xfan.pdf.service.ocr.OcrService;
import com.xfan.pdf.util.PdfFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 编排逻辑：按页判定 → 分链路处理 → 聚合结果。
 *
 * <p>OCR 与大模型用 mock 顶上，不需要真的调外部服务。</p>
 */
@SpringBootTest
class PdfRecognitionServiceTest {

    private static final String LONG_TEXT =
            "This page carries a real and sufficiently long text layer so that the detector "
                    + "can safely treat it as a native text page instead of an image page.";

    @Autowired
    private PdfRecognitionService recognitionService;

    @MockBean
    private OcrService ocrService;

    @MockBean
    private LlmService llmService;

    @Test
    @DisplayName("文本页直接提取，不调 OCR")
    void textPageSkipsOcr() throws Exception {
        RecognizeResponse response = recognitionService.recognizeBytes(
                PdfFixtures.textPdf(LONG_TEXT), "text.pdf", new RecognizeRequest());

        assertEquals(1, response.getTotalPages());
        assertEquals(1, response.getTextBasedPages());
        assertEquals(0, response.getOcrPages());
        assertTrue(response.getFullText().contains("text layer"));
        verify(ocrService, never()).recognize(any());
    }

    @Test
    @DisplayName("扫描页走 OCR，OCR 结果进入正文")
    void scannedPageUsesOcr() throws Exception {
        when(ocrService.recognize(any())).thenReturn(new OcrResult("扫描页识别出来的文字"));

        RecognizeResponse response = recognitionService.recognizeBytes(
                PdfFixtures.scannedPdf(1), "scan.pdf", new RecognizeRequest());

        assertEquals(1, response.getImageBasedPages());
        assertEquals(1, response.getOcrPages());
        assertEquals("扫描页识别出来的文字", response.getFullText());
        assertTrue(response.getPages().get(0).isOcrUsed());
        assertFalse(response.getPages().get(0).isLlmEnhanced());
    }

    @Test
    @DisplayName("开启 enableLlm 时用大模型结果覆盖 OCR 原文")
    void llmPolishOverridesOcrText() throws Exception {
        when(ocrService.recognize(any())).thenReturn(new OcrResult("原文"));
        when(llmService.polishOcrText(any())).thenReturn("排版还原后的正文");

        RecognizeRequest request = new RecognizeRequest();
        request.setEnableLlm(true);
        RecognizeResponse response = recognitionService.recognizeBytes(
                PdfFixtures.scannedPdf(1), "scan.pdf", request);

        assertEquals("排版还原后的正文", response.getFullText());
        assertTrue(response.getPages().get(0).isLlmEnhanced());
        assertEquals(1, response.getLlmPages());
    }

    @Test
    @DisplayName("大模型失败时降级回 OCR 原文，不中断流程")
    void llmFailureFallsBack() throws Exception {
        when(ocrService.recognize(any())).thenReturn(new OcrResult("原文"));
        when(llmService.polishOcrText(any())).thenReturn(null);

        RecognizeRequest request = new RecognizeRequest();
        request.setEnableLlm(true);
        RecognizeResponse response = recognitionService.recognizeBytes(
                PdfFixtures.scannedPdf(1), "scan.pdf", request);

        assertEquals("原文", response.getFullText());
        assertFalse(response.getPages().get(0).isLlmEnhanced());
    }

    @Test
    @DisplayName("单页 OCR 失败只记错误，不影响整份文档")
    void ocrFailureDoesNotBreakDocument() throws Exception {
        when(ocrService.recognize(any())).thenThrow(new OcrException("OCR 服务不可达"));

        RecognizeResponse response = recognitionService.recognizeBytes(
                PdfFixtures.scannedPdf(2), "scan.pdf", new RecognizeRequest());

        assertEquals(2, response.getTotalPages());
        assertEquals(2, response.getImageBasedPages());
        assertNotNull(response.getPages().get(0).getError());
        assertTrue(response.getPages().get(0).getError().contains("OCR 服务不可达"));
    }

    @Test
    @DisplayName("OCR 连接级失败后熔断：剩余页不再重复调用")
    void connectionLevelFailureTripsBreaker() throws Exception {
        // 连不上就是连不上，重试没意义 —— 编排层据此熔断，剩余页直接跳过。
        // 这条断言守的是「35 页 × 30 秒 = 十几分钟黑屏」那个坑。
        when(ocrService.recognize(any()))
                .thenThrow(OcrException.connectionLevel("私有化 OCR 服务调用失败: 连接被拒绝", null));

        RecognizeResponse response = recognitionService.recognizeBytes(
                PdfFixtures.scannedPdf(5), "scan.pdf", new RecognizeRequest());

        assertTrue(response.isOcrUnavailable(), "连接级失败应标记 OCR 不可达");
        assertEquals(4, response.getSkippedPages(), "熔断后剩余 4 页应被跳过");
        // 只调了第一页，剩下的没再试
        verify(ocrService, org.mockito.Mockito.times(1)).recognize(any());
    }

    @Test
    @DisplayName("非连接级失败不熔断：每页都试")
    void nonConnectionFailureDoesNotTripBreaker() throws Exception {
        // 服务连上了但返回有问题 —— 重试有可能成功，不该熔断
        when(ocrService.recognize(any())).thenThrow(new OcrException("OCR 返回内容不是合法 JSON"));

        RecognizeResponse response = recognitionService.recognizeBytes(
                PdfFixtures.scannedPdf(3), "scan.pdf", new RecognizeRequest());

        assertFalse(response.isOcrUnavailable());
        assertEquals(0, response.getSkippedPages());
        verify(ocrService, org.mockito.Mockito.times(3)).recognize(any());
    }
}
