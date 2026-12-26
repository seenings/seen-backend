package io.github.seenings.file.controller;

import org.junit.jupiter.api.TestInstance;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.seenings.file.model.VoiceResource;
import io.github.seenings.file.service.ImageCompressService;
import io.github.seenings.file.service.PhotoResourceService;
import io.github.seenings.file.service.VoiceResourceService;

/**
 * 图片内容接口单元测试：验证缺失照片返回 404 而非 500，以及压缩成功/失败兜底行为。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class FileContentControllerTest {

    /** 测试用图片字节内容 */
    private static final byte[] IMAGE_BYTES = "fake-image-bytes".getBytes(StandardCharsets.UTF_8);

    /**
     * 读取原图接口在照片不存在（资源服务返回 null）时应返回 404。
     */
    @Test
    public void shouldReturnNotFoundWhenPhotoMissing() {
        // 资源服务返回 null 模拟照片记录或文件缺失
        FileContentController controller = new FileContentController(null, (in, out) -> false, id -> null, null);
        // 调用原图接口
        ResponseEntity<?> response = controller.photoIdToResources(1);
        // 断言返回 404 而不是 500
        Assertions.assertEquals(response.getStatusCode(), HttpStatus.NOT_FOUND);
    }

    /**
     * 压缩图接口在照片不存在时应返回 404，不抛出空指针。
     */
    @Test
    public void shouldReturnNotFoundWhenCompressPhotoMissing() {
        // 资源服务返回 null 模拟照片缺失
        FileContentController controller = new FileContentController(null, (in, out) -> false, id -> null, null);
        // 调用压缩图接口
        ResponseEntity<?> response = controller.photoIdToResourcesByCompress(1);
        // 断言返回 404
        Assertions.assertEquals(response.getStatusCode(), HttpStatus.NOT_FOUND);
    }

    /**
     * 图片压缩成功时应返回 200 与压缩后的字节内容。
     */
    @Test
    public void shouldReturnCompressedContentWhenCompressSuccess() {
        // 资源服务每次返回可读流，压缩器写入固定字节并返回成功
        PhotoResourceService resourceService = id -> new ByteArrayInputStream(IMAGE_BYTES);
        ImageCompressService compressService = (in, out) -> {
            // 读取输入并写出压缩结果
            in.readAllBytes();
            out.write(IMAGE_BYTES);
            return true;
        };
        FileContentController controller = new FileContentController(null, compressService, resourceService, null);
        // 调用压缩图接口
        ResponseEntity<?> response = controller.photoIdToResourcesByCompress(1);
        // 断言返回成功
        Assertions.assertEquals(response.getStatusCode(), HttpStatus.OK);
        Assertions.assertNotNull(response.getBody());
    }

    /**
     * 压缩失败且原图重新读取也缺失时应返回 404。
     */
    @Test
    public void shouldReturnNotFoundWhenCompressFailedAndFallbackMissing() {
        // 首次返回可读流，重试获取原始流时返回 null
        AtomicInteger calls = new AtomicInteger();
        PhotoResourceService resourceService = id -> calls.getAndIncrement() == 0
                ? new ByteArrayInputStream(IMAGE_BYTES)
                : null;
        // 压缩器固定返回失败
        FileContentController controller = new FileContentController(null, (in, out) -> false, resourceService, null);
        // 调用压缩图接口
        ResponseEntity<?> response = controller.photoIdToResourcesByCompress(1);
        // 断言返回 404
        Assertions.assertEquals(response.getStatusCode(), HttpStatus.NOT_FOUND);
    }

    /**
     * 压缩失败但原始流可读时应返回 200 原始图片流。
     */
    @Test
    public void shouldReturnOriginalStreamWhenCompressFailedAndFallbackExists() {
        // 资源服务持续返回可读流
        PhotoResourceService resourceService = id -> new ByteArrayInputStream(IMAGE_BYTES);
        // 压缩器固定返回失败
        FileContentController controller = new FileContentController(null, (in, out) -> false, resourceService, null);
        // 调用压缩图接口
        ResponseEntity<?> response = controller.photoIdToResourcesByCompress(1);
        // 断言兜底返回原图
        Assertions.assertEquals(response.getStatusCode(), HttpStatus.OK);
        Assertions.assertNotNull(response.getBody());
    }

    /**
     * 压缩过程抛出 IO 异常时应返回 204，不抛出 500。
     */
    @Test
    public void shouldReturnNoContentWhenCompressThrowsIoException() {
        // 资源服务返回可读流
        PhotoResourceService resourceService = id -> new ByteArrayInputStream(IMAGE_BYTES);
        // 压缩器模拟图片损坏导致 IO 异常
        ImageCompressService compressService = (in, out) -> {
            throw new IOException("broken image");
        };
        FileContentController controller = new FileContentController(null, compressService, resourceService, null);
        // 调用压缩图接口
        ResponseEntity<?> response = controller.photoIdToResourcesByCompress(1);
        // 断言返回 204
        Assertions.assertEquals(response.getStatusCode(), HttpStatus.NO_CONTENT);
    }

    /**
     * 语音资源不存在时读取接口应返回 404。
     */
    @Test
    public void shouldReturnNotFoundWhenVoiceMissing() {
        // 语音资源服务返回 null 模拟记录或 MinIO 对象缺失
        VoiceResourceService voiceResourceService = voiceId -> null;
        FileContentController controller = new FileContentController(null, (in, out) -> false, id -> null, voiceResourceService);
        // 断言返回 404 而不是 500
        ResponseEntity<?> response = controller.voiceIdToResources(1);
        Assertions.assertEquals(response.getStatusCode(), HttpStatus.NOT_FOUND);
    }

    /**
     * 语音资源存在时应返回 200，并按 webm 扩展名设置 audio/webm 类型。
     */
    @Test
    public void shouldReturnVoiceStreamWithAudioContentType() {
        // 语音资源服务返回固定字节流与文件名
        byte[] voiceBytes = "fake-voice-bytes".getBytes(StandardCharsets.UTF_8);
        VoiceResourceService voiceResourceService = voiceId -> new VoiceResource(new ByteArrayInputStream(voiceBytes), "20261226-record.webm");
        FileContentController controller = new FileContentController(null, (in, out) -> false, id -> null, voiceResourceService);
        // 调用语音资源接口
        ResponseEntity<?> response = controller.voiceIdToResources(1);
        // 断言状态、内容类型与响应体
        Assertions.assertEquals(response.getStatusCode(), HttpStatus.OK);
        Assertions.assertNotNull(response.getHeaders().getContentType());
        Assertions.assertEquals("audio/webm", response.getHeaders().getContentType().toString());
        Assertions.assertNotNull(response.getBody());
    }
}
