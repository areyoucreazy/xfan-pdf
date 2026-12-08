package com.xfan.pdf.util;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 页面渲染为图片。
 *
 * <p>对应设计文档 §4.4。默认 300 DPI，在识别准确率与速度之间取平衡；
 * 扫描件字迹发虚可以调高到 400 DPI。</p>
 *
 * <p>{@link PDFRenderer} 构造一次就能渲染整份文档的所有页，所以它跟文档绑定，
 * 复用同一个实例，避免每页重复构造。</p>
 */
public class PdfImageRenderer {

    private final PDFRenderer renderer;

    public PdfImageRenderer(PDDocument document) {
        this.renderer = new PDFRenderer(document);
    }

    /**
     * 把指定页（0 基）渲染成 PNG。
     *
     * @param pageIndex 页码，从 0 开始
     * @param dpi       渲染分辨率
     * @return PNG 字节流
     */
    public byte[] renderPageToBytes(int pageIndex, int dpi) throws IOException {
        BufferedImage image = renderer.renderImageWithDPI(pageIndex, dpi, ImageType.RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
