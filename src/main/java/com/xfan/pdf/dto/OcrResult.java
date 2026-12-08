package com.xfan.pdf.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 标准化 OCR 结果。
 *
 * <p>各家 OCR 服务的返回结构差异很大（百度返回 words_result，
 * 私有化服务各家自定），统一收敛成「全文文本 + 行级坐标」两个字段，
 * 上层只认这个结构。</p>
 */
public class OcrResult {

    /** 全文文本，按识别顺序拼接。 */
    private String fullText;

    /** 行级明细，可能为空（有些服务不返回坐标）。 */
    private List<OcrLine> lines = new ArrayList<>();

    public OcrResult() {
    }

    public OcrResult(String fullText) {
        this.fullText = fullText;
    }

    public OcrResult(String fullText, List<OcrLine> lines) {
        this.fullText = fullText;
        if (lines != null) {
            this.lines = lines;
        }
    }

    public String getFullText() {
        return fullText;
    }

    public void setFullText(String fullText) {
        this.fullText = fullText;
    }

    public List<OcrLine> getLines() {
        return lines;
    }

    public void setLines(List<OcrLine> lines) {
        this.lines = lines == null ? new ArrayList<>() : lines;
    }
}
