package io.github.seenings.login.mail;

import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenMailConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * 基于 Spring JavaMailSender 的邮箱验证码发送器。
 * <p>
 * 发件人取自 {@code spring.mail.username}，保证与 SMTP 授权账号一致（163/QQ 邮箱要求 MAIL FROM 与登录账号相同）；
 * 开启 {@code seen.mail-config.mock-enabled} 时不连接 SMTP，只把验证码写入日志，供本地与测试使用。
 *
 * @author 池老师
 */
@Slf4j
@Component
public class SmtpEmailSender implements EmailSender {

    /** Spring 邮件发送器 */
    private final JavaMailSender mailSender;

    /** 全局配置：读取邮箱验证码开关、模拟发信与有效期 */
    private final SeenConfig seenConfig;

    /** 发件人地址：必须与 SMTP 授权账号一致 */
    private final String mailFrom;

    /**
     * 构造注入邮件发送器与配置。
     *
     * @param mailSender  Spring 邮件发送器
     * @param seenConfig  全局配置
     * @param mailFrom    SMTP 登录账号（作为发件人地址）
     */
    public SmtpEmailSender(JavaMailSender mailSender,
                           SeenConfig seenConfig,
                           @Value("${spring.mail.username:}") String mailFrom) {
        // 保存邮件发送器，供真实发信使用
        this.mailSender = mailSender;
        // 保存全局配置，读取模拟发信开关与有效期
        this.seenConfig = seenConfig;
        // 去掉配置中可能存在的首尾空白，避免 553 发件人不一致
        this.mailFrom = mailFrom == null ? "" : mailFrom.trim();
    }

    @Override
    public void sendCode(String email, int code) {
        // 读取邮箱验证码配置
        SeenMailConfig mailConfig = seenConfig.getMailConfig();
        // 模拟发信模式：不连接 SMTP，仅在日志输出验证码方便联调
        if (mailConfig.isMockEnabled()) {
            log.warn("邮箱验证码模拟发送（未开启真实 SMTP）：email={}，code={}", maskEmail(email), code);
            return;
        }
        // 构建纯文本验证码邮件
        SimpleMailMessage message = new SimpleMailMessage();
        // 显式设置发件人，保证与 SMTP 授权账号一致
        message.setFrom(mailFrom);
        // 设置收件邮箱
        message.setTo(email);
        // 设置邮件主题
        message.setSubject("【" + mailConfig.getFromName() + "】邮箱验证码");
        // 设置邮件正文：包含验证码与有效期（分钟）
        long expireMinutes = Math.max(1, mailConfig.getExpireSeconds() / 60);
        message.setText("您的验证码是：" + code + "，" + expireMinutes + " 分钟内有效，请勿泄露给他人。");
        try {
            // 调用邮件发送器真实发信
            mailSender.send(message);
            // 发送成功仅记录脱敏邮箱，避免日志泄露完整邮箱
            log.info("邮箱验证码已发送：{}", maskEmail(email));
        } catch (RuntimeException e) {
            // 记录脱敏后的失败日志并保留原始异常
            log.error("邮箱验证码发送失败：{}", maskEmail(email), e);
            // 统一抛出业务可识别异常，避免向前端泄露 SMTP 细节
            throw new IllegalStateException("验证码发送失败，请稍后重试", e);
        }
    }

    /**
     * 邮箱脱敏：仅保留用户名首尾字符与域名，避免日志输出完整邮箱。
     *
     * @param email 原始邮箱
     * @return 脱敏后的邮箱
     */
    static String maskEmail(String email) {
        // 空值直接返回，避免日志拼接空指针
        if (email == null || email.isBlank()) {
            return "";
        }
        // 按 @ 拆分用户名与域名
        int at = email.indexOf('@');
        // 非法格式只保留首字符
        if (at <= 0) {
            return email.charAt(0) + "***";
        }
        String name = email.substring(0, at);
        String domain = email.substring(at);
        // 用户名长度较短时只保留首字符
        if (name.length() <= 2) {
            return name.charAt(0) + "***" + domain;
        }
        // 保留首尾字符，中间用星号遮蔽
        return name.charAt(0) + "***" + name.charAt(name.length() - 1) + domain;
    }
}
