package io.github.seenings.chat.interpret.service.impl;

import org.junit.jupiter.api.TestInstance;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.flywaydb.core.Flyway;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.seenings.chat.interpret.service.InterpretAgreementService;

/**
 * 解读隐私保护协议时态存储单元测试：使用 H2 内存库验证幂等写入、时态区间切换与时间回溯查询。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class InterpretAgreementServiceImplTest {

    /**
     * H2 连接。
     */
    private Connection connection;

    /**
     * jOOQ 上下文。
     */
    private DSLContext dsl;

    /**
     * 被测服务。
     */
    private InterpretAgreementServiceImpl service;

    /**
     * 建立 H2 内存库，并通过 Flyway 执行 db/migration 下的真实迁移脚本建表。
     *
     * @throws Exception 初始化失败
     */
    @BeforeAll
    public void setUp() throws Exception {
        // H2 内存库地址：使用 MySQL 兼容模式，贴近生产 MySQL 语法
        String url = "jdbc:h2:mem:agreementdb;DB_CLOSE_DELAY=-1;MODE=MySQL";
        // V3 在已有 user 表上新增 time_zone 列：测试库先建最小 user 表（真实库由 init.sql 创建）
        try (Connection initConnection = DriverManager.getConnection(url, "sa", "");
             java.sql.Statement initStatement = initConnection.createStatement()) {
            initStatement.execute("create table `user` (id bigint auto_increment primary key, phone varchar(20))");
            // V4 在已有 voice 表上新增 file_id 列：测试库先建最小 voice 表（真实库由 init.sql 创建）
            initStatement.execute("create table `voice` (id int auto_increment primary key, path varchar(400) not null)");
            // V5 在已有 sms_code 表上新增 expire_time / used / attempts 列：测试库先建最小 sms_code 表（真实库由 init.sql 创建）
            initStatement.execute("create table `sms_code` (id int auto_increment primary key, phone varchar(20) not null, "
                    + "sms_id int not null, sms_code int not null, update_time datetime default CURRENT_TIMESTAMP not null)");
        }
        // 用 Flyway 执行迁移脚本，保证测试使用与生产一致的建表语句
        Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load()
                .migrate();
        // 获取数据库连接供 jOOQ 使用
        connection = DriverManager.getConnection(url, "sa", "");
        // 创建 jOOQ 上下文
        dsl = DSL.using(connection, SQLDialect.H2);
        // 每个用例开始前清空数据
    }

    /**
     * 每个用例前清空测试表，保证用例相互独立。
     */
    @BeforeEach
    public void cleanTable() {
        // 清空表数据
        dsl.execute("delete from user_agreement_consent");
        // 创建被测服务：固定时钟并故意使用非 UTC 时区，验证服务内部统一换算为 UTC
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-23T22:30:15Z"), ZoneId.of("Asia/Shanghai"));
        service = new InterpretAgreementServiceImpl(dsl, fixedClock);
    }

    /**
     * 关闭连接。
     *
     * @throws Exception 关闭失败
     */
    @AfterAll
    public void tearDown() throws Exception {
        // 释放数据库连接
        if (connection != null) {
            connection.close();
        }
    }

    /**
     * 同意后应生成一条当前生效的时态记录。
     */
    @Test
    public void agreeShouldInsertActiveTemporalRecord() {
        // 用户 1001 同意当前版本
        boolean result = service.agree(1001L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION);
        // 返回成功
        Assertions.assertTrue(result);
        // 当前状态为已同意
        Assertions.assertTrue(service.hasAgreed(1001L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        // 数据库中存在一条有效记录，valid_to 为空表示当前生效
        Record row = dsl.select(InterpretAgreementServiceImpl.Meta.AGREEMENT_CODE,
                        InterpretAgreementServiceImpl.Meta.AGREEMENT_VERSION,
                        InterpretAgreementServiceImpl.Meta.AGREED,
                        InterpretAgreementServiceImpl.Meta.VALID_TO)
                .from(InterpretAgreementServiceImpl.Meta.TABLE_NAME)
                .where(InterpretAgreementServiceImpl.Meta.USER_ID.eq(1001L))
                .fetchOne();
        // 记录应存在
        Assertions.assertNotNull(row);
        // 协议编码正确
        Assertions.assertEquals(row.get(InterpretAgreementServiceImpl.Meta.AGREEMENT_CODE),
                InterpretAgreementService.AGREEMENT_CODE);
        // 版本正确
        Assertions.assertEquals(row.get(InterpretAgreementServiceImpl.Meta.AGREEMENT_VERSION),
                InterpretAgreementService.CURRENT_AGREEMENT_VERSION);
        // 同意标记为 1
        Assertions.assertEquals(row.get(InterpretAgreementServiceImpl.Meta.AGREED), Integer.valueOf(1));
        // 失效时间为空，表示当前有效
        Assertions.assertNull(row.get(InterpretAgreementServiceImpl.Meta.VALID_TO));
    }

    /**
     * 同一用户重复同意同版本应幂等，不产生重复历史记录。
     */
    @Test
    public void agreeSameVersionShouldBeIdempotent() {
        // 连续同意两次同版本
        Assertions.assertTrue(service.agree(1002L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        Assertions.assertTrue(service.agree(1002L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        // 记录数仍为 1
        int count = dsl.fetchCount(DSL.table("user_agreement_consent"), DSL.field("user_id").eq(1002L));
        // 断言不重复写入
        Assertions.assertEquals(count, 1);
    }

    /**
     * 新版本同意时应关闭旧区间并保留历史，支持按时间点回溯。
     */
    @Test
    public void agreeNewVersionShouldCloseOldPeriodAndKeepHistory() {
        // 模拟历史：昨天（按固定时钟的 UTC 时间）同意过旧版本 0.9，当前仍有效
        LocalDateTime yesterday = LocalDateTime.ofInstant(Instant.parse("2026-12-23T22:30:15Z"), ZoneOffset.UTC)
                .minusDays(1);
        // 直接插入旧版本有效记录
        dsl.execute("insert into user_agreement_consent "
                        + "(user_id, agreement_code, agreement_version, agreed, valid_from, valid_to, update_time) "
                        + "values (?, ?, ?, 1, ?, null, ?)",
                1003L, InterpretAgreementService.AGREEMENT_CODE, "0.9", yesterday, yesterday);
        // 当前同意新版本 1.0
        Assertions.assertTrue(service.agree(1003L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        // 旧版本当前已失效
        Assertions.assertFalse(service.hasAgreed(1003L, "0.9"));
        // 新版本当前有效
        Assertions.assertTrue(service.hasAgreed(1003L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        // 时间回溯：昨天时旧版本有效（查询昨天与今天之间的时刻）
        Assertions.assertTrue(service.hasAgreedAt(1003L, "0.9", yesterday.plusHours(1)));
        // 时间回溯：昨天之前没有同意记录
        Assertions.assertFalse(service.hasAgreedAt(1003L, "0.9", yesterday.minusSeconds(1)));
        // 时间回溯：昨天时新版本尚未生效
        Assertions.assertFalse(service.hasAgreedAt(1003L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION,
                yesterday.plusHours(1)));
        // 历史记录完整保留两条（旧记录被关闭但未删除，新记录生效）
        int count = dsl.fetchCount(DSL.table("user_agreement_consent"), DSL.field("user_id").eq(1003L));
        // 断言历史数量
        Assertions.assertEquals(count, 2);
        // 旧记录的 valid_to 已被设置为非空
        LocalDateTime oldValidTo = dsl.select(InterpretAgreementServiceImpl.Meta.VALID_TO)
                .from(InterpretAgreementServiceImpl.Meta.TABLE_NAME)
                .where(InterpretAgreementServiceImpl.Meta.USER_ID.eq(1003L))
                .and(InterpretAgreementServiceImpl.Meta.AGREEMENT_VERSION.eq("0.9"))
                .fetchOne(InterpretAgreementServiceImpl.Meta.VALID_TO);
        // 旧区间终点应存在
        Assertions.assertNotNull(oldValidTo);
    }

    /**
     * 不同用户的同意记录互不影响。
     */
    @Test
    public void agreeShouldIsolateUsers() {
        // 仅用户 1004 同意
        Assertions.assertTrue(service.agree(1004L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        // 其他用户仍为未同意
        Assertions.assertFalse(service.hasAgreed(1005L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
    }

    /**
     * 版本为空或非当前版本时应拒绝。
     */
    @Test
    public void agreeShouldRejectInvalidVersion() {
        // 空版本被拒绝
        Assertions.assertThrows(IllegalArgumentException.class, () -> service.agree(1006L, " "));
        // 非当前版本被拒绝
        Assertions.assertThrows(IllegalArgumentException.class, () -> service.agree(1006L, "9.9"));
        // 未登录用户被拒绝
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.agree(null, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        // 非法请求不应写入任何记录
        int count = dsl.fetchCount(DSL.table("user_agreement_consent"), DSL.field("user_id").eq(1006L));
        // 断言无数据
        Assertions.assertEquals(count, 0);
    }

    /**
     * 写入的时态区间时间应为 UTC，不受注入时钟时区影响（固定时钟时区故意设为 Asia/Shanghai）。
     */
    @Test
    public void agreeShouldStoreUtcTimeRegardlessOfClockZone() {
        // 同意当前版本
        Assertions.assertTrue(service.agree(1007L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        // 读取写入的区间起点
        LocalDateTime validFrom = dsl.select(InterpretAgreementServiceImpl.Meta.VALID_FROM)
                .from(InterpretAgreementServiceImpl.Meta.TABLE_NAME)
                .where(InterpretAgreementServiceImpl.Meta.USER_ID.eq(1007L))
                .fetchOne(InterpretAgreementServiceImpl.Meta.VALID_FROM);
        // 固定时钟瞬时为 2026-12-23T22:30:15Z，UTC 墙上时间应为 22:30:15 而不是上海时间次日 06:30:15
        Assertions.assertEquals(validFrom, LocalDateTime.of(2026, 12, 23, 22, 30, 15));
        // 当前时刻（固定时钟）应命中当前生效记录
        Assertions.assertTrue(service.hasAgreed(1007L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION));
        // 早于 valid_from 1 秒时尚未生效
        Assertions.assertFalse(service.hasAgreedAt(1007L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION,
                validFrom.minusSeconds(1)));
        // 恰好等于 valid_from 时生效（时态区间左闭）
        Assertions.assertTrue(service.hasAgreedAt(1007L, InterpretAgreementService.CURRENT_AGREEMENT_VERSION, validFrom));
    }
}
