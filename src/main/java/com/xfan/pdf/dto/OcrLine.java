package com.xfan.pdf.dto;

/**
 * OCR 识别出的一行文字及其位置。
 *
 * <p>坐标来自各家 OCR 服务的像素坐标系（页面渲染图的左上角为原点），
 * 统一保留下来，方便后续做表格还原或按区域裁剪。</p>
 */
public class OcrLine {

    private String text;

    /** 左上角 x（像素）。 */
    private int x;

    /** 左上角 y（像素）。 */
    private int y;

    /** 行宽（像素）。 */
    private int width;

    /** 行高（像素）。 */
    private int height;

    public OcrLine() {
    }

    public OcrLine(String text, int x, int y, int width, int height) {
        this.text = text;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public int getX() {
        return x;
    }

    public void setX(int x) {
        this.x = x;
    }

    public int getY() {
        return y;
    }

    public void setY(int y) {
        this.y = y;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public int getHeight() {
        return height;
    }

    public void setHeight(int height) {
        this.height = height;
    }
}
