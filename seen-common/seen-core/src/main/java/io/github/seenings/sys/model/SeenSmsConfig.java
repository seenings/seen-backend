package io.github.seenings.sys.model;

import lombok.Data;

/**
 * 短信验证码配置（阿里云短信）。
 * <p>
 * 默认关闭：关闭时登录不校验短信验证码，直接使用手机号登录；
 * 正式上线需要验证码登录时，通过配置 {@code seen.sms-config.enabled=true} 及阿里云密钥开启。
 *
 * @author 池老师
 */
@Data
public class SeenSmsConfig {

    /**
     * 是否开启短信验证码登录：默认 false，关闭时直接手机号登录
     */
    private boolean enabled = false;

    /**
     * 阿里云短信 AccessKey ID
     */
    private String accessKeyId;

    /**
     * 阿里云短信 AccessKey Secret
     */
    private String accessKeySecret;

    /**
     * 阿里云短信签名名称
     */
    private String signName;

    /**
     * 阿里云短信模板编码（模板变量固定为 code）
     */
    private String templateCode;

    /**
     * 阿里云短信接口地址
     */
    private String endpoint = "https://dysmsapi.aliyuncs.com/";

    /**
     * 阿里云短信接口地域
     */
    private String regionId = "cn-hangzhou";

    /**
     * 验证码有效期（秒），默认 5 分钟
     */
    private long expireSeconds = 300;

    /**
     * 同一手机号发送间隔（秒），默认 60 秒
     */
    private long sendIntervalSeconds = 60;

    /**
     * 同一手机号每日发送上限
     */
    private int dailyLimit = 10;

    /**
     * 单条验证码允许的最大校验失败次数，超过后作废
     */
    private int maxAttempts = 5;
}
