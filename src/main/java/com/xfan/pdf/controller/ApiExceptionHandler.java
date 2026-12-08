package com.xfan.pdf.controller;

import com.xfan.pdf.common.EncryptedPdfException;
import com.xfan.pdf.common.PdfRecognitionException;
import com.xfan.pdf.dto.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

/**
 * 全局异常处理。
 *
 * <p>必须做成全局的：上传超限、multipart 格式错误这类异常是在<b>参数解析阶段</b>
 * 抛的，Controller 里的 {@code @ExceptionHandler} 拦不住。</p>
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** 加密 PDF 缺密码 / 密码错：400，告诉调用方怎么改。 */
    @ExceptionHandler(EncryptedPdfException.class)
    public ResponseEntity<ApiResponse<Void>> handleEncrypted(EncryptedPdfException e) {
        log.warn("[接口] 加密 PDF 处理失败: {}", e.getMessage());
        return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
    }

    /** 业务异常：文件不存在、没给文件等，一律 400。 */
    @ExceptionHandler(PdfRecognitionException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(PdfRecognitionException e) {
        log.warn("[接口] 业务异常: {}", e.getMessage());
        return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
    }

    /** 上传超过大小限制：413。 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleTooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(ApiResponse.error("文件太大，超出上传限制"));
    }

    /** multipart 请求本身有问题：400。 */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMultipart(MultipartException e) {
        log.warn("[接口] multipart 解析失败: {}", e.getMessage());
        return ResponseEntity.badRequest().body(ApiResponse.error("上传请求格式有误，请用 multipart/form-data"));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingParam(MissingServletRequestParameterException e) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("缺少必要参数: " + e.getParameterName()));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaType(HttpMediaTypeNotSupportedException e) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("请求类型不支持，请用 multipart/form-data 提交"));
    }

    /** 兜底：500，但不要把内部堆栈暴露给调用方。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e) {
        log.error("[接口] 未预期的异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("服务器内部错误: " + e.getClass().getSimpleName()));
    }
}
