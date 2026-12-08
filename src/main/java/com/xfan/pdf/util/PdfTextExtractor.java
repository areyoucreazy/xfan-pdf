package com.xfan.pdf.util;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;

/**
 * 原生文本提取。
 *
 * <p>对应设计文档 §4.3。用 PDFBox 的 {@link PDFTextStripper} 逐页抽文字层，
 * 开启 {@code setSortByPosition(true)} 让双栏排版的阅读顺序更接近人读的样子。</p>
 */
public final class PdfTextExtractor {

    private PdfTextExtractor() {
    }

    /**
     * 提取指定页（0 基）的文字层内容。
     *
     * @param document  已加载的文档
     * @param pageIndex 页码，从 0 开始
     */
    public static String extractPageText(PDDocument document, int pageIndex) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        stripper.setStartPage(pageIndex + 1);
        stripper.setEndPage(pageIndex + 1);
        String text = stripper.getText(document);
        return text == null ? "" : text;
    }
}
