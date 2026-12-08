package com.xfan.pdf.model;

/**
 * 页面处理策略。
 *
 * <p>默认 {@link #AUTO}（按双维度判定）；另外两个用于业务上「一刀切」的特殊场景。</p>
 */
public enum RecognizeMode {

    /** 自动判定：文本充足且无整页大图 → 文本页；文本极少且有整页大图 → 扫描页；其余 → 混合页。 */
    AUTO("自动判定"),

    /** 优先文本层：只要有文字就提取，扫描页才会走 OCR。适合以原生 PDF 为主、偶尔混进扫描页的语料。 */
    TEXT_FIRST("优先文本层"),

    /** 优先 OCR：整页都走 OCR + 大模型后处理。适合双层可搜索 PDF —— 文字层可能有隐藏误差，宁可重新识别。 */
    OCR_FIRST("优先 OCR");

    private final String desc;

    RecognizeMode(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }
}
