package com.xfan.pdf.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 配置绑定测试。
 *
 * <p>守的是一个真踩过的坑：Java 字段叫 {@code privateConfig} 时，
 * Spring 的绑定名是 {@code private-config}，而 yml 里写的是 {@code ocr.private.url} ——
 * 两边对不上，{@code @ConfigurationProperties} 又是默认忽略绑不上的字段，
 * 于是配置项被静默忽略，只剩 Java 里的默认值生效，看着「配了但没反应」。</p>
 *
 * <p>所以这里不测「默认值是什么」，只测「yml 里写的能不能真的绑上去」。</p>
 */
@SpringBootTest(properties = {
        "ocr.type=private",
        "ocr.private.url=http://ocr.example.internal:8080/ocr/recognize",
        "ocr.private.timeout-seconds=17"
})
class OcrPropertiesBindingTest {

    @Autowired
    private OcrProperties properties;

    @Test
    @DisplayName("ocr.private.url 能绑到 getPrivate().getUrl()")
    void privateUrlIsBound() {
        assertEquals("http://ocr.example.internal:8080/ocr/recognize",
                properties.getPrivate().getUrl(),
                "ocr.private.url 没有绑上 —— 检查 OcrProperties 的 getter/setter 名字");
    }

    @Test
    @DisplayName("ocr.private.timeout-seconds 能绑上")
    void privateTimeoutIsBound() {
        assertEquals(17, properties.getPrivate().getTimeoutSeconds(),
                "ocr.private.timeout-seconds 没有绑上");
    }

    @Test
    @DisplayName("ocr.type 能绑上")
    void typeIsBound() {
        assertEquals("private", properties.getType());
    }
}
