package com.xfan.pdf.service.ocr;

import com.xfan.pdf.common.OcrException;
import com.xfan.pdf.common.RemoteFailureClassifier;
import com.xfan.pdf.config.HttpClients;
import com.xfan.pdf.config.OcrProperties;
import com.xfan.pdf.dto.OcrResult;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * 百度智能云 OCR 实现（通用印刷体识别）。
 *
 * <p>对应设计文档 §6。Demo 阶段没条件部署私有化模型时，用它快速验证全链路。</p>
 *
 * <p>两个要注意的点：</p>
 * <ol>
 *   <li>图片参数要的是 <b>base64url</b>（URL 安全、不带补位），不是普通 base64；</li>
 *   <li>access_token 有有效期，必须缓存起来复用，不能每页换一次（换一次就是一次鉴权请求）。</li>
 * </ol>
 */
@Service
@ConditionalOnProperty(name = "ocr.type", havingValue = "cloud")
public class BaiduCloudOcrService implements OcrService {

    private static final Logger log = LoggerFactory.getLogger(BaiduCloudOcrService.class);

    private final OcrProperties properties;
    private final RestTemplate restTemplate;

    /** 缓存的 access_token。 */
    private String cachedToken;

    /** token 过期时间戳（毫秒）。 */
    private long tokenExpireAt = 0L;

    public BaiduCloudOcrService(OcrProperties properties) {
        this.properties = properties;
        this.restTemplate = HttpClients.create(10, 60);
    }

    @Override
    public OcrResult recognize(byte[] imageBytes) {
        OcrProperties.Baidu config = properties.getBaidu();
        if (StringUtils.isBlank(config.getApiKey()) || StringUtils.isBlank(config.getSecretKey())) {
            throw new OcrException("百度 OCR 未配置密钥，请设置环境变量 BAIDU_OCR_API_KEY / BAIDU_OCR_SECRET_KEY");
        }

        String url = UriComponentsBuilder.fromHttpUrl(config.getEndpoint())
                .path(config.getPath())
                .queryParam("access_token", getAccessToken())
                .build()
                .toUriString();

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("image", base64Url(imageBytes));
        form.add("words", "true");
        form.add("line_info", "true");
        form.add("detect_direction", "true");
        form.add("paragraph", "false");

        // 手动拼表单体并带上 Content-Length：
        // 交给 RestTemplate 直接发 MultiValueMap 会变成 chunked 编码，
        // 百度这边读不到请求体，报出来的是莫名其妙的「参数为空」。
        byte[] payload = encodeForm(form).getBytes(StandardCharsets.UTF_8);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.setContentLength(payload.length);

        String response;
        try {
            ResponseEntity<String> entity = restTemplate.exchange(
                    url, org.springframework.http.HttpMethod.POST,
                    new HttpEntity<>(payload, headers), String.class);
            response = entity.getBody();
        } catch (RestClientException e) {
            String reason = RemoteFailureClassifier.describe(e);
            String message = "百度 OCR 调用失败: " + reason;
            if (RemoteFailureClassifier.isConnectionLevel(e)) {
                throw OcrException.connectionLevel(message, e);
            }
            throw new OcrException(message, e);
        }
        if (response == null || response.trim().isEmpty()) {
            throw new OcrException("百度 OCR 返回空内容");
        }
        log.debug("[OCR] 百度云端识别完成，响应长度 {}", response.length());
        return OcrResultParser.parse(response);
    }

    /**
     * 获取 access_token，带缓存。
     */
    private synchronized String getAccessToken() {
        long now = System.currentTimeMillis();
        if (cachedToken != null && now < tokenExpireAt) {
            return cachedToken;
        }
        OcrProperties.Baidu config = properties.getBaidu();
        String url = UriComponentsBuilder.fromHttpUrl(config.getEndpoint())
                .path("/oauth/2.0/token")
                .queryParam("grant_type", "client_credentials")
                .queryParam("client_id", config.getApiKey())
                .queryParam("client_secret", config.getSecretKey())
                .build()
                .toUriString();
        String body;
        try {
            ResponseEntity<String> entity = restTemplate.getForEntity(url, String.class);
            body = entity.getBody();
        } catch (RestClientException e) {
            throw new OcrException("百度 OCR 鉴权失败: " + e.getMessage(), e);
        }
        try {
            com.fasterxml.jackson.databind.JsonNode root =
                    OcrResultParser.mapper().readTree(body == null ? "" : body);
            String token = root.path("access_token").asText("");
            if (token.isEmpty()) {
                throw new OcrException("百度 OCR 鉴权失败: " + root.path("error_description").asText("未拿到 access_token"));
            }
            long expiresIn = root.path("expires_in").asLong(2592000L);
            // 提前 5 分钟过期，避免边界上拿到失效 token
            this.tokenExpireAt = now + Math.max(0, expiresIn - 300) * 1000L;
            this.cachedToken = token;
            return token;
        } catch (OcrException e) {
            throw e;
        } catch (Exception e) {
            throw new OcrException("百度 OCR 鉴权返回解析失败", e);
        }
    }

    /**
     * 百度要求的 base64url 编码：URL 安全字符表 + 不带补位。
     */
    private String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * 表单体转成 {@code a=1&b=2} 的字符串，值做 URL 编码。
     */
    private String encodeForm(MultiValueMap<String, String> form) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<String>> entry : form.entrySet()) {
            for (String value : entry.getValue()) {
                if (sb.length() > 0) {
                    sb.append('&');
                }
                sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                        .append('=')
                        .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
            }
        }
        return sb.toString();
    }
}
