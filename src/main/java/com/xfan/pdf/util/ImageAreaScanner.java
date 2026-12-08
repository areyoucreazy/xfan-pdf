package com.xfan.pdf.util;

import org.apache.pdfbox.contentstream.PDContentStream;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSInteger;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDInlineImage;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.util.Matrix;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 扫描页面里图片的实际占版面比例。
 *
 * <p>对应设计文档 §2.1 的「图像占比」维度：判断一页是不是「整页一张扫描图」。</p>
 *
 * <p>为什么不用 PDFBox 现成的 API：{@code PDImageXObject.getWidth()} 拿到的是<b>像素</b>，
 * 而页面尺寸单位是<b>点</b>（1/72 英寸），两者之间隔着 DPI 假设，直接相除算不出
 * 「这张图铺了页面的百分之几」。真正的答案在内容流里：每张图绘制前都有一个
 * {@code cm} 变换矩阵，它把「单位正方形」映射到页面上的实际矩形。</p>
 *
 * <p>所以这里做了一���迷你解释器：走一遍页面内容流，维护 CTM（当前变换矩阵），
 * 遇到 {@code Do}（画 XObject）时用当时的 CTM 算出图片的落点面积。</p>
 */
public class ImageAreaScanner {

    /** 递归进 Form XObject 的最大层数，防止病态文档把栈撑爆。 */
    private static final int MAX_DEPTH = 8;

    private double maxArea = 0d;

    /**
     * 计算页面上最大单张图片占页面面积的比例（0 ~ 1）。
     *
     * @param page 页面
     * @return 占比；页面没有可解析的内容流时返回 0
     */
    public static double maxImageAreaRatio(PDPage page) {
        try {
            PDResources resources = page.getResources();
            if (resources == null) {
                return 0d;
            }
            ImageAreaScanner scanner = new ImageAreaScanner();
            scanner.scan(page, Mat.identity(), resources, 0);

            double pageArea = pageArea(page);
            if (pageArea <= 0) {
                return 0d;
            }
            return Math.min(1d, scanner.maxArea / pageArea);
        } catch (Exception e) {
            // 内容流解析不了（损坏、非标准结构）时退化成粗略估计，
            // 宁可高估也不要漏判扫描页。
            return fallbackRatio(page);
        }
    }

    /**
     * 退化估计：假设图片是 72 DPI 的位图，用像素面积除以页面面积。
     * 精度差，但比直接返回 0 强 —— 0 会让扫描页被误判成文本页。
     */
    private static double fallbackRatio(PDPage page) {
        try {
            PDResources resources = page.getResources();
            if (resources == null) {
                return 0d;
            }
            double pageArea = pageArea(page);
            if (pageArea <= 0) {
                return 0d;
            }
            double maxArea = 0d;
            for (COSName name : resources.getXObjectNames()) {
                PDXObject xobject = resources.getXObject(name);
                if (xobject instanceof PDImageXObject) {
                    PDImageXObject image = (PDImageXObject) xobject;
                    maxArea = Math.max(maxArea, (double) image.getWidth() * image.getHeight());
                }
            }
            return Math.min(1d, maxArea / pageArea);
        } catch (Exception ignored) {
            return 0d;
        }
    }

    private static double pageArea(PDPage page) {
        org.apache.pdfbox.pdmodel.common.PDRectangle box = page.getCropBox() != null
                ? page.getCropBox() : page.getMediaBox();
        if (box == null) {
            return 0d;
        }
        return box.getWidth() * box.getHeight();
    }

    private void scan(PDContentStream contentStream, Mat ctm, PDResources resources, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            return;
        }
        PDFStreamParser parser = new PDFStreamParser(contentStream);
        List<Object> tokens = parser.parse();

        Mat current = ctm;
        List<Mat> stack = new ArrayList<>();
        List<COSBase> operands = new ArrayList<>();

        for (Object token : tokens) {
            if (token instanceof PDInlineImage) {
                // 内联图片（BI ... ID ... EI），绘制位置由当时的 CTM 决定
                maxArea = Math.max(maxArea, unitSquareArea(current));
                operands.clear();
                continue;
            }
            if (!(token instanceof Operator)) {
                if (token instanceof COSBase) {
                    operands.add((COSBase) token);
                    if (operands.size() > 8) {
                        operands.remove(0);
                    }
                }
                continue;
            }

            String operator = ((Operator) token).getName();
            switch (operator) {
                case "q":
                    stack.add(current);
                    break;
                case "Q":
                    if (!stack.isEmpty()) {
                        current = stack.remove(stack.size() - 1);
                    }
                    break;
                case "cm":
                    Mat cm = readMatrix(operands);
                    if (cm != null) {
                        current = Mat.multiply(cm, current);
                    }
                    break;
                case "Do":
                    handleDo(operands, resources, current, depth);
                    break;
                default:
                    break;
            }
            operands.clear();
        }
    }

    private void handleDo(List<COSBase> operands, PDResources resources, Mat ctm, int depth) throws IOException {
        if (operands.isEmpty()) {
            return;
        }
        COSBase last = operands.get(operands.size() - 1);
        if (!(last instanceof COSName)) {
            return;
        }
        PDXObject xobject = resources.getXObject((COSName) last);
        if (xobject instanceof PDImageXObject) {
            maxArea = Math.max(maxArea, unitSquareArea(ctm));
        } else if (xobject instanceof PDFormXObject) {
            // Form 里可能藏着整页大图，递归进去看
            PDFormXObject form = (PDFormXObject) xobject;
            Mat formMatrix = fromPdfMatrix(form.getMatrix());
            scan(form, Mat.multiply(formMatrix, ctm), form.getResources(), depth + 1);
        }
    }

    /**
     * 读出 {@code cm} 操作符的 6 个数。
     */
    private Mat readMatrix(List<COSBase> operands) {
        if (operands.size() < 6) {
            return null;
        }
        int start = operands.size() - 6;
        double[] v = new double[6];
        for (int i = 0; i < 6; i++) {
            COSBase base = operands.get(start + i);
            if (base instanceof COSFloat) {
                v[i] = ((COSFloat) base).floatValue();
            } else if (base instanceof COSInteger) {
                v[i] = ((COSInteger) base).intValue();
            } else {
                return null;
            }
        }
        return new Mat(v[0], v[1], v[2], v[3], v[4], v[5]);
    }

    private static Mat fromPdfMatrix(Matrix matrix) {
        if (matrix == null) {
            return Mat.identity();
        }
        return new Mat(
                matrix.getValue(0, 0), matrix.getValue(0, 1),
                matrix.getValue(1, 0), matrix.getValue(1, 1),
                matrix.getValue(2, 0), matrix.getValue(2, 1));
    }

    /**
     * 单位正方形（图片的固有坐标系）经 CTM 变换后的实际面积。
     */
    private static double unitSquareArea(Mat m) {
        double x0 = m.e;
        double y0 = m.f;
        double x1 = m.a + m.e;
        double y1 = m.b + m.f;
        double x2 = m.a + m.c + m.e;
        double y2 = m.b + m.d + m.f;
        double x3 = m.c + m.e;
        double y3 = m.d + m.f;

        double area = (x0 * y1 - x1 * y0)
                + (x1 * y2 - x2 * y1)
                + (x2 * y3 - x3 * y2)
                + (x3 * y0 - x0 * y3);
        return Math.abs(area) / 2d;
    }

    /**
     * PDF 的 2D 仿射矩阵，六个数 a b c d e f。
     *
     * <p>按 PDF 规范，点 (x, y) 变换后为 (a*x + c*y + e, b*x + d*y + f)，
     * 矩阵相乘顺序是「后乘的在前」：CTM_new = cm × CTM_old。</p>
     */
    private static final class Mat {

        private final double a;
        private final double b;
        private final double c;
        private final double d;
        private final double e;
        private final double f;

        private Mat(double a, double b, double c, double d, double e, double f) {
            this.a = a;
            this.b = b;
            this.c = c;
            this.d = d;
            this.e = e;
            this.f = f;
        }

        static Mat identity() {
            return new Mat(1, 0, 0, 1, 0, 0);
        }

        static Mat multiply(Mat m1, Mat m2) {
            return new Mat(
                    m1.a * m2.a + m1.b * m2.c,
                    m1.a * m2.b + m1.b * m2.d,
                    m1.c * m2.a + m1.d * m2.c,
                    m1.c * m2.b + m1.d * m2.d,
                    m1.e * m2.a + m1.f * m2.c + m2.e,
                    m1.e * m2.b + m1.f * m2.d + m2.f);
        }
    }
}
