package io.github.seenings.company.service.impl;

import io.github.seenings.company.cache.CompanyNameCache;
import io.github.seenings.company.fetcher.CompanyHotListFetcher;
import io.github.seenings.company.parser.CompanyHotListParser;
import io.github.seenings.company.repository.CompanyNameRepository;
import io.github.seenings.company.service.CompanyNameService;
import io.github.seenings.company.service.CompanyNameWriter;
import io.github.seenings.company.util.CompanyNameUtil;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenCompanyConfig;
import io.github.seenings.time.util.SeenTimeUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 公司名称联想与词库维护服务实现。
 * <p>
 * 读路径：优先读取 Redis ZSet，键缺失/过期时从 MySQL 回填，Redis 异常时直接回退 MySQL；
 * 写路径：用户录入新名称时立即写入 Redis，并异步落库 MySQL，保证联想速度与数据不丢失。
 *
 * @author 池老师
 */
@Slf4j
@Service
public class CompanyNameServiceImpl implements CompanyNameService {

    /** 全局配置：读取词库缓存有效期与联想条数 */
    private final SeenConfig seenConfig;

    /** 公司名称 Redis 缓存 */
    private final CompanyNameCache companyNameCache;

    /** 公司名称持久层 */
    private final CompanyNameRepository companyNameRepository;

    /** 用户录入名称异步落库器 */
    private final CompanyNameWriter companyNameWriter;

    /** 热搜榜页面抓取器 */
    private final CompanyHotListFetcher companyHotListFetcher;

    /** 热搜榜 HTML 解析器 */
    private final CompanyHotListParser companyHotListParser;

    /** 缓存回源锁：防止缓存过期瞬间并发重复回源 */
    private final Object cacheLock = new Object();

    /**
     * 构造服务。
     *
     * @param seenConfig            全局配置
     * @param companyNameCache      Redis 缓存
     * @param companyNameRepository 持久层
     * @param companyNameWriter     异步落库器
     * @param companyHotListFetcher 页面抓取器
     * @param companyHotListParser  页面解析器
     */
    public CompanyNameServiceImpl(SeenConfig seenConfig,
                                  CompanyNameCache companyNameCache,
                                  CompanyNameRepository companyNameRepository,
                                  CompanyNameWriter companyNameWriter,
                                  CompanyHotListFetcher companyHotListFetcher,
                                  CompanyHotListParser companyHotListParser) {
        // 注入全局配置
        this.seenConfig = seenConfig;
        // 注入缓存
        this.companyNameCache = companyNameCache;
        // 注入持久层
        this.companyNameRepository = companyNameRepository;
        // 注入异步落库器
        this.companyNameWriter = companyNameWriter;
        // 注入抓取器
        this.companyHotListFetcher = companyHotListFetcher;
        // 注入解析器
        this.companyHotListParser = companyHotListParser;
    }

    @Override
    public List<String> suggest(String keyword) {
        // 归一化关键字；未输入时不触发任何匹配与缓存访问
        String normalizedKeyword = CompanyNameUtil.normalizeKeyword(keyword);
        if (normalizedKeyword.isEmpty()) {
            return List.of();
        }
        // 读取有序公司名称列表
        List<String> orderedNames;
        try {
            // 缓存缺失/过期时先从 MySQL 回填
            ensureCacheLoaded();
            // 按权重顺序读取全部名称
            orderedNames = companyNameCache.reversedMembers();
        } catch (RuntimeException e) {
            // Redis 不可用时回退 MySQL，保证联想可用
            log.warn("公司名称联想读取 Redis 失败，回退 MySQL 查询：{}", e.getMessage());
            orderedNames = companyNameRepository.findAllNames();
        }
        // 按前缀优先、包含次之匹配并限制条数
        return CompanyNameUtil.match(orderedNames, normalizedKeyword,
                Math.max(1, seenConfig.getCompanyConfig().getSuggestLimit()));
    }

    @Override
    public boolean recordUserCompany(String companyName) {
        // 归一化并校验公司名称
        String normalized = CompanyNameUtil.normalize(companyName);
        if (!CompanyNameUtil.isValid(normalized)) {
            return false;
        }
        // 记录是否新加入 Redis 或 Redis 处理失败
        boolean newlyAdded = false;
        boolean redisFailed = false;
        try {
            // 缓存键缺失时先回填，避免把已存在的名称误判为新名称
            ensureCacheLoaded();
            // 不存在时写入 Redis
            newlyAdded = companyNameCache.addIfAbsent(normalized, 0D, cacheTtl());
        } catch (RuntimeException e) {
            // Redis 异常时仍异步落库，保证用户输入不丢失
            redisFailed = true;
            log.warn("公司名称写入 Redis 失败，改为仅异步落库：{}", e.getMessage());
        }
        // Redis 新增成功或 Redis 异常时触发异步持久化（落库方法自身幂等）
        if (newlyAdded || redisFailed) {
            companyNameWriter.persistUserCompany(normalized);
        }
        // 返回是否为新录入
        return newlyAdded || redisFailed;
    }

    @Override
    public int refreshHotList() {
        // 抓取企业热搜榜页面（含超时与重试）
        String html = companyHotListFetcher.fetch();
        // 解析页面得到企业名称列表（周热搜优先）
        List<String> names = companyHotListParser.parse(html);
        // 未解析到任何企业名称时视为失败，保留原词库不变
        if (names.isEmpty()) {
            throw new IllegalStateException("企业热搜榜解析失败：未获取到企业名称");
        }
        // 持久化最新热搜词并清理已下榜热搜（保留用户录入词）
        companyNameRepository.replaceHotList(names, SeenTimeUtils.nowUtc());
        try {
            // 用最新持久数据重建 Redis 缓存并刷新过期时间
            rebuildCacheFromDatabase();
        } catch (RuntimeException e) {
            // Redis 写入失败不影响 MySQL 数据，记录告警
            log.warn("企业热搜榜已落库，但重建 Redis 缓存失败：{}", e.getMessage());
        }
        // 记录刷新条数，不输出具体企业名称
        log.info("企业热搜榜刷新完成，共 {} 条", names.size());
        // 返回解析条数
        return names.size();
    }

    /**
     * 确保缓存存在：键缺失或已过期时从 MySQL 全量回填。
     */
    private void ensureCacheLoaded() {
        // 键存在直接返回
        if (companyNameCache.hasKey()) {
            return;
        }
        // 双重检查避免并发重复回源
        synchronized (cacheLock) {
            // 二次检查键是否存在
            if (companyNameCache.hasKey()) {
                return;
            }
            // 从持久层重建缓存
            rebuildCacheFromDatabase();
        }
    }

    /**
     * 从 MySQL 读取全部词库并重建 Redis 缓存。
     *
     * @return 写入缓存的条数
     */
    private int rebuildCacheFromDatabase() {
        // 查询按热度排序的名称与分数
        Map<String, Double> scores = companyNameRepository.findAllScores();
        // 覆盖写入缓存并刷新 TTL
        companyNameCache.replaceAll(scores, cacheTtl());
        // 返回缓存条数
        return scores.size();
    }

    /**
     * 读取缓存有效期（秒），至少 1 秒。
     *
     * @return 缓存有效期
     */
    private Duration cacheTtl() {
        // 读取配置并兜底，避免 0/负值导致缓存立即失效
        long ttlSeconds = Math.max(1L, seenConfig.getCompanyConfig().getCacheTtlSeconds());
        // 转为 Duration
        return Duration.ofSeconds(ttlSeconds);
    }
}
