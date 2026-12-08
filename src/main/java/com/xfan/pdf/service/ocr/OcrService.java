package com.xfan.pdf.service.ocr;

import com.xfan.pdf.dto.OcrResult;

/**
 * OCR 能力抽象接口。
 *
 * <p>对应设计文档 §4.5 / §5.2。上层只依赖这个接口，
 * 新增一家 OCR 厂商只要写一个实现类 + 加一个 {@code @ConditionalOnProperty}，
 * 主流程一行都不用改。</p>
 */
public interface OcrService {

    /**
     * 识别一张页面图片。
     *
     * @param imageBytes 页面渲染出的图片字节（PNG）
     * @return 标准化识别结果：全文 + 行级坐标
     */
    OcrResult recognize(byte[] imageBytes);
}
