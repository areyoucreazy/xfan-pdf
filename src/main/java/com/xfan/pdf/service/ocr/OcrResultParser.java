package com.xfan.pdf.service.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xfan.pdf.common.OcrException;
import com.xfan.pdf.dto.OcrLine;
import com.xfan.pdf.dto.OcrResult;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * OCR 返回体的宽松解析。
 *
 * <p>不同厂商的返回结构差异很大：百度是 {@code words_result} + {@code location}，
 * 私有化服务各家自定。这里做成「多字段名兜底」，能认几种认几种，
 * 认不出来至少把纯文本取出来，不让整页失败。</p>
 */
public final class OcrResultParser {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 全文文本可能出现的字段名，按优先级排。 */
    private static final String[] TEXT_FIELDS = {"text", "fullText", "full_text", "content", "result"};

    /** 行级明细可能出现的字段名。 */
    private static final String[] LINE_FIELDS = {"lines", "words_result", "wordsResult", "items"};

    private OcrResultParser() {
    }

    public static ObjectMapper mapper() {
        return MAPPER;
    }

    /**
     * 从返回体里解析出标准化结果。
     *
     * @param body 返回体 JSON 字符串
     * @return 解析结果
     * @throws OcrException 返回体不是合法 JSON 时抛出
     */
    public static OcrResult parse(String body) {
        JsonNode root;
        try {
            root = MAPPER.readTree(body);
        } catch (Exception e) {
            throw new OcrException("OCR 返回内容不是合法 JSON: " + preview(body), e);
        }
        if (root == null || root.isNull()) {
            throw new OcrException("OCR 返回内容为空");
        }
        // 有些服务会把错误信息放在 body 里
        JsonNode errorCode = root.get("error_code");
        if (errorCode != null && !errorCode.isNull() && errorCode.asInt(0) != 0) {
            throw new OcrException("OCR 返回错误 " + errorCode.asText()
                    + ": " + root.path("error_msg").asText("未知错误"));
        }
        if (root.has("error")) {
            throw new OcrException("OCR 返回错误: " + root.path("error").asText("未知错误"));
        }

        String fullText = readText(root);
        List<OcrLine> lines = readLines(root);
        if (fullText.isEmpty() && !lines.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (OcrLine line : lines) {
                sb.append(line.getText()).append('\n');
            }
            fullText = sb.toString().trim();
        }
        return new OcrResult(fullText, lines);
    }

    private static String readText(JsonNode root) {
        for (String field : TEXT_FIELDS) {
            JsonNode node = root.get(field);
            if (node != null && node.isTextual() && !node.asText().trim().isEmpty()) {
                return node.asText().trim();
            }
        }
        return "";
    }

    private static List<OcrLine> readLines(JsonNode root) {
        List<OcrLine> lines = new ArrayList<>();
        for (String field : LINE_FIELDS) {
            JsonNode array = root.get(field);
            if (array == null || !array.isArray()) {
                continue;
            }
            for (JsonNode item : array) {
                OcrLine line = readLine(item);
                if (line != null) {
                    lines.add(line);
                }
            }
            if (!lines.isEmpty()) {
                break;
            }
        }
        return lines;
    }

    private static OcrLine readLine(JsonNode item) {
        if (item == null || !item.isObject()) {
            return null;
        }
        String text = null;
        for (String field : TEXT_FIELDS) {
            JsonNode node = item.get(field);
            if (node != null && node.isTextual()) {
                text = node.asText();
                break;
            }
        }
        if (text == null) {
            return null;
        }
        JsonNode loc = item.get("location");
        if (loc == null) {
            loc = item.get("box");
        }
        int x = 0;
        int y = 0;
        int width = 0;
        int height = 0;
        if (loc != null && loc.isObject()) {
            x = loc.path("left").asInt(0);
            y = loc.path("top").asInt(0);
            width = loc.path("width").asInt(0);
            height = loc.path("height").asInt(0);
        } else if (loc != null && loc.isArray() && loc.size() >= 4) {
            // 百度高精度的另一种返回：[[x1,y1],[x2,y2],[x3,y3],[x4,y4]]
            Iterator<JsonNode> it = loc.iterator();
            JsonNode first = it.next();
            JsonNode last = null;
            while (it.hasNext()) {
                last = it.next();
            }
            if (first != null && first.isArray() && first.size() >= 2) {
                x = first.get(0).asInt(0);
                y = first.get(1).asInt(0);
            }
            if (last != null && last.isArray() && last.size() >= 2) {
                width = last.get(0).asInt(0) - x;
                height = last.get(1).asInt(0) - y;
            }
        }
        return new OcrLine(text, x, y, width, height);
    }

    private static String preview(String body) {
        if (body == null) {
            return "null";
        }
        return body.length() > 200 ? body.substring(0, 200) + "..." : body;
    }
}
