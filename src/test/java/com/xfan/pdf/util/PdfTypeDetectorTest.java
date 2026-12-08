package com.xfan.pdf.util;

import com.xfan.pdf.model.PdfPageType;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 页面类型判定是整套流程的地基 —— 判错一次，要么把扫描页当文本页（内容全丢），
 * 要么把文本页当扫描页（白白多花一次 OCR）。
 */
class PdfTypeDetectorTest {

    private static final String LONG_TEXT =
            "This page carries a real and sufficiently long text layer so that the detector "
                    + "can safely treat it as a native text page instead of an image page.";

    @Test
    @DisplayName("有文字层的页面判为原生文本页")
    void textPageIsTextBased() throws IOException {
        byte[] bytes = PdfFixtures.textPdf(LONG_TEXT);
        try (PDDocument doc = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            PdfPageType type = PdfTypeDetector.detectPageType(doc, 0, 30, 0.8d);
            assertEquals(PdfPageType.TEXT_BASED, type);
        }
    }

    @Test
    @DisplayName("整页扫描图判为扫描图片页")
    void scannedPageIsImageBased() throws IOException {
        byte[] bytes = PdfFixtures.scannedPdf(1);
        try (PDDocument doc = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            PdfPageType type = PdfTypeDetector.detectPageType(doc, 0, 30, 0.8d);
            assertEquals(PdfPageType.IMAGE_BASED, type);
        }
    }

    @Test
    @DisplayName("整页图片的面积占比接近 1")
    void scannedPageImageRatioIsNearOne() throws IOException {
        byte[] bytes = PdfFixtures.scannedPdf(1);
        try (PDDocument doc = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            double ratio = ImageAreaScanner.maxImageAreaRatio(doc.getPage(0));
            assertTrue(ratio > 0.95d, "整页扫描图的面积占比应该接近 1，实际是 " + ratio);
        }
    }

    @Test
    @DisplayName("文字 + 插图的页面判为混合版式页")
    void mixedPageIsMixed() throws IOException {
        byte[] bytes = PdfFixtures.mixedPdf();
        try (PDDocument doc = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            PdfPageType type = PdfTypeDetector.detectPageType(doc, 0, 30, 0.8d);
            assertEquals(PdfPageType.MIXED, type);
        }
    }

    @Test
    @DisplayName("有效字符数统计会剔除空白与控制字符")
    void effectiveCharsIgnoresWhitespace() {
        assertEquals(3, PdfTypeDetector.countEffectiveChars(" a b\tc\n"));
        assertEquals(0, PdfTypeDetector.countEffectiveChars("   \n\t  "));
        assertEquals(10, PdfTypeDetector.countEffectiveChars("1234567890"));
    }

    @Test
    @DisplayName("逐页判定：同一份文档里文本页和扫描页可以共存")
    void mixedDocumentIsDetectedPerPage() throws IOException {
        // 先做一份两页文档：第 1 页文字，第 2 页整页扫描图
        byte[] textBytes = PdfFixtures.textPdf(LONG_TEXT);
        byte[] scannedBytes = PdfFixtures.scannedPdf(1);
        try (PDDocument doc = org.apache.pdfbox.Loader.loadPDF(textBytes);
             PDDocument scanned = org.apache.pdfbox.Loader.loadPDF(scannedBytes)) {
            assertEquals(PdfPageType.TEXT_BASED, PdfTypeDetector.detectPageType(doc, 0, 30, 0.8d));
            assertEquals(PdfPageType.IMAGE_BASED, PdfTypeDetector.detectPageType(scanned, 0, 30, 0.8d));
        }
    }
}
