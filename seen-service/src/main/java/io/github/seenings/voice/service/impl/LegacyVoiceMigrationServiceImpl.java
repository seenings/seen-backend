package io.github.seenings.voice.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jooq.DSLContext;
import org.springframework.stereotype.Service;

import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.voice.entity.Voice;
import io.github.seenings.voice.service.IVoiceService;
import io.github.seenings.voice.service.LegacyVoiceMigrationService;
import io.github.seenings.voice.service.VoiceObjectStorage;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 历史本地录音迁移实现：仅处理 voice.file_id 为空且本地文件仍存在的记录，幂等可重复执行。
 *
 * @author 池老师
 */
@Slf4j
@Service
@AllArgsConstructor
public class LegacyVoiceMigrationServiceImpl implements LegacyVoiceMigrationService {

    /** 语音数据服务，用于写入 file 表 */
    private final IVoiceService iVoiceService;

    /** jOOQ 上下文，用于扫描与回填 voice 表 */
    private final DSLContext dslContext;

    /** 语音对象存储（MinIO） */
    private final VoiceObjectStorage voiceObjectStorage;

    /** 系统配置（读取历史本地录音目录） */
    private final SeenConfig seenConfig;

    /**
     * 迁移单条历史语音的归类结果。
     */
    private enum MigrateStatus {
        /** 已成功迁移到 MinIO 并回填 file_id */
        MIGRATED,
        /** 本地历史文件已丢失 */
        MISSING,
        /** 上传、写库或回填失败 */
        FAILED,
        /** 路径为空、非法或越界，跳过 */
        SKIPPED
    }

    /**
     * 扫描历史本地录音记录，将本地仍存在的录音上传到 MinIO 并回填 file 记录与 voice.file_id。
     *
     * @return 迁移统计结果
     */
    @Override
    public MigrationResult migrateLocalVoices() {
        // 只扫描未关联 file 表、未逻辑删除且有历史路径的语音记录
        List<Voice> legacyVoices = dslContext.select(VoiceServiceImpl.Meta.ID, VoiceServiceImpl.Meta.PATH)
                .from(VoiceServiceImpl.Meta.TABLE_NAME)
                .where(VoiceServiceImpl.Meta.FILE_ID.isNull())
                .and(VoiceServiceImpl.Meta.PATH.isNotNull())
                .and(VoiceServiceImpl.Meta.DELETED.eq(0))
                .fetchInto(Voice.class);
        // 没有任何历史记录时直接返回，避免无意义遍历
        if (legacyVoices.isEmpty()) {
            return new MigrationResult(0, 0, 0, 0, 0);
        }
        // 解析历史本地录音根目录并标准化，作为越界校验基准
        Path baseDir = Paths.get(seenConfig.getPathConfig().getVoicePath()).toAbsolutePath().normalize();
        // 用 Stream 将每条记录归类，再按状态汇总数量
        Map<MigrateStatus, Long> counts = legacyVoices.stream()
                .map(voice -> migrateOne(voice, baseDir))
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        // 组装统计结果返回给启动任务记录日志
        return new MigrationResult(
                legacyVoices.size(),
                counts.getOrDefault(MigrateStatus.MIGRATED, 0L).intValue(),
                counts.getOrDefault(MigrateStatus.MISSING, 0L).intValue(),
                counts.getOrDefault(MigrateStatus.FAILED, 0L).intValue(),
                counts.getOrDefault(MigrateStatus.SKIPPED, 0L).intValue());
    }

    /**
     * 迁移单条历史语音：校验路径与文件存在性后上传 MinIO 并回填 file_id。
     *
     * @param voice   历史语音记录（含 id 与 path）
     * @param baseDir 历史本地录音根目录（绝对路径）
     * @return 该条记录的迁移归类结果
     */
    private MigrateStatus migrateOne(Voice voice, Path baseDir) {
        String rawPath = voice.getPath();
        // 空路径无法定位文件，按跳过处理
        if (rawPath == null || rawPath.isBlank()) {
            log.warn("历史录音路径为空，跳过迁移，语音ID：{}", voice.getId());
            return MigrateStatus.SKIPPED;
        }
        try {
            // 统一分隔符为 / 后解析相对路径，保证 Windows/Linux 行为一致
            String normalizedRelative = rawPath.replace('\\', '/');
            Path relative = Paths.get(normalizedRelative);
            // 拒绝绝对路径，避免读取历史录音目录之外的文件
            if (relative.isAbsolute()) {
                log.warn("历史录音路径为绝对路径，跳过迁移，语音ID：{}，路径：{}", voice.getId(), rawPath);
                return MigrateStatus.SKIPPED;
            }
            // 解析目标文件并校验仍位于历史录音根目录内，防止 ../ 越界
            Path target = baseDir.resolve(relative).normalize();
            if (!target.startsWith(baseDir)) {
                log.warn("历史录音路径越界，跳过迁移，语音ID：{}，路径：{}", voice.getId(), rawPath);
                return MigrateStatus.SKIPPED;
            }
            // 本地文件不存在说明历史录音已丢失，只能跳过并依赖前端降级展示
            if (!Files.isRegularFile(target)) {
                log.warn("历史录音本地文件不存在，无法迁移，语音ID：{}，路径：{}", voice.getId(), rawPath);
                return MigrateStatus.MISSING;
            }
            // 历史路径直接作为 MinIO 对象名，保持唯一且便于回溯
            String objectName = normalizedRelative;
            // 文件名取路径最后一段，供 MediaType 推断音频类型
            String fileName = relative.getFileName() == null ? objectName : relative.getFileName().toString();
            long size = Files.size(target);
            // 上传本地录音到 MinIO，桶不存在时由对象存储自动创建
            try (InputStream inputStream = Files.newInputStream(target)) {
                voiceObjectStorage.upload(inputStream, size, objectName);
            }
            // 参考照片模式：先写 file 表（MINIO 存储类型）再回填 voice.file_id
            Integer fileId = iVoiceService.setFile(StorageType.MINIO, objectName, fileName);
            if (fileId == null) {
                log.warn("写入历史录音 file 记录失败，语音ID：{}，对象：{}", voice.getId(), objectName);
                return MigrateStatus.FAILED;
            }
            // 仅当 file_id 仍为空时回填，避免并发重复迁移覆盖已有值
            int updated = dslContext.update(VoiceServiceImpl.Meta.TABLE_NAME)
                    .set(VoiceServiceImpl.Meta.FILE_ID, fileId)
                    .where(VoiceServiceImpl.Meta.ID.eq(voice.getId()))
                    .and(VoiceServiceImpl.Meta.FILE_ID.isNull())
                    .execute();
            if (updated == 0) {
                log.warn("回填历史录音 file_id 未命中，语音ID：{}，文件ID：{}", voice.getId(), fileId);
                return MigrateStatus.FAILED;
            }
            // 记录迁移成功日志，便于线上核对
            log.info("历史录音已迁移到 MinIO，语音ID：{}，对象：{}", voice.getId(), objectName);
            return MigrateStatus.MIGRATED;
        } catch (InvalidPathException e) {
            // 路径包含非法字符时跳过该条记录
            log.warn("历史录音路径非法，跳过迁移，语音ID：{}，路径：{}", voice.getId(), rawPath);
            return MigrateStatus.SKIPPED;
        } catch (IOException | RuntimeException e) {
            // 单条失败不影响后续记录与其他启动任务
            log.warn("历史录音迁移失败，语音ID：{}，路径：{}", voice.getId(), rawPath, e);
            return MigrateStatus.FAILED;
        }
    }
}
