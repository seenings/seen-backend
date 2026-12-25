package io.github.seenings.sys.config;

import io.github.seenings.time.component.NowComponent;
import io.github.seenings.time.component.impl.NowComponentImpl;
import io.github.seenings.time.config.SeenTimeZoneConfigurer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

import java.time.Clock;

/**
 * 自动加载配置
 *
 * @author 池老师
 */
@AutoConfiguration
public class SeenSpringAutoConfiguration {

    /**
     * 全局时间源：固定系统 UTC 时钟（全球化时区约定，详见根目录 TIMEZONE.md）。
     * <p>
     * 业务代码应注入本 {@link Clock}（或使用 {@code SeenTimeUtils}）获取当前时间，
     * 不要直接调用无参的 {@code LocalDateTime.now()}；测试可注入固定时钟。
     *
     * @return UTC 时钟
     */
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock seenClock() {
        // 固定 UTC 时钟，保证所有应用实例的时间来源语义一致
        return Clock.systemUTC();
    }

    /**
     * JVM 默认时区统一配置器：启动即把默认时区设为 UTC。
     *
     * @return 时区配置器
     */
    @Bean
    public SeenTimeZoneConfigurer seenTimeZoneConfigurer() {
        // 构造器内部执行 TimeZone.setDefault(UTC)，兜底遗留代码的 LocalDateTime.now()
        return new SeenTimeZoneConfigurer();
    }

    /**
     * 当前时间组件
     *
     * @param clock 全局 UTC 时钟
     * @return 当前时间组件
     */
    @Bean
    public NowComponent nowComponent(Clock clock) {
        // 注入统一时钟，组件内部按 UTC 输出日期与日期时间字符串
        return new NowComponentImpl(clock);
    }


    /**
     * 客户端
     *
     * @return 客户端
     */
    @Bean
    @LoadBalanced
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }
}
