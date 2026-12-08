package com.xfan.pdf.service;

import com.xfan.pdf.model.PdfPageType;

/**
 * 识别进度回调。
 *
 * <p>存在的理由很实际：一份 35 页的文档可能要处理几十秒，
 * 而 HTTP 请求是同步的 —— 调用方（尤其是浏览器里的页面）只能干等，
 * 看起来就像卡死了。有进度回调，前端就能显示「第 12/35 页 · OCR 中」。</p>
 */
public interface ProgressListener {

    /**
     * 每页处理时回调。
     *
     * @param pageNum  当前页码（1 基）
     * @param total    总页数
     * @param pageType 页面类型；类型还没判出来时为 null
     * @param stage    阶段描述，例如「识别中」「OCR 中」「完成」
     */
    void onPage(int pageNum, int total, PdfPageType pageType, String stage);

    /**
     * OCR 服务不可达时回调一次（熔断）。
     *
     * @param reason 原因，例如「连接被拒绝（服务没启动？）」
     */
    default void onOcrUnavailable(int pageNum, int total, String reason) {
    }

    /**
     * 空实现，忽略所有进度。
     */
    static ProgressListener noop() {
        return (pageNum, total, pageType, stage) -> {
        };
    }
}
