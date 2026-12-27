package io.github.seenings.company.service.impl;

import io.github.seenings.company.cache.CompanyNameCache;
import io.github.seenings.company.fetcher.CompanyHotListFetcher;
import io.github.seenings.company.parser.CompanyHotListParser;
import io.github.seenings.company.repository.CompanyNameRepository;
import io.github.seenings.company.service.CompanyNameWriter;
import io.github.seenings.company.util.CompanyNameUtil;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenCompanyConfig;
import io.github.seenings.time.util.SeenTimeUtils;
import org.flywaydb.core.Flyway;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 公司名称服务单元测试：使用 H2（MySQL 模式）与真实 Flyway 迁移验证缓存回源、联想排序、
 * 用户录入异步落库触发与热搜刷新替换逻辑。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class CompanyNameServiceImplTest {

    /** H2 连接 */
    private Connection connection;

    /** jOOQ 上下文 */
    private DSLContext dsl;

    /** 持久层 */
    private CompanyNameRepository repository;

    /** 内存缓存（模拟 Redis） */
    private InMemoryCache cache;

    /** 记录型异步写入器（同步记录，避免测试线程时序） */
    private RecordingWriter writer;

    /** Mock 抓取器 */
    private CompanyHotListFetcher fetcher;

    /** 解析器 */
    private CompanyHotListParser parser;

    /** 被测服务 */
    private CompanyNameServiceImpl service;

    /**
     * 内存缓存实现：按分数倒序返回成员，可模拟键过期与 Redis 故障。
     */
    static class InMemoryCache implements CompanyNameCache {
        /** 内存中的名称到分数映射 */
        final Map<String, Double> data = new LinkedHashMap<>();
        /** 模拟缓存键是否存在 */
        boolean present = false;
        /** 是否模拟 Redis 故障 */
        boolean fail = false;
        /** hasKey 调用次数，用于验证空关键字不访问缓存 */
        int hasKeyCalls = 0;
        /** 最近一次设置的 TTL */
        Duration lastTtl;

        @Override
        public boolean hasKey() {
            // 统计调用次数
            hasKeyCalls++;
            // 故障模式直接抛异常
            if (fail) {
                throw new IllegalStateException("redis down");
            }
            // 返回模拟的存在状态
            return present;
        }

        @Override
        public List<String> reversedMembers() {
            // 故障模式直接抛异常
            if (fail) {
                throw new IllegalStateException("redis down");
            }
            // 按分数倒序返回名称，分数相同保持插入顺序
            return data.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue(Comparator.reverseOrder()))
                    .map(Map.Entry::getKey)
                    .toList();
        }

        @Override
        public boolean addIfAbsent(String name, double score, Duration ttl) {
            // 故障模式直接抛异常
            if (fail) {
                throw new IllegalStateException("redis down");
            }
            // 已存在返回 false
            if (data.containsKey(name)) {
                return false;
            }
            // 新增并标记键存在
            data.put(name, score);
            present = true;
            lastTtl = ttl;
            return true;
        }

        @Override
        public void replaceAll(Map<String, Double> scores, Duration ttl) {
            // 故障模式直接抛异常
            if (fail) {
                throw new IllegalStateException("redis down");
            }
            // 覆盖全部数据
            data.clear();
            data.putAll(scores);
            // 空词库不创建键，模拟 Redis 行为
            present = !scores.isEmpty();
            lastTtl = ttl;
        }

        /** 模拟缓存过期 */
        void expire() {
            // 清空数据并标记键不存在
            data.clear();
            present = false;
        }
    }

    /**
     * 记录型写入器：记录异步写入请求，便于断言。
     */
    static class RecordingWriter implements CompanyNameWriter {
        /** 已请求持久化的名称列表 */
        final List<String> names = new ArrayList<>();

        @Override
        public void persistUserCompany(String companyName) {
            // 记录名称
            names.add(companyName);
        }
    }

    /**
     * 初始化 H2 并执行真实 Flyway 迁移至 V7。
     *
     * @throws Exception 初始化失败
     */
    @BeforeAll
    public void setUpDatabase() throws Exception {
        // 使用独立内存库，MySQL 兼容模式
        String url = "jdbc:h2:mem:companynamedb;DB_CLOSE_DELAY=-1;MODE=MySQL";
        try (Connection initConnection = DriverManager.getConnection(url, "sa", "");
             Statement statement = initConnection.createStatement()) {
            // V3~V6 依赖的基础最小表结构
            statement.execute("create table `user` (id bigint auto_increment primary key, phone varchar(20))");
            statement.execute("create table `voice` (id int auto_increment primary key, path varchar(400) not null)");
            statement.execute("create table `sms_code` (id int auto_increment primary key, phone varchar(20) not null, "
                    + "sms_id int not null, sms_code int not null, update_time datetime default CURRENT_TIMESTAMP not null)");
        }
        // 执行 Flyway 迁移建表
        Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load()
                .migrate();
        // 获取连接并构造 jOOQ
        connection = DriverManager.getConnection(url, "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
    }

    /**
     * 关闭数据库连接。
     *
     * @throws Exception 关闭失败
     */
    @AfterAll
    public void tearDownDatabase() throws Exception {
        // 释放连接
        if (connection != null) {
            connection.close();
        }
    }

    /**
     * 每个用例前清空词库并重建测试依赖。
     */
    @BeforeEach
    public void setUpService() {
        // 清空 company_name 表
        dsl.execute("delete from company_name");
        // 构造持久层
        repository = new CompanyNameRepository(dsl);
        // 构造内存缓存
        cache = new InMemoryCache();
        // 构造记录型写入器
        writer = new RecordingWriter();
        // Mock 抓取器
        fetcher = mock(CompanyHotListFetcher.class);
        // 使用真实解析器
        parser = new CompanyHotListParser();
        // 构造配置并设置测试参数
        SeenConfig config = new SeenConfig();
        SeenCompanyConfig companyConfig = config.getCompanyConfig();
        companyConfig.setSuggestLimit(10);
        companyConfig.setCacheTtlSeconds(3600);
        // 构造被测服务
        service = new CompanyNameServiceImpl(config, cache, repository, writer, fetcher, parser);
    }

    /**
     * 未输入关键字时不匹配且不访问 Redis/数据库。
     */
    @Test
    public void suggestShouldReturnEmptyWithoutCacheAccessWhenKeywordBlank() {
        // 空关键字调用
        assertTrue(service.suggest("   ").isEmpty());
        // 不应访问缓存
        assertEquals(0, cache.hasKeyCalls);
    }

    /**
     * Redis 键缺失（过期）时应从 MySQL 回填并返回前缀优先的匹配结果。
     */
    @Test
    public void suggestShouldReloadFromDatabaseWhenRedisExpired() {
        // 先写入热搜与用户词条
        repository.replaceHotList(List.of("北京甲科技有限公司", "上海乙科技有限公司"), SeenTimeUtils.nowUtc());
        repository.insertUserIfAbsent("北京丙科技有限公司", SeenTimeUtils.nowUtc());
        // 缓存默认不存在（模拟 Redis 过期）
        List<String> result = service.suggest("北京");
        // 前缀匹配按权重排序：热搜在前、用户录入在后
        assertEquals(List.of("北京甲科技有限公司", "北京丙科技有限公司"), result);
        // 已触发从数据库回填缓存
        assertTrue(cache.present);
        // 缓存 TTL 与配置一致
        assertEquals(Duration.ofSeconds(3600), cache.lastTtl);

        // 再次模拟过期期间数据库新增了用户词条
        cache.expire();
        repository.insertUserIfAbsent("北京丁科技有限公司", SeenTimeUtils.nowUtc());
        // 过期后再次查询应重新回源并命中新词条
        assertTrue(service.suggest("北京丁").contains("北京丁科技有限公司"));
        // 再次回填
        assertTrue(cache.present);
    }

    /**
     * Redis 故障时应回退 MySQL 直接查询，保证联想功能可用。
     */
    @Test
    public void suggestShouldFallbackToDatabaseWhenRedisFails() {
        // 写入测试数据
        repository.replaceHotList(List.of("深圳示例科技有限公司"), SeenTimeUtils.nowUtc());
        // 模拟 Redis 故障
        cache.fail = true;
        // 仍应返回匹配结果
        assertEquals(List.of("深圳示例科技有限公司"), service.suggest("深圳"));
    }

    /**
     * 用户录入新公司时应立即写入 Redis 并触发异步落库；重复录入不重复写入。
     */
    @Test
    public void recordShouldCacheAndPersistUnknownCompany() {
        // 首次录入新公司
        boolean first = service.recordUserCompany("  新录入 科技有限公司 ");
        // 返回新录入
        assertTrue(first);
        // Redis 中应保存归一化后的名称
        assertTrue(cache.data.containsKey("新录入 科技有限公司"));
        // 应触发一次异步持久化
        assertEquals(List.of("新录入 科技有限公司"), writer.names);
        // 再次录入同一名称
        boolean second = service.recordUserCompany("新录入 科技有限公司");
        // 已存在返回 false
        assertFalse(second);
        // 不重复触发持久化
        assertEquals(1, writer.names.size());
    }

    /**
     * 已存在于热搜或词库中的名称再次确认时不应触发落库。
     */
    @Test
    public void recordShouldNotPersistExistingCompany() {
        // 写入热搜词
        repository.replaceHotList(List.of("已有热搜有限公司"), SeenTimeUtils.nowUtc());
        // 用户确认该热搜词
        boolean added = service.recordUserCompany("已有热搜有限公司");
        // 不视为新录入
        assertFalse(added);
        // 不触发异步写入
        assertTrue(writer.names.isEmpty());
    }

    /**
     * Redis 故障时用户录入仍应触发异步落库，保证数据不丢失。
     */
    @Test
    public void recordShouldPersistWhenRedisFails() {
        // 模拟 Redis 故障
        cache.fail = true;
        // 录入公司名称
        boolean added = service.recordUserCompany("故障期间录入有限公司");
        // 视为已处理并落库
        assertTrue(added);
        // 触发异步写入
        assertEquals(List.of("故障期间录入有限公司"), writer.names);
    }

    /**
     * 非法或空公司名称不应缓存也不应落库。
     */
    @Test
    public void recordShouldIgnoreInvalidName() {
        // 空白名称
        assertFalse(service.recordUserCompany("   "));
        // HTML 注入样式名称
        assertFalse(service.recordUserCompany("<script>alert(1)</script>"));
        // 不应触发落库
        assertTrue(writer.names.isEmpty());
    }

    /**
     * 刷新热搜榜应替换 HOT 词、保留 USER 词并重建缓存；抓取或解析失败时保留原数据。
     */
    @Test
    public void refreshHotListShouldReplaceHotKeepUserAndKeepOldDataOnFailure() {
        // 准备上一轮热搜与用户录入词
        repository.replaceHotList(List.of("旧热搜有限公司", "保留热搜有限公司"), SeenTimeUtils.nowUtc());
        repository.insertUserIfAbsent("用户录入有限公司", SeenTimeUtils.nowUtc());
        // Mock 抓取返回含新热搜的页面
        when(fetcher.fetch()).thenReturn("""
                <div id="week_div">
                  <div class="co1">保留热搜有限公司</div>
                  <div class="co1">新热搜科技有限公司</div>
                </div>
                """);
        // 执行刷新
        int count = service.refreshHotList();
        // 解析到 2 条
        assertEquals(2, count);
        // 查询持久层结果
        Map<String, Double> scores = repository.findAllScores();
        // 旧热搜已下榜被清理
        assertFalse(scores.containsKey("旧热搜有限公司"));
        // 新热搜已入库
        assertTrue(scores.containsKey("新热搜科技有限公司"));
        // 仍在榜热搜保留
        assertTrue(scores.containsKey("保留热搜有限公司"));
        // 用户录入词不被清理
        assertTrue(scores.containsKey("用户录入有限公司"));
        // 缓存已按最新持久层重建
        assertTrue(cache.data.containsKey("新热搜科技有限公司"));
        assertFalse(cache.data.containsKey("旧热搜有限公司"));

        // 模拟下次抓取失败
        when(fetcher.fetch()).thenThrow(new IllegalStateException("获取企业热搜榜失败：HTTP 521"));
        // 刷新抛异常
        assertThrows(IllegalStateException.class, () -> service.refreshHotList());
        // 原有持久层数据保持不变
        assertEquals(scores.keySet(), repository.findAllScores().keySet());
    }

    /**
     * 抓取成功但页面未解析出企业名称时应报错且不修改词库。
     */
    @Test
    public void refreshShouldFailWhenNoCompanyParsed() {
        // 预置一条已有数据
        repository.replaceHotList(List.of("已有热搜有限公司"), SeenTimeUtils.nowUtc());
        // 抓取返回无有效内容的页面
        when(fetcher.fetch()).thenReturn("<html><body>暂无数据</body></html>");
        // 应抛出解析失败异常
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> service.refreshHotList());
        // 提示解析失败
        assertTrue(exception.getMessage().contains("解析失败"));
        // 原数据保持不变
        assertEquals(1, repository.findAllScores().size());
    }

    /**
     * 刷新成功后 Redis 写入失败不应影响 MySQL 已更新结果。
     */
    @Test
    public void refreshShouldIgnoreRedisFailureAfterDatabaseCommitted() {
        // Mock 有效页面
        when(fetcher.fetch()).thenReturn("<div class=\"co1\">热搜甲有限公司</div>");
        // 模拟 Redis 故障
        cache.fail = true;
        // 仍应刷新成功
        assertEquals(1, service.refreshHotList());
        // 持久层已写入
        assertTrue(repository.findAllScores().containsKey("热搜甲有限公司"));
    }
}
