package io.github.seenings.file.controller;

import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;

/**
 * 上传文件超过默认大小限制时的全局异常处理
 *
 * @author 池老师
 */
@RestControllerAdvice
public class UploadSizeExceptionHandler {

    /**
     * 上传文件超过 Spring Boot 默认 multipart 单文件上限（1MB）时返回中文提示，引导走分片上传
     *
     * @param e 超限异常
     * @return 业务错误结果
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public R<Void> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException e) {
        // 返回中文提示，避免前端只看到默认的 500 错误
        return ResUtils.error("文件过大，请使用分片上传");
    }
}
