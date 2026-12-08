package com.xfan.pdf.dto;

import com.xfan.pdf.model.PdfPageType;

/**
 * 单页识别结果。
 *
 * <p>对应设计文档 §5.1。除了内容本身，还带上页面类型与处理链路标记，
 * 便于排查「这一页为什么走了 OCR」。</p>
 */
public class PdfPageResult {

    /** 页码，从 1 开始。 */
    private int pageNum;

    /** 页面类型。 */
    private PdfPageType pageType;

    /** 页面类型的中文描述，方便前端直接展示。 */
    private String pageTypeDesc;

    /** 识别出来的正文。失败时为空串，原因看 error 字段。 */
    private String content;

    /** 是否经过 OCR 识别。 */
    private boolean ocrUsed;

    /** 是否经过大模型后处理。 */
    private boolean llmEnhanced;

    /** 本页处理过程中的错误信息；为空表示成功。 */
    private String error;

    public PdfPageResult() {
    }

    public PdfPageResult(int pageNum, PdfPageType pageType) {
        this.pageNum = pageNum;
        this.pageType = pageType;
        this.pageTypeDesc = pageType == null ? null : pageType.getDesc();
    }

    public int getPageNum() {
        return pageNum;
    }

    public void setPageNum(int pageNum) {
        this.pageNum = pageNum;
    }

    public PdfPageType getPageType() {
        return pageType;
    }

    public void setPageType(PdfPageType pageType) {
        this.pageType = pageType;
        this.pageTypeDesc = pageType == null ? null : pageType.getDesc();
    }

    public String getPageTypeDesc() {
        return pageTypeDesc;
    }

    public void setPageTypeDesc(String pageTypeDesc) {
        this.pageTypeDesc = pageTypeDesc;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public boolean isOcrUsed() {
        return ocrUsed;
    }

    public void setOcrUsed(boolean ocrUsed) {
        this.ocrUsed = ocrUsed;
    }

    public boolean isLlmEnhanced() {
        return llmEnhanced;
    }

    public void setLlmEnhanced(boolean llmEnhanced) {
        this.llmEnhanced = llmEnhanced;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }
}
