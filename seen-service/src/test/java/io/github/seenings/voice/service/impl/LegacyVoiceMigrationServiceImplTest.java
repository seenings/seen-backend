package io.github.seenings.voice.service.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.file.model.StorageTypeAndPath;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.voice.component.LegacyVoiceMigrationRunner;
import io.github.seenings.voice.service.IVoiceService;
import io.github.seenings.voice.service.LegacyVoiceMigrationService;
import io.github.seenings.voice.service.VoiceObjectStorage;

/**
 * 历史本地录音迁移服务单元测试：覆盖成功迁移、文件缺失、路径越界跳过、上传失败与幂等重复执行。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class LegacyVoiceMigrationServiceImplTest {

    /** H2 内存数据库连接 */
    private Connection connection;

    /** jOOQ 上下文 */
    private DSLContext dsl;

    /** 真实语音服务实现（走 H2 的 voice / file 表） */
    private VoiceServiceImpl voiceService;

    /** 每次用例独立的历史录音根目录 */
    private Path voiceDir;

    /** 内存对象存储桩：记录上传结果并支持读取 */
    private RecordingVoiceObjectStorage storage;

    /** 被测迁移服务 */
    private LegacyVoiceMigrationServiceImpl migrationService;

    @BeforeAll
    public void setUpDatabase() throws Exception {
        // 建立与生产同构的 H2 MySQL 模式内存库
        connection = DriverManager.getConnection(
                "jdbc:h2:mem:legacy_voice_migration;DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        // voice 与 file 表结构对齐 Flyway 迁移后的线上结构
        dsl.execute("create table voice (id int auto_increment primary key, file_id int, path varchar(400) not null, "
                + "deleted tinyint default 0 not null, update_time timestamp default current_timestamp not null, "
                + "update_user int default 8888 not null)");
        dsl.execute("create table file (id int auto_increment primary key, storage_type int not null, "
                + "path varchar(2000) not null, name varchar(2000) not null)");
        voiceService = new VoiceServiceImpl(dsl);
    }

    @BeforeEach
    public void setUpCase() throws Exception {
        // 清空数据并创建本次用例独立的历史录音目录
        dsl.execute("delete from file");
        dsl.execute("delete from voice");
        voiceDir = Files.createTempDirectory("seen-voice-migrate-");
        storage = new RecordingVoiceObjectStorage();
        SeenConfig seenConfig = new SeenConfig();
        // 目录带分隔符，与本地开发配置 voice-path 风格一致
        seenConfig.getPathConfig().setVoicePath(voiceDir.toString() + "/");
        // 构造被测服务：真实 jOOQ 语音服务 + 内存对象存储 + 临时目录配置
        migrationService = new LegacyVoiceMigrationServiceImpl(voiceService, dsl, storage, seenConfig);
    }

    @AfterAll
    public void tearDownDatabase() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    /**
     * 本地文件存在时应上传 MinIO、写入 file 表并回填 voice.file_id。
     */
    @Test
    public void shouldMigrateExistingLegacyFileToMinio() throws IOException {
        // 创建历史录音文件与对应的 voice 记录（file_id 为空）
        String relativePath = "20261223/legacy-1.webm";
        Path legacyFile = voiceDir.resolve(relativePath);
        Files.createDirectories(legacyFile.getParent());
        byte[] content = new byte[]{1, 2, 3, 4};
        Files.write(legacyFile, content);
        Integer voiceId = voiceService.setPath(relativePath, 1L);

        // 执行迁移
        LegacyVoiceMigrationService.MigrationResult result = migrationService.migrateLocalVoices();

        // 统计应为扫描 1 条、迁移 1 条，其余为 0
        assertEquals(1, result.scanned());
        assertEquals(1, result.migrated());
        assertEquals(0, result.missing());
        assertEquals(0, result.failed());
        assertEquals(0, result.skipped());
        // 对象存储收到同名对象且内容与本地文件一致
        assertArrayEquals(content, storage.uploaded.get(relativePath));
        // voice 已关联 file 表并解析为 MINIO 存储类型
        Map<Integer, StorageTypeAndPath> map = voiceService.voiceIdToStorageTypeAndPath(Set.of(voiceId));
        assertNotNull(map.get(voiceId));
        assertEquals(StorageType.MINIO, map.get(voiceId).storageType());
        assertEquals(relativePath, map.get(voiceId).path());
        // file 表记录存储类型、对象路径与文件名
        Integer fileId = dsl.select(VoiceServiceImpl.Meta.FILE_ID)
                .from(VoiceServiceImpl.Meta.TABLE_NAME)
                .where(VoiceServiceImpl.Meta.ID.eq(voiceId))
                .fetchOne(VoiceServiceImpl.Meta.FILE_ID);
        assertNotNull(fileId);
        assertEquals(StorageType.MINIO.getIndex(), dsl.select(VoiceServiceImpl.FileMeta.STORAGE_TYPE)
                .from(VoiceServiceImpl.FileMeta.TABLE_NAME)
                .where(VoiceServiceImpl.FileMeta.ID.eq(fileId))
                .fetchOne(VoiceServiceImpl.FileMeta.STORAGE_TYPE));
        assertEquals("legacy-1.webm", dsl.select(VoiceServiceImpl.FileMeta.NAME)
                .from(VoiceServiceImpl.FileMeta.TABLE_NAME)
                .where(VoiceServiceImpl.FileMeta.ID.eq(fileId))
                .fetchOne(VoiceServiceImpl.FileMeta.NAME));
    }

    /**
     * 本地历史文件已丢失时只统计缺失，不写 file 表也不改 voice.file_id。
     */
    @Test
    public void shouldCountMissingWhenLegacyFileGone() {
        // 插入一条本地文件不存在的历史语音记录
        Integer voiceId = voiceService.setPath("missing/not-exist.webm", 1L);

        LegacyVoiceMigrationService.MigrationResult result = migrationService.migrateLocalVoices();

        assertEquals(1, result.scanned());
        assertEquals(0, result.migrated());
        assertEquals(1, result.missing());
        assertEquals(0, result.failed());
        assertTrue(storage.uploaded.isEmpty());
        // file 表无新增且 voice.file_id 仍为空
        assertEquals(0, dsl.fetchCount(VoiceServiceImpl.FileMeta.TABLE_NAME));
        assertNull(dsl.select(VoiceServiceImpl.Meta.FILE_ID)
                .from(VoiceServiceImpl.Meta.TABLE_NAME)
                .where(VoiceServiceImpl.Meta.ID.eq(voiceId))
                .fetchOne(VoiceServiceImpl.Meta.FILE_ID));
    }

    /**
     * 越界路径、绝对路径与空路径必须被跳过，不能读取根目录之外的文件。
     */
    @Test
    public void shouldSkipTraversalAndAbsolutePaths() throws IOException {
        // 根目录外放一个可读文件，验证不会被 ../ 读取上传
        Path outside = voiceDir.getParent().resolve("outside-legacy.webm");
        Files.write(outside, new byte[]{9});
        try {
            voiceService.setPath("../outside-legacy.webm", 1L);
            voiceService.setPath("/abs/path.webm", 1L);

            LegacyVoiceMigrationService.MigrationResult result = migrationService.migrateLocalVoices();

            assertEquals(2, result.scanned());
            assertEquals(0, result.migrated());
            assertEquals(0, result.missing());
            assertEquals(0, result.failed());
            assertEquals(2, result.skipped());
            assertTrue(storage.uploaded.isEmpty());
        } finally {
            Files.deleteIfExists(outside);
        }
    }

    /**
     * 上传对象存储异常时归类为失败，voice.file_id 保持为空，后续可重试。
     */
    @Test
    public void shouldCountFailedWhenUploadThrows() throws IOException {
        // 准备本地存在的历史录音文件
        Path legacyFile = voiceDir.resolve("fail.webm");
        Files.write(legacyFile, new byte[]{7});
        voiceService.setPath("fail.webm", 1L);
        // 使用上传必抛异常的对象存储桩
        SeenConfig seenConfig = new SeenConfig();
        seenConfig.getPathConfig().setVoicePath(voiceDir.toString() + "/");
        VoiceObjectStorage failingStorage = new RecordingVoiceObjectStorage() {
            @Override
            public void upload(InputStream inputStream, long size, String objectName) {
                throw new IllegalStateException("minio unavailable");
            }
        };
        LegacyVoiceMigrationServiceImpl service =
                new LegacyVoiceMigrationServiceImpl(voiceService, dsl, failingStorage, seenConfig);

        LegacyVoiceMigrationService.MigrationResult result = service.migrateLocalVoices();

        assertEquals(1, result.scanned());
        assertEquals(0, result.migrated());
        assertEquals(1, result.failed());
        // 失败时不得写入 file 表
        assertEquals(0, dsl.fetchCount(VoiceServiceImpl.FileMeta.TABLE_NAME));
    }

    /**
     * 已关联 file_id 的语音不会被再次扫描，保证重复启动幂等。
     */
    @Test
    public void shouldIgnoreAlreadyMigratedVoices() {
        // 模拟新上传链路已写入 file 与 file_id
        Integer fileId = voiceService.setFile(StorageType.MINIO, "new-record.webm", "new-record.webm");
        voiceService.setFileId(fileId, "new-record.webm");

        LegacyVoiceMigrationService.MigrationResult result = migrationService.migrateLocalVoices();

        assertEquals(0, result.scanned());
        assertTrue(storage.uploaded.isEmpty());
    }

    /**
     * 启动任务捕获迁移异常，任何失败都不能阻断应用启动。
     */
    @Test
    public void runnerShouldSwallowServiceException() {
        // 迁移服务固定抛异常，模拟数据库不可用等情况
        LegacyVoiceMigrationService failing = () -> {
            throw new IllegalStateException("db unavailable");
        };
        LegacyVoiceMigrationRunner runner = new LegacyVoiceMigrationRunner(failing);
        // 启动任务内部捕获异常，不向 Spring 启动链路冒泡
        assertDoesNotThrow(() -> runner.run(null));
    }

    /**
     * 记录上传内容的内存对象存储桩。
     */
    private static class RecordingVoiceObjectStorage implements VoiceObjectStorage {

        /** 对象名到内容的映射 */
        private final Map<String, byte[]> uploaded = new LinkedHashMap<>();

        @Override
        public void upload(InputStream inputStream, long size, String objectName) {
            try {
                // 记录上传内容，供断言与回读校验
                uploaded.put(objectName, inputStream.readAllBytes());
            } catch (IOException e) {
                throw new IllegalStateException("读取上传流失败", e);
            }
        }

        @Override
        public InputStream download(String objectName) {
            // 下载时返回已上传内容，未上传返回 null
            byte[] content = uploaded.get(objectName);
            return content == null ? null : new ByteArrayInputStream(content);
        }
    }
}
