package com.xfan.pdf.common;

/**
 * OCR 调用失败（服务不可达、鉴权失败、返回格式不对等）。
 *
 * <p>扫描页识别失败时抛出，由编排层捕获后降级：保留错误信息，继续处理后面的页。</p>
 *
 * <p>「连接级失败」要单独标出来：{@link #isConnectionLevel()} 为 true 表示
 * 服务根本连不上（连接被拒 / 主机不可达 / 读超时），而不是「连上了但返回了错误内容」。</p>
 *
 * <p>为什么要区分：连不上的话，后面的每一页都会以同样的方式失败，
 * 每页都要等满一个超时周期。35 页文档 × 30 秒 = 十几分钟的黑屏等待。
 * 编排层据此熔断，第一页失败后就不再重试剩下的页。</p>
 */
public class OcrException extends PdfRecognitionException {

    /** 是否连接级失败（服务不可达），true 表示可以熔断、后续页不必再试。 */
    private final boolean connectionLevel;

    public OcrException(String message) {
        this(message, false, null);
    }

    public OcrException(String message, Throwable cause) {
        this(message, false, cause);
    }

    private OcrException(String message, boolean connectionLevel, Throwable cause) {
        super(message, cause);
        this.connectionLevel = connectionLevel;
    }

    /**
     * 构造一个连接级失败（服务不可达，可以熔断）。
     */
    public static OcrException connectionLevel(String message, Throwable cause) {
        OcrException e = new OcrException(message, true, cause);
        return e;
    }

    public boolean isConnectionLevel() {
        return connectionLevel;
    }
}
