package com.xfan.pdf.util;

import com.xfan.pdf.common.EncryptedPdfException;
import com.xfan.pdf.common.PdfRecognitionException;
import org.apache.commons.lang3.StringUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;

import java.io.File;
import java.io.IOException;

/**
 * PDF 加载与解密。
 *
 * <p>对应设计文档 §4.1。关键点：先不带密码加载，PDFBox 对加密文档会抛
 * {@link InvalidPasswordException}，这时才用用户给的密码重试一次。
 * 直接无条件带密码加载会踩坑 —— 很多未加密文档对非空密码会直接报「密码错误」。</p>
 */
public final class PdfLoader {

    private PdfLoader() {
    }

    /**
     * 从文件路径加载 PDF，必要时用密码解密。
     *
     * @param filePath PDF 路径
     * @param password 密码，可为空
     * @return 已解密的文档对象，调用方负责 close
     */
    public static PDDocument loadDecryptedDocument(String filePath, String password) throws IOException {
        if (StringUtils.isBlank(filePath)) {
            throw new PdfRecognitionException("PDF 路径不能为空");
        }
        File file = new File(filePath);
        if (!file.exists() || !file.isFile()) {
            throw new PdfRecognitionException("文件不存在: " + filePath);
        }
        try {
            return Loader.loadPDF(file);
        } catch (InvalidPasswordException e) {
            if (StringUtils.isBlank(password)) {
                throw new EncryptedPdfException("PDF 已加密，请提供解密密码", e);
            }
            try {
                return Loader.loadPDF(file, password);
            } catch (InvalidPasswordException e2) {
                throw new EncryptedPdfException("PDF 密码不正确", e2);
            }
        }
    }

    /**
     * 从字节流加载 PDF，必要时用密码解密。
     */
    public static PDDocument loadDecryptedDocument(byte[] bytes, String password) throws IOException {
        if (bytes == null || bytes.length == 0) {
            throw new PdfRecognitionException("PDF 内容为空");
        }
        try {
            return Loader.loadPDF(bytes);
        } catch (InvalidPasswordException e) {
            if (StringUtils.isBlank(password)) {
                throw new EncryptedPdfException("PDF 已加密，请提供解密密码", e);
            }
            try {
                return Loader.loadPDF(bytes, password);
            } catch (InvalidPasswordException e2) {
                throw new EncryptedPdfException("PDF 密码不正确", e2);
            }
        }
    }

}
