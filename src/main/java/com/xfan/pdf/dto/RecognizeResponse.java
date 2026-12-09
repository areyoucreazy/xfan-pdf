package com.xfan.pdf.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 全量识别结果。
 */
public class RecognizeResponse {

    private String fileName;

    private int totalPages;

    /** 各类型页数统计。 */
    private int textBasedPages;

    private int imageBasedPages;

    private int mixedPages;

    /** 走 OCR 的页数。 */
    private int ocrPages;

    /** 走大模型后处理的页数。 */
    private int llmPages;

    private long elapsedMs;

    /** 按页明细。 */
    private List<PdfPageResult> pages = new ArrayList<>();

    /** 全文（各页内容按页码拼接）。 */
    private String fullText;

    /** 本次实际使用的有效字符数阈值。 */
    private int minChars;

    /** 本次实际使用的图像占比阈值。 */
    private double imageRatioThreshold;

    /** 本次实际使用的渲染 DPI。 */
    private int renderDpi;

    /** 本次使用的页面处理策略。 */
    private String mode;

    /** OCR 服务是否不可达（连接级失败，剩余页已跳过）。 */
    private boolean ocrUnavailable;

    /** OCR 不可达的原因。 */
    private String ocrUnavailableReason;

    /** 因 OCR 不可达而跳过的页数。 */
    private int skippedPages;

    /**
     * 字段核验结果。
     *
     * <p>为空表示这次请求没要求核验（或者没填任何预期值）。</p>
     */
    private List<MatchResult> matchResults;

    /** 核验整体是否通过（所有字段都匹配）。没有核验时为 true。 */
    private boolean matchPassed = true;

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public void setTotalPages(int totalPages) {
        this.totalPages = totalPages;
    }

    public int getTextBasedPages() {
        return textBasedPages;
    }

    public void setTextBasedPages(int textBasedPages) {
        this.textBasedPages = textBasedPages;
    }

    public int getImageBasedPages() {
        return imageBasedPages;
    }

    public void setImageBasedPages(int imageBasedPages) {
        this.imageBasedPages = imageBasedPages;
    }

    public int getMixedPages() {
        return mixedPages;
    }

    public void setMixedPages(int mixedPages) {
        this.mixedPages = mixedPages;
    }

    public int getOcrPages() {
        return ocrPages;
    }

    public void setOcrPages(int ocrPages) {
        this.ocrPages = ocrPages;
    }

    public int getLlmPages() {
        return llmPages;
    }

    public void setLlmPages(int llmPages) {
        this.llmPages = llmPages;
    }

    public long getElapsedMs() {
        return elapsedMs;
    }

    public void setElapsedMs(long elapsedMs) {
        this.elapsedMs = elapsedMs;
    }

    public List<PdfPageResult> getPages() {
        return pages;
    }

    public void setPages(List<PdfPageResult> pages) {
        this.pages = pages == null ? new ArrayList<>() : pages;
    }

    public String getFullText() {
        return fullText;
    }

    public void setFullText(String fullText) {
        this.fullText = fullText;
    }

    public int getMinChars() {
        return minChars;
    }

    public void setMinChars(int minChars) {
        this.minChars = minChars;
    }

    public double getImageRatioThreshold() {
        return imageRatioThreshold;
    }

    public void setImageRatioThreshold(double imageRatioThreshold) {
        this.imageRatioThreshold = imageRatioThreshold;
    }

    public int getRenderDpi() {
        return renderDpi;
    }

    public void setRenderDpi(int renderDpi) {
        this.renderDpi = renderDpi;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public boolean isOcrUnavailable() {
        return ocrUnavailable;
    }

    public void setOcrUnavailable(boolean ocrUnavailable) {
        this.ocrUnavailable = ocrUnavailable;
    }

    public String getOcrUnavailableReason() {
        return ocrUnavailableReason;
    }

    public void setOcrUnavailableReason(String ocrUnavailableReason) {
        this.ocrUnavailableReason = ocrUnavailableReason;
    }

    public int getSkippedPages() {
        return skippedPages;
    }

    public void setSkippedPages(int skippedPages) {
        this.skippedPages = skippedPages;
    }

    public List<MatchResult> getMatchResults() {
        return matchResults;
    }

    public void setMatchResults(List<MatchResult> matchResults) {
        this.matchResults = matchResults == null ? new ArrayList<>() : matchResults;
    }

    public boolean isMatchPassed() {
        return matchPassed;
    }

    public void setMatchPassed(boolean matchPassed) {
        this.matchPassed = matchPassed;
    }
}
