package io.github.seenings.login.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import io.github.seenings.sys.config.SeenConfig;

/**
 * SMTP 邮箱验证码发送器单元测试：校验发件人、邮件内容、发送失败包装与模拟发信模式。
 *
 * @author 池老师
 */
public class SmtpEmailSenderTest {

    /** Mock 邮件发送器 */
    private JavaMailSender mailSender;

    /** 测试配置 */
    private SeenConfig seenConfig;

    /** 待测发送器 */
    private SmtpEmailSender sender;

    @BeforeEach
    public void setUp() {
        // 创建 Mock 邮件发送器
        mailSender = mock(JavaMailSender.class);
        // 默认开启邮箱验证码且真实发信
        seenConfig = new SeenConfig();
        // 传入带首尾空格的邮箱模拟配置噪音，构造时应去除
        sender = new SmtpEmailSender(mailSender, seenConfig, " qazcxh@163.com ");
    }

    /**
     * 真实发信：发件人等于 SMTP 授权账号，收件人与验证码正文正确。
     */
    @Test
    public void shouldSendCodeWithAuthorizedFrom() {
        // 调用发送验证码
        sender.sendCode("user@example.com", 123456);
        // 捕获发送的邮件消息
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage message = captor.getValue();
        // 发件人必须等于 SMTP 授权账号且去除了空白
        assertEquals("qazcxh@163.com", message.getFrom());
        // 收件人与主题正确
        assertEquals("user@example.com", message.getTo()[0]);
        assertTrue(message.getSubject().contains("邮箱验证码"));
        // 正文包含验证码与有效期
        assertTrue(message.getText().contains("123456"));
        assertTrue(message.getText().contains("5 分钟"));
    }

    /**
     * 模拟发信模式：不调用 JavaMailSender，避免本地/测试误发真实邮件。
     */
    @Test
    public void shouldSkipSmtpWhenMockEnabled() {
        // 打开模拟发信开关
        seenConfig.getMailConfig().setMockEnabled(true);
        sender.sendCode("user@example.com", 654321);
        // 不得调用真实邮件发送器
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
    }

    /**
     * 底层发送异常应包装为统一的 IllegalStateException。
     */
    @Test
    public void shouldWrapSendFailure() {
        // 模拟 SMTP 发送失败
        doThrow(new MailSendException("553 Mail from must equal authorized user"))
                .when(mailSender).send(any(SimpleMailMessage.class));
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> sender.sendCode("user@example.com", 123456));
        assertEquals("验证码发送失败，请稍后重试", exception.getMessage());
    }

    /**
     * 日志脱敏：只保留邮箱用户名首尾字符与域名。
     */
    @Test
    public void shouldMaskEmailInLog() {
        assertEquals("u***r@example.com", SmtpEmailSender.maskEmail("user@example.com"));
        assertEquals("a***@example.com", SmtpEmailSender.maskEmail("ab@example.com"));
        assertEquals("", SmtpEmailSender.maskEmail(null));
        assertEquals("", SmtpEmailSender.maskEmail("  "));
    }
}
