package com.xfan.pdf.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

/**
 * 默认 HTTP 客户端。
 *
 * <p>OCR 与大模型各自按需建自己的实例（超时不同），这里提供一个通用兜底。
 * 为什么要自己建而不是用 {@code RestTemplateBuilder}，见 {@link HttpClients} 的说明。</p>
 */
@Configuration
public class HttpClientConfig {

    @Bean
    public RestTemplate restTemplate() {
        return HttpClients.create(10, 60);
    }
}
