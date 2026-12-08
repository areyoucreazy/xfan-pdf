package com.xfan.pdf.config;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * HTTP 客户端工厂。
 *
 * <p>所有对外调用都走这里建 {@link RestTemplate}，因为有一个坑必须统一处理：
 * {@code setBufferRequestBody(true)}。</p>
 *
 * <p>不开这个开关时，Spring 的消息转换器会把请求体直接流式写进 socket，
 * 长度事先未知，于是用 chunked 编码发送（没有 Content-Length）。
 * 而 Python 的 {@code http.server}、以及不少只按 Content-Length 读请求体的内网服务，
 * 遇到 chunked 会认为请求体是空的 —— 服务端正常返回，客户端却在写 body 时被断开，
 * 报出来的是「Error writing request body to server」，跟真实原因完全对不上。</p>
 */
public final class HttpClients {

    private HttpClients() {
    }

    public static RestTemplate create(int connectTimeoutSeconds, int readTimeoutSeconds) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.max(1, connectTimeoutSeconds) * 1000);
        factory.setReadTimeout(Math.max(1, readTimeoutSeconds) * 1000);
        factory.setBufferRequestBody(true);
        return new RestTemplate(factory);
    }
}
