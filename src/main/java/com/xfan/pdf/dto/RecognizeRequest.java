package com.xfan.pdf.dto;

/**
 * 识别请求参数（对应 multipart 表单里的非文件字段）。
 */
public class RecognizeRequest {

    /** PDF 密码，标准密码加密的文档需要。 */
    private String password;

    /** 是否启用大模型后处理（OCR 纠错 / 版式还原）。默认 false，节省算力。 */
    private boolean enableLlm;

    /** 覆盖配置里的阈值：单页有效字符数下限。 */
    private Integer minChars;

    /** 覆盖配置里的阈值：整页大图面积占比下限。 */
    private Double imageRatioThreshold;

    /** 覆盖配置里的阈值：页面渲染 DPI。 */
    private Integer renderDpi;

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public boolean isEnableLlm() {
        return enableLlm;
    }

    public void setEnableLlm(boolean enableLlm) {
        this.enableLlm = enableLlm;
    }

    public Integer getMinChars() {
        return minChars;
    }

    public void setMinChars(Integer minChars) {
        this.minChars = minChars;
    }

    public Double getImageRatioThreshold() {
        return imageRatioThreshold;
    }

    public void setImageRatioThreshold(Double imageRatioThreshold) {
        this.imageRatioThreshold = imageRatioThreshold;
    }

    public Integer getRenderDpi() {
        return renderDpi;
    }

    public void setRenderDpi(Integer renderDpi) {
        this.renderDpi = renderDpi;
    }
}
