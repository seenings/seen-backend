package io.github.seenings.sys.config;

import io.github.seenings.common.model.EnvConfig;
import io.github.seenings.common.model.PathConfig;
import io.github.seenings.sys.model.SeenCompanyConfig;
import io.github.seenings.sys.model.SeenMailConfig;
import io.github.seenings.sys.model.SeenMinioConfig;
import io.github.seenings.sys.model.SeenSmsConfig;
import lombok.Data;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;

import static io.github.seenings.sys.constant.PublicConstant.SMALL_SEEN;

/**
 * 自定义配置
 */
@Data
@AutoConfiguration
@ConfigurationProperties(SMALL_SEEN)
public class SeenConfig {

    /**
     * 路径配置
     */
    @NestedConfigurationProperty
    private PathConfig pathConfig = new PathConfig();
    /**
     * 环境配置
     */
    @NestedConfigurationProperty
    private EnvConfig envConfig = new EnvConfig();
    /**
     * 分布式存储配置
     */
    @NestedConfigurationProperty
    private SeenMinioConfig seenMinioConfig = new SeenMinioConfig();

    /**
     * 短信验证码配置（默认关闭，关闭时直接手机号登录）
     */
    @NestedConfigurationProperty
    private SeenSmsConfig smsConfig = new SeenSmsConfig();

    /**
     * 邮箱验证码配置（默认开启邮箱验证码注册/登录）
     */
    @NestedConfigurationProperty
    private SeenMailConfig mailConfig = new SeenMailConfig();

    /**
     * 公司名称词库配置（每周热搜抓取、Redis 缓存与输入联想）
     */
    @NestedConfigurationProperty
    private SeenCompanyConfig companyConfig = new SeenCompanyConfig();
}

