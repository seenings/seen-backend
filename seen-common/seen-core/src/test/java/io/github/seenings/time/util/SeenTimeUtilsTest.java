package io.github.seenings.time.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * UTC 时间工具类测试：验证返回值为 UTC 墙上时间且截断到秒。
 *
 * @author 池老师
 */
class SeenTimeUtilsTest {

    /**
     * 当前 UTC 时间应忽略时钟自带时区，并截断毫秒。
     */
    @Test
    void nowUtcShouldIgnoreClockZoneAndTruncateToSeconds() {
        // 固定时刻带 123 毫秒，用于验证截断
        Instant instant = Instant.parse("2026-12-23T22:30:15.123Z");
        // 注入上海时区时钟，验证结果仍为 UTC 墙上时间
        Clock clock = Clock.fixed(instant, ZoneId.of("Asia/Shanghai"));
        // 断言毫秒被截断，输出 UTC 墙上时间
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 23, 22, 30, 15), SeenTimeUtils.nowUtc(clock));
    }

    /**
     * 默认 UTC 时钟应返回当前时间（与系统 UTC 时间相差在容忍范围内）。
     */
    @Test
    void nowUtcShouldReturnCurrentTimeWithSystemClock() {
        // 记录调用前系统 UTC 时间
        LocalDateTime before = LocalDateTime.now(Clock.systemUTC());
        // 调用被测方法
        LocalDateTime actual = SeenTimeUtils.nowUtc();
        // 记录调用后系统 UTC 时间
        LocalDateTime after = LocalDateTime.now(Clock.systemUTC());
        // 断言结果落在调用区间内，且毫秒为 0（已截断到秒）
        Assertions.assertFalse(actual.isBefore(before.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)));
        Assertions.assertFalse(actual.isAfter(after));
        Assertions.assertEquals(0, actual.getNano());
    }

    /**
     * 跨日场景下 UTC 日期应取 UTC 时区的当天，而非本地时区。
     */
    @Test
    void todayUtcShouldUseUtcDateWhenLocalIsNextDay() {
        // 固定时刻：UTC 12-23 22:30，北京时间已是 12-24
        Instant instant = Instant.parse("2026-12-23T22:30:15Z");
        // 注入上海时区时钟，验证取的是 UTC 日期
        Clock clock = Clock.fixed(instant, ZoneId.of("Asia/Shanghai"));
        // 断言日期为 12-23 而不是 12-24
        Assertions.assertEquals(LocalDate.of(2026, 12, 23), SeenTimeUtils.todayUtc(clock));
    }

    /**
     * 默认 UTC 日期应为当前 UTC 日期。
     */
    @Test
    void todayUtcShouldReturnCurrentDate() {
        // 断言与系统 UTC 日期一致
        Assertions.assertEquals(LocalDate.now(Clock.systemUTC()), SeenTimeUtils.todayUtc());
    }

    /**
     * Instant 应直接返回时钟瞬时值。
     */
    @Test
    void instantShouldReturnClockInstant() {
        // 固定时刻
        Instant instant = Instant.parse("2026-01-01T00:00:00Z");
        // 注入带偏移的时钟
        Clock clock = Clock.fixed(instant, ZoneId.of("Pacific/Kiritimati"));
        // 断言返回同一个绝对时刻
        Assertions.assertEquals(instant, SeenTimeUtils.instant(clock));
    }
}
