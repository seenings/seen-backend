package io.github.seenings.sys.model;

import lombok.Data;

/**
 * 邮箱验证码配置（SMTP 发送）。
 * <p>
 * 默认开启邮箱验证码注册/登录；SMTP 连接参数在 {@code spring.mail.*} 配置，
 * 本地或测试环境可开启 {@code mock-enabled} 不真实发信，仅在日志输出验证码。
 *
 * @author 池老师
 */
@Data
public class SeenMailConfig {

    /**
     * 是否开启邮箱验证码注册/登录：默认 true
     */
    private boolean enabled = true;

    /**
     * 是否使用模拟发信：默认 false，开启后不连接 SMTP，仅把验证码输出到日志，供本地/测试使用
     */
    private boolean mockEnabled = false;

    /**
     * 发件人显示名称
     */
    private String fromName = "转觅";

    /**
     * 验证码有效期（秒），默认 5 分钟
     */
    private long expireSeconds = 300;

    /**
     * 同一邮箱发送间隔（秒），默认 60 秒
     */
    private long sendIntervalSeconds = 60;

    /**
     * 同一邮箱每日发送上限
     */
    private int dailyLimit = 10;

    /**
     * 单条验证码允许的最大校验失败次数，超过后作废
     */
    private int maxAttempts = 5;
}
