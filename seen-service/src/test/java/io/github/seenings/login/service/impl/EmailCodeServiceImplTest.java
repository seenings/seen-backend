package io.github.seenings.login.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import io.github.seenings.login.mail.EmailSender;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.time.util.SeenTimeUtils;

/**
 * 邮箱验证码生成与校验单元测试：覆盖发送、归一化、校验、防重放、过期、失败次数、限流、额度、发送失败回滚与关闭开关。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class EmailCodeServiceImplTest {

    /** H2 内存数据库连接 */
    private Connection connection;

    /** jOOQ 上下文 */
    private DSLContext dsl;

    /** 开启邮箱验证码功能的测试配置 */
    private SeenConfig config;

    /** 记录发送内容的邮箱发送器桩 */
    private RecordingEmailSender sender;

    /** 被测邮箱验证码服务 */
    private EmailCodeServiceImpl emailCodeService;

    /**
     * 邮箱发送器桩：记录发送的邮箱与验证码，可切换为抛出异常。
     */
    private static class RecordingEmailSender implements EmailSender {
        private final List<String> emails = new ArrayList<>();
        private final List<Integer> codes = new ArrayList<>();
        private boolean fail;

        @Override
        public void sendCode(String email, int code) {
            // 模拟 SMTP 发送失败场景
            if (fail) {
                throw new IllegalStateException("mock mail failure");
            }
            emails.add(email);
            codes.add(code);
        }
    }

    @BeforeAll
    public void setUpDatabase() throws Exception {
        // 建立 H2 内存库，表结构对齐 Flyway V6 迁移后的 email_code
        connection = DriverManager.getConnection("jdbc:h2:mem:email_code_test;DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table email_code (id int auto_increment primary key, email varchar(128) not null, "
                + "code_id int not null, code int not null, expire_time timestamp not null, "
                + "used tinyint default 0 not null, attempts int default 0 not null, "
                + "update_time timestamp default current_timestamp not null, update_user int default 8888 not null)");
    }

    @AfterAll
    public void tearDownDatabase() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @BeforeEach
    public void setUpCase() {
        // 每个用例清空数据并重建配置与服务
        dsl.execute("delete from email_code");
        config = new SeenConfig();
        config.getMailConfig().setEnabled(true);
        config.getMailConfig().setExpireSeconds(300);
        config.getMailConfig().setSendIntervalSeconds(60);
        config.getMailConfig().setDailyLimit(10);
        config.getMailConfig().setMaxAttempts(3);
        sender = new RecordingEmailSender();
        emailCodeService = new EmailCodeServiceImpl(dsl, sender, config);
    }

    /**
     * 读取指定验证码 ID 的数据库记录。
     *
     * @param codeId 验证码 ID
     * @return 记录
     */
    private Record fetchRecord(int codeId) {
        return dsl.select(EmailCodeServiceImpl.Meta.CODE, EmailCodeServiceImpl.Meta.USED,
                        EmailCodeServiceImpl.Meta.ATTEMPTS, EmailCodeServiceImpl.Meta.EXPIRE_TIME)
                .from(EmailCodeServiceImpl.Meta.TABLE_NAME)
                .where(EmailCodeServiceImpl.Meta.CODE_ID.eq(codeId))
                .fetchOne();
    }

    /**
     * 生成验证码：落库包含过期时间与状态，发送器收到同一验证码，校验一次成功后不可重放。
     */
    @Test
    public void shouldGeneratePersistAndValidateOnce() {
        LocalDateTime before = SeenTimeUtils.nowUtc();
        int codeId = emailCodeService.generateCode("User@Example.com");
        LocalDateTime after = SeenTimeUtils.nowUtc();

        assertTrue(codeId >= 100000 && codeId <= 999999);
        // 邮箱归一化为小写后发送
        assertEquals(1, sender.emails.size());
        assertEquals("user@example.com", sender.emails.get(0));
        int code = sender.codes.get(0);
        assertTrue(code >= 100000 && code <= 999999);

        // 落库字段：未使用、失败次数 0、过期时间约等于 5 分钟后
        Record record = fetchRecord(codeId);
        assertNotNull(record);
        assertEquals(code, record.get(EmailCodeServiceImpl.Meta.CODE));
        assertEquals(0, record.get(EmailCodeServiceImpl.Meta.USED));
        assertEquals(0, record.get(EmailCodeServiceImpl.Meta.ATTEMPTS));
        LocalDateTime expireTime = record.get(EmailCodeServiceImpl.Meta.EXPIRE_TIME);
        assertNotNull(expireTime);
        assertFalse(expireTime.isBefore(before.plusSeconds(300)));
        assertFalse(expireTime.isAfter(after.plusSeconds(300)));

        // 大小写/空白不同的邮箱同样可校验通过
        assertTrue(emailCodeService.validate(" USER@example.com ", codeId, code));
        // 已使用验证码不可重放
        assertFalse(emailCodeService.validate("user@example.com", codeId, code));
    }

    /**
     * 错误验证码校验失败并累计失败次数，达到上限后验证码作废，再输入正确验证码也失败。
     */
    @Test
    public void shouldInvalidateCodeAfterTooManyFailures() {
        int codeId = emailCodeService.generateCode("user@example.com");
        int code = sender.codes.get(0);
        // 最大失败次数为 3，连续输错 3 次
        for (int i = 0; i < 3; i++) {
            assertFalse(emailCodeService.validate("user@example.com", codeId, code + 1));
        }
        Record record = fetchRecord(codeId);
        assertEquals(3, record.get(EmailCodeServiceImpl.Meta.ATTEMPTS));
        assertEquals(1, record.get(EmailCodeServiceImpl.Meta.USED));
        // 已作废后正确验证码也无法通过
        assertFalse(emailCodeService.validate("user@example.com", codeId, code));
    }

    /**
     * 过期验证码校验失败并标记作废。
     */
    @Test
    public void shouldRejectExpiredCode() {
        int codeId = emailCodeService.generateCode("user@example.com");
        int code = sender.codes.get(0);
        // 将过期时间改为过去时刻
        dsl.update(EmailCodeServiceImpl.Meta.TABLE_NAME)
                .set(EmailCodeServiceImpl.Meta.EXPIRE_TIME, SeenTimeUtils.nowUtc().minusSeconds(1))
                .where(EmailCodeServiceImpl.Meta.CODE_ID.eq(codeId))
                .execute();

        assertFalse(emailCodeService.validate("user@example.com", codeId, code));
        assertEquals(1, fetchRecord(codeId).get(EmailCodeServiceImpl.Meta.USED));
    }

    /**
     * 发送间隔与每日上限：间隔内重复发送被拒绝；再次发送后旧验证码作废；日上限达到后拒绝。
     */
    @Test
    public void shouldEnforceSendIntervalAndDailyLimitAndInvalidateOldCode() {
        int oldCodeId = emailCodeService.generateCode("user@example.com");
        // 60 秒内重复发送应被拒绝
        IllegalStateException intervalError = assertThrows(IllegalStateException.class,
                () -> emailCodeService.generateCode("user@example.com"));
        assertTrue(intervalError.getMessage().contains("过于频繁"));

        // 关闭间隔限制后再次发送成功，旧验证码立即作废
        config.getMailConfig().setSendIntervalSeconds(0);
        int newCodeId = emailCodeService.generateCode("user@example.com");
        assertTrue(newCodeId >= 100000);
        assertEquals(1, fetchRecord(oldCodeId).get(EmailCodeServiceImpl.Meta.USED));

        // 每日上限为 1 的场景：当天已发送过则拒绝
        config.getMailConfig().setDailyLimit(1);
        IllegalStateException dailyError = assertThrows(IllegalStateException.class,
                () -> emailCodeService.generateCode("user@example.com"));
        assertTrue(dailyError.getMessage().contains("上限"));
    }

    /**
     * 邮箱格式不合法时直接拒绝，不发送也不落库。
     */
    @Test
    public void shouldRejectInvalidEmail() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> emailCodeService.generateCode("not-an-email"));
        assertTrue(exception.getMessage().contains("邮箱"));
        assertEquals(0, sender.emails.size());
        assertEquals(0, dsl.fetchCount(EmailCodeServiceImpl.Meta.TABLE_NAME));
    }

    /**
     * 邮件发送失败时抛出统一提示并作废刚写入的验证码。
     */
    @Test
    public void shouldInvalidateCodeWhenSendFails() {
        sender.fail = true;
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> emailCodeService.generateCode("user@example.com"));
        assertEquals("验证码发送失败，请稍后重试", exception.getMessage());
        // 记录已写入但被标记为已使用，不能被校验通过
        Record record = dsl.select(EmailCodeServiceImpl.Meta.CODE_ID, EmailCodeServiceImpl.Meta.CODE,
                        EmailCodeServiceImpl.Meta.USED)
                .from(EmailCodeServiceImpl.Meta.TABLE_NAME)
                .where(EmailCodeServiceImpl.Meta.EMAIL.eq("user@example.com"))
                .fetchOne();
        assertNotNull(record);
        assertEquals(1, record.get(EmailCodeServiceImpl.Meta.USED));
        assertFalse(emailCodeService.validate("user@example.com",
                record.get(EmailCodeServiceImpl.Meta.CODE_ID), record.get(EmailCodeServiceImpl.Meta.CODE)));
    }

    /**
     * 关闭邮箱验证码功能：生成拒绝，校验一律失败。
     */
    @Test
    public void shouldRejectWhenDisabled() {
        SeenConfig disabledConfig = new SeenConfig();
        disabledConfig.getMailConfig().setEnabled(false);
        EmailCodeServiceImpl disabledService = new EmailCodeServiceImpl(dsl, sender, disabledConfig);
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> disabledService.generateCode("user@example.com"));
        assertEquals("邮箱验证码登录未开启", exception.getMessage());
        assertFalse(disabledService.validate("user@example.com", 123456, 123456));
    }
}
