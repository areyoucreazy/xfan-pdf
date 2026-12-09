package com.xfan.pdf.service.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.xfan.pdf.common.BoundedCall;
import com.xfan.pdf.config.HttpClients;
import com.xfan.pdf.config.LlmProperties;
import com.xfan.pdf.service.ocr.OcrResultParser;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MiniMax 大模型后处理实现（OpenAI 兼容协议）。
 *
 * <p>换厂商只要改 {@code llm.base-url} 与 {@code llm.chat-model}：
 * DeepSeek 是 {@code https://api.deepseek.com/v1} + {@code deepseek-chat}，
 * 千问是 dashscope 的 compatible-mode 地址。</p>
 *
 * <p>两个坑：</p>
 * <ol>
 *   <li>MiniMax 的 reasoning 与 content 共享 max_tokens，思考吃光额度正文就是空的，
 *       所以默认把 reasoning_effort 压到 low；</li>
 *   <li>正文为空（content 为 null）时要当成失败降级，不能拿空串覆盖 OCR 结果。</li>
 * </ol>
 */
@Service
@ConditionalOnProperty(name = "llm.provider", havingValue = "minimax", matchIfMissing = true)
public class MiniMaxLlmService implements LlmService {

    private static final Logger log = LoggerFactory.getLogger(MiniMaxLlmService.class);

    private static final String SYSTEM_PROMPT =
            "你是一个文档 OCR 后处理引擎。用户会给你一段从扫描件里识别出来的原始文本，"
                    + "文本可能有识别错误、被错误断行、段落顺序错乱、页眉页脚混入等问题。\n"
                    + "请按下面的要求输出处理后的正文：\n"
                    + "1. 修正明显的 OCR 错字（例如形近字、数字与字母混淆），不要改动专有名词的正确写法；\n"
                    + "2. 把被错误断开的句子接回一起，把同一段的文字合并成完整段落；\n"
                    + "3. 按语义顺序还原段落，去掉重复的页眉、页脚、页码；\n"
                    + "4. 保留原有的章节标题与编号层级，用「#」「##」标注标题；\n"
                    + "5. 表格用 Markdown 表格表示；\n"
                    + "6. 只输出处理后的正文，不要加任何解释、前言、总结或代码块包裹。\n"
                    + "如果原文信息不足以判断，就保持原样，不要编造内容。";

    private final LlmProperties properties;
    private final RestTemplate restTemplate;

    public MiniMaxLlmService(LlmProperties properties) {
        this.properties = properties;
        this.restTemplate = HttpClients.create(10, properties.getTimeoutSeconds());
    }

    @Override
    public String polishOcrText(String rawText) {
        if (!properties.isEnabled()) {
            log.debug("[LLM] 全局开关关闭（llm.enabled=false），跳过大模型后处理");
            return null;
        }
        if (StringUtils.isBlank(rawText)) {
            return null;
        }
        if (StringUtils.isBlank(properties.getApiKey())) {
            log.warn("[LLM] 未配置 API Key，跳过大模型后处理");
            return null;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getChatModel());
        body.put("temperature", properties.getTemperature());
        body.put("max_tokens", properties.getMaxTokens());
        if (StringUtils.isNotBlank(properties.getReasoningEffort())) {
            body.put("reasoning_effort", properties.getReasoningEffort());
        }
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(message("system", SYSTEM_PROMPT));
        messages.add(message("user", rawText));
        body.put("messages", messages);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(properties.getApiKey());

        // 序列化成字节再发，保证带上 Content-Length（见 HttpClients 的说明）
        byte[] payload;
        try {
            payload = OcrResultParser.mapper().writeValueAsBytes(body);
        } catch (Exception e) {
            log.warn("[LLM] 构造请求失败，降级返回原始 OCR 文本: {}", e.getMessage());
            return null;
        }
        headers.setContentLength(payload.length);

        String url = StringUtils.removeEnd(properties.getBaseUrl(), "/") + "/chat/completions";
        try {
            // 业务层超时兜底：socket 读超时管不到「对端不读 body」导致的写阻塞
            String responseBody = BoundedCall.call("大模型接口 (" + url + ")",
                    properties.getTimeoutSeconds(), () -> {
                        ResponseEntity<String> entity = restTemplate.exchange(
                                url, org.springframework.http.HttpMethod.POST,
                                new HttpEntity<>(payload, headers), String.class);
                        return entity.getBody();
                    });
            String content = extractContent(responseBody);
            if (StringUtils.isBlank(content)) {
                log.warn("[LLM] 返回正文为空，按失败降级（可能是推理额度吃满了 max_tokens）");
                return null;
            }
            return content.trim();
        } catch (RestClientException e) {
            log.warn("[LLM] 调用失败，降级返回原始 OCR 文本: {}", e.getMessage());
            return null;
        } catch (Exception e) {
            log.warn("[LLM] 处理失败，降级返回原始 OCR 文本: {}", e.getMessage());
            return null;
        }
    }

    private Map<String, String> message(String role, String content) {
        Map<String, String> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }

    @Override
    public String extractField(String systemPrompt, String userMessage) {
        if (!properties.isEnabled()) {
            log.debug("[LLM] 全局开关关闭，跳过字段抽取");
            return null;
        }
        if (StringUtils.isBlank(properties.getApiKey())) {
            log.warn("[LLM] 未配置 API Key，跳过字段抽取");
            return null;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getChatModel());
        body.put("temperature", properties.getTemperature());
        body.put("max_tokens", properties.getMaxTokens());
        if (StringUtils.isNotBlank(properties.getReasoningEffort())) {
            body.put("reasoning_effort", properties.getReasoningEffort());
        }
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(message("system", systemPrompt));
        messages.add(message("user", userMessage));
        body.put("messages", messages);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(properties.getApiKey());

        byte[] payload;
        try {
            payload = OcrResultParser.mapper().writeValueAsBytes(body);
        } catch (Exception e) {
            log.warn("[LLM] 构造抽取请求失败: {}", e.getMessage());
            return null;
        }
        headers.setContentLength(payload.length);

        String url = StringUtils.removeEnd(properties.getBaseUrl(), "/") + "/chat/completions";
        try {
            String responseBody = BoundedCall.call("大模型抽取接口 (" + url + ")",
                    properties.getTimeoutSeconds(), () -> {
                        ResponseEntity<String> entity = restTemplate.exchange(
                                url, org.springframework.http.HttpMethod.POST,
                                new HttpEntity<>(payload, headers), String.class);
                        return entity.getBody();
                    });
            String content = extractContent(responseBody);
            if (StringUtils.isBlank(content)) {
                log.warn("[LLM] 抽取返回正文为空，按失败处理");
                return null;
            }
            return content.trim();
        } catch (RestClientException e) {
            log.warn("[LLM] 抽取调用失败: {}", e.getMessage());
            return null;
        } catch (Exception e) {
            log.warn("[LLM] 抽取处理失败: {}", e.getMessage());
            return null;
        }
    }

    private String extractContent(String body) {
        if (StringUtils.isBlank(body)) {
            return null;
        }
        try {
            JsonNode root = OcrResultParser.mapper().readTree(body);
            if (root.has("error")) {
                log.warn("[LLM] 接口返回错误: {}", root.path("error").toString());
                return null;
            }
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.size() == 0) {
                return null;
            }
            JsonNode message = choices.get(0).path("message");
            JsonNode content = message.get("content");
            return content == null || content.isNull() ? null : content.asText("");
        } catch (Exception e) {
            log.warn("[LLM] 响应解析失败: {}", e.getMessage());
            return null;
        }
    }
}
