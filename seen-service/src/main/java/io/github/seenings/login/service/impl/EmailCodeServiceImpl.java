package io.github.seenings.login.service.impl;

import io.github.seenings.login.mail.EmailSender;
import io.github.seenings.login.mail.EmailUtil;
import io.github.seenings.login.service.EmailCodeService;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenMailConfig;
import io.github.seenings.time.util.SeenTimeUtils;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;

/**
 * 邮箱验证码服务实现：生成随机 6 位验证码、限流限次、落库并经 {@link EmailSender} 发送；
 * 校验时核对邮箱、验证码 ID、验证码、有效期、使用状态与失败次数，成功后原子标记已使用防重放。
 *
 * @author 池老师
 */
@AllArgsConstructor
@Service
public class EmailCodeServiceImpl implements EmailCodeService {

    /**
     * 邮箱验证码表元数据。
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = DSL.table("email_code");
        public static final Field<Integer> ID = DSL.field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> EMAIL = DSL.field("email", String.class);
        public static final Field<Integer> CODE_ID = DSL.field("code_id", Integer.class);
        public static final Field<Integer> CODE = DSL.field("code", Integer.class);
        public static final Field<LocalDateTime> EXPIRE_TIME = DSL.field("expire_time", LocalDateTime.class);
        public static final Field<Integer> USED = DSL.field("used", Integer.class);
        public static final Field<Integer> ATTEMPTS = DSL.field("attempts", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = DSL.field("update_time", LocalDateTime.class);
    }

    /** 随机数生成器：验证码与验证码 ID 使用安全随机数 */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /** 数据库上下文 */
    private final DSLContext dslContext;

    /** 邮箱验证码发送器 */
    private final EmailSender emailSender;

    /** 全局配置：读取邮箱验证码开关与限流配置 */
    private final SeenConfig seenConfig;

    @Override
    public int generateCode(String email) {
        // 读取邮箱验证码配置
        SeenMailConfig mailConfig = seenConfig.getMailConfig();
        // 功能关闭时拒绝生成与发送
        if (!mailConfig.isEnabled()) {
            throw new IllegalStateException("邮箱验证码登录未开启");
        }
        // 校验并归一化邮箱格式，避免无效邮箱浪费发信额度
        if (!EmailUtil.isValid(email)) {
            throw new IllegalStateException("请输入正确的邮箱");
        }
        // 统一小写去空白，保证同一邮箱命中同一账号
        String normalizedEmail = EmailUtil.normalize(email);
        LocalDateTime now = SeenTimeUtils.nowUtc();
        // 发送间隔限制：读取该邮箱最近一次发送时间
        LocalDateTime latestSendTime = dslContext.select(DSL.max(Meta.UPDATE_TIME))
                .from(Meta.TABLE_NAME)
                .where(Meta.EMAIL.eq(normalizedEmail))
                .fetchOne(0, LocalDateTime.class);
        if (latestSendTime != null && latestSendTime.plusSeconds(mailConfig.getSendIntervalSeconds()).isAfter(now)) {
            throw new IllegalStateException("验证码发送过于频繁，请稍后再试");
        }
        // 每日发送上限：按 UTC 日界统计该邮箱当天发送次数
        LocalDateTime dayStart = SeenTimeUtils.todayUtc().atStartOfDay();
        int todayCount = dslContext.fetchCount(Meta.TABLE_NAME,
                Meta.EMAIL.eq(normalizedEmail),
                Meta.UPDATE_TIME.ge(dayStart));
        if (todayCount >= mailConfig.getDailyLimit()) {
            throw new IllegalStateException("今日验证码发送次数已达上限");
        }
        // 生成 6 位随机验证码 ID 与验证码（100000~999999）
        int codeId = SECURE_RANDOM.nextInt(900000) + 100000;
        int code = SECURE_RANDOM.nextInt(900000) + 100000;
        // 新验证码生成后旧验证码立即作废，避免多码并存
        dslContext.update(Meta.TABLE_NAME)
                .set(Meta.USED, 1)
                .where(Meta.EMAIL.eq(normalizedEmail), Meta.USED.eq(0))
                .execute();
        // 写入新验证码记录，包含过期时间、未使用与失败次数清零
        dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.EMAIL, normalizedEmail)
                .set(Meta.CODE_ID, codeId)
                .set(Meta.CODE, code)
                .set(Meta.UPDATE_TIME, now)
                .set(Meta.EXPIRE_TIME, now.plusSeconds(mailConfig.getExpireSeconds()))
                .set(Meta.USED, 0)
                .set(Meta.ATTEMPTS, 0)
                .execute();
        try {
            // 调用邮件发送器下发验证码
            emailSender.sendCode(normalizedEmail, code);
        } catch (RuntimeException e) {
            // 发送失败：立即作废刚写入的验证码，避免留下不可用记录
            dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.USED, 1)
                    .where(Meta.EMAIL.eq(normalizedEmail), Meta.CODE_ID.eq(codeId))
                    .execute();
            throw new IllegalStateException("验证码发送失败，请稍后重试", e);
        }
        return codeId;
    }

    @Override
    public boolean validate(String email, Integer codeId, Integer code) {
        // 读取邮箱验证码配置
        SeenMailConfig mailConfig = seenConfig.getMailConfig();
        // 功能关闭或必填项缺失时校验直接失败
        if (!mailConfig.isEnabled() || email == null || email.isBlank() || codeId == null || code == null) {
            return false;
        }
        // 统一小写去空白后再匹配数据库记录
        String normalizedEmail = EmailUtil.normalize(email);
        LocalDateTime now = SeenTimeUtils.nowUtc();
        // 查询匹配且未使用的验证码记录
        Record record = dslContext.select(Meta.ID, Meta.EXPIRE_TIME, Meta.ATTEMPTS)
                .from(Meta.TABLE_NAME)
                .where(Meta.EMAIL.eq(normalizedEmail),
                        Meta.CODE_ID.eq(codeId),
                        Meta.CODE.eq(code),
                        Meta.USED.eq(0))
                .orderBy(Meta.ID.desc())
                .limit(1)
                .fetchOne();
        // 未命中：验证码错误或邮箱不匹配，累计同一验证码 ID 的失败次数
        if (record == null) {
            recordFailure(normalizedEmail, codeId, mailConfig.getMaxAttempts());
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
        if (attempts != null && attempts >= mailConfig.getMaxAttempts()) {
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
     * @param email       已归一化邮箱
     * @param codeId      验证码 ID
     * @param maxAttempts 最大失败次数
     */
    private void recordFailure(String email, Integer codeId, int maxAttempts) {
        // 查找该邮箱与验证码 ID 对应的未使用记录
        Record record = dslContext.select(Meta.ID, Meta.ATTEMPTS)
                .from(Meta.TABLE_NAME)
                .where(Meta.EMAIL.eq(email), Meta.CODE_ID.eq(codeId), Meta.USED.eq(0))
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
