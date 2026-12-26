package io.github.seenings.photo.util;

import org.junit.jupiter.api.TestInstance;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.photo.constant.PhotoChunkUploadConstant;

/**
 * 照片分片上传工具类单元测试：覆盖分片大小收敛、文件名清洗、上传标识校验与过期判断。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class PhotoChunkUploadUtilsTest {

    /**
     * 分片大小：为空或非正数时使用默认值。
     */
    @Test
    public void shouldUseDefaultChunkSizeWhenNullOrNonPositive() {
        // 未传分片大小时返回默认 512KB
        Assertions.assertEquals(PhotoChunkUploadUtils.resolveChunkSize(null), PhotoChunkUploadConstant.DEFAULT_CHUNK_SIZE);
        // 传 0 或负数时同样返回默认值
        Assertions.assertEquals(PhotoChunkUploadUtils.resolveChunkSize(0), PhotoChunkUploadConstant.DEFAULT_CHUNK_SIZE);
        Assertions.assertEquals(PhotoChunkUploadUtils.resolveChunkSize(-1), PhotoChunkUploadConstant.DEFAULT_CHUNK_SIZE);
    }

    /**
     * 分片大小：超出上下限时收敛到边界，区间内原样返回。
     */
    @Test
    public void shouldClampChunkSizeToRange() {
        // 小于下限时提升到 256KB
        Assertions.assertEquals(PhotoChunkUploadUtils.resolveChunkSize(1024), PhotoChunkUploadConstant.MIN_CHUNK_SIZE);
        // 大于上限时压低到 1MB
        Assertions.assertEquals(PhotoChunkUploadUtils.resolveChunkSize(1024 * 1024 * 1024),
                PhotoChunkUploadConstant.MAX_CHUNK_SIZE);
        // 上下限本身与区间内的值原样返回
        Assertions.assertEquals(PhotoChunkUploadUtils.resolveChunkSize((int) PhotoChunkUploadConstant.MIN_CHUNK_SIZE),
                PhotoChunkUploadConstant.MIN_CHUNK_SIZE);
        Assertions.assertEquals(PhotoChunkUploadUtils.resolveChunkSize(768 * 1024), 768 * 1024);
        Assertions.assertEquals(PhotoChunkUploadUtils.resolveChunkSize((int) PhotoChunkUploadConstant.MAX_CHUNK_SIZE),
                PhotoChunkUploadConstant.MAX_CHUNK_SIZE);
    }

    /**
     * 文件名清洗：去掉路径与非法字符，空文件名与相对路径名应拒绝。
     */
    @Test
    public void shouldSanitizeFileName() {
        // Unix 路径穿越只保留文件名
        Assertions.assertEquals(PhotoChunkUploadUtils.sanitizeFileName("../../etc/passwd"), "passwd");
        // Windows 路径只保留文件名
        Assertions.assertEquals(PhotoChunkUploadUtils.sanitizeFileName("C:\\Users\\a\\照片.jpg"), "照片.jpg");
        // 非法字符替换为下划线
        Assertions.assertEquals(PhotoChunkUploadUtils.sanitizeFileName("a:b*c?.jpg"), "a_b_c_.jpg");
        // 空白或空文件名拒绝
        assertSeenRuntime(() -> PhotoChunkUploadUtils.sanitizeFileName(null), "文件名不能为空");
        assertSeenRuntime(() -> PhotoChunkUploadUtils.sanitizeFileName(" "), "文件名不能为空");
        // 相对路径特殊名拒绝
        assertSeenRuntime(() -> PhotoChunkUploadUtils.sanitizeFileName(".."), "文件名不合法");
    }

    /**
     * 文件名清洗：超长文件名只保留末尾 100 个字符。
     */
    @Test
    public void shouldTruncateLongFileName() {
        // 构造 120 位文件名，清洗后应只保留末尾 100 位
        String longName = "a".repeat(120) + ".jpg";
        String sanitized = PhotoChunkUploadUtils.sanitizeFileName(longName);
        Assertions.assertEquals(sanitized.length(), 100);
        Assertions.assertEquals(sanitized, longName.substring(longName.length() - 100));
    }

    /**
     * 上传标识校验：仅允许 32 位小写十六进制。
     */
    @Test
    public void shouldValidateUploadId() {
        // 合法标识不抛异常
        PhotoChunkUploadUtils.validateUploadId("0123456789abcdef0123456789abcdef");
        // 为空、长度不足、含大写或路径字符均应拒绝
        assertSeenRuntime(() -> PhotoChunkUploadUtils.validateUploadId(null), "上传标识不合法");
        assertSeenRuntime(() -> PhotoChunkUploadUtils.validateUploadId("abc"), "上传标识不合法");
        assertSeenRuntime(() -> PhotoChunkUploadUtils.validateUploadId("0123456789ABCDEF0123456789abcdef"), "上传标识不合法");
        assertSeenRuntime(() -> PhotoChunkUploadUtils.validateUploadId("../0123456789abcdef0123456789ab"), "上传标识不合法");
    }

    /**
     * 过期判断：按目录最后修改时间与截止时间比较，无法读取时按未过期处理。
     *
     * @throws IOException 创建临时目录失败
     */
    @Test
    public void shouldJudgeExpiredByLastModifiedTime() throws IOException {
        // 创建临时目录并设置两天前的修改时间
        Path dir = Files.createTempDirectory("seen-photo-chunk-util-test-");
        try {
            Files.setLastModifiedTime(dir, FileTime.fromMillis(System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000));
            // 截止时间为 24 小时前，两天前的目录应判定为过期
            Assertions.assertTrue(PhotoChunkUploadUtils.isExpired(dir, System.currentTimeMillis() - 60_000L));
            // 截止时间为很久以前，该目录应判定为未过期
            Assertions.assertFalse(PhotoChunkUploadUtils.isExpired(dir, System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000));
            // 不存在的目录读取失败时按未过期处理
            Assertions.assertFalse(PhotoChunkUploadUtils.isExpired(dir.resolve("not-exists"), System.currentTimeMillis()));
        } finally {
            // 清理临时目录
            Files.deleteIfExists(dir);
        }
    }

    /**
     * 校验执行动作应抛出包含指定消息的业务异常。
     *
     * @param action          执行动作
     * @param expectedMessage 期望的异常消息片段
     */
    private static void assertSeenRuntime(Runnable action, String expectedMessage) {
        try {
            action.run();
            Assertions.fail("应抛出业务异常：" + expectedMessage);
        } catch (SeenRuntimeException e) {
            // 异常消息应包含期望的中文提示
            Assertions.assertTrue(e.getMessage().contains(expectedMessage), "异常信息不符：" + e.getMessage());
        }
    }
}
