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

    /**
     * 固定时钟：2026-12-25T20:00:00Z（北京时间 12-26 04:00，Pago Pago 12-25 09:00，Kiritimati 12-26 10:00）。
     */
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-25T20:00:00Z"), java.time.ZoneOffset.UTC);

    /**
     * 时区合法性校验：接受 IANA 时区名，拒绝纯偏移、缩写与不存在时区；空白允许表示跟随设备。
     */
    @Test
    void isValidTimeZoneShouldAcceptIanaAndRejectOffsetsOrAbbreviations() {
        Assertions.assertTrue(SeenTimeUtils.isValidTimeZone("Asia/Shanghai"));
        Assertions.assertTrue(SeenTimeUtils.isValidTimeZone("America/New_York"));
        Assertions.assertTrue(SeenTimeUtils.isValidTimeZone("UTC"));
        Assertions.assertTrue(SeenTimeUtils.isValidTimeZone("Pacific/Kiritimati"));
        Assertions.assertFalse(SeenTimeUtils.isValidTimeZone(null));
        Assertions.assertFalse(SeenTimeUtils.isValidTimeZone(" "));
        Assertions.assertFalse(SeenTimeUtils.isValidTimeZone("+08:00"));
        Assertions.assertFalse(SeenTimeUtils.isValidTimeZone("-05:00"));
        Assertions.assertFalse(SeenTimeUtils.isValidTimeZone("CST"));
        Assertions.assertFalse(SeenTimeUtils.isValidTimeZone("Mars/Olympus"));
        Assertions.assertTrue(SeenTimeUtils.isValidTimeZoneOrBlank(null));
        Assertions.assertTrue(SeenTimeUtils.isValidTimeZoneOrBlank(""));
        Assertions.assertTrue(SeenTimeUtils.isValidTimeZoneOrBlank("Asia/Tokyo"));
        Assertions.assertFalse(SeenTimeUtils.isValidTimeZoneOrBlank("+08:00"));
    }

    /**
     * 未设置或非法时区统一回落 UTC，避免依赖随部署变化的 JVM 默认时区。
     */
    @Test
    void resolveZoneShouldFallbackToUtcWhenBlankOrInvalid() {
        Assertions.assertEquals(java.time.ZoneOffset.UTC, SeenTimeUtils.resolveZone(null));
        Assertions.assertEquals(java.time.ZoneOffset.UTC, SeenTimeUtils.resolveZone("+08:00"));
        Assertions.assertEquals(ZoneId.of("America/New_York"), SeenTimeUtils.resolveZone("America/New_York"));
    }

    /**
     * 同一瞬间在 -11 / +8 / +14 时区可能分属不同日历日，todayInZone 必须按用户时区取日。
     */
    @Test
    void todayInZoneShouldRespectUserTimeZoneAcrossDateLine() {
        Assertions.assertEquals(LocalDate.of(2026, 12, 25), SeenTimeUtils.todayInZone(FIXED_CLOCK, ZoneId.of("Pacific/Pago_Pago")));
        Assertions.assertEquals(LocalDate.of(2026, 12, 26), SeenTimeUtils.todayInZone(FIXED_CLOCK, ZoneId.of("Asia/Shanghai")));
        Assertions.assertEquals(LocalDate.of(2026, 12, 26), SeenTimeUtils.todayInZone(FIXED_CLOCK, ZoneId.of("Pacific/Kiritimati")));
    }

    /**
     * 用户时区的某天换算为 UTC 半开区间 [start, endExclusive)，覆盖 +8 / -11 / +14。
     */
    @Test
    void dayRangeShouldConvertUserLocalDayToUtcHalfOpenInterval() {
        // 东八区 2026-12-26 当天 = UTC [2026-12-25 16:00, 2026-12-26 16:00)
        ZoneId shanghai = ZoneId.of("Asia/Shanghai");
        LocalDate day = LocalDate.of(2026, 12, 26);
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 16, 0, 0), SeenTimeUtils.startOfDayUtc(day, shanghai));
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 26, 16, 0, 0), SeenTimeUtils.endOfDayExclusiveUtc(day, shanghai));

        // -11 时区 2026-12-25 当天 = UTC [2026-12-25 11:00, 2026-12-26 11:00)
        ZoneId pagoPago = ZoneId.of("Pacific/Pago_Pago");
        LocalDate dayMinus11 = LocalDate.of(2026, 12, 25);
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 11, 0, 0), SeenTimeUtils.startOfDayUtc(dayMinus11, pagoPago));
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 26, 11, 0, 0), SeenTimeUtils.endOfDayExclusiveUtc(dayMinus11, pagoPago));

        // +14 时区 2026-12-26 当天 = UTC [2026-12-25 10:00, 2026-12-26 10:00)
        ZoneId kiritimati = ZoneId.of("Pacific/Kiritimati");
        LocalDate dayPlus14 = LocalDate.of(2026, 12, 26);
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 10, 0, 0), SeenTimeUtils.startOfDayUtc(dayPlus14, kiritimati));
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 26, 10, 0, 0), SeenTimeUtils.endOfDayExclusiveUtc(dayPlus14, kiritimati));
    }

    /**
     * DST 切换日：纽约春季 23 小时日 / 秋季 25 小时日，日界必须用次日零点而不是加 24 小时。
     */
    @Test
    void dayRangeShouldHandleDstTransitionDays() {
        ZoneId newYork = ZoneId.of("America/New_York");

        // 2026-03-08 春季拨快（EST -05:00 -> EDT -04:00），当天仅 23 小时
        LocalDate springDay = LocalDate.of(2026, 3, 8);
        LocalDateTime springStart = SeenTimeUtils.startOfDayUtc(springDay, newYork);
        LocalDateTime springEnd = SeenTimeUtils.endOfDayExclusiveUtc(springDay, newYork);
        Assertions.assertEquals(LocalDateTime.of(2026, 3, 8, 5, 0, 0), springStart);
        Assertions.assertEquals(LocalDateTime.of(2026, 3, 9, 4, 0, 0), springEnd);
        Assertions.assertEquals(23, java.time.Duration.between(springStart, springEnd).toHours());

        // 2026-11-01 秋季拨慢（EDT -04:00 -> EST -05:00），当天 25 小时
        LocalDate autumnDay = LocalDate.of(2026, 11, 1);
        LocalDateTime autumnStart = SeenTimeUtils.startOfDayUtc(autumnDay, newYork);
        LocalDateTime autumnEnd = SeenTimeUtils.endOfDayExclusiveUtc(autumnDay, newYork);
        Assertions.assertEquals(LocalDateTime.of(2026, 11, 1, 4, 0, 0), autumnStart);
        Assertions.assertEquals(LocalDateTime.of(2026, 11, 2, 5, 0, 0), autumnEnd);
        Assertions.assertEquals(25, java.time.Duration.between(autumnStart, autumnEnd).toHours());
    }

    /**
     * 极端偏移（-11 与 +14）同一日历日的 UTC 起点相差 25 小时；同一瞬间只能命中各自当地日界。
     */
    @Test
    void extremeOffsetTimeZonesShouldProduceDistinctUtcBoundariesForSameLocalDate() {
        // 同一日历日 2026-12-25：-11 与 +14 起点相差 25 小时
        LocalDate day = LocalDate.of(2026, 12, 25);
        LocalDateTime minus11Start = SeenTimeUtils.startOfDayUtc(day, ZoneId.of("Pacific/Pago_Pago"));
        LocalDateTime plus14Start = SeenTimeUtils.startOfDayUtc(day, ZoneId.of("Pacific/Kiritimati"));
        Assertions.assertEquals(25, java.time.Duration.between(plus14Start, minus11Start).toHours());
        // 同一瞬间 2026-12-25T20:00:00Z：-11 当地仍是 12-25，+14 当地已是 12-26
        LocalDateTime instant = LocalDateTime.of(2026, 12, 25, 20, 0, 0);
        ZoneId pagoPago = ZoneId.of("Pacific/Pago_Pago");
        ZoneId kiritimati = ZoneId.of("Pacific/Kiritimati");
        Assertions.assertTrue(isWithin(instant, SeenTimeUtils.startOfDayUtc(LocalDate.of(2026, 12, 25), pagoPago),
                SeenTimeUtils.endOfDayExclusiveUtc(LocalDate.of(2026, 12, 25), pagoPago)));
        Assertions.assertFalse(isWithin(instant, SeenTimeUtils.startOfDayUtc(LocalDate.of(2026, 12, 26), pagoPago),
                SeenTimeUtils.endOfDayExclusiveUtc(LocalDate.of(2026, 12, 26), pagoPago)));
        Assertions.assertTrue(isWithin(instant, SeenTimeUtils.startOfDayUtc(LocalDate.of(2026, 12, 26), kiritimati),
                SeenTimeUtils.endOfDayExclusiveUtc(LocalDate.of(2026, 12, 26), kiritimati)));
        Assertions.assertFalse(isWithin(instant, SeenTimeUtils.startOfDayUtc(LocalDate.of(2026, 12, 25), kiritimati),
                SeenTimeUtils.endOfDayExclusiveUtc(LocalDate.of(2026, 12, 25), kiritimati)));
    }

    /**
     * 运行环境时区库应包含验证用到的关键时区。
     */
    @Test
    void utcZoneSetShouldContainExpectedIanaIds() {
        java.util.Set<String> ids = ZoneId.getAvailableZoneIds();
        Assertions.assertTrue(ids.contains("Asia/Shanghai"));
        Assertions.assertTrue(ids.contains("America/New_York"));
        Assertions.assertTrue(ids.contains("Pacific/Kiritimati"));
        Assertions.assertTrue(ids.contains("Pacific/Pago_Pago"));
    }

    /**
     * 判断 UTC 墙上时间是否落在半开区间 [start, endExclusive) 内。
     */
    private static boolean isWithin(LocalDateTime value, LocalDateTime start, LocalDateTime endExclusive) {
        return !value.isBefore(start) && value.isBefore(endExclusive);
    }
}
