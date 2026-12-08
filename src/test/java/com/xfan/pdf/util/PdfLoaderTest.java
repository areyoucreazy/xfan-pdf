package com.xfan.pdf.util;

import com.xfan.pdf.common.EncryptedPdfException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 加载与解密。
 */
class PdfLoaderTest {

    private static final String CONTENT = "Encrypted content that needs a password to open.";

    @Test
    @DisplayName("用正确密码能解开加密 PDF")
    void decryptWithCorrectPassword() throws IOException {
        byte[] bytes = PdfFixtures.encryptedPdf("secret", "owner", CONTENT);
        try (PDDocument doc = PdfLoader.loadDecryptedDocument(bytes, "secret")) {
            assertEquals(1, doc.getNumberOfPages());
            String text = PdfTextExtractor.extractPageText(doc, 0);
            assertTrue(text.contains("Encrypted content"), "解密后应能读到正文，实际: " + text);
        }
    }

    @Test
    @DisplayName("不给密码时报错要明确")
    void missingPasswordFails() throws IOException {
        byte[] bytes = PdfFixtures.encryptedPdf("secret", "owner", CONTENT);
        EncryptedPdfException e = assertThrows(EncryptedPdfException.class,
                () -> PdfLoader.loadDecryptedDocument(bytes, null));
        assertTrue(e.getMessage().contains("密码"), "错误信息里要点明是密码问题: " + e.getMessage());
    }

    @Test
    @DisplayName("密码错误时报错要明确")
    void wrongPasswordFails() throws IOException {
        byte[] bytes = PdfFixtures.encryptedPdf("secret", "owner", CONTENT);
        EncryptedPdfException e = assertThrows(EncryptedPdfException.class,
                () -> PdfLoader.loadDecryptedDocument(bytes, "wrong"));
        assertTrue(e.getMessage().contains("密码不正确"), "错误信息: " + e.getMessage());
    }

    @Test
    @DisplayName("未加密的 PDF 不带密码也能加载")
    void plainPdfLoadsWithoutPassword() throws IOException {
        byte[] bytes = PdfFixtures.textPdf("Hello world, this is a plain PDF.");
        try (PDDocument doc = PdfLoader.loadDecryptedDocument(bytes, null)) {
            assertEquals(1, doc.getNumberOfPages());
        }
    }
}
