package io.github.seenings.sys.config;

import io.github.seenings.time.component.NowComponent;
import io.github.seenings.time.config.SeenTimeZoneConfigurer;
import io.github.seenings.time.constant.SeenTimeConstant;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.TimeZone;

/**
 * 自动配置的时区相关测试：验证 Clock 固定 UTC、NowComponent 按 UTC 输出、默认时区被强制为 UTC。
 *
 * @author 池老师
 */
class SeenSpringAutoConfigurationTest {

    /**
     * 全局时钟 Bean 应为 UTC 时区。
     */
    @Test
    void seenClockShouldBeUtc() {
        // 实例化自动配置类（不启动 Spring 容器，直接验证 Bean 方法）
        SeenSpringAutoConfiguration configuration = new SeenSpringAutoConfiguration();
        // 获取时钟
        Clock clock = configuration.seenClock();
        // 断言时钟时区为 UTC
        Assertions.assertEquals(SeenTimeConstant.ZONE_UTC, clock.getZone());
    }

    /**
     * 当前时间组件 Bean 应使用注入的时钟并按 UTC 输出。
     */
    @Test
    void nowComponentShouldUseInjectedClock() {
        // 固定时刻：纽约时区视图下的 2026-12-23T22:30:15Z
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-23T22:30:15Z"), ZoneId.of("America/New_York"));
        // 构造自动配置类
        SeenSpringAutoConfiguration configuration = new SeenSpringAutoConfiguration();
        // 注入固定时钟获取组件
        NowComponent nowComponent = configuration.nowComponent(fixedClock);
        // 断言按 UTC 输出日期与十七位时间
        Assertions.assertEquals("20261223", nowComponent.nowToBasicIsoDate());
        Assertions.assertEquals("20261223223015000", nowComponent.nowToSeventeenFormatDate());
    }

    /**
     * 时区配置器应把 JVM 默认时区设为 UTC，并在测试结束后恢复原值。
     */
    @Test
    void timeZoneConfigurerShouldSetDefaultToUtc() {
        // 记录原始默认时区，避免污染其他测试
        TimeZone original = TimeZone.getDefault();
        try {
            // 先把默认时区故意设为上海，验证配置器会覆盖为 UTC
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
            // 构造配置器（构造即生效）
            SeenTimeZoneConfigurer configurer = new SeenTimeZoneConfigurer();
            // 断言当前默认时区已变为 UTC
            Assertions.assertEquals(SeenTimeConstant.ZONE_UTC_ID, configurer.currentZoneId());
            Assertions.assertEquals(SeenTimeConstant.ZONE_UTC_ID, TimeZone.getDefault().getID());
        } finally {
            // 恢复原始默认时区，保证测试互相隔离
            TimeZone.setDefault(original);
        }
    }
}
