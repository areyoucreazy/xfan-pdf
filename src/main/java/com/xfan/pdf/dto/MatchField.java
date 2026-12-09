package com.xfan.pdf.dto;

/**
 * 待核验字段。
 *
 * <p>用户在页面上填的「预期值」：字段名 + 我以为文档里应该是这个值。
 * 比如字段名「公司名称」、预期值「北京星尘科技有限公司」。</p>
 */
public class MatchField {

    /** 字段名，比如「公司名称」「合同编号」「签订日期」。 */
    private String name;

    /** 预期值。空字符串或空白视为没填，不参与核验。 */
    private String expected;

    public MatchField() {
    }

    public MatchField(String name, String expected) {
        this.name = name;
        this.expected = expected;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getExpected() {
        return expected;
    }

    public void setExpected(String expected) {
        this.expected = expected;
    }
}
