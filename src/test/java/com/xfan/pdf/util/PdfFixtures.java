package com.xfan.pdf.util;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 测试用的 PDF 构造工具。
 *
 * <p>不依赖外部样本文件，全部在内存里现造：文字页、整页扫描图页、
 * 文字 + 插图的混合页、加密页，各造一份，测试才有确定性。</p>
 */
public final class PdfFixtures {

    public static final float A4_WIDTH = 595f;
    public static final float A4_HEIGHT = 842f;

    private PdfFixtures() {
    }

    /**
     * 造一份只有文字层的 PDF，每页一段文字。
     */
    public static byte[] textPdf(String... paragraphs) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (String paragraph : paragraphs) {
                PDPage page = new PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(
                        A4_WIDTH, A4_HEIGHT));
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.setLeading(16f);
                    cs.newLineAtOffset(60, 760);
                    for (String line : paragraph.split("\n")) {
                        cs.showText(line);
                        cs.newLine();
                    }
                    cs.endText();
                }
            }
            return toBytes(doc);
        }
    }

    /**
     * 造一份整页扫描图的 PDF（无文字层）。
     */
    public static byte[] scannedPdf(int pageCount) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < pageCount; i++) {
                PDPage page = new PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(
                        A4_WIDTH, A4_HEIGHT));
                doc.addPage(page);
                drawFullPageImage(doc, page);
            }
            return toBytes(doc);
        }
    }

    /**
     * 造一份混合页：上面一段文字，下面一张占页面下半部分的插图。
     */
    public static byte[] mixedPdf() throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(
                    A4_WIDTH, A4_HEIGHT));
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.setLeading(16f);
                cs.newLineAtOffset(60, 760);
                cs.showText("This page has a short text line above the illustration.");
                cs.endText();
            }
            BufferedImage image = solidImage(600, 400, Color.GRAY);
            PDImageXObject xobject = LosslessFactory.createFromImage(doc, image);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(xobject, 60, 100, 400, 266);
            }
            return toBytes(doc);
        }
    }

    /**
     * 造一份加密的 PDF（标准密码保护）。
     */
    public static byte[] encryptedPdf(String userPassword, String ownerPassword, String content) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(
                    A4_WIDTH, A4_HEIGHT));
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(60, 760);
                cs.showText(content);
                cs.endText();
            }
            AccessPermission permission = new AccessPermission();
            StandardProtectionPolicy policy =
                    new StandardProtectionPolicy(ownerPassword, userPassword, permission);
            doc.protect(policy);
            return toBytes(doc);
        }
    }

    private static void drawFullPageImage(PDDocument doc, PDPage page) throws IOException {
        BufferedImage image = solidImage(1200, 1700, Color.WHITE);
        PDImageXObject xobject = LosslessFactory.createFromImage(doc, image);
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            cs.drawImage(xobject, 0, 0, A4_WIDTH, A4_HEIGHT);
        }
    }

    private static BufferedImage solidImage(int width, int height, Color color) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    public static byte[] toBytes(PDDocument doc) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        doc.save(out);
        return out.toByteArray();
    }
}
