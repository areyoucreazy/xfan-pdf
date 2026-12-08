package com.xfan.pdf.util;

import com.xfan.pdf.model.PdfPageType;
import com.xfan.pdf.model.RecognizeMode;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * 页面类型检测。
 *
 * <p>对应设计文档 §2.1 与 §4.2。两个维度组合判定：</p>
 * <ul>
 *   <li><b>有效文本量</b>：抽文字层，去掉空白与控制字符后数有效字符数；</li>
 *   <li><b>图像占比</b>：页面上最大单张图片占页面面积的比例（见 {@link ImageAreaScanner}）。</li>
 * </ul>
 *
 * <p>为什么要两个维度只看一个：只看文本量，水印、页眉页脚能凑够字符数，扫描页会被误判；
 * 只看图像占比，一页「半张插图 + 半页文字」既不满足也不满足，会掉进兜底分支。</p>
 *
 * <p>注意是<b>按页</b>判定，不是整本一刀切 —— 同一份文档里原生页和扫描页混排是常态。</p>
 */
public final class PdfTypeDetector {

    /** 去掉空白与控制字符，剩下的才算「有效字符」。 */
    private static final Pattern NOISE = Pattern.compile("[\\s\\p{Cntrl}]");

    private PdfTypeDetector() {
    }

    /**
     * 按默认策略判定页面类型。
     *
     * @param document            已加载的文档
     * @param pageIndex           页码，从 0 开始
     * @param minChars            单页有效字符数下限
     * @param imageRatioThreshold 整页大图面积占比下限
     */
    public static PdfPageType detectPageType(PDDocument document, int pageIndex,
                                             int minChars, double imageRatioThreshold) throws IOException {
        return detectPageType(document, pageIndex, minChars, imageRatioThreshold, RecognizeMode.AUTO);
    }

    /**
     * 判定页面类型。
     *
     * @param mode 处理策略，见 {@link RecognizeMode}
     */
    public static PdfPageType detectPageType(PDDocument document, int pageIndex,
                                             int minChars, double imageRatioThreshold,
                                             RecognizeMode mode) throws IOException {
        PDPage page = document.getPage(pageIndex);
        String text = PdfTextExtractor.extractPageText(document, pageIndex);
        int effectiveChars = countEffectiveChars(text);
        double imageRatio = ImageAreaScanner.maxImageAreaRatio(page);

        boolean hasTextLayer = effectiveChars >= minChars;
        boolean hasFullPageImage = imageRatio >= imageRatioThreshold;

        if (mode == RecognizeMode.OCR_FIRST) {
            // 双层 PDF 场景：文字层再准也可能有隐藏误差，整页重识别
            return hasTextLayer && !hasFullPageImage ? PdfPageType.TEXT_BASED : PdfPageType.MIXED;
        }
        if (mode == RecognizeMode.TEXT_FIRST) {
            return hasTextLayer ? PdfPageType.TEXT_BASED : PdfPageType.IMAGE_BASED;
        }

        // AUTO
        if (hasTextLayer && !hasFullPageImage) {
            return PdfPageType.TEXT_BASED;
        }
        if (!hasTextLayer && hasFullPageImage) {
            return PdfPageType.IMAGE_BASED;
        }
        // 文本充足但整页是图 / 文本稀疏又没有大图 —— 都按混合页处理，默认走 OCR，保证内容不丢失
        return PdfPageType.MIXED;
    }

    /**
     * 统计有效字符数：去掉空白与控制字符后的长度。
     */
    public static int countEffectiveChars(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return NOISE.matcher(text).replaceAll("").length();
    }
}
