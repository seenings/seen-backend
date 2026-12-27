package io.github.seenings.login.service.impl;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.regex.Pattern;

import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Service;

import io.github.seenings.login.service.SendSmsService;
import io.github.seenings.login.sms.SmsSender;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenSmsConfig;
import io.github.seenings.time.util.SeenTimeUtils;

/**
 * 短信验证码生成与发送服务。
 * <p>
 * 默认配置下功能关闭（抛错提示未开启，登录接口直接按手机号放行）；
 * 开启后生成随机 6 位验证码，校验发送频率与每日上限，落库后经 {@link SmsSender} 下发。
 *
 * @author 池老师
 */
@AllArgsConstructor
@Service
public class SendSmsServiceImpl implements SendSmsService {

    /** 随机数生成器：验证码与验证码 ID 使用安全随机数 */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /** 中国大陆手机号格式 */
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    /** 数据库上下文 */
    private final DSLContext dslContext;

    /** 短信发送器（默认阿里云实现，可替换/桩测） */
    private final SmsSender smsSender;

    /** 全局配置：读取短信验证码功能开关与限流配置 */
    private final SeenConfig seenConfig;

    @Override
    public void sendSmsCode(String phone, int smsCode) {
        // 直接委托给短信发送器，便于外部单独调用发送能力
        smsSender.sendCode(phone, smsCode);
    }

    @Override
    public int generateCode(String phone) {
        SeenSmsConfig smsConfig = seenConfig.getSmsConfig();
        // 功能默认关闭：未开启时不生成也不发送，由登录接口直接手机号登录
        if (!smsConfig.isEnabled()) {
            throw new IllegalStateException("短信验证码登录未开启");
        }
        // 校验手机号格式，避免无效号码浪费短信额度
        String normalizedPhone = phone == null ? "" : phone.trim();
        if (!PHONE_PATTERN.matcher(normalizedPhone).matches()) {
            throw new IllegalStateException("请输入正确的手机号");
        }
        LocalDateTime now = SeenTimeUtils.nowUtc();
        // 发送间隔限制：读取该手机号最近一次发送时间
        LocalDateTime latestSendTime = dslContext.select(DSL.max(SmsCodeServiceImpl.Meta.UPDATE_TIME))
                .from(SmsCodeServiceImpl.Meta.TABLE_NAME)
                .where(SmsCodeServiceImpl.Meta.PHONE.eq(normalizedPhone))
                .fetchOne(0, LocalDateTime.class);
        if (latestSendTime != null && latestSendTime.plusSeconds(smsConfig.getSendIntervalSeconds()).isAfter(now)) {
            throw new IllegalStateException("验证码发送过于频繁，请稍后再试");
        }
        // 每日发送上限：按 UTC 日界统计该手机号当天发送次数
        LocalDateTime dayStart = SeenTimeUtils.todayUtc().atStartOfDay();
        int todayCount = dslContext.fetchCount(SmsCodeServiceImpl.Meta.TABLE_NAME,
                SmsCodeServiceImpl.Meta.PHONE.eq(normalizedPhone),
                SmsCodeServiceImpl.Meta.UPDATE_TIME.ge(dayStart));
        if (todayCount >= smsConfig.getDailyLimit()) {
            throw new IllegalStateException("今日验证码发送次数已达上限");
        }
        // 生成 6 位随机验证码 ID 与验证码（100000~999999）
        int smsId = SECURE_RANDOM.nextInt(900000) + 100000;
        int smsCode = SECURE_RANDOM.nextInt(900000) + 100000;
        // 新验证码生成后旧验证码立即作废，避免多码并存
        dslContext.update(SmsCodeServiceImpl.Meta.TABLE_NAME)
                .set(SmsCodeServiceImpl.Meta.USED, 1)
                .where(SmsCodeServiceImpl.Meta.PHONE.eq(normalizedPhone),
                        SmsCodeServiceImpl.Meta.USED.eq(0))
                .execute();
        // 写入新验证码记录，包含过期时间、未使用与失败次数清零
        dslContext.insertInto(SmsCodeServiceImpl.Meta.TABLE_NAME)
                .set(SmsCodeServiceImpl.Meta.PHONE, normalizedPhone)
                .set(SmsCodeServiceImpl.Meta.SMS_ID, smsId)
                .set(SmsCodeServiceImpl.Meta.SMS_CODE, smsCode)
                .set(SmsCodeServiceImpl.Meta.UPDATE_TIME, now)
                .set(SmsCodeServiceImpl.Meta.EXPIRE_TIME, now.plusSeconds(smsConfig.getExpireSeconds()))
                .set(SmsCodeServiceImpl.Meta.USED, 0)
                .set(SmsCodeServiceImpl.Meta.ATTEMPTS, 0)
                .execute();
        try {
            // 调用短信服务商下发验证码
            smsSender.sendCode(normalizedPhone, smsCode);
        } catch (RuntimeException e) {
            // 发送失败：立即作废刚写入的验证码，避免留下不可用记录
            dslContext.update(SmsCodeServiceImpl.Meta.TABLE_NAME)
                    .set(SmsCodeServiceImpl.Meta.USED, 1)
                    .where(SmsCodeServiceImpl.Meta.PHONE.eq(normalizedPhone),
                            SmsCodeServiceImpl.Meta.SMS_ID.eq(smsId))
                    .execute();
            throw new IllegalStateException("验证码发送失败，请稍后重试", e);
        }
        return smsId;
    }
}
