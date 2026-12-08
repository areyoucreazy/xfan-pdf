package com.xfan.pdf.model;

/**
 * PDF 页面类型。
 *
 * <p>判定依据是「页面内是否存在可解析的文本字符层」，再用图像占比做二次校验，
 * 详见 {@code com.xfan.pdf.util.PdfTypeDetector}。</p>
 */
public enum PdfPageType {

    /** 原生文本页：有可解析的文字层，直接提取，准确率 100%。 */
    TEXT_BASED("原生文本页"),

    /** 扫描图片页：无有效文字层且整页是一张大图，必须走 OCR。 */
    IMAGE_BASED("扫描图片页"),

    /** 混合版式页：文本层稀疏但有插图，默认按扫描页走 OCR，保证内容不丢失。 */
    MIXED("混合版式页");

    private final String desc;

    PdfPageType(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }
}
