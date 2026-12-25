package io.github.seenings.time.component.impl;

import io.github.seenings.time.constant.SeenTimeConstant;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * 当前时间组件时区行为测试：验证结果固定按 UTC 输出，不受时钟/默认时区影响。
 *
 * @author 池老师
 */
class NowComponentImplTest {

    /**
     * 固定时刻：2026-12-23T22:30:15Z（即北京时间 2026-12-24 06:30:15，跨日场景）。
     */
    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-23T22:30:15Z");

    /**
     * 即使注入带上海时区的时钟，也应按 UTC 输出日期与十七位时间。
     */
    @Test
    void shouldFormatInUtcEvenIfClockZoneIsShanghai() {
        // 构造一个带 Asia/Shanghai 时区视图的固定时钟，模拟服务器处于东八区
        Clock shanghaiClock = Clock.fixed(FIXED_INSTANT, ZoneId.of("Asia/Shanghai"));
        // 用该时钟实例化组件
        NowComponentImpl component = new NowComponentImpl(shanghaiClock);
        // 北京时间已是 12-24，但 UTC 仍是 12-23，断言输出 UTC 日期
        Assertions.assertEquals("20261223", component.nowToBasicIsoDate());
        // 十七位格式也应为 UTC 时间 223015000，而非北京时间的 063015000
        Assertions.assertEquals("20261223223015000", component.nowToSeventeenFormatDate());
    }

    /**
     * 在负偏移时区（纽约）下同样应输出 UTC。
     */
    @Test
    void shouldFormatInUtcWhenClockZoneIsNewYork() {
        // 构造一个带 America/New_York 时区视图的固定时钟，模拟海外部署
        Clock newYorkClock = Clock.fixed(FIXED_INSTANT, ZoneId.of("America/New_York"));
        // 用该时钟实例化组件
        NowComponentImpl component = new NowComponentImpl(newYorkClock);
        // 断言仍按 UTC 输出日期与时间
        Assertions.assertEquals("20261223", component.nowToBasicIsoDate());
        Assertions.assertEquals("20261223223015000", component.nowToSeventeenFormatDate());
    }

    /**
     * 时钟为空时应兜底使用系统 UTC 时钟，正常返回两位格式结果而不抛异常。
     */
    @Test
    void shouldFallbackToSystemUtcClockWhenClockIsNull() {
        // 传入 null 时钟，验证兜底逻辑
        NowComponentImpl component = new NowComponentImpl(null);
        // 日期应为 8 位数字
        Assertions.assertEquals(8, component.nowToBasicIsoDate().length());
        // 十七位格式应为 17 位数字
        Assertions.assertEquals(17, component.nowToSeventeenFormatDate().length());
    }

    /**
     * 无参构造应等价于系统 UTC 时钟，输出长度正确且日期为 8 位。
     */
    @Test
    void shouldUseSystemUtcClockByDefault() {
        // 无参构造走默认分支
        NowComponentImpl component = new NowComponentImpl();
        // 断言日期为 8 位数字
        Assertions.assertEquals(8, component.nowToBasicIsoDate().length());
        // 断言十七位时间为 17 位数字
        Assertions.assertEquals(17, component.nowToSeventeenFormatDate().length());
        // 常量本身应为 +00:00 偏移
        Assertions.assertEquals(ZoneOffset.UTC, SeenTimeConstant.ZONE_UTC);
    }
}
