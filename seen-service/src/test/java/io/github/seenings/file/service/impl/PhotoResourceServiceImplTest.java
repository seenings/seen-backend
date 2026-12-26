package io.github.seenings.file.service.impl;

import org.junit.jupiter.api.TestInstance;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.file.model.StorageTypeAndPath;
import io.github.seenings.photo.http.HttpPhotoService;
import io.github.seenings.sys.config.SeenConfig;

/**
 * 照片资源服务单元测试：验证缺失记录、缺失本地文件、下游异常时返回 null 而非 500。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class PhotoResourceServiceImplTest {

    /**
     * 下游返回空 Map（照片记录不存在）时返回 null。
     */
    @Test
    public void shouldReturnNullWhenPhotoRecordMissing() {
        // 构造返回空 Map 的照片服务
        PhotoResourceServiceImpl service = new PhotoResourceServiceImpl(new StubHttpPhotoService(Map.of()), new SeenConfig());
        // 断言返回 null，由控制器转换为 404
        Assertions.assertNull(service.photoIdToInputStream(1));
    }

    /**
     * 存储类型或路径为空时返回 null。
     */
    @Test
    public void shouldReturnNullWhenStorageTypeOrPathMissing() {
        // 路径为 null 的记录
        Map<Integer, StorageTypeAndPath> nullPathMap = Map.of(1, new StorageTypeAndPath(StorageType.LOCAL, null));
        PhotoResourceServiceImpl nullPathService = new PhotoResourceServiceImpl(new StubHttpPhotoService(nullPathMap), new SeenConfig());
        Assertions.assertNull(nullPathService.photoIdToInputStream(1));
        // 存储类型为 null 的记录
        Map<Integer, StorageTypeAndPath> nullTypeMap = Map.of(1, new StorageTypeAndPath(null, "a.jpg"));
        PhotoResourceServiceImpl nullTypeService = new PhotoResourceServiceImpl(new StubHttpPhotoService(nullTypeMap), new SeenConfig());
        Assertions.assertNull(nullTypeService.photoIdToInputStream(1));
    }

    /**
     * 本地文件缺失时返回 null 而不是抛出异常。
     */
    @Test
    public void shouldReturnNullWhenLocalFileMissing() {
        // 指向不存在的本地文件路径
        Map<Integer, StorageTypeAndPath> map = Map.of(1, new StorageTypeAndPath(StorageType.LOCAL, "not-exists-photo.jpg"));
        SeenConfig seenConfig = new SeenConfig();
        // 配置照片根目录为临时目录，确保拼接后的文件不存在
        seenConfig.getPathConfig().setPhotoPath(System.getProperty("java.io.tmpdir") + "/");
        PhotoResourceServiceImpl service = new PhotoResourceServiceImpl(new StubHttpPhotoService(map), seenConfig);
        // 断言返回 null
        Assertions.assertNull(service.photoIdToInputStream(1));
    }

    /**
     * 下游查询抛出异常时返回 null，避免向上冒泡导致 500。
     */
    @Test
    public void shouldReturnNullWhenHttpPhotoServiceThrows() {
        // 构造查询即抛异常的照片服务
        HttpPhotoService throwingService = new StubHttpPhotoService(null) {
            @Override
            public Map<Integer, StorageTypeAndPath> photoIdToStorageTypeAndPath(Set<Integer> photoIds) {
                throw new IllegalStateException("downstream unavailable");
            }
        };
        PhotoResourceServiceImpl service = new PhotoResourceServiceImpl(throwingService, new SeenConfig());
        // 断言吞掉异常并返回 null
        Assertions.assertNull(service.photoIdToInputStream(1));
    }

    /**
     * 本地文件存在时应正常返回文件流。
     *
     * @throws IOException 创建临时文件失败
     */
    @Test
    public void shouldReturnStreamWhenLocalFileExists() throws IOException {
        // 创建临时照片文件
        Path tempFile = Files.createTempFile("seen-photo-test-", ".jpg");
        try {
            // 写入测试字节
            Files.write(tempFile, new byte[]{1, 2, 3});
            // 构造指向临时文件的记录
            Map<Integer, StorageTypeAndPath> map = Map.of(1, new StorageTypeAndPath(StorageType.LOCAL, tempFile.getFileName().toString()));
            SeenConfig seenConfig = new SeenConfig();
            // 照片根目录指向临时文件所在目录
            seenConfig.getPathConfig().setPhotoPath(tempFile.getParent().toString() + "/");
            PhotoResourceServiceImpl service = new PhotoResourceServiceImpl(new StubHttpPhotoService(map), seenConfig);
            // 读取并断言文件内容
            try (InputStream inputStream = service.photoIdToInputStream(1)) {
                Assertions.assertNotNull(inputStream);
                Assertions.assertArrayEquals(new byte[]{1, 2, 3}, inputStream.readAllBytes());
            }
        } finally {
            // 清理临时文件
            Files.deleteIfExists(tempFile);
        }
    }

    /**
     * HttpPhotoService 桩：仅关注存储信息查询，其余方法不参与测试。
     */
    private static class StubHttpPhotoService implements HttpPhotoService {

        /** 待返回的照片存储信息映射 */
        private final Map<Integer, StorageTypeAndPath> result;

        /**
         * 构造桩服务。
         *
         * @param result 查询返回的映射
         */
        StubHttpPhotoService(Map<Integer, StorageTypeAndPath> result) {
            this.result = result;
        }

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
            // 当前用例不涉及
            return null;
        }

        @Override
        public Map<Integer, StorageTypeAndPath> photoIdToStorageTypeAndPath(Set<Integer> photoIds) {
            // 返回预置的存储信息映射
            return result;
        }

        @Override
        public Map<Integer, String> photoIdToFileName(Set<Integer> photoIds) {
            // 当前用例不涉及
            return Map.of();
        }
    }
}
