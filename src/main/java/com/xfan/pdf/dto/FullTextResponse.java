package com.xfan.pdf.dto;

/**
 * 全文提取结果。
 */
public class FullTextResponse {

    private String fileName;

    private int totalPages;

    private long elapsedMs;

    private String fullText;

    public FullTextResponse() {
    }

    public FullTextResponse(String fileName, int totalPages, long elapsedMs, String fullText) {
        this.fileName = fileName;
        this.totalPages = totalPages;
        this.elapsedMs = elapsedMs;
        this.fullText = fullText;
    }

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

    public long getElapsedMs() {
        return elapsedMs;
    }

    public void setElapsedMs(long elapsedMs) {
        this.elapsedMs = elapsedMs;
    }

    public String getFullText() {
        return fullText;
    }

    public void setFullText(String fullText) {
        this.fullText = fullText;
    }
}
