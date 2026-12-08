package com.xfan.pdf.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 大模型后处理配置。
 *
 * <p>走 OpenAI 兼容协议，MiniMax / DeepSeek / 千问 / 本地模型都能接，
 * 换厂商只要改 base-url 与 model。</p>
 */
@Component
@ConfigurationProperties(prefix = "llm")
public class LlmProperties {

    /**
     * 全局总开关：关掉就完全不用大模型（请求参数 {@code enableLlm} 也不生效）。
     *
     * <p>默认 true —— 大模型默认是「按需」的：不开总开关时，
     * 只有请求里显式带 {@code enableLlm=true} 才会调用，
     * 纯文本提取场景一分钱不花。</p>
     *
     * <p>这个开关以前是死配置：yml 里配了 {@code LLM_ENABLED}，代码里从没读过，
     * 设成 true 也没人用。现在是真开关，部署时想彻底禁掉大模型就设 {@code LLM_ENABLED=false}。</p>
     */
    private boolean enabled = true;

    /** 服务商标记，目前只有 minimax 一个实现，留作扩展位。 */
    private String provider = "minimax";

    /** API Key，从环境变量读。 */
    private String apiKey;

    /** OpenAI 兼容接口的 base url，例如 https://api.minimax.io/v1 */
    private String baseUrl = "https://api.minimax.io/v1";

    /** 模型名。 */
    private String chatModel = "MiniMax-M3.1-Flash";

    private double temperature = 0.3d;

    private int maxTokens = 4096;

    /** 超时秒数。 */
    private int timeoutSeconds = 60;

    /**
     * 推理强度。MiniMax 的 reasoning 和 content 共享 max_tokens，
     * 不压低会把额度全花在思考上，导致正文为空，所以默认 low。
     */
    private String reasoningEffort = "low";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getChatModel() {
        return chatModel;
    }

    public void setChatModel(String chatModel) {
        this.chatModel = chatModel;
    }

    public double getTemperature() {
        return temperature;
    }

    public void setTemperature(double temperature) {
        this.temperature = temperature;
    }

    public int getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(int maxTokens) {
        this.maxTokens = maxTokens;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }

    public String getReasoningEffort() {
        return reasoningEffort;
    }

    public void setReasoningEffort(String reasoningEffort) {
        this.reasoningEffort = reasoningEffort;
    }
}
