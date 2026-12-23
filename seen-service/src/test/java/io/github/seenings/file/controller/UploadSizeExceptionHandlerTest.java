package io.github.seenings.file.controller;

import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.testng.Assert;
import org.testng.annotations.Test;

import io.github.seenings.common.model.R;
import io.github.seenings.common.model.StatusCode;

/**
 * 上传超限全局异常处理单元测试
 *
 * @author 池老师
 */
public class UploadSizeExceptionHandlerTest {

    /**
     * 超出默认 multipart 上限时应返回业务失败与中文提示
     */
    @Test
    public void shouldReturnFriendlyMessageWhenUploadSizeExceeded() {
        // 构造处理并传入超限异常
        UploadSizeExceptionHandler handler = new UploadSizeExceptionHandler();
        R<Void> result = handler.handleMaxUploadSizeExceeded(new MaxUploadSizeExceededException(1024L));
        // 业务码应为失败，且提示引导用户走分片上传
        Assert.assertEquals(result.getCode(), StatusCode.ERROR.getCode());
        Assert.assertEquals(result.getMsg(), "文件过大，请使用分片上传");
        // 不应携带业务数据
        Assert.assertNull(result.getData());
    }
}
