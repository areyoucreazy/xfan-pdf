package com.xfan.pdf.config;

import com.xfan.pdf.model.RecognizeMode;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 识别参数。
 *
 * <p>对应设计文档 §4.2 / §4.4 里的阈值。默认值是「通用文档」的经验值：
 * 30 个有效字符、80% 图像占比、300 DPI。</p>
 *
 * <p>调参建议（文档 §4.2）：票据、表单类文字本来就少，把 min-chars 降到 15~20；
 * 书籍、论文可以升到 50；插图丰富的文档可以把 image-ratio-threshold 调高。</p>
 */
@Component
@ConfigurationProperties(prefix = "pdf.recognition")
public class PdfRecognitionProperties {

    /** 单页有效字符数下限。 */
    private int minChars = 30;

    /** 整页大图面积占比下限，超过则判定为扫描页。 */
    private double imageRatioThreshold = 0.8d;

    /** 页面渲染成图片时的 DPI。 */
    private int renderDpi = 300;

    /** 页面处理策略。 */
    private RecognizeMode mode = RecognizeMode.AUTO;

    /** 是否默认开启大模型后处理。默认关闭，OCR 场景按需在请求里打开。 */
    private boolean llmEnabledByDefault = false;

    /**
     * 单次识别的总时间预算（秒）。
     *
     * <p>为什么需要：熔断只在「连接级失败」时触发。可要是 OCR 服务能连上、
     * 却慢得要命（每页 30 秒），35 页就是 17 分钟 —— 前端看着就是一直转圈。
     * 这个预算是最后一道闸：超了就把剩下的页按「超时」标记掉并返回，
     * 已经识别出来的内容照常给出去。</p>
     *
     * <p>设为 0 表示不限制。</p>
     */
    private int totalTimeoutSeconds = 300;

    public int getMinChars() {
        return minChars;
    }

    public void setMinChars(int minChars) {
        this.minChars = minChars;
    }

    public double getImageRatioThreshold() {
        return imageRatioThreshold;
    }

    public void setImageRatioThreshold(double imageRatioThreshold) {
        this.imageRatioThreshold = imageRatioThreshold;
    }

    public int getRenderDpi() {
        return renderDpi;
    }

    public void setRenderDpi(int renderDpi) {
        this.renderDpi = renderDpi;
    }

    public RecognizeMode getMode() {
        return mode;
    }

    public void setMode(RecognizeMode mode) {
        this.mode = mode == null ? RecognizeMode.AUTO : mode;
    }

    public boolean isLlmEnabledByDefault() {
        return llmEnabledByDefault;
    }

    public void setLlmEnabledByDefault(boolean llmEnabledByDefault) {
        this.llmEnabledByDefault = llmEnabledByDefault;
    }

    public int getTotalTimeoutSeconds() {
        return totalTimeoutSeconds;
    }

    public void setTotalTimeoutSeconds(int totalTimeoutSeconds) {
        this.totalTimeoutSeconds = totalTimeoutSeconds;
    }
}
