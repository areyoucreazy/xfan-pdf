package com.xfan.pdf.service;

import com.xfan.pdf.dto.MatchField;
import com.xfan.pdf.dto.MatchResult;
import com.xfan.pdf.dto.PdfPageResult;
import com.xfan.pdf.model.PdfPageType;
import com.xfan.pdf.service.llm.FieldExtractService;
import com.xfan.pdf.service.llm.LlmService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 字段核验逻辑。
 *
 * <p>大模型用假的顶上 —— 这里验的是「比对判定」和「降级路径」，
 * 不是模型本身好不好用。</p>
 */
class MatchServiceTest {

    /**
     * 假的 LLM：只有当本页内容里出现了目标值时才回答，模拟真实模型的行为
     * —— 模型只会在确实提到该字段的页面上给出答案。
     */
    private static class FakeLlm implements LlmService {
        private final String answer;

        FakeLlm(String answer) {
            this.answer = answer;
        }

        @Override
        public String polishOcrText(String rawText) {
            return null;
        }

        @Override
        public String extractField(String systemPrompt, String userMessage) {
            // 本页内容里出现了答案里的值才回答，否则视为「这一页没有该字段」
            String value = extractValue(answer);
            if (value != null && !value.isEmpty() && userMessage.contains(value)) {
                return answer;
            }
            return "{\"value\":null,\"confidence\":0}";
        }

        private static String extractValue(String json) {
            int start = json.indexOf("\"value\":\"");
            if (start < 0) {
                return null;
            }
            int from = start + 9;
            int end = json.indexOf('"', from);
            return end > from ? json.substring(from, end) : null;
        }
    }

    private static PdfPageResult page(int num, String content) {
        PdfPageResult result = new PdfPageResult(num, PdfPageType.TEXT_BASED);
        result.setContent(content);
        return result;
    }

    @Test
    @DisplayName("没填预期值就不做核验")
    void noFieldsNoMatch() {
        MatchService service = new MatchService(new FieldExtractService(new FakeLlm(null)));
        assertTrue(service.match(null, new ArrayList<>()).isEmpty());
        assertTrue(service.match(new ArrayList<>(), new ArrayList<>()).isEmpty());
    }

    @Test
    @DisplayName("大模型抽到的值跟预期一致 → 匹配成功，带页码")
    void matchedViaLlm() {
        FakeLlm llm = new FakeLlm("{\"value\":\"北京星尘科技有限公司\",\"confidence\":0.95}");
        MatchService service = new MatchService(new FieldExtractService(llm));

        List<PdfPageResult> pages = Arrays.asList(
                page(1, "封面"),
                page(3, "本合同甲方为北京星尘科技有限公司"));
        List<MatchField> fields = Arrays.asList(new MatchField("公司名称", "北京星尘科技有限公司"));

        List<MatchResult> results = service.match(fields, pages);

        assertEquals(1, results.size());
        MatchResult result = results.get(0);
        assertTrue(result.isMatched());
        assertEquals("北京星尘科技有限公司", result.getActual());
        assertEquals(Integer.valueOf(3), result.getPageNumber());
        assertEquals(MatchResult.Mode.LLM, result.getMode());
    }

    @Test
    @DisplayName("大模型抽到的值跟预期不同 → 匹配失败，但要说清差在哪")
    void mismatchedViaLlm() {
        FakeLlm llm = new FakeLlm("{\"value\":\"上海某某科技有限公司\",\"confidence\":0.88}");
        MatchService service = new MatchService(new FieldExtractService(llm));

        // 文档里写的是另一家公司 —— 这正是要抓的场景
        List<PdfPageResult> pages = Arrays.asList(page(2, "甲方：上海某某科技有限公司"));
        List<MatchField> fields = Arrays.asList(new MatchField("公司名称", "北京星尘科技有限公司"));

        MatchResult result = service.match(fields, pages).get(0);

        assertFalse(result.isMatched());
        assertEquals("上海某某科技有限公司", result.getActual());
        assertTrue(result.getReason().contains("上海某某科技有限公司"), "原因里要给出实际值");
        assertTrue(result.getReason().contains("北京星尘科技有限公司"), "原因里要给出预期值");
    }

    @Test
    @DisplayName("简称与全称算匹配")
    void shortNameMatchesFullName() {
        FakeLlm llm = new FakeLlm("{\"value\":\"星尘科技\",\"confidence\":0.8}");
        MatchService service = new MatchService(new FieldExtractService(llm));

        List<PdfPageResult> pages = Arrays.asList(page(1, "本项目由星尘科技出品"));
        List<MatchField> fields = Arrays.asList(new MatchField("公司名称", "北京星尘科技有限公司"));

        MatchResult result = service.match(fields, pages).get(0);
        assertTrue(result.isMatched(), "简称被全称包含，应该算匹配");
    }

    @Test
    @DisplayName("大模型没抽到 → 退到全文查找，命中则匹配成功")
    void fallbackToTextSearch() {
        FakeLlm llm = new FakeLlm("{\"value\":null,\"confidence\":0}");
        MatchService service = new MatchService(new FieldExtractService(llm));

        List<PdfPageResult> pages = Arrays.asList(
                page(1, "封面"),
                page(5, "本公司全称：北京 星尘科技 有限公司"));
        List<MatchField> fields = Arrays.asList(new MatchField("公司名称", "北京星尘科技有限公司"));

        MatchResult result = service.match(fields, pages).get(0);

        assertTrue(result.isMatched(), "全文里有（带空格）也应该命中");
        assertEquals(MatchResult.Mode.TEXT_SEARCH, result.getMode());
        assertEquals(Integer.valueOf(5), result.getPageNumber());
    }

    @Test
    @DisplayName("大模型和全文都找不到 → 匹配失败，说明没找到")
    void notFoundAnywhere() {
        FakeLlm llm = new FakeLlm("{\"value\":null,\"confidence\":0}");
        MatchService service = new MatchService(new FieldExtractService(llm));

        List<PdfPageResult> pages = Arrays.asList(page(1, "一些无关内容"));
        List<MatchField> fields = Arrays.asList(new MatchField("公司名称", "北京星尘科技有限公司"));

        MatchResult result = service.match(fields, pages).get(0);

        assertFalse(result.isMatched());
        assertEquals(MatchResult.Mode.UNKNOWN, result.getMode());
        assertTrue(result.getReason().contains("没有找到"));
    }

    @Test
    @DisplayName("大模型整体挂掉 → 退到全文查找，不让核验崩掉")
    void llmFailureFallsBack() {
        FakeLlm llm = new FakeLlm("这不是 JSON，解析不了");
        MatchService service = new MatchService(new FieldExtractService(llm));

        List<PdfPageResult> pages = Arrays.asList(page(1, "甲方：北京星尘科技有限公司"));
        List<MatchField> fields = Arrays.asList(new MatchField("公司名称", "北京星尘科技有限公司"));

        MatchResult result = service.match(fields, pages).get(0);

        assertTrue(result.isMatched(), "模型返回垃圾内容，应该退到全文查找");
        assertEquals(MatchResult.Mode.TEXT_SEARCH, result.getMode());
    }

    @Test
    @DisplayName("多个字段各自独立判定")
    void multipleFieldsIndependent() {
        // 假模型按字段名返回不同的值
        LlmService llm = new LlmService() {
            @Override
            public String polishOcrText(String rawText) {
                return null;
            }

            @Override
            public String extractField(String systemPrompt, String userMessage) {
                if (userMessage.contains("公司名称")) {
                    return "{\"value\":\"北京星尘科技有限公司\",\"confidence\":0.9}";
                }
                if (userMessage.contains("合同编号")) {
                    return "{\"value\":\"HT-2026-001\",\"confidence\":0.7}";
                }
                return "{\"value\":null,\"confidence\":0}";
            }
        };
        MatchService service = new MatchService(new FieldExtractService(llm));

        List<PdfPageResult> pages = Arrays.asList(page(1, "内容"));
        List<MatchField> fields = Arrays.asList(
                new MatchField("公司名称", "北京星尘科技有限公司"),
                new MatchField("合同编号", "HT-2026-001"),
                new MatchField("签订日期", "2026-01-01"));

        List<MatchResult> results = service.match(fields, pages);

        assertEquals(3, results.size());
        assertTrue(results.get(0).isMatched());
        assertTrue(results.get(1).isMatched());
        assertFalse(results.get(2).isMatched(), "没抽到的字段应该判失败");
    }

    @Test
    @DisplayName("字段名或预期值为空白的直接跳过")
    void blankFieldsSkipped() {
        MatchService service = new MatchService(new FieldExtractService(new FakeLlm(null)));
        List<MatchField> fields = Arrays.asList(
                new MatchField("", "北京星尘科技有限公司"),
                new MatchField("公司名称", "  "),
                new MatchField("公司名称", "北京星尘科技有限公司"));
        assertEquals(1, service.match(fields, Arrays.asList(page(1, "内容"))).size());
    }
}
