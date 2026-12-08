package com.xfan.pdf.dto;

/**
 * 统一响应包装。
 *
 * <p>与 xfan-rag / xfan-agent 保持一致的教学风格：{@code {ok, message, data}}。
 * data 为 null 时不序列化（见 application.yml 里的 default-property-inclusion: non_null）。</p>
 */
public class ApiResponse<T> {

    private boolean ok;
    private String message;
    private T data;

    public ApiResponse() {
    }

    public ApiResponse(boolean ok, String message, T data) {
        this.ok = ok;
        this.message = message;
        this.data = data;
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, "ok", data);
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, message, data);
    }

    public static <T> ApiResponse<T> error(String message) {
        return new ApiResponse<>(false, message, null);
    }

    public boolean isOk() {
        return ok;
    }

    public void setOk(boolean ok) {
        this.ok = ok;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }
}
