package io.github.seenings.sys.model;

import lombok.Data;

/**
 * 公司名称词库配置：控制每周热搜抓取、抓取地址、Redis 缓存有效期与联想条数。
 *
 * @author 池老师
 */
@Data
public class SeenCompanyConfig {

    /**
     * 是否开启每周热搜抓取定时任务
     */
    private boolean hotRefreshEnabled = true;

    /**
     * 企业热搜榜页面地址（默认国家企业信用信息公示系统全国热搜榜）
     */
    private String hotListUrl = "https://www.gsxt.gov.cn/corp-query-entprise-info-hot-search-list.html?province=100000";

    /**
     * 每周抓取 Cron 表达式（Spring 6 位：秒 分 时 日 月 周），默认每周一凌晨 3 点
     */
    private String hotRefreshCron = "0 0 3 * * MON";

    /**
     * Redis 公司名称缓存有效期（秒），默认 8 天；过期后首次联想时从 MySQL 回填
     */
    private long cacheTtlSeconds = 691200L;

    /**
     * 输入联想最多返回的公司名称条数
     */
    private int suggestLimit = 10;

    /**
     * 抓取网页超时时间（秒）
     */
    private int fetchTimeoutSeconds = 15;

    /**
     * 抓取网页失败重试次数（含首次请求）
     */
    private int fetchRetryTimes = 3;

    /**
     * 抓取网页失败重试间隔（毫秒）
     */
    private long fetchRetryIntervalMillis = 1500L;

    /**
     * 无头浏览器渲染侧车地址（为空表示不启用）：直连抓取被 WAF 拦截或失败时回退该地址，
     * 支持 {url} 占位符，未包含占位符时自动追加 ?url=编码后的目标地址
     */
    private String renderUrl = "";

    /**
     * 渲染侧车等待超时时间（秒），浏览器执行 WAF 挑战与页面渲染通常需要数十秒
     */
    private int renderTimeoutSeconds = 60;
}
