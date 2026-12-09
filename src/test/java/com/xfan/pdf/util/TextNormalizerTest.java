package com.xfan.pdf.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文本归一化 —— 匹配质量的基石。
 *
 * <p>守的是真实场景里的脏数据：OCR 的字间空格、PDF 的换行、
 * 全角半角混用、用户随手多打的空格。</p>
 */
class TextNormalizerTest {

    @Test
    @DisplayName("归一化去掉所有空白，包括 OCR 的字间空格")
    void normalizeRemovesWhitespace() {
        assertTrue(TextNormalizer.normalize("北 京 星 尘").equals("北京星尘"));
        assertTrue(TextNormalizer.normalize("北京\n星尘\t科技").equals("北京星尘科技"));
        assertTrue(TextNormalizer.normalize("北京　星尘").equals("北京星尘"), "全角空格也要去掉");
    }

    @Test
    @DisplayName("全角转半角")
    void normalizeConvertsFullWidth() {
        assertTrue(TextNormalizer.normalize("ＡＢＣ").equals("abc"));
        assertTrue(TextNormalizer.normalize("北京（）科技").equals("北京()科技"));
    }

    @Test
    @DisplayName("包含判断不受空格影响")
    void containsIgnoresWhitespace() {
        assertTrue(TextNormalizer.contains("北 京 星 尘 科 技", "北京星尘科技"));
        assertTrue(TextNormalizer.contains("北京星尘\n科技有限公司", "北京星尘科技有限公司"));
        assertFalse(TextNormalizer.contains("北京星尘科技有限公司", "上海某某公司"));
    }

    @Test
    @DisplayName("完全一致算同一个")
    void sameValueExact() {
        assertTrue(TextNormalizer.isSameValue("北京星尘科技有限公司", "北京星尘科技有限公司"));
        assertTrue(TextNormalizer.isSameValue("北京 星尘科技", "北京星尘科技"), "用户多打的空格不该影响");
    }

    @Test
    @DisplayName("互相包含算同一个：简称与全称")
    void sameValueContains() {
        assertTrue(TextNormalizer.isSameValue("星尘科技", "北京星尘科技有限公司"));
        assertTrue(TextNormalizer.isSameValue("北京星尘科技有限公司", "星尘科技"));
    }

    @Test
    @DisplayName("去括号后一致算同一个")
    void sameValueIgnoresBrackets() {
        assertTrue(TextNormalizer.isSameValue("星尘科技（北京）", "星尘科技"));
        assertTrue(TextNormalizer.isSameValue("星尘科技【北京分公司】", "星尘科技"));
    }

    @Test
    @DisplayName("不同的公司名不能判成同一个")
    void differentValuesNotSame() {
        assertFalse(TextNormalizer.isSameValue("北京星尘科技", "上海星尘科技"));
        assertFalse(TextNormalizer.isSameValue("星尘科技", "星尘信息科技"), "差一个字可能是两家公司");
        assertFalse(TextNormalizer.isSameValue("星尘科技", "尘星科技"));
    }

    @Test
    @DisplayName("空值不匹配")
    void emptyNeverMatches() {
        assertFalse(TextNormalizer.isSameValue("", "星尘科技"));
        assertFalse(TextNormalizer.isSameValue("星尘科技", ""));
        assertFalse(TextNormalizer.isSameValue(null, null));
    }

    @Test
    @DisplayName("摘录能带出上下文")
    void excerptShowsContext() {
        String text = "这是合同甲方北京星尘科技有限公司乙方某某公司";
        String excerpt = TextNormalizer.excerpt(text, "北京星尘科技有限公司", 5);
        assertTrue(excerpt.contains("北京星尘科技有限公司"));
        assertTrue(excerpt.length() > "北京星尘科技有限公司".length(), "应该带出前后文");
    }
}
