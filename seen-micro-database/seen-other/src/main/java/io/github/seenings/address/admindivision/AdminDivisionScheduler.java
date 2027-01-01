package io.github.seenings.address.admindivision;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 行政区划缓存低频预热定时任务：每日凌晨直连一次刷新 Redis 缓存，
 * 用户选择始终读缓存，不因源站波动受影响（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
@Slf4j
@Configuration
@EnableScheduling
@AllArgsConstructor
public class AdminDivisionScheduler {

    /**
     * 行政区划配置
     */
    private AdminDivisionProperties properties;

    /**
     * 直连刷新服务
     */
    private AdminDivisionRefreshService adminDivisionRefreshService;

    /**
     * 每日低频预热；失败不打断调度且保留旧缓存
     */
    @Scheduled(cron = "${seen.admin-division.refresh-cron:0 30 3 * * *}")
    public void refreshNational() {
        // 总开关或直连开关关闭时跳过
        if (!properties.isEnabled() || !properties.isFetchEnabled()) {
            return;
        }
        try {
            // 刷新失败仅记录日志，Redis 旧版本继续服务用户
            adminDivisionRefreshService.refresh();
        } catch (RuntimeException error) {
            log.error("行政区划缓存预热失败，继续使用旧缓存", error);
        }
    }
}
