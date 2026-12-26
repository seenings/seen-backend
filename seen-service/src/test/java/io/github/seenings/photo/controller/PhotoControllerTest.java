package io.github.seenings.photo.controller;

import org.junit.jupiter.api.TestInstance;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.web.multipart.MultipartFile;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import cn.hutool.core.io.FileUtil;
import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.common.model.R;
import io.github.seenings.common.model.StatusCode;
import io.github.seenings.photo.model.ChunkUploadInitParam;
import io.github.seenings.photo.model.ChunkUploadInitResult;
import io.github.seenings.photo.service.PhotoChunkUploadService;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.time.component.NowComponent;

import java.util.List;

/**
 * 照片控制器单元测试：覆盖直传与分片上传接口的参数校验、成功返回及业务异常转换。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class PhotoControllerTest {

    /** 测试用临时根目录 */
    private Path tempRoot;

    /** 照片落盘根目录 */
    private Path photoRoot;

    /** 分片上传服务桩 */
    private StubPhotoChunkUploadService chunkService;

    /** 待测控制器 */
    private PhotoController controller;

    /**
     * 每个用例前创建独立临时目录、服务桩与控制器。
     *
     * @throws IOException 创建临时目录失败
     */
    @BeforeEach
    public void setUp() throws IOException {
        // 创建独立临时目录
        tempRoot = Files.createTempDirectory("seen-photo-controller-test-");
        photoRoot = tempRoot.resolve("photo");
        Files.createDirectories(photoRoot);
        // 照片目录指向临时目录
        SeenConfig seenConfig = new SeenConfig();
        seenConfig.getPathConfig().setPhotoPath(photoRoot.toString() + File.separator);
        chunkService = new StubPhotoChunkUploadService();
        // 构造待测控制器（直传链路已不再直接访问 httpPhotoService，可传 null）
        controller = new PhotoController(null, seenConfig, new StubNowComponent(), chunkService);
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
     * 直传接口在文件为空时应返回业务错误。
     */
    @Test
    public void shouldRejectEmptyFileOnUpload() {
        // 文件为 null
        R<Integer> nullResult = controller.upload(1L, null);
        Assertions.assertEquals(nullResult.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(nullResult.getMsg(), "文件为空。");
        // 文件内容为空
        R<Integer> emptyResult = controller.upload(1L, new StubMultipartFile("a.jpg", new byte[0]));
        Assertions.assertEquals(emptyResult.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(emptyResult.getMsg(), "文件为空。");
    }

    /**
     * 直传接口在文件名不合法时应返回业务错误。
     */
    @Test
    public void shouldRejectIllegalFileNameOnUpload() {
        // 文件名为相对路径特殊名
        R<Integer> result = controller.upload(1L, new StubMultipartFile("..", new byte[]{1, 2, 3}));
        Assertions.assertEquals(result.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(result.getMsg(), "文件名不合法");
    }

    /**
     * 直传接口成功时应写入本地文件并把路径与大小传给保存服务。
     *
     * @throws IOException 读取本地文件失败
     */
    @Test
    public void shouldUploadDirectFileSuccess() throws IOException {
        // 待上传的图片内容
        byte[] content = "fake-image-content".getBytes(StandardCharsets.UTF_8);
        // 文件名带路径前缀，应按清洗后的文件名保存
        R<Integer> result = controller.upload(1L, new StubMultipartFile("../../头像.png", content));
        // 返回成功与照片ID
        Assertions.assertEquals(result.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertEquals(result.getData(), Integer.valueOf(100));
        // 校验保存服务入参
        Assertions.assertEquals(chunkService.savedUserId, Long.valueOf(1L));
        Assertions.assertEquals(chunkService.savedSize, (long) content.length);
        Assertions.assertTrue(chunkService.savedMinioPath.startsWith("20261223-"));
        Assertions.assertTrue(chunkService.savedMinioPath.endsWith("-头像.png"));
        // 本地落盘文件内容应与上传内容一致
        Assertions.assertArrayEquals(content, Files.readAllBytes(chunkService.savedLocalFile));
    }

    /**
     * 直传接口保存照片记录失败时应返回中文错误提示。
     */
    @Test
    public void shouldReturnErrorWhenSavePhotoFailed() {
        // 保存服务抛出业务异常
        chunkService.saveError = new SeenRuntimeException("保存照片记录失败");
        R<Integer> result = controller.upload(1L, new StubMultipartFile("a.jpg", new byte[]{1, 2, 3}));
        // 返回业务错误与原提示
        Assertions.assertEquals(result.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(result.getMsg(), "保存照片记录失败");
    }

    /**
     * 分片初始化接口应透传服务返回结果，异常时转为业务错误。
     */
    @Test
    public void shouldInitChunkUpload() {
        // 正常初始化
        ChunkUploadInitParam param = new ChunkUploadInitParam("a.jpg", 1024L, null);
        R<ChunkUploadInitResult> ok = controller.chunkInit(1L, param);
        Assertions.assertEquals(ok.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertEquals(ok.getData().chunkCount(), 2);
        Assertions.assertEquals(chunkService.lastInitUserId, Long.valueOf(1L));
        // 服务抛业务异常时返回错误码与中文提示
        chunkService.initError = new SeenRuntimeException("文件不能超过100MB");
        R<ChunkUploadInitResult> error = controller.chunkInit(1L, param);
        Assertions.assertEquals(error.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(error.getMsg(), "文件不能超过100MB");
    }

    /**
     * 分片上传接口应校验空文件、透传成功结果并转换业务异常。
     */
    @Test
    public void shouldUploadChunk() {
        // 分片为空
        R<Boolean> empty = controller.chunkUpload(1L, "a".repeat(32), 0, new StubMultipartFile("a.jpg", new byte[0]));
        Assertions.assertEquals(empty.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(empty.getMsg(), "分片内容为空");
        // 正常上传分片
        R<Boolean> ok = controller.chunkUpload(1L, "a".repeat(32), 1, new StubMultipartFile("a.jpg", new byte[]{1, 2, 3}));
        Assertions.assertEquals(ok.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertEquals(ok.getData(), Boolean.TRUE);
        Assertions.assertEquals(chunkService.uploadedUploadId, "a".repeat(32));
        Assertions.assertEquals(chunkService.uploadedChunkIndex, Integer.valueOf(1));
        Assertions.assertEquals(chunkService.uploadedSize, 3L);
        // 服务抛业务异常时返回错误码与中文提示
        chunkService.uploadError = new SeenRuntimeException("上传会话不存在或已过期");
        R<Boolean> error = controller.chunkUpload(1L, "a".repeat(32), 0, new StubMultipartFile("a.jpg", new byte[]{1}));
        Assertions.assertEquals(error.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(error.getMsg(), "上传会话不存在或已过期");
    }

    /**
     * 分片合并接口应返回照片ID，异常时转为业务错误。
     */
    @Test
    public void shouldMergeChunk() {
        // 正常合并
        R<Integer> ok = controller.chunkMerge(1L, "a".repeat(32));
        Assertions.assertEquals(ok.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertEquals(ok.getData(), Integer.valueOf(100));
        Assertions.assertEquals(chunkService.mergedUploadId, "a".repeat(32));
        // 服务抛业务异常时返回错误码与中文提示
        chunkService.mergeError = new SeenRuntimeException("分片不完整，缺少分片：[1]");
        R<Integer> error = controller.chunkMerge(1L, "a".repeat(32));
        Assertions.assertEquals(error.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(error.getMsg(), "分片不完整，缺少分片：[1]");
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
     * 分片上传服务桩：可配置异常与返回值，并记录调用参数。
     */
    private static class StubPhotoChunkUploadService implements PhotoChunkUploadService {

        /** 初始化业务异常 */
        private RuntimeException initError;

        /** 分片上传业务异常 */
        private RuntimeException uploadError;

        /** 合并业务异常 */
        private RuntimeException mergeError;

        /** 保存照片业务异常 */
        private RuntimeException saveError;

        /** 最近一次初始化的用户ID */
        private Long lastInitUserId;

        /** 最近一次上传的分片所属上传标识 */
        private String uploadedUploadId;

        /** 最近一次上传的分片序号 */
        private Integer uploadedChunkIndex;

        /** 最近一次上传的分片大小 */
        private long uploadedSize;

        /** 最近一次合并的上传标识 */
        private String mergedUploadId;

        /** 最近一次保存的用户ID */
        private Long savedUserId;

        /** 最近一次保存的本地文件 */
        private Path savedLocalFile;

        /** 最近一次保存的对象路径 */
        private String savedMinioPath;

        /** 最近一次保存的文件大小 */
        private long savedSize;

        @Override
        public ChunkUploadInitResult init(Long userId, ChunkUploadInitParam param) {
            // 模拟初始化异常
            if (initError != null) {
                throw initError;
            }
            lastInitUserId = userId;
            // 固定返回 2 片会话
            return new ChunkUploadInitResult("a".repeat(32), 512 * 1024, 2, List.of());
        }

        @Override
        public boolean uploadChunk(Long userId, String uploadId, Integer chunkIndex, InputStream inputStream, long size) {
            // 模拟分片上传异常
            if (uploadError != null) {
                throw uploadError;
            }
            uploadedUploadId = uploadId;
            uploadedChunkIndex = chunkIndex;
            uploadedSize = size;
            return true;
        }

        @Override
        public Integer merge(Long userId, String uploadId) {
            // 模拟合并异常
            if (mergeError != null) {
                throw mergeError;
            }
            mergedUploadId = uploadId;
            return 100;
        }

        @Override
        public Integer savePhotoFile(Long userId, Path localFile, String minioPath, long size) {
            // 模拟保存异常
            if (saveError != null) {
                throw saveError;
            }
            savedUserId = userId;
            savedLocalFile = localFile;
            savedMinioPath = minioPath;
            savedSize = size;
            return 100;
        }
    }

    /**
     * MultipartFile 桩：用于构造测试文件。
     */
    private static class StubMultipartFile implements MultipartFile {

        /** 原始文件名 */
        private final String originalFilename;

        /** 文件内容 */
        private final byte[] content;

        /**
         * 构造测试文件。
         *
         * @param originalFilename 原始文件名
         * @param content          文件内容
         */
        StubMultipartFile(String originalFilename, byte[] content) {
            this.originalFilename = originalFilename;
            this.content = content;
        }

        @Override
        public String getName() {
            // 表单字段名固定为 file
            return "file";
        }

        @Override
        public String getOriginalFilename() {
            // 返回测试指定的原始文件名
            return originalFilename;
        }

        @Override
        public String getContentType() {
            // 内容类型不影响测试逻辑
            return "image/jpeg";
        }

        @Override
        public boolean isEmpty() {
            // 内容为空即视为空文件
            return content == null || content.length == 0;
        }

        @Override
        public long getSize() {
            // 返回文件字节数
            return content == null ? 0L : content.length;
        }

        @Override
        public byte[] getBytes() {
            // 返回内容副本
            return content == null ? new byte[0] : content.clone();
        }

        @Override
        public InputStream getInputStream() {
            // 以字节数组构造输入流
            return new ByteArrayInputStream(content == null ? new byte[0] : content);
        }

        @Override
        public void transferTo(File dest) throws IOException {
            // 直接写入目标文件
            Files.write(dest.toPath(), content == null ? new byte[0] : content);
        }
    }
}
