package io.github.seenings.login.service.impl;

import io.github.seenings.login.service.ISmsCodeService;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenSmsConfig;
import io.github.seenings.time.util.SeenTimeUtils;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/**
 * <p>
 * 短信验证码列表 服务实现类
 * </p>
 * <p>
 * 默认配置下短信验证码功能关闭，校验直接通过（手机号直接登录）；
 * 开启后校验手机号、验证码 ID、验证码、有效期、使用状态与失败次数。
 *
 * @author chixh
 * @since 2021-05-08
 */
@AllArgsConstructor
@Repository
public class SmsCodeServiceImpl implements ISmsCodeService {

    /**
     * 短信验证码表元数据。
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = DSL.table("sms_code");
        public static final Field<Integer> ID = DSL.field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> PHONE = DSL.field("phone", String.class);
        public static final Field<Integer> SMS_ID = DSL.field("sms_id", Integer.class);
        public static final Field<Integer> SMS_CODE = DSL.field("sms_code", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = DSL.field("update_time", LocalDateTime.class);
        public static final Field<LocalDateTime> EXPIRE_TIME = DSL.field("expire_time", LocalDateTime.class);
        public static final Field<Integer> USED = DSL.field("used", Integer.class);
        public static final Field<Integer> ATTEMPTS = DSL.field("attempts", Integer.class);
    }

    /** 数据库上下文 */
    private final DSLContext dslContext;

    /** 全局配置：读取短信验证码功能开关与最大失败次数 */
    private final SeenConfig seenConfig;

    @Override
    public boolean validate(String phone, Integer smsId, Integer smsCode) {
        SeenSmsConfig smsConfig = seenConfig.getSmsConfig();
        // 默认关闭短信验证码功能：直接放行，按手机号登录
        if (!smsConfig.isEnabled()) {
            return true;
        }
        // 开启后必须提供手机号、验证码 ID 与验证码三项
        if (phone == null || phone.isBlank() || smsId == null || smsCode == null) {
            return false;
        }
        LocalDateTime now = SeenTimeUtils.nowUtc();
        // 查询匹配且未使用的验证码记录
        Record record = dslContext.select(Meta.ID, Meta.EXPIRE_TIME, Meta.ATTEMPTS)
                .from(Meta.TABLE_NAME)
                .where(Meta.PHONE.eq(phone),
                        Meta.SMS_ID.eq(smsId),
                        Meta.SMS_CODE.eq(smsCode),
                        Meta.USED.eq(0))
                .orderBy(Meta.ID.desc())
                .limit(1)
                .fetchOne();
        // 未命中：验证码错误或手机号不匹配，累计同一验证码 ID 的失败次数
        if (record == null) {
            recordFailure(phone, smsId, smsConfig.getMaxAttempts());
            return false;
        }
        Integer id = record.get(Meta.ID);
        LocalDateTime expireTime = record.get(Meta.EXPIRE_TIME);
        Integer attempts = record.get(Meta.ATTEMPTS);
        // 已过期：作废该验证码并校验失败
        if (expireTime == null || !expireTime.isAfter(now)) {
            markUsed(id);
            return false;
        }
        // 失败次数已达上限：作废该验证码并校验失败
        if (attempts != null && attempts >= smsConfig.getMaxAttempts()) {
            markUsed(id);
            return false;
        }
        // 校验成功：原子标记已使用，返回更新行数用于防止并发重放
        int updated = dslContext.update(Meta.TABLE_NAME)
                .set(Meta.USED, 1)
                .where(Meta.ID.eq(id), Meta.USED.eq(0))
                .execute();
        return updated == 1;
    }

    /**
     * 记录一次验证码校验失败，达到最大失败次数后将验证码作废。
     *
     * @param phone       手机号
     * @param smsId       验证码 ID
     * @param maxAttempts 最大失败次数
     */
    private void recordFailure(String phone, Integer smsId, int maxAttempts) {
        // 查找该手机号与验证码 ID 对应的未使用记录
        Record record = dslContext.select(Meta.ID, Meta.ATTEMPTS)
                .from(Meta.TABLE_NAME)
                .where(Meta.PHONE.eq(phone), Meta.SMS_ID.eq(smsId), Meta.USED.eq(0))
                .orderBy(Meta.ID.desc())
                .limit(1)
                .fetchOne();
        // 没有匹配的验证码记录时无需累计
        if (record == null) {
            return;
        }
        Integer id = record.get(Meta.ID);
        Integer attempts = record.get(Meta.ATTEMPTS);
        // 本次失败后的累计次数
        int nextAttempts = (attempts == null ? 0 : attempts) + 1;
        // 达到上限则同步标记已使用作废，否则仅累加失败次数
        dslContext.update(Meta.TABLE_NAME)
                .set(Meta.ATTEMPTS, nextAttempts)
                .set(Meta.USED, nextAttempts >= maxAttempts ? 1 : 0)
                .where(Meta.ID.eq(id), Meta.USED.eq(0))
                .execute();
    }

    /**
     * 将验证码标记为已使用（作废）。
     *
     * @param id 记录主键
     */
    private void markUsed(Integer id) {
        // 仅对未使用记录置位，避免影响其他状态
        dslContext.update(Meta.TABLE_NAME)
                .set(Meta.USED, 1)
                .where(Meta.ID.eq(id), Meta.USED.eq(0))
                .execute();
    }
}
