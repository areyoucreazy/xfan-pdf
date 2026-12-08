package com.xfan.pdf.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * OCR 相关配置。
 *
 * <p>对应设计文档 §6.3。{@code ocr.type} 是切换开关：</p>
 * <ul>
 *   <li>{@code private}（默认）：HTTP 调公司内部部署的 OCR 服务；</li>
 *   <li>{@code cloud}：调百度智能云通用印刷体识别，用于 Demo 快速验证。</li>
 * </ul>
 */
@Component
@ConfigurationProperties(prefix = "ocr")
public class OcrProperties {

    /** 切换项：private / cloud。 */
    private String type = "private";

    /**
     * 私有化 OCR 配置。
     *
     * <p>字段名不能叫 {@code private}（Java 关键字），但 JavaBean 属性名可以 ——
     * {@code getPrivate()} / {@code setPrivate()} 对应 Spring 的属性名 {@code private}，
     * 于是配置项就是 {@code ocr.private.url}，环境变量是 {@code OCR_PRIVATE_URL}。</p>
     *
     * <p>踩过的坑：早期这里叫 {@code privateConfig}，绑定名是 {@code private-config}，
     * 而 yml 里写的是 {@code ocr.private.url} —— 两边对不上，
     * {@code @ConfigurationProperties} 默认忽略无法绑定的字段，
     * 于是 yml 和环境变量都被静默忽略，只剩 Java 里的默认值生效。改名字要连带一起改。</p>
     */
    private Private privateOcr = new Private();

    /** 百度云端 OCR 配置。 */
    private Baidu baidu = new Baidu();

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Private getPrivate() {
        return privateOcr;
    }

    public void setPrivate(Private privateOcr) {
        this.privateOcr = privateOcr;
    }

    public Baidu getBaidu() {
        return baidu;
    }

    public void setBaidu(Baidu baidu) {
        this.baidu = baidu;
    }

    /** 私有化 OCR 服务地址。 */
    public static class Private {

        /** OCR 服务完整地址，例如 http://your-private-ocr/api/recognize */
        private String url = "http://localhost:9000/api/recognize";

        /** 超时秒数。 */
        private int timeoutSeconds = 30;

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }
    }

    /** 百度智能云 OCR 配置。 */
    public static class Baidu {

        /** API Key，从环境变量读，不要写进仓库。 */
        private String apiKey;

        /** Secret Key，从环境变量读。 */
        private String secretKey;

        /** 接口域名。 */
        private String endpoint = "https://aip.baidubce.com";

        /** 通用印刷体识别接口路径。 */
        private String path = "/rest/2.0/ocr/v1/accurate_basic";

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getSecretKey() {
            return secretKey;
        }

        public void setSecretKey(String secretKey) {
            this.secretKey = secretKey;
        }

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }

        public String getPath() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }
    }
}
