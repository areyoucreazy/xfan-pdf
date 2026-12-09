package com.xfan.pdf.dto;

/**
 * 单个字段的核验结果。
 *
 * <p>核心是 {@link #isMatched}：true 表示文档里的这个字段跟你填的预期值对上了。
 * 但「对不上」的原因有好几种，页面要能区分开 —— 所以除了布尔值，
 * 还带上实际值、命中页码和判定方式，让用户知道差在哪。</p>
 */
public class MatchResult {

    /** 判定方式。 */
    public enum Mode {

        /** 大模型抽取字段后比对 —— 准确，能定位页码。 */
        LLM("大模型抽取比对"),

        /** 规范化后在全文里找 —— 不依赖大模型，能给出页码。 */
        TEXT_SEARCH("全文查找比对"),

        /** 没找到任何判定依据。 */
        UNKNOWN("未核验");

        private final String desc;

        Mode(String desc) {
            this.desc = desc;
        }

        public String getDesc() {
            return desc;
        }
    }

    /** 字段名。 */
    private String field;

    /** 用户填的预期值。 */
    private String expected;

    /** 文档里实际抽到的值；没抽到时为空。 */
    private String actual;

    /** 是否匹配。 */
    private boolean matched;

    /** 判定方式。 */
    private Mode mode = Mode.UNKNOWN;

    /** 命中的页码（1 起）；没命中为 null。 */
    private Integer pageNumber;

    /** 判定依据的可读说明，比如「在第 3 页找到『星尘科技』」。 */
    private String reason;

    /** 抽取置信度（0~1）；文本查找方式没有置信度概念，为 null。 */
    private Double confidence;

    public MatchResult() {
    }

    public static MatchResult of(String field, String expected) {
        MatchResult result = new MatchResult();
        result.field = field;
        result.expected = expected;
        return result;
    }

    public String getField() {
        return field;
    }

    public void setField(String field) {
        this.field = field;
    }

    public String getExpected() {
        return expected;
    }

    public void setExpected(String expected) {
        this.expected = expected;
    }

    public String getActual() {
        return actual;
    }

    public void setActual(String actual) {
        this.actual = actual;
    }

    public boolean isMatched() {
        return matched;
    }

    public void setMatched(boolean matched) {
        this.matched = matched;
    }

    public Mode getMode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public Integer getPageNumber() {
        return pageNumber;
    }

    public void setPageNumber(Integer pageNumber) {
        this.pageNumber = pageNumber;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Double getConfidence() {
        return confidence;
    }

    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }
}
