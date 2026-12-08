package com.xfan.pdf.service;

import com.xfan.pdf.dto.ProgressEvent;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 把识别进度推到 SSE。
 *
 * <p>用法：{@code new SseProgressListener(emitter).onPage(...)}。</p>
 *
 * <p>注意：SSE 断了（浏览器关页面、用户刷新）不能影响识别本身，
 * 所以这里的发送失败一律吞掉 —— 识别该跑完还是跑完，结果照常返回给同步接口。</p>
 */
public class SseProgressListener implements ProgressListener {

    private final SseEmitter emitter;

    public SseProgressListener(SseEmitter emitter) {
        this.emitter = emitter;
    }

    @Override
    public void onPage(int pageNum, int total, com.xfan.pdf.model.PdfPageType pageType, String stage) {
        send(ProgressEvent.progress(pageNum, total, stage));
    }

    @Override
    public void onOcrUnavailable(int pageNum, int total, String reason) {
        send(ProgressEvent.message("OCR 不可用", reason));
    }

    private void send(ProgressEvent event) {
        try {
            emitter.send(SseEmitter.event().name(event.getType()).data(event));
        } catch (Exception e) {
            // 客户端断了就断了，不影响识别
        }
    }
}
