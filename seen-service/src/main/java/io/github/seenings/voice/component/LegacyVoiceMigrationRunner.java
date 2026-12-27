package io.github.seenings.voice.component;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import io.github.seenings.voice.service.LegacyVoiceMigrationService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 启动时执行历史本地录音迁移：把仍可读取的旧录音搬入 MinIO，异常不影响服务启动。
 *
 * @author 池老师
 */
@Slf4j
@Component
@AllArgsConstructor
public class LegacyVoiceMigrationRunner implements ApplicationRunner {

    /** 历史本地录音迁移服务 */
    private final LegacyVoiceMigrationService legacyVoiceMigrationService;

    /**
     * 应用启动完成后执行一次幂等迁移，并输出汇总统计。
     *
     * @param args 启动参数
     */
    @Override
    public void run(ApplicationArguments args) {
        try {
            // 执行迁移并获取统计结果
            LegacyVoiceMigrationService.MigrationResult result = legacyVoiceMigrationService.migrateLocalVoices();
            // 没有历史记录时静默返回，避免正常启动刷日志
            if (result.scanned() == 0) {
                return;
            }
            // 有成功迁移时记录信息级汇总；否则记录告警提醒存在无法迁移的历史记录
            if (result.migrated() > 0) {
                log.info("历史本地录音迁移完成：扫描 {} 条，迁移 {} 条，缺失 {} 条，失败 {} 条，跳过 {} 条",
                        result.scanned(), result.migrated(), result.missing(), result.failed(), result.skipped());
            } else {
                log.warn("未迁移任何历史本地录音：扫描 {} 条，缺失 {} 条，失败 {} 条，跳过 {} 条",
                        result.scanned(), result.missing(), result.failed(), result.skipped());
            }
        } catch (RuntimeException e) {
            // 兜底能力失败不得阻断服务启动
            log.error("历史本地录音迁移任务执行失败，已跳过", e);
        }
    }
}
