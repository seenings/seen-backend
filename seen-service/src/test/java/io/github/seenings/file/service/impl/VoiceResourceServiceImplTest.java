package io.github.seenings.file.service.impl;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.file.model.StorageTypeAndPath;
import io.github.seenings.file.model.VoiceResource;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.voice.service.IVoiceService;
import io.github.seenings.voice.service.VoiceObjectStorage;

/**
 * 语音资源服务单元测试：验证 MinIO 读取、缺失返回 null、历史本地兜底与异常兜底。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class VoiceResourceServiceImplTest {

    /**
     * 语音记录不存在时返回 null。
     */
    @Test
    public void shouldReturnNullWhenVoiceRecordMissing() {
        // 语音服务返回空 Map 模拟记录不存在
        VoiceResourceServiceImpl service = new VoiceResourceServiceImpl(
                new StubVoiceService(Map.of()), new StubVoiceObjectStorage(null), new SeenConfig());
        Assertions.assertNull(service.voiceIdToResource(1));
    }

    /**
     * MinIO 存储的语音应返回对应流与文件名。
     */
    @Test
    public void shouldReturnResourceWhenMinioObjectExists() {
        // MinIO 存储类型与对象名
        Map<Integer, StorageTypeAndPath> map = Map.of(1,
                new StorageTypeAndPath(StorageType.MINIO, "20261226-record.webm"));
        // 对象存储返回固定内容流
        VoiceObjectStorage storage = new StubVoiceObjectStorage(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        VoiceResourceServiceImpl service = new VoiceResourceServiceImpl(
                new StubVoiceService(map), storage, new SeenConfig());
        VoiceResource resource = service.voiceIdToResource(1);
        Assertions.assertNotNull(resource);
        Assertions.assertEquals("20261226-record.webm", resource.fileName());
        try (InputStream inputStream = resource.inputStream()) {
            Assertions.assertArrayEquals(new byte[]{1, 2, 3}, inputStream.readAllBytes());
        } catch (IOException e) {
            Assertions.fail("读取测试录音流失败", e);
        }
    }

    /**
     * MinIO 对象不存在时返回 null，由控制器转 404。
     */
    @Test
    public void shouldReturnNullWhenMinioObjectMissing() {
        // MinIO 对象返回 null 模拟对象缺失
        Map<Integer, StorageTypeAndPath> map = Map.of(1,
                new StorageTypeAndPath(StorageType.MINIO, "missing.webm"));
        VoiceResourceServiceImpl service = new VoiceResourceServiceImpl(
                new StubVoiceService(map), new StubVoiceObjectStorage(null), new SeenConfig());
        Assertions.assertNull(service.voiceIdToResource(1));
    }

    /**
     * 历史本地语音记录仍可通过资源接口读取，但不再通过本地静态 URL 暴露。
     */
    @Test
    public void shouldReadLegacyLocalVoiceFile() throws IOException {
        // 创建临时历史录音文件与目录配置
        Path tempDir = Files.createTempDirectory("seen-voice-legacy-");
        Path voiceFile = tempDir.resolve("legacy.webm");
        Files.write(voiceFile, new byte[]{4, 5, 6});
        try {
            SeenConfig seenConfig = new SeenConfig();
            seenConfig.getPathConfig().setVoicePath(tempDir.toString() + "/");
            Map<Integer, StorageTypeAndPath> map = Map.of(1,
                    new StorageTypeAndPath(StorageType.LOCAL, "legacy.webm"));
            VoiceResourceServiceImpl service = new VoiceResourceServiceImpl(
                    new StubVoiceService(map), new StubVoiceObjectStorage(null), seenConfig);
            VoiceResource resource = service.voiceIdToResource(1);
            Assertions.assertNotNull(resource);
            Assertions.assertEquals("legacy.webm", resource.fileName());
            try (InputStream inputStream = resource.inputStream()) {
                Assertions.assertArrayEquals(new byte[]{4, 5, 6}, inputStream.readAllBytes());
            }
        } finally {
            Files.deleteIfExists(voiceFile);
            Files.deleteIfExists(tempDir);
        }
    }

    /**
     * 对象存储读取抛出异常时返回 null，避免向接口层冒泡 500。
     */
    @Test
    public void shouldReturnNullWhenObjectStorageThrows() {
        // 对象存储读取固定抛异常
        VoiceObjectStorage storage = new StubVoiceObjectStorage(null) {
            @Override
            public InputStream download(String objectName) {
                throw new IllegalStateException("minio unavailable");
            }
        };
        Map<Integer, StorageTypeAndPath> map = Map.of(1,
                new StorageTypeAndPath(StorageType.MINIO, "record.webm"));
        VoiceResourceServiceImpl service = new VoiceResourceServiceImpl(
                new StubVoiceService(map), storage, new SeenConfig());
        Assertions.assertNull(service.voiceIdToResource(1));
    }

    /**
     * 语音数据服务桩：仅通过构造传入的映射返回存储信息。
     */
    private static class StubVoiceService implements IVoiceService {

        /** 预置的语音存储信息映射 */
        private final Map<Integer, StorageTypeAndPath> result;

        StubVoiceService(Map<Integer, StorageTypeAndPath> result) {
            this.result = result;
        }

        @Override
        public Integer setPath(String path, Long userId) {
            return null;
        }

        @Override
        public Integer setFile(StorageType storageType, String path, String name) {
            return null;
        }

        @Override
        public Integer setFileId(Integer fileId, String path) {
            return null;
        }

        @Override
        public Map<Integer, String> voiceIdToUrl(Set<Integer> voiceIds) {
            return Map.of();
        }

        @Override
        public Map<Integer, String> voiceIdToPath(Set<Integer> voiceIds) {
            return Map.of();
        }

        @Override
        public Map<Integer, StorageTypeAndPath> voiceIdToStorageTypeAndPath(Set<Integer> voiceIds) {
            return result;
        }
    }

    /**
     * 语音对象存储桩：上传忽略，下载返回预置流。
     */
    private static class StubVoiceObjectStorage implements VoiceObjectStorage {

        /** 下载时返回的流 */
        private final InputStream downloadResult;

        StubVoiceObjectStorage(InputStream downloadResult) {
            this.downloadResult = downloadResult;
        }

        @Override
        public void upload(InputStream inputStream, long size, String objectName) {
            // 当前用例不涉及上传
        }

        @Override
        public InputStream download(String objectName) {
            return downloadResult;
        }
    }
}
