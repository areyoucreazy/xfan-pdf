package com.xfan.pdf.service.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.xfan.pdf.dto.ExtractedField;
import com.xfan.pdf.service.ocr.OcrResultParser;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 从文档全文里抽取指定字段。
 *
 * <p>为什么要用大模型而不是正则：同一个「公司名称」在一份 35 页的 PPT 里
 * 可能出现三种写法（「星尘科技」「北京星尘科技有限公司」「星尘」），
 * 加上 OCR 空格错位，正则几乎必错。大模型能理解上下文，
 * 判断哪个才是「这份文件的主体公司」。</p>
 *
 * <p>做法是<b>按页送、带页码回</b>：每页单独问一次，模型回答「这一页有没有这个字段」，
 * 于是天然知道命中在哪页，不用再回头猜位置。</p>
 *
 * <p>逐页调用的代价：每页一次 LLM 调用。可以接受 ——
 * 纯文本页不参与抽取（本来就有文字层，直接全文查找更快），
 * 只有 OCR 页需要问。</p>
 */
@Service
public class FieldExtractService {

    private static final Logger log = LoggerFactory.getLogger(FieldExtractService.class);

    private final LlmService llmService;

    public FieldExtractService(LlmService llmService) {
        this.llmService = llmService;
    }

    /**
     * 抽取用的系统提示词。
     *
     * <p>要点：只答「有」或「没有」，有就给出原文里出现的那个值，
     * 不要改写、不要补充、不要解释。</p>
     */
    private static final String SYSTEM_PROMPT =
            "你是一个文档字段抽取引擎。用户会给你一页文档内容和要查找的字段名。\n"
            + "请判断这一页里有没有出现该字段。\n"
            + "规则：\n"
            + "1. 如果有，把字段对应的值**原样**摘出来（照抄文档里的写法，不要改写、不要补全、不要翻译）；\n"
            + "2. 如果这一页只有字段名但没有值（比如只有「公司名称：」后面是空的），也把能拿到的部分原样给出；\n"
            + "3. 如果这一页根本没提到这个字段，返回 null；\n"
            + "4. 同一页出现多个候选值时，选最像「该字段正式名称」的那个；\n"
            + "5. 只输出一个 JSON 对象，不要任何解释、前言、markdown 代码块。\n"
            + "输出格式：{\"value\": \"摘出来的值\", \"confidence\": 0.0到1.0之间的数字}\n"
            + "没找到时输出：{\"value\": null, \"confidence\": 0}";

    /**
     * 从一页内容里抽一个字段。
     *
     * @param pageContent 该页正文
     * @param fieldName   字段名
     * @return 抽到的字段；这一页没有则为 null
     */
    public ExtractedField extractFromPage(String pageContent, String fieldName) {
        if (StringUtils.isBlank(pageContent) || StringUtils.isBlank(fieldName)) {
            return null;
        }
        String userMessage = "字段名：" + fieldName + "\n\n本页内容：\n" + pageContent;

        String response = llmService.extractField(SYSTEM_PROMPT, userMessage);
        if (StringUtils.isBlank(response)) {
            return null;
        }
        try {
            JsonNode root = OcrResultParser.mapper().readTree(stripCodeFence(response));
            JsonNode value = root.get("value");
            if (value == null || value.isNull()) {
                return null;
            }
            String text = value.asText("").trim();
            if (text.isEmpty()) {
                return null;
            }
            ExtractedField field = new ExtractedField();
            field.setValue(text);
            field.setConfidence(root.path("confidence").asDouble(0.0));
            return field;
        } catch (Exception e) {
            log.warn("[抽取] 第 {} 页的「{}」解析失败: {}", fieldName, fieldName, e.getMessage());
            return null;
        }
    }

    /**
     * 批量抽取：一次问多个字段。
     *
     * <p>逐字段独立问，模型不用同时顾好几个字段，准确率更高；
     * 代价是调用次数多（页数 × 字段数）。字段数通常是个位数，可接受。</p>
     *
     * @param pageContent 该页正文
     * @param fieldNames  要抽的字段名列表
     * @return 抽到的字段列表（只含抽到的）
     */
    public List<ExtractedField> extractFromPage(String pageContent, List<String> fieldNames) {
        List<ExtractedField> results = new ArrayList<>();
        if (StringUtils.isBlank(pageContent) || fieldNames == null || fieldNames.isEmpty()) {
            return results;
        }
        for (String fieldName : fieldNames) {
            ExtractedField field = extractFromPage(pageContent, fieldName);
            if (field != null) {
                field.setFieldName(fieldName);
                results.add(field);
            }
        }
        return results;
    }

    /**
     * 全文一次性批量抽取 —— 主路径。
     *
     * <p>把整份文档拼起来问所有字段，<b>只调一次模型</b>。
     * 35 页文档逐页问要 35×字段数次调用（实测 142 秒），
     * 全文问只要 1 次（秒级）。</p>
     *
     * <p>页码拿不到 —— 没关系，上层会拿抽出来的值回原文里定位。</p>
     *
     * @param fullText   整份文档的正文
     * @param fieldNames 要抽的字段名列表
     * @return 抽到的字段列表（只含抽到的）
     */
    public List<ExtractedField> extractBatch(String fullText, List<String> fieldNames) {
        List<ExtractedField> results = new ArrayList<>();
        if (StringUtils.isBlank(fullText) || fieldNames == null || fieldNames.isEmpty()) {
            return results;
        }

        StringBuilder fieldList = new StringBuilder();
        for (String fieldName : fieldNames) {
            fieldList.append("- ").append(fieldName).append('\n');
        }
        String userMessage = "要查找的字段：\n" + fieldList
                + "\n请从下面的文档内容中抽取这些字段。只输出一个 JSON 对象，格式：\n"
                + "{\"fields\": [{\"name\": \"字段名\", \"value\": \"抽到的值\", \"confidence\": 0.0}]}\n"
                + "某个字段没找到就整项省略；value 为 null 表示没找到。\n"
                + "文档里没有的字段不要编造。\n\n文档内容：\n" + fullText;

        String response = llmService.extractField(BATCH_SYSTEM_PROMPT, userMessage);
        if (StringUtils.isBlank(response)) {
            return results;
        }
        try {
            JsonNode root = OcrResultParser.mapper().readTree(stripCodeFence(response));
            JsonNode array = root.get("fields");
            if (array == null || !array.isArray()) {
                log.warn("[抽取] 批量抽取返回结构不对");
                return results;
            }
            for (JsonNode item : array) {
                JsonNode name = item.get("name");
                JsonNode value = item.get("value");
                if (name == null || value == null || value.isNull()) {
                    continue;
                }
                String text = value.asText("").trim();
                if (text.isEmpty()) {
                    continue;
                }
                ExtractedField field = new ExtractedField();
                field.setFieldName(name.asText(""));
                field.setValue(text);
                field.setConfidence(item.path("confidence").asDouble(0.0));
                results.add(field);
            }
        } catch (Exception e) {
            log.warn("[抽取] 批量抽取解析失败: {}", e.getMessage());
        }
        return results;
    }

    /**
     * 批量抽取用的系统提示词。
     */
    private static final String BATCH_SYSTEM_PROMPT =
            "你是一个文档字段抽取引擎。用户会给你一份文档内容和若干要查找的字段名。\n"
            + "请从文档中抽取这些字段的值。\n"
            + "规则：\n"
            + "1. 值必须**原样**摘抄文档里的写法，不要改写、不要补全、不要翻译、不要推断；\n"
            + "2. 文档里没有的字段，**整项省略**，绝对不要编造；\n"
            + "3. 同一个字段有多个候选值时，选最像「该字段正式名称」的那个；\n"
            + "4. 只输出一个 JSON 对象，不要任何解释、前言、markdown 代码块。";

    /**
     * 模型有时会给 markdown 代码块包裹，剥掉。
     */
    private String stripCodeFence(String text) {
        String trimmed = text.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstNewline = trimmed.indexOf('\n');
        if (firstNewline < 0) {
            return trimmed;
        }
        int lastFence = trimmed.lastIndexOf("```");
        if (lastFence <= firstNewline) {
            return trimmed;
        }
        return trimmed.substring(firstNewline + 1, lastFence).trim();
    }
}
