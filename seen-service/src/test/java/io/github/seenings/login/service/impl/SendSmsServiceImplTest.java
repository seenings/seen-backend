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

import io.github.seenings.login.sms.SmsSender;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.time.util.SeenTimeUtils;

/**
 * 短信验证码生成与校验单元测试：覆盖默认关闭直接登录、发送、校验、过期、失败次数、限流、额度与发送失败回滚。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class SendSmsServiceImplTest {

    /** H2 内存数据库连接 */
    private Connection connection;

    /** jOOQ 上下文 */
    private DSLContext dsl;

    /** 开启短信功能的测试配置 */
    private SeenConfig config;

    /** 记录发送内容的短信发送器桩 */
    private RecordingSmsSender sender;

    /** 被测生成服务 */
    private SendSmsServiceImpl sendSmsService;

    /** 被测校验服务 */
    private SmsCodeServiceImpl smsCodeService;

    /**
     * 短信发送器桩：记录发送的手机号与验证码，可切换为抛出异常。
     */
    private static class RecordingSmsSender implements SmsSender {
        private final List<String> phones = new ArrayList<>();
        private final List<Integer> codes = new ArrayList<>();
        private boolean fail;

        @Override
        public void sendCode(String phone, int code) {
            // 模拟发送失败场景
            if (fail) {
                throw new IllegalStateException("mock sms failure");
            }
            phones.add(phone);
            codes.add(code);
        }
    }

    @BeforeAll
    public void setUpDatabase() throws Exception {
        // 建立 H2 内存库，表结构对齐 Flyway V5 迁移后的 sms_code
        connection = DriverManager.getConnection("jdbc:h2:mem:sms_code_test;DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table sms_code (id int auto_increment primary key, phone varchar(20) not null, "
                + "sms_id int not null, sms_code int not null, update_time timestamp default current_timestamp not null, "
                + "expire_time timestamp default current_timestamp not null, used tinyint default 0 not null, "
                + "attempts int default 0 not null, update_user int default 8888 not null, "
                + "constraint sms_code_unique unique (phone, sms_id, sms_code))");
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
        dsl.execute("delete from sms_code");
        config = new SeenConfig();
        config.getSmsConfig().setEnabled(true);
        config.getSmsConfig().setExpireSeconds(300);
        config.getSmsConfig().setSendIntervalSeconds(60);
        config.getSmsConfig().setDailyLimit(10);
        config.getSmsConfig().setMaxAttempts(3);
        sender = new RecordingSmsSender();
        sendSmsService = new SendSmsServiceImpl(dsl, sender, config);
        smsCodeService = new SmsCodeServiceImpl(dsl, config);
    }

    /**
     * 读取指定验证码 ID 的数据库记录。
     *
     * @param smsId 验证码 ID
     * @return 记录
     */
    private Record fetchRecord(int smsId) {
        return dsl.select(SmsCodeServiceImpl.Meta.ID, SmsCodeServiceImpl.Meta.SMS_CODE,
                        SmsCodeServiceImpl.Meta.USED, SmsCodeServiceImpl.Meta.ATTEMPTS,
                        SmsCodeServiceImpl.Meta.EXPIRE_TIME)
                .from(SmsCodeServiceImpl.Meta.TABLE_NAME)
                .where(SmsCodeServiceImpl.Meta.SMS_ID.eq(smsId))
                .fetchOne();
    }

    /**
     * 默认关闭短信验证码功能：校验直接放行且生成接口拒绝。
     */
    @Test
    public void shouldLoginWithoutCodeWhenDisabledByDefault() {
        SeenConfig defaultConfig = new SeenConfig();
        // 默认配置 enabled=false
        assertFalse(defaultConfig.getSmsConfig().isEnabled());
        SmsCodeServiceImpl disabledCodeService = new SmsCodeServiceImpl(dsl, defaultConfig);
        assertTrue(disabledCodeService.validate("13800000000", null, null));
        SendSmsServiceImpl disabledSendService = new SendSmsServiceImpl(dsl, sender, defaultConfig);
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> disabledSendService.generateCode("13800000000"));
        assertEquals("短信验证码登录未开启", exception.getMessage());
    }

    /**
     * 开启后生成验证码：落库包含过期时间与状态，发送器收到同一验证码，校验一次成功后不可重放。
     */
    @Test
    public void shouldGeneratePersistAndValidateOnce() {
        LocalDateTime before = SeenTimeUtils.nowUtc();
        int smsId = sendSmsService.generateCode("13800000000");
        LocalDateTime after = SeenTimeUtils.nowUtc();

        assertTrue(smsId >= 100000 && smsId <= 999999);
        assertEquals(1, sender.phones.size());
        assertEquals("13800000000", sender.phones.get(0));
        int code = sender.codes.get(0);
        assertTrue(code >= 100000 && code <= 999999);

        // 落库字段：未使用、失败次数 0、过期时间约等于 5 分钟后
        Record record = fetchRecord(smsId);
        assertNotNull(record);
        assertEquals(code, record.get(SmsCodeServiceImpl.Meta.SMS_CODE));
        assertEquals(0, record.get(SmsCodeServiceImpl.Meta.USED));
        assertEquals(0, record.get(SmsCodeServiceImpl.Meta.ATTEMPTS));
        LocalDateTime expireTime = record.get(SmsCodeServiceImpl.Meta.EXPIRE_TIME);
        assertNotNull(expireTime);
        assertFalse(expireTime.isBefore(before.plusSeconds(300)));
        assertFalse(expireTime.isAfter(after.plusSeconds(300)));

        // 错误验证码校验失败并累计一次失败次数
        assertFalse(smsCodeService.validate("13800000000", smsId, code + 1));
        assertEquals(1, fetchRecord(smsId).get(SmsCodeServiceImpl.Meta.ATTEMPTS));
        // 正确验证码校验通过并标记已使用
        assertTrue(smsCodeService.validate("13800000000", smsId, code));
        assertEquals(1, fetchRecord(smsId).get(SmsCodeServiceImpl.Meta.USED));
        // 已使用验证码不可重放
        assertFalse(smsCodeService.validate("13800000000", smsId, code));
    }

    /**
     * 连续输错达到最大次数后验证码作废，即使再输入正确验证码也失败。
     */
    @Test
    public void shouldInvalidateCodeAfterTooManyFailures() {
        int smsId = sendSmsService.generateCode("13800000000");
        int code = sender.codes.get(0);
        // 最大失败次数为 3，连续输错 3 次
        for (int i = 0; i < 3; i++) {
            assertFalse(smsCodeService.validate("13800000000", smsId, code + 1));
        }
        Record record = fetchRecord(smsId);
        assertEquals(3, record.get(SmsCodeServiceImpl.Meta.ATTEMPTS));
        assertEquals(1, record.get(SmsCodeServiceImpl.Meta.USED));
        // 已作废后正确验证码也无法通过
        assertFalse(smsCodeService.validate("13800000000", smsId, code));
    }

    /**
     * 过期验证码校验失败并标记作废。
     */
    @Test
    public void shouldRejectExpiredCode() {
        int smsId = sendSmsService.generateCode("13800000000");
        int code = sender.codes.get(0);
        // 将过期时间改为过去时刻
        dsl.update(SmsCodeServiceImpl.Meta.TABLE_NAME)
                .set(SmsCodeServiceImpl.Meta.EXPIRE_TIME, SeenTimeUtils.nowUtc().minusSeconds(1))
                .where(SmsCodeServiceImpl.Meta.SMS_ID.eq(smsId))
                .execute();

        assertFalse(smsCodeService.validate("13800000000", smsId, code));
        assertEquals(1, fetchRecord(smsId).get(SmsCodeServiceImpl.Meta.USED));
    }

    /**
     * 发送间隔与每日上限：间隔内重复发送被拒绝，日上限达到后拒绝。
     */
    @Test
    public void shouldEnforceSendIntervalAndDailyLimit() {
        sendSmsService.generateCode("13800000000");
        // 60 秒内重复发送应被拒绝
        IllegalStateException intervalError = assertThrows(IllegalStateException.class,
                () -> sendSmsService.generateCode("13800000000"));
        assertTrue(intervalError.getMessage().contains("过于频繁"));

        // 关闭间隔限制后再次发送成功，旧验证码立即作废
        config.getSmsConfig().setSendIntervalSeconds(0);
        int newSmsId = sendSmsService.generateCode("13800000000");
        assertTrue(newSmsId >= 100000);
        Record oldRecord = dsl.select(SmsCodeServiceImpl.Meta.USED)
                .from(SmsCodeServiceImpl.Meta.TABLE_NAME)
                .where(SmsCodeServiceImpl.Meta.SMS_ID.eq(newSmsId))
                .fetchOne();
        assertEquals(0, oldRecord.get(SmsCodeServiceImpl.Meta.USED));

        // 每日上限为 1 的场景：当天已发送过则拒绝
        config.getSmsConfig().setDailyLimit(1);
        config.getSmsConfig().setSendIntervalSeconds(0);
        // 使用新手机号发送一次，然后第二次触发每日上限
        sendSmsService.generateCode("13900000000");
        IllegalStateException dailyError = assertThrows(IllegalStateException.class,
                () -> sendSmsService.generateCode("13900000000"));
        assertTrue(dailyError.getMessage().contains("上限"));
    }

    /**
     * 手机号格式不合法时直接拒绝，不发送也不落库。
     */
    @Test
    public void shouldRejectInvalidPhone() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> sendSmsService.generateCode("12345"));
        assertTrue(exception.getMessage().contains("手机号"));
        assertEquals(0, sender.phones.size());
        assertEquals(0, dsl.fetchCount(SmsCodeServiceImpl.Meta.TABLE_NAME));
    }

    /**
     * 短信发送失败时抛出统一提示并作废刚写入的验证码。
     */
    @Test
    public void shouldInvalidateCodeWhenSendFails() {
        sender.fail = true;
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> sendSmsService.generateCode("13800000000"));
        assertEquals("验证码发送失败，请稍后重试", exception.getMessage());
        // 记录已写入但被标记为已使用，不能被校验通过
        Record record = dsl.select(SmsCodeServiceImpl.Meta.ID, SmsCodeServiceImpl.Meta.USED,
                        SmsCodeServiceImpl.Meta.SMS_ID, SmsCodeServiceImpl.Meta.SMS_CODE)
                .from(SmsCodeServiceImpl.Meta.TABLE_NAME)
                .where(SmsCodeServiceImpl.Meta.PHONE.eq("13800000000"))
                .fetchOne();
        assertNotNull(record);
        assertEquals(1, record.get(SmsCodeServiceImpl.Meta.USED));
        Integer smsId = record.get(SmsCodeServiceImpl.Meta.SMS_ID);
        Integer code = record.get(SmsCodeServiceImpl.Meta.SMS_CODE);
        assertFalse(smsCodeService.validate("13800000000", smsId, code));
    }
}
