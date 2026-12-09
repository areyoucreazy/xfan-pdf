package com.xfan.pdf.dto;

/**
 * 从文档里抽出来的字段值。
 *
 * <p>和 {@link MatchResult} 的区别：这是「文档里是什么」，
 * {@link MatchResult} 是「跟预期比对的结果」。</p>
 */
public class ExtractedField {

    /** 字段名（批量抽取时用来对应回用户填的字段）。 */
    private String fieldName;

    /** 抽到的值，原样摘抄，不做改写。 */
    private String value;

    /** 置信度 0~1。 */
    private double confidence;

    /** 来自第几页（1 起）。 */
    private Integer pageNumber;

    public ExtractedField() {
    }

    public ExtractedField(String value, double confidence, Integer pageNumber) {
        this.value = value;
        this.confidence = confidence;
        this.pageNumber = pageNumber;
    }

    public String getFieldName() {
        return fieldName;
    }

    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public double getConfidence() {
        return confidence;
    }

    public void setConfidence(double confidence) {
        this.confidence = confidence;
    }

    public Integer getPageNumber() {
        return pageNumber;
    }

    public void setPageNumber(Integer pageNumber) {
        this.pageNumber = pageNumber;
    }
}
