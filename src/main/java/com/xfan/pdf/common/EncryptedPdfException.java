package com.xfan.pdf.common;

/**
 * PDF 已加密但密码不正确 / 未提供密码。
 */
public class EncryptedPdfException extends PdfRecognitionException {

    public EncryptedPdfException(String message) {
        super(message);
    }

    public EncryptedPdfException(String message, Throwable cause) {
        super(message, cause);
    }
}
