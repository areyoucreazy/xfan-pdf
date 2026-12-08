import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * 生成演示用的样例 PDF（不走 JUnit，方便手工调接口）。
 *
 * 用法：
 *   java -cp "<依赖 classpath>" tools/SamplePdfGenerator.java <输出目录>
 *
 * 文件名一律用 ASCII：这个程序通常是用单文件源码模式跑的，
 * 那条路径下 javac 按平台默认编码解读源文件（本机是 GBK），
 * 源文件里的中文字面量会被解成乱码，落到文件名上就是一堆乱码。
 */
public class SamplePdfGenerator {

    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : "samples");
        outDir.mkdirs();

        writeTextPage(new File(outDir, "01-text.pdf"));
        writeScannedPage(new File(outDir, "02-scanned.pdf"));
        writeMixedPage(new File(outDir, "03-mixed.pdf"));
        writeEncryptedPage(new File(outDir, "04-encrypted.pdf"));
        System.out.println("样例 PDF 已生成到: " + outDir.getAbsolutePath());
    }

    private static void writeTextPage(File file) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            for (int p = 1; p <= 2; p++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.setLeading(16f);
                    cs.newLineAtOffset(60, 760);
                    cs.showText("Chapter " + p + " - Native text page");
                    cs.newLine();
                    cs.showText("This page has a real text layer, so it is extracted directly.");
                    cs.newLine();
                    cs.showText("No OCR, no LLM, pure PDFBox - accurate and fast.");
                    cs.endText();
                }
            }
            doc.save(file);
        }
    }

    private static void writeScannedPage(File file) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            BufferedImage image = textImage(1200, 1700,
                    "SCANNED PAGE - NO TEXT LAYER",
                    "This document was printed and scanned,",
                    "so the pixels carry the words, not the PDF.");
            PDImageXObject xobject = LosslessFactory.createFromImage(doc, image);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(xobject, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
            }
            doc.save(file);
        }
    }

    private static void writeMixedPage(File file) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(60, 760);
                cs.showText("A mixed page: some text plus a large illustration below.");
                cs.endText();
            }
            BufferedImage image = new BufferedImage(800, 500, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.setColor(new Color(90, 140, 220));
            g.fillRect(0, 0, 800, 500);
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 44));
            g.drawString("ILLUSTRATION", 160, 260);
            g.dispose();
            PDImageXObject xobject = LosslessFactory.createFromImage(doc, image);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(xobject, 60, 120, 400, 250);
            }
            doc.save(file);
        }
    }

    private static void writeEncryptedPage(File file) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(60, 760);
                cs.showText("Encrypted with the standard protection policy.");
                cs.endText();
            }
            doc.protect(new org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy(
                    "owner", "demo123", new org.apache.pdfbox.pdmodel.encryption.AccessPermission()));
            doc.save(file);
        }
    }

    private static BufferedImage textImage(int width, int height, String... lines) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 46));
        int y = 300;
        for (String line : lines) {
            g.drawString(line, 80, y);
            y += 90;
        }
        g.dispose();
        return image;
    }
}
