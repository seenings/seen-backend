package io.github.seenings.login.mail;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * 邮件发送器兜底配置单元测试：校验按 spring.mail.* 参数创建 JavaMailSender 并传递认证与 SSL 属性。
 *
 * @author 池老师
 */
public class MailSenderConfigTest {

    /**
     * 应按配置创建 JavaMailSenderImpl 并正确设置主机、端口、账号、密码与扩展属性。
     */
    @Test
    public void shouldCreateJavaMailSenderFromProperties() {
        // 使用带首尾空白的账号与主机模拟配置噪音
        MailSenderConfig config = new MailSenderConfig(" smtp.163.com ", 465, " qazcxh@163.com ",
                "secret", " smtp ", " UTF-8 ", " true ", " true ");
        // 调用配置方法获取发送器
        JavaMailSender sender = config.javaMailSender();
        // 应为 Spring 默认的 JavaMailSenderImpl
        JavaMailSenderImpl impl = assertInstanceOf(JavaMailSenderImpl.class, sender);
        // 主机应去除首尾空白
        assertEquals("smtp.163.com", impl.getHost());
        // 端口应与配置一致
        assertEquals(465, impl.getPort());
        // 账号应去除首尾空白
        assertEquals("qazcxh@163.com", impl.getUsername());
        // 密码应原样传入
        assertEquals("secret", impl.getPassword());
        // 协议应去除空白后生效
        assertEquals("smtp", impl.getProtocol());
        // 编码应去除空白后生效
        assertEquals("UTF-8", impl.getDefaultEncoding());
        // 认证属性应写入 JavaMail 扩展属性
        assertEquals("true", impl.getJavaMailProperties().getProperty("mail.smtp.auth"));
        // SSL 属性应写入 JavaMail 扩展属性
        assertEquals("true", impl.getJavaMailProperties().getProperty("mail.smtp.ssl.enable"));
    }

    /**
     * 空的可选参数应保持默认值且不写入空扩展属性，避免覆盖 JavaMail 默认行为。
     */
    @Test
    public void shouldSkipBlankOptionalProperties() {
        // 构造协议、编码、认证与 SSL 均为空白字符串的配置
        MailSenderConfig config = new MailSenderConfig("smtp.163.com", 25, "user@example.com",
                "", "", "", "", "");
        // 调用配置方法获取发送器
        JavaMailSenderImpl impl = assertInstanceOf(JavaMailSenderImpl.class, config.javaMailSender());
        // 未设置协议时应回退默认 smtp
        assertEquals("smtp", impl.getProtocol());
        // 未设置编码时应回退默认 UTF-8
        assertEquals("UTF-8", impl.getDefaultEncoding());
        // 空白开关应回退默认开启认证与 SSL
        assertEquals("true", impl.getJavaMailProperties().getProperty("mail.smtp.auth"));
        assertEquals("true", impl.getJavaMailProperties().getProperty("mail.smtp.ssl.enable"));
    }
}
