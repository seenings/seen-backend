package io.github.seenings.address.admindivision;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 行政区划直连+Redis 缓存配置：默认读取 Redis 缓存，缓存缺失时直连民政部国家地名信息库。
 * 所有外联均受开关、超时、限速与熔断冷却保护，源站异常不影响用户正常选择旧版省市（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
@Data
@Component
@ConfigurationProperties(prefix = "seen.admin-division")
public class AdminDivisionProperties {

    /**
     * 是否启用新版行政区划数据（读缓存与直连均受此总开关控制）
     */
    private boolean enabled = true;

    /**
     * 是否允许缓存未命中时直连民政部网站；关掉后只消费 Redis 已有缓存
     */
    private boolean fetchEnabled = true;

    /**
     * 民政部分页查询接口地址（由 XzqhVersionPublish.html 页面调用）
     */
    private String sourceUrl = "https://dmfw.mca.gov.cn/xzqh/getCodeList";

    /**
     * 民政部行政区划代码版本发布页：直连解析当前发布表名
     */
    private String publishPageUrl = "https://dmfw.mca.gov.cn/XzqhVersionPublish.html";

    /**
     * 民政部版本列表接口（发布页未声明表名时兜底）
     */
    private String versionListUrl = "https://dmfw.mca.gov.cn/xzqh/getVersionList";

    /**
     * 运维手工锁定发布表名（如 Xzqh20251231）；为空表示每次从发布页自动识别最新版本
     */
    private String sourceTable = "";

    /**
     * 手工锁定表名时的数据截止日期（yyyy-MM-dd）；为空时由表名推导
     */
    private String dataCutoff = "";

    /**
     * 低频缓存预热 cron：直连只发生在预热或缓存冷启动，用户请求始终优先读 Redis
     */
    private String refreshCron = "0 30 3 * * *";

    /**
     * 分页大小
     */
    private int pageSize = 1000;

    /**
     * 请求间隔毫秒，限速避免触发源站风控
     */
    private long requestIntervalMillis = 150;

    /**
     * 单次请求超时秒（短超时优先保障用户侧稳定）
     */
    private int timeoutSeconds = 15;

    /**
     * 抓取失败后的熔断冷却秒数，冷却期内不再直连源站
     */
    private long failureCooldownSeconds = 300;

    /**
     * 缓存刷新分布式锁持有秒数，避免并发重复直连
     */
    private long refreshLockSeconds = 60;

    /**
     * 快照与版本指针缓存天数（保留上次成功数据，源站宕机也能展示）
     */
    private long snapshotTtlDays = 30;

    /**
     * 子节点/级联树缓存天数
     */
    private long childrenTtlDays = 7;
}
