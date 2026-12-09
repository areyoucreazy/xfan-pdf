package com.xfan.pdf.service;

import com.xfan.pdf.dto.ExtractedField;
import com.xfan.pdf.dto.MatchField;
import com.xfan.pdf.dto.MatchResult;
import com.xfan.pdf.dto.PdfPageResult;
import com.xfan.pdf.service.llm.FieldExtractService;
import com.xfan.pdf.util.TextNormalizer;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 字段核验服务。
 *
 * <p>回答一个问题：<b>文档里的这个字段，跟我预期的是不是同一个？</b></p>
 *
 * <p>三条判定路径，从好到差依次降级：</p>
 * <ol>
 *   <li><b>全文批量抽取</b>（主路径）—— 把整份文档拼成一份，一次调用问所有字段。
 *       35 页只调 1 次，秒级返回；</li>
 *   <li><b>逐页抽取</b>（次选）—— 全文太长或抽取失败时用。
 *       按页问，能天然知道命中在哪页，但慢（页数 × 字段数次调用）；</li>
 *   <li><b>全文查找</b>（兜底）—— 不依赖大模型，归一化后在全文里找。
 *       快、免费，但只能处理「文档里字面就有」的情况。</li>
 * </ol>
 *
 * <p>大模型不可用（没配 key / 调用失败 / 全局关闭）时自动退到兜底路径，
 * 不会让整个核验失败 —— 核验是锦上添花，不能反过来拖垮识别。</p>
 */
@Service
public class MatchService {

    private static final Logger log = LoggerFactory.getLogger(MatchService.class);

    /** 摘录上下文的长度，前后各取这么多字符。 */
    private static final int EXCERPT_CONTEXT = 20;

    /** 全文抽取时送给大模型的最大字符数。超了截断 —— 太多反而让模型抓不住重点。 */
    private static final int MAX_FULLTEXT_CHARS = 20000;

    private final FieldExtractService fieldExtractService;

    public MatchService(FieldExtractService fieldExtractService) {
        this.fieldExtractService = fieldExtractService;
    }

    /**
     * 核验一组字段。
     *
     * @param fields 用户填的预期值列表
     * @param pages  识别出来的逐页结果（用于定位页码）
     * @return 每个字段一条结果；输入为空时返回空列表
     */
    public List<MatchResult> match(List<MatchField> fields, List<PdfPageResult> pages) {
        List<MatchResult> results = new ArrayList<>();
        if (fields == null || fields.isEmpty()) {
            return results;
        }

        // 过滤掉没填内容的
        List<MatchField> valid = new ArrayList<>();
        for (MatchField field : fields) {
            if (field != null && StringUtils.isNotBlank(field.getName())
                    && StringUtils.isNotBlank(field.getExpected())) {
                valid.add(field);
            }
        }
        if (valid.isEmpty()) {
            return results;
        }

        List<String> fieldNames = new ArrayList<>();
        for (MatchField field : valid) {
            fieldNames.add(field.getName());
        }

        // 主路径：全文一次性批量抽取（1 次调用）
        Map<String, ExtractedField> extracted = extractFromFullText(pages, fieldNames);
        if (extracted.isEmpty()) {
            // 次选：逐页抽取（慢，但能定位页码）
            extracted = extractFromPages(pages, fieldNames);
        }

        for (MatchField field : valid) {
            MatchResult result = MatchResult.of(field.getName(), field.getExpected());
            ExtractedField found = extracted.get(field.getName());

            if (found != null) {
                result.setMode(MatchResult.Mode.LLM);
                result.setActual(found.getValue());
                result.setConfidence(found.getConfidence());
                result.setMatched(TextNormalizer.isSameValue(field.getExpected(), found.getValue()));
                // 页码：优先用抽取时带来的，否则用抽到的值回原文里定位
                if (found.getPageNumber() == null) {
                    found.setPageNumber(locatePage(found.getValue(), pages));
                }
                result.setPageNumber(found.getPageNumber());
                result.setReason(buildLlmReason(result, field, found));
            } else {
                // 兜底：全文查找
                MatchResult fallback = searchInPages(field, pages);
                if (fallback != null) {
                    results.add(fallback);
                    continue;
                }
                result.setMode(MatchResult.Mode.UNKNOWN);
                result.setMatched(false);
                result.setReason("文档中没有找到「" + field.getName() + "」对应的内容");
            }
            results.add(result);
        }
        return results;
    }

    /**
     * 全文一次性批量抽取。
     *
     * <p>把整份文档拼起来问，比逐页问快一个数量级 ——
     * 35 页逐页问要 35×字段数次调用，全文问只要 1 次。</p>
     */
    private Map<String, ExtractedField> extractFromFullText(List<PdfPageResult> pages, List<String> fieldNames) {
        Map<String, ExtractedField> result = new LinkedHashMap<>();
        if (pages == null || pages.isEmpty()) {
            return result;
        }
        StringBuilder sb = new StringBuilder();
        for (PdfPageResult page : pages) {
            String content = page.getContent();
            if (StringUtils.isBlank(content)) {
                continue;
            }
            sb.append("【第").append(page.getPageNum()).append("页】\n")
              .append(content).append("\n\n");
        }
        if (sb.length() == 0) {
            return result;
        }
        String fullText = TextNormalizer.truncate(sb.toString(), MAX_FULLTEXT_CHARS);
        try {
            List<ExtractedField> extracted = fieldExtractService.extractBatch(fullText, fieldNames);
            for (ExtractedField field : extracted) {
                result.put(field.getFieldName(), field);
            }
        } catch (Exception e) {
            log.warn("[核验] 全文抽取失败: {}", e.getMessage());
        }
        return result;
    }

    /**
     * 逐页调用大模型抽取字段。
     *
     * <p>一个字段一旦在某一页抽到了就停 —— 通常封面或落款页就有，
     * 没必要把 35 页全问一遍。</p>
     */
    private Map<String, ExtractedField> extractFromPages(List<PdfPageResult> pages, List<String> fieldNames) {
        Map<String, ExtractedField> result = new LinkedHashMap<>();
        if (pages == null || pages.isEmpty()) {
            return result;
        }
        for (PdfPageResult page : pages) {
            if (result.size() == fieldNames.size()) {
                break;
            }
            String content = page.getContent();
            if (StringUtils.isBlank(content)) {
                continue;
            }
            for (String fieldName : fieldNames) {
                if (result.containsKey(fieldName)) {
                    continue;
                }
                ExtractedField extracted;
                try {
                    extracted = fieldExtractService.extractFromPage(content, fieldName);
                } catch (Exception e) {
                    log.warn("[核验] 第 {} 页抽取「{}」失败: {}", page.getPageNum(), fieldName, e.getMessage());
                    continue;
                }
                if (extracted != null) {
                    extracted.setPageNumber(page.getPageNum());
                    extracted.setFieldName(fieldName);
                    result.put(fieldName, extracted);
                }
            }
        }
        return result;
    }

    /**
     * 在原文里定位一个值出现在第几页。
     *
     * <p>全文抽取拿不到页码，但抽出来的值总能在原文里找到 ——
     * 找到就说明它确实出自这份文档，顺带给出定位。</p>
     */
    private Integer locatePage(String value, List<PdfPageResult> pages) {
        if (StringUtils.isBlank(value) || pages == null) {
            return null;
        }
        for (PdfPageResult page : pages) {
            if (TextNormalizer.contains(page.getContent(), value)) {
                return page.getPageNum();
            }
        }
        return null;
    }

    /**
     * 兜底路径：归一化后在全文里找。
     *
     * @return 找到返回结果，没找到返回 null
     */
    private MatchResult searchInPages(MatchField field, List<PdfPageResult> pages) {
        if (pages == null) {
            return null;
        }
        for (PdfPageResult page : pages) {
            String content = page.getContent();
            if (StringUtils.isBlank(content)) {
                continue;
            }
            if (TextNormalizer.contains(content, field.getExpected())) {
                MatchResult result = MatchResult.of(field.getName(), field.getExpected());
                result.setMode(MatchResult.Mode.TEXT_SEARCH);
                result.setActual(field.getExpected());
                result.setPageNumber(page.getPageNum());
                result.setMatched(true);
                result.setReason("在第 " + page.getPageNum() + " 页找到「"
                        + TextNormalizer.excerpt(content, field.getExpected(), EXCERPT_CONTEXT) + "」");
                return result;
            }
        }
        return null;
    }

    /**
     * 生成大模型路径的判定说明。
     */
    private String buildLlmReason(MatchResult result, MatchField field, ExtractedField found) {
        StringBuilder sb = new StringBuilder();
        if (found.getPageNumber() != null) {
            sb.append("第 ").append(found.getPageNumber()).append(" 页");
        } else {
            sb.append("文档中");
        }
        if (result.isMatched()) {
            sb.append("的「").append(found.getValue()).append("」与预期值一致");
        } else {
            sb.append("抽到的值是「").append(found.getValue())
              .append("」，与预期的「").append(field.getExpected()).append("」不一致");
        }
        if (found.getConfidence() > 0) {
            sb.append("（置信度 ").append(String.format("%.2f", found.getConfidence())).append("）");
        }
        return sb.toString();
    }
}
