package io.github.seenings.login.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Properties;

/**
 * 邮件发送器兜底配置：在 Spring Boot 自动配置未生效时，按 {@code spring.mail.*} 显式创建 {@link JavaMailSender}。
 * <p>
 * 解决仅引入 {@code spring-boot-starter-mail} 时部分运行方式（如 IDE 局部 classpath 或拆分模块自动配置未加载）
 * 出现 {@code SmtpEmailSender} 缺少 {@code JavaMailSender} Bean 导致启动失败的问题；
 * 若容器中已有其他 {@link JavaMailSender} Bean，则本配置自动退让。
 *
 * @author 池老师
 */
@Configuration
public class MailSenderConfig {

    /** SMTP 主机地址 */
    private final String host;

    /** SMTP 端口 */
    private final int port;

    /** SMTP 登录账号（同时作为发件人地址） */
    private final String username;

    /** SMTP 授权码/密码，仅来自环境变量或配置，不硬编码 */
    private final String password;

    /** 邮件协议，默认 smtp */
    private final String protocol;

    /** 默认字符编码 */
    private final String defaultEncoding;

    /** 是否开启 SMTP 身份认证 */
    private final String smtpAuth;

    /** 是否开启 SMTP SSL 加密 */
    private final String smtpSslEnable;

    /**
     * 从 {@code spring.mail.*} 读取 SMTP 参数。
     *
     * @param host            SMTP 主机
     * @param port            SMTP 端口
     * @param username        SMTP 账号
     * @param password        SMTP 密码/授权码
     * @param protocol        协议
     * @param defaultEncoding 默认编码
     * @param smtpAuth        是否认证
     * @param smtpSslEnable   是否启用 SSL
     */
    public MailSenderConfig(@Value("${spring.mail.host:smtp.163.com}") String host,
                            @Value("${spring.mail.port:465}") int port,
                            @Value("${spring.mail.username:}") String username,
                            @Value("${spring.mail.password:}") String password,
                            @Value("${spring.mail.protocol:smtp}") String protocol,
                            @Value("${spring.mail.default-encoding:UTF-8}") String defaultEncoding,
                            @Value("${spring.mail.properties.mail.smtp.auth:true}") String smtpAuth,
                            @Value("${spring.mail.properties.mail.smtp.ssl.enable:true}") String smtpSslEnable) {
        // 保存主机地址并去除首尾空白，避免配置空格导致连接失败
        this.host = host == null ? "" : host.trim();
        // 保存端口
        this.port = port;
        // 保存账号并去除首尾空白，保证发件人与授权账号一致
        this.username = username == null ? "" : username.trim();
        // 保存密码，原样保留避免误删有效字符
        this.password = password == null ? "" : password;
        // 保存协议并去除空白，空白时回退默认 smtp
        this.protocol = isBlank(protocol) ? "smtp" : protocol.trim();
        // 保存默认编码，空白时回退 UTF-8
        this.defaultEncoding = isBlank(defaultEncoding) ? "UTF-8" : defaultEncoding.trim();
        // 保存认证开关，空白时保持默认开启
        this.smtpAuth = isBlank(smtpAuth) ? "true" : smtpAuth.trim();
        // 保存 SSL 开关，空白时保持默认开启
        this.smtpSslEnable = isBlank(smtpSslEnable) ? "true" : smtpSslEnable.trim();
    }

    /**
     * 构建并暴露 JavaMailSender Bean。
     *
     * @return Spring 邮件发送器实现
     */
    @Bean
    @ConditionalOnMissingBean(JavaMailSender.class)
    public JavaMailSender javaMailSender() {
        // 创建邮件发送器实现
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        // 设置 SMTP 主机
        mailSender.setHost(host);
        // 设置 SMTP 端口
        mailSender.setPort(port);
        // 设置登录账号
        mailSender.setUsername(username);
        // 设置授权码/密码
        mailSender.setPassword(password);
        // 设置协议类型（已回退默认 smtp）
        mailSender.setProtocol(protocol);
        // 设置默认编码（已回退默认 UTF-8）
        mailSender.setDefaultEncoding(defaultEncoding);
        // 组装 JavaMail 扩展属性
        Properties properties = new Properties();
        // 写入认证开关
        properties.setProperty("mail.smtp.auth", smtpAuth);
        // 写入 SSL 开关
        properties.setProperty("mail.smtp.ssl.enable", smtpSslEnable);
        // 应用扩展属性
        mailSender.setJavaMailProperties(properties);
        // 返回发送器 Bean
        return mailSender;
    }
    /**
     * 判断配置字符串是否为空白。
     *
     * @param value 配置值
     * @return 为 null 或纯空白返回 true
     */
    private boolean isBlank(String value) {
        // null 或 trim 后为空均视为空白
        return value == null || value.trim().isEmpty();
    }
}
