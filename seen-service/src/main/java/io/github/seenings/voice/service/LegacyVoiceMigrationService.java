package io.github.seenings.voice.service;

/**
 * 历史本地录音迁移服务：把 MinIO 改造前写入本地目录、尚未关联 file 表的语音迁移到 MinIO。
 *
 * @author 池老师
 */
public interface LegacyVoiceMigrationService {

    /**
     * 扫描历史本地录音记录，将本地仍存在的录音上传到 MinIO 并回填 file 记录与 voice.file_id。
     * <p>该操作幂等可重复执行：仅处理 file_id 为空且本地文件仍存在的记录，不会删除任何历史记录。</p>
     *
     * @return 迁移统计结果
     */
    MigrationResult migrateLocalVoices();

    /**
     * 迁移结果统计。
     *
     * @param scanned  扫描到的历史语音记录数
     * @param migrated 成功迁移到 MinIO 的记录数
     * @param missing  本地文件已丢失的记录数
     * @param failed   迁移过程中出现异常的记录数
     * @param skipped  路径非法或越界被跳过的记录数
     */
    record MigrationResult(int scanned, int migrated, int missing, int failed, int skipped) {
    }
}
