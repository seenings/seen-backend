package io.github.seenings.company.scheduler;

import io.github.seenings.company.service.CompanyNameService;
import io.github.seenings.sys.config.SeenConfig;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 企业热搜榜每周定时刷新任务：默认每周一凌晨 3 点抓取最新热搜企业并写入 Redis 与 MySQL。
 *
 * @author 池老师
 */
@Slf4j
@Component
@AllArgsConstructor
public class CompanyHotListScheduler {

    /** 公司名称服务 */
    private final CompanyNameService companyNameService;

    /** 全局配置：读取定时任务开关 */
    private final SeenConfig seenConfig;

    /**
     * 每周刷新企业热搜榜；失败只记录日志并保留原有词库与缓存。
     */
    @Scheduled(cron = "${seen.company-config.hot-refresh-cron:0 0 3 * * MON}")
    public void refreshWeeklyHotList() {
        // 配置关闭时跳过本次任务
        if (!seenConfig.getCompanyConfig().isHotRefreshEnabled()) {
            log.info("企业热搜榜每周刷新已关闭，跳过执行");
            return;
        }
        try {
            // 抓取解析并更新数据库与 Redis
            int count = companyNameService.refreshHotList();
            // 记录刷新结果条数
            log.info("企业热搜榜每周刷新成功，共 {} 条", count);
        } catch (RuntimeException e) {
            // 失败时保留原有数据，避免词库被清空
            log.warn("企业热搜榜每周刷新失败，保留原词库与缓存：{}", e.getMessage());
        }
    }
}
