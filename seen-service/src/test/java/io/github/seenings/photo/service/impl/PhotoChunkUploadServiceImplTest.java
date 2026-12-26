package io.github.seenings.photo.service.impl;

import org.junit.jupiter.api.TestInstance;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import cn.hutool.core.io.FileUtil;
import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.file.model.StorageTypeAndPath;
import io.github.seenings.photo.constant.PhotoChunkUploadConstant;
import io.github.seenings.photo.http.HttpPhotoService;
import io.github.seenings.photo.model.ChunkUploadInitParam;
import io.github.seenings.photo.model.ChunkUploadInitResult;
import io.github.seenings.photo.util.PhotoChunkUploadUtils;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.time.component.NowComponent;

/**
 * 照片分片上传服务单元测试：覆盖初始化、分片上传、合并、越权校验、缺片与过期清理等场景。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class PhotoChunkUploadServiceImplTest {

    /** 测试用临时根目录 */
    private Path tempRoot;

    /** 照片落盘根目录 */
    private Path photoRoot;

    /** 系统配置 */
    private SeenConfig seenConfig;

    /** 照片远程服务桩 */
    private StubHttpPhotoService httpPhotoService;

    /** 待测服务 */
    private PhotoChunkUploadServiceImpl service;

    /** 对象存储上传记录：本地文件 */
    private final List<Path> storageFiles = new ArrayList<>();

    /** 对象存储上传记录：对象名称 */
    private final List<String> storageObjects = new ArrayList<>();

    /** 对象存储上传记录：文件大小 */
    private final List<Long> storageSizes = new ArrayList<>();

    /**
     * 每个用例前创建独立的临时目录与待测服务。
     *
     * @throws IOException 创建临时目录失败
     */
    @BeforeEach
    public void setUp() throws IOException {
        // 创建独立临时目录，避免用例间相互影响
        tempRoot = Files.createTempDirectory("seen-photo-chunk-test-");
        photoRoot = tempRoot.resolve("photo");
        Files.createDirectories(photoRoot);
        // 照片目录指向临时目录
        seenConfig = new SeenConfig();
        seenConfig.getPathConfig().setPhotoPath(photoRoot.toString() + File.separator);
        // 清空对象存储记录，避免同一测试实例跨用例累积
        storageFiles.clear();
        storageObjects.clear();
        storageSizes.clear();
        httpPhotoService = new StubHttpPhotoService();
        // 记录对象存储调用，避免依赖真实 MinIO
        service = new PhotoChunkUploadServiceImpl(seenConfig, new StubNowComponent(), httpPhotoService,
                (file, objectName, size) -> {
                    storageFiles.add(file);
                    storageObjects.add(objectName);
                    storageSizes.add(size);
                });
    }

    /**
     * 每个用例后清理临时目录。
     */
    @AfterEach
    public void tearDown() {
        // 递归删除临时目录
        FileUtil.del(tempRoot.toFile());
    }

    /**
     * 初始化分片上传：5MB 文件按默认 512KB 分片应分成 10 片。
     */
    @Test
    public void shouldInitChunkUploadWithDefaultChunkSize() {
        // 使用默认分片大小初始化 5MB 文件
        ChunkUploadInitResult result = service.init(1L, new ChunkUploadInitParam("a.jpg", 5L * 1024 * 1024, null));
        // 上传标识应为 32 位十六进制
        Assertions.assertNotNull(result.uploadId());
        Assertions.assertEquals(result.uploadId().length(), 32);
        // 分片大小与分片数应符合预期：5MB / 512KB = 10 片
        Assertions.assertEquals(result.chunkSize(), (int) PhotoChunkUploadConstant.DEFAULT_CHUNK_SIZE);
        Assertions.assertEquals(result.chunkCount(), 10);
        // 新会话没有已上传分片
        Assertions.assertTrue(result.uploadedChunkIndexes().isEmpty());
    }

    /**
     * 客户端传入的分片大小应被收敛到允许范围。
     */
    @Test
    public void shouldClampChunkSize() {
        // 过小的分片大小提升到下限
        ChunkUploadInitResult min = service.init(1L, new ChunkUploadInitParam("a.jpg", 10L, 1));
        Assertions.assertEquals(min.chunkSize(), (int) PhotoChunkUploadConstant.MIN_CHUNK_SIZE);
        // 过大的分片大小压低到上限
        ChunkUploadInitResult max = service.init(1L, new ChunkUploadInitParam("a.jpg", 10L, 100 * 1024 * 1024));
        Assertions.assertEquals(max.chunkSize(), (int) PhotoChunkUploadConstant.MAX_CHUNK_SIZE);
    }

    /**
     * 初始化参数非法时应抛出中文业务异常。
     */
    @Test
    public void shouldRejectInvalidInitParams() {
        // 参数为空
        assertSeenRuntime(() -> service.init(1L, null), "上传参数不能为空");
        // 用户为空
        assertSeenRuntime(() -> service.init(null, new ChunkUploadInitParam("a.jpg", 10L, null)), "用户不存在");
        // 文件名为空
        assertSeenRuntime(() -> service.init(1L, new ChunkUploadInitParam("  ", 10L, null)), "文件名不能为空");
        // 文件大小为 0
        assertSeenRuntime(() -> service.init(1L, new ChunkUploadInitParam("a.jpg", 0L, null)), "文件为空");
        // 超过 100MB 上限
        assertSeenRuntime(() -> service.init(1L,
                new ChunkUploadInitParam("a.jpg", PhotoChunkUploadConstant.MAX_FILE_SIZE + 1, null)), "文件不能超过100MB");
        // 文件名为相对路径特殊名
        assertSeenRuntime(() -> service.init(1L, new ChunkUploadInitParam("..", 10L, null)), "文件名不合法");
    }

    /**
     * 完整分片上传流程：上传全部分片后合并，校验落盘文件内容、对象存储参数与照片记录。
     *
     * @throws IOException 读取落盘文件失败
     */
    @Test
    public void shouldUploadChunksAndMergeSuccess() throws IOException {
        // 构造 3MB 多的测试数据
        byte[] data = new byte[3 * 1024 * 1024 + 123];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i % 251);
        }
        // 按 512KB 分片初始化，3MB+123 字节应分成 7 片
        ChunkUploadInitResult init = service.init(1L, new ChunkUploadInitParam("我的照片.jpg", (long) data.length, 512 * 1024));
        Assertions.assertEquals(init.chunkSize(), 512 * 1024);
        Assertions.assertEquals(init.chunkCount(), 7);
        // 逐个上传分片
        for (int index = 0; index < init.chunkCount(); index++) {
            int start = index * init.chunkSize();
            int end = Math.min(start + init.chunkSize(), data.length);
            boolean ok = service.uploadChunk(1L, init.uploadId(), index, new ByteArrayInputStream(data, start, end - start), end - start);
            Assertions.assertTrue(ok);
        }
        // 合并分片应返回照片ID
        Integer photoId = service.merge(1L, init.uploadId());
        Assertions.assertEquals(photoId, Integer.valueOf(101));
        // 对象存储只应上传一次，对象名包含日期与清洗后的文件名
        Assertions.assertEquals(storageObjects.size(), 1);
        String objectName = storageObjects.get(0);
        Assertions.assertTrue(objectName.startsWith("20261223-"));
        Assertions.assertTrue(objectName.endsWith("-我的照片.jpg"));
        Assertions.assertEquals(storageSizes.get(0).longValue(), (long) data.length);
        // 本地落盘文件内容应与原始文件一致
        Assertions.assertArrayEquals(data, Files.readAllBytes(storageFiles.get(0)));
        // 照片记录应写入当前用户与对象路径
        Assertions.assertEquals(httpPhotoService.lastUserId, Long.valueOf(1L));
        Assertions.assertEquals(httpPhotoService.lastPath, objectName);
        // 合并成功后临时分片目录应被清理
        Assertions.assertFalse(Files.exists(tempRoot.resolve(".photo-chunk").resolve(init.uploadId())));
    }

    /**
     * 分片缺失时合并应失败并提示缺少的分片。
     */
    @Test
    public void shouldRejectMergeWhenChunkMissing() {
        // 3MB 文件按默认 512KB 分片分成 6 片，只上传第 0 片
        ChunkUploadInitResult init = service.init(1L, new ChunkUploadInitParam("a.jpg", 3L * 1024 * 1024, null));
        Assertions.assertEquals(init.chunkCount(), 6);
        service.uploadChunk(1L, init.uploadId(), 0, new ByteArrayInputStream(new byte[512 * 1024]), 512 * 1024);
        // 合并时提示缺少第 1 至第 5 片
        assertSeenRuntime(() -> service.merge(1L, init.uploadId()), "分片不完整，缺少分片：[1, 2, 3, 4, 5]");
    }

    /**
     * 非会话归属用户不能上传分片或合并。
     */
    @Test
    public void shouldRejectWhenUserNotOwner() {
        // 用户 1 创建上传会话
        ChunkUploadInitResult init = service.init(1L, new ChunkUploadInitParam("a.jpg", 10L, null));
        // 用户 2 上传分片应被拒绝
        assertSeenRuntime(() -> service.uploadChunk(2L, init.uploadId(), 0, new ByteArrayInputStream(new byte[10]), 10L), "无权操作该上传会话");
        // 用户 2 合并应被拒绝
        assertSeenRuntime(() -> service.merge(2L, init.uploadId()), "无权操作该上传会话");
    }

    /**
     * 非法上传标识、不存在的会话、越界分片序号及超大分片均应被拒绝。
     */
    @Test
    public void shouldRejectIllegalUploadChunkParams() {
        // 含路径穿越的上传标识
        assertSeenRuntime(() -> service.uploadChunk(1L, "../evil", 0, new ByteArrayInputStream(new byte[1]), 1L), "上传标识不合法");
        // 非 32 位十六进制的上传标识
        assertSeenRuntime(() -> service.merge(1L, "not-exists"), "上传标识不合法");
        // 会话不存在
        String missingId = "a".repeat(32);
        assertSeenRuntime(() -> service.uploadChunk(1L, missingId, 0, new ByteArrayInputStream(new byte[1]), 1L), "上传会话不存在或已过期");
        assertSeenRuntime(() -> service.merge(1L, missingId), "上传会话不存在或已过期");
        // 创建只有 1 片的会话
        ChunkUploadInitResult init = service.init(1L, new ChunkUploadInitParam("a.jpg", 10L, null));
        // 分片序号越界
        assertSeenRuntime(() -> service.uploadChunk(1L, init.uploadId(), 1, new ByteArrayInputStream(new byte[1]), 1L), "分片序号不合法");
        assertSeenRuntime(() -> service.uploadChunk(1L, init.uploadId(), -1, new ByteArrayInputStream(new byte[1]), 1L), "分片序号不合法");
        // 空分片
        assertSeenRuntime(() -> service.uploadChunk(1L, init.uploadId(), 0, new ByteArrayInputStream(new byte[1]), 0L), "分片内容为空");
        // 分片大小超过会话约定分片大小
        assertSeenRuntime(() -> service.uploadChunk(1L, init.uploadId(), 0, new ByteArrayInputStream(new byte[1]),
                PhotoChunkUploadConstant.DEFAULT_CHUNK_SIZE + 1), "分片大小超出限制");
    }

    /**
     * 合并后的文件大小与申请大小不一致时应失败并清理本地残留文件。
     *
     * @throws IOException 遍历本地目录失败
     */
    @Test
    public void shouldRejectMergeWhenMergedSizeMismatch() throws IOException {
        // 申请 100 字节的文件，实际只上传 10 字节分片
        ChunkUploadInitResult init = service.init(1L, new ChunkUploadInitParam("a.jpg", 100L, null));
        service.uploadChunk(1L, init.uploadId(), 0, new ByteArrayInputStream(new byte[10]), 10L);
        // 合并时大小校验失败
        assertSeenRuntime(() -> service.merge(1L, init.uploadId()), "文件合并大小与原文件不一致");
        // 照片目录下不应残留未完成的文件
        try (Stream<Path> files = Files.walk(photoRoot)) {
            Assertions.assertEquals(files.filter(Files::isRegularFile).count(), 0L);
        }
    }

    /**
     * 照片记录保存失败时应返回中文业务异常。
     */
    @Test
    public void shouldRejectWhenPhotoRecordSaveFailed() {
        // 照片记录保存返回 null
        httpPhotoService.returnNull = true;
        ChunkUploadInitResult init = service.init(1L, new ChunkUploadInitParam("a.jpg", 10L, null));
        service.uploadChunk(1L, init.uploadId(), 0, new ByteArrayInputStream(new byte[10]), 10L);
        // 合并时报错提示保存照片记录失败
        assertSeenRuntime(() -> service.merge(1L, init.uploadId()), "保存照片记录失败");
    }

    /**
     * 对象存储上传失败时应返回中文业务异常。
     */
    @Test
    public void shouldRejectWhenObjectStorageFailed() {
        // 使用抛异常的对象存储桩
        PhotoChunkUploadServiceImpl failingService = new PhotoChunkUploadServiceImpl(seenConfig, new StubNowComponent(),
                httpPhotoService, (file, objectName, size) -> {
                    throw new SeenRuntimeException("文件上传到对象存储失败");
                });
        ChunkUploadInitResult init = failingService.init(1L, new ChunkUploadInitParam("a.jpg", 10L, null));
        failingService.uploadChunk(1L, init.uploadId(), 0, new ByteArrayInputStream(new byte[10]), 10L);
        // 合并时对象存储抛错应透传中文提示
        assertSeenRuntime(() -> failingService.merge(1L, init.uploadId()), "文件上传到对象存储失败");
    }

    /**
     * 文件名清洗：去掉路径部分与非法字符。
     */
    @Test
    public void shouldSanitizeFileName() {
        // Unix 路径穿越只保留文件名
        Assertions.assertEquals(PhotoChunkUploadUtils.sanitizeFileName("../../etc/passwd"), "passwd");
        // Windows 路径只保留文件名
        Assertions.assertEquals(PhotoChunkUploadUtils.sanitizeFileName("C:\\Users\\a\\照片.jpg"), "照片.jpg");
        // 非法字符替换为下划线
        Assertions.assertEquals(PhotoChunkUploadUtils.sanitizeFileName("a:b*c?.jpg"), "a_b_c_.jpg");
        // 空白文件名
        assertSeenRuntime(() -> PhotoChunkUploadUtils.sanitizeFileName(" "), "文件名不能为空");
        // 相对路径特殊名
        assertSeenRuntime(() -> PhotoChunkUploadUtils.sanitizeFileName(".."), "文件名不合法");
    }

    /**
     * 初始化新会话时应顺带清理超过保留时长的旧分片目录。
     *
     * @throws IOException 创建过期目录失败
     */
    @Test
    public void shouldCleanExpiredChunksWhenInit() throws IOException {
        // 构造两天前的过期会话目录
        Path chunkRoot = tempRoot.resolve(".photo-chunk");
        Path expiredDir = chunkRoot.resolve("b".repeat(32));
        Files.createDirectories(expiredDir);
        Files.writeString(expiredDir.resolve("meta.json"), "{}");
        Files.setLastModifiedTime(expiredDir, FileTime.fromMillis(System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000));
        // 初始化新会话触发清理
        service.init(1L, new ChunkUploadInitParam("a.jpg", 10L, null));
        // 过期目录应被删除
        Assertions.assertFalse(Files.exists(expiredDir));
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

    /**
     * 固定时间的 NowComponent 桩。
     */
    private static class StubNowComponent implements NowComponent {

        @Override
        public String nowToBasicIsoDate() {
            // 固定日期便于断言
            return "20261223";
        }

        @Override
        public String nowToSeventeenFormatDate() {
            // 固定时间戳便于断言
            return "20261223203908000";
        }
    }

    /**
     * HttpPhotoService 桩：记录 setPathByMinio 入参并返回固定照片ID。
     */
    private static class StubHttpPhotoService implements HttpPhotoService {

        /** 是否模拟照片记录保存失败 */
        private boolean returnNull;

        /** 最近一次写入的用户ID */
        private Long lastUserId;

        /** 最近一次写入的对象路径 */
        private String lastPath;

        @Override
        public Map<Integer, String> photoIdToPhotoUrl(Set<Integer> photoIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Map<Integer, String> photoIdToLongPhotoUrl(Set<Integer> photoIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Integer setPath(String path, Long userId) {
            // 当前用例不涉及
            return null;
        }

        @Override
        public Integer setPathByMinio(String path, Long userId) {
            // 记录调用参数便于断言
            lastPath = path;
            lastUserId = userId;
            // 模拟保存失败时返回 null
            return returnNull ? null : 101;
        }

        @Override
        public Map<Integer, StorageTypeAndPath> photoIdToStorageTypeAndPath(Set<Integer> photoIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Map<Integer, String> photoIdToFileName(Set<Integer> photoIds) {
            // 当前用例不涉及
            return Map.of();
        }
    }
}
