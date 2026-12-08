package com.xfan.pdf.dto;

/**
 * 进度事件（SSE 推送）。
 *
 * <p>识别一份几十页的文档可能要几十秒，同步 HTTP 请求期间浏览器只能干等，
 * 看起来就像卡死了。改成 SSE 推进度，页面就能显示「第 12/35 页 · OCR 中」。</p>
 */
public class ProgressEvent {

    /** 事件类型：progress（进度）/ result（最终结果）/ error（出错）。 */
    private String type;

    /** 当前页码（1 基）。 */
    private int page;

    /** 总页数。 */
    private int total;

    /** 阶段描述。 */
    private String stage;

    /** 百分比 0~100。 */
    private int percent;

    /** 提示信息，例如 OCR 服务不可达的原因。 */
    private String message;

    /** 最终结果；只有 type=result 时有值。 */
    private RecognizeResponse data;

    public static ProgressEvent progress(int page, int total, String stage) {
        ProgressEvent e = new ProgressEvent();
        e.type = "progress";
        e.page = page;
        e.total = total;
        e.stage = stage;
        e.percent = total > 0 ? Math.min(100, page * 100 / total) : 0;
        return e;
    }

    public static ProgressEvent message(String stage, String message) {
        ProgressEvent e = new ProgressEvent();
        e.type = "progress";
        e.stage = stage;
        e.message = message;
        return e;
    }

    public static ProgressEvent result(RecognizeResponse data) {
        ProgressEvent e = new ProgressEvent();
        e.type = "result";
        e.data = data;
        return e;
    }

    public static ProgressEvent error(String message) {
        ProgressEvent e = new ProgressEvent();
        e.type = "error";
        e.message = message;
        return e;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getTotal() {
        return total;
    }

    public void setTotal(int total) {
        this.total = total;
    }

    public String getStage() {
        return stage;
    }

    public void setStage(String stage) {
        this.stage = stage;
    }

    public int getPercent() {
        return percent;
    }

    public void setPercent(int percent) {
        this.percent = percent;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public RecognizeResponse getData() {
        return data;
    }

    public void setData(RecognizeResponse data) {
        this.data = data;
    }
}
