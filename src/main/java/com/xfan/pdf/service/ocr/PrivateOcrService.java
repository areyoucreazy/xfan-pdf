package com.xfan.pdf.service.ocr;

import com.xfan.pdf.common.BoundedCall;
import com.xfan.pdf.common.OcrException;
import com.xfan.pdf.common.RemoteFailureClassifier;
import com.xfan.pdf.config.HttpClients;
import com.xfan.pdf.config.OcrProperties;
import com.xfan.pdf.dto.OcrResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 私有化 OCR 实现：HTTP 调公司内部部署的 OCR 模型服务。
 *
 * <p>对应设计文档 §4.5 的第 1 个内置实现，生产环境默认走这条链路。</p>
 *
 * <p>约定（内部服务按这个契约实现即可，换实现只要接口不变）：</p>
 * <pre>
 * POST {ocr.private.url}
 * Content-Type: application/json
 * {"imageBase64": "&lt;图片的 base64&gt;", "format": "png"}
 *
 * 返回（字段名容错，text / fullText / content 都认）：
 * {"text": "识别出的全文", "lines": [{"text": "第一行", "x": 10, "y": 20, "width": 300, "height": 40}]}
 * </pre>
 */
@Service
@ConditionalOnProperty(name = "ocr.type", havingValue = "private", matchIfMissing = true)
public class PrivateOcrService implements OcrService {

    private static final Logger log = LoggerFactory.getLogger(PrivateOcrService.class);

    private final OcrProperties properties;
    private final RestTemplate restTemplate;

    public PrivateOcrService(OcrProperties properties) {
        this.properties = properties;
        this.restTemplate = HttpClients.create(10, properties.getPrivate().getTimeoutSeconds());
    }

    @Override
    public OcrResult recognize(byte[] imageBytes) {
        String url = properties.getPrivate().getUrl();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("imageBase64", Base64.getEncoder().encodeToString(imageBytes));
        body.put("format", "png");

        // 序列化成字节再发：这样请求体长度确定，Content-Length 一定带上。
        // 直接把 Map 交给 RestTemplate 会走流式序列化，变成 chunked 编码，
        // 对方只按 Content-Length 读 body 的话会读到一个空请求体。
        byte[] payload;
        try {
            payload = OcrResultParser.mapper().writeValueAsBytes(body);
        } catch (Exception e) {
            throw new OcrException("构造 OCR 请求失败: " + e.getMessage(), e);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setContentLength(payload.length);

        int timeout = properties.getPrivate().getTimeoutSeconds();
        String response;
        try {
            // 业务层超时兜底：socket 读超时管不到「对端不读 body」导致的写阻塞
            response = BoundedCall.call("私有化 OCR 服务 (" + url + ")", timeout, () -> {
                ResponseEntity<String> entity = restTemplate.exchange(
                        url, org.springframework.http.HttpMethod.POST,
                        new HttpEntity<>(payload, headers), String.class);
                return entity.getBody();
            });
        } catch (RestClientException e) {
            throw wrap(url, e);
        } catch (BoundedCall.DeadlineExceededException e) {
            throw OcrException.connectionLevel("私有化 OCR 服务调用超时 (" + url + "): " + e.getMessage(), e);
        } catch (Exception e) {
            throw new OcrException("私有化 OCR 服务调用失败 (" + url + "): " + e.getMessage(), e);
        }
        if (response == null || response.trim().isEmpty()) {
            throw new OcrException("私有化 OCR 服务返回空内容 (" + url + ")");
        }
        // 服务端出错时可能返回 {"error": "...", "detail": "..."} 而不是识别结果，
        // 把它读出来才有排查价值 —— 否则只能看到一句「解析失败」。
        String error = readErrorDetail(response);
        if (error != null) {
            throw new OcrException("私有化 OCR 服务返回错误 (" + url + "): " + error);
        }
        log.debug("[OCR] 私有化识别完成，响应长度 {}", response.length());
        return OcrResultParser.parse(response);
    }

    /**
     * 读出服务端返回的错误详情；不是错误响应则返回 null。
     */
    private String readErrorDetail(String response) {
        try {
            com.fasterxml.jackson.databind.JsonNode root =
                    OcrResultParser.mapper().readTree(response);
            if (root == null || !root.has("error")) {
                return null;
            }
            String title = root.path("error").asText("");
            String detail = root.path("detail").asText("");
            return detail.isEmpty() ? title : title + " —— " + detail;
        } catch (Exception e) {
            return null;   // 不是 JSON 或者格式不对，交给解析器处理
        }
    }

    /**
     * 包装调用异常：区分「连不上」（连接级，可以熔断）与「连上了但返回有问题」。
     */
    private OcrException wrap(String url, RestClientException e) {
        String reason = RemoteFailureClassifier.describe(e);
        String message = "私有化 OCR 服务调用失败 (" + url + "): " + reason;
        if (RemoteFailureClassifier.isConnectionLevel(e)) {
            return OcrException.connectionLevel(message, e);
        }
        return new OcrException(message, e);
    }

    /**
     * 备用：改成 multipart 上传的服务可以直接用这个方法。
     */
    public OcrResult recognizeByMultipart(byte[] imageBytes) {
        String url = properties.getPrivate().getUrl();
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return "page.png";
            }
        });
        try {
            ResponseEntity<String> entity = restTemplate.exchange(
                    url, org.springframework.http.HttpMethod.POST,
                    new HttpEntity<>(body), String.class);
            return OcrResultParser.parse(entity.getBody());
        } catch (RestClientException e) {
            throw wrap(url, e);
        }
    }
}
