package com.xfan.pdf.common;

/**
 * 识别过程中的业务异常。
 *
 * <p>只在「整份文档没法处理」时抛出（例如文件不存在、密码错误、不是 PDF）；
 * 单页失败不会中断整份文档，会把错误写进 {@code PdfPageResult.error}。</p>
 */
public class PdfRecognitionException extends RuntimeException {

    public PdfRecognitionException(String message) {
        super(message);
    }

    public PdfRecognitionException(String message, Throwable cause) {
        super(message, cause);
    }
}
