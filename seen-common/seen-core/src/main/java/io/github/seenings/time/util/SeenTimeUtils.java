package io.github.seenings.time.util;

import io.github.seenings.time.constant.SeenTimeConstant;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * UTC 时间工具类：为新代码提供不依赖 JVM 默认时区的「当前时间」获取方式。
 * <p>
 * 返回的 {@link LocalDateTime} 均为 UTC 墙上时间（与数据库 datetime 存 UTC 值的约定一致），
 * 并截断到秒，避免毫秒在部分数据库/序列化中出现精度差异。
 *
 * @author 池老师
 */
public final class SeenTimeUtils {

    /**
     * 隐藏构造器，禁止实例化工具类。
     */
    private SeenTimeUtils() {
    }

    /**
     * 使用系统 UTC 时钟获取当前 UTC 时间（截断到秒）。
     *
     * @return 当前 UTC 时间
     */
    public static LocalDateTime nowUtc() {
        // 复用可注入时钟重载，默认使用系统 UTC 时钟
        return nowUtc(Clock.systemUTC());
    }

    /**
     * 使用指定时钟获取当前 UTC 时间（截断到秒），便于单元测试注入固定时间。
     *
     * @param clock 时钟，允许带任意时区，内部会换算为 UTC
     * @return 当前 UTC 时间
     */
    public static LocalDateTime nowUtc(Clock clock) {
        // 将任意时区的时钟统一换算到 UTC 后再取本地时间，保证与 JVM 默认时区无关
        return LocalDateTime.now(clock.withZone(SeenTimeConstant.ZONE_UTC)).truncatedTo(ChronoUnit.SECONDS);
    }

    /**
     * 使用系统 UTC 时钟获取当前 UTC 日期（纯日期，不带时间与时区）。
     *
     * @return 当前 UTC 日期
     */
    public static LocalDate todayUtc() {
        // 复用可注入时钟重载，默认使用系统 UTC 时钟
        return todayUtc(Clock.systemUTC());
    }

    /**
     * 使用指定时钟获取当前 UTC 日期（纯日期，不带时间与时区）。
     *
     * @param clock 时钟，允许带任意时区，内部会换算为 UTC
     * @return 当前 UTC 日期
     */
    public static LocalDate todayUtc(Clock clock) {
        // 按 UTC 时区取当天日期，避免服务器时区导致日界错位
        return LocalDate.now(clock.withZone(SeenTimeConstant.ZONE_UTC));
    }

    /**
     * 获取当前绝对时刻（Instant），用于排序、过期判断等只需要绝对时间的场景。
     *
     * @param clock 时钟
     * @return 当前绝对时刻
     */
    public static Instant instant(Clock clock) {
        // Instant 本身无时区语义，直接取时钟瞬时值即可
        return clock.instant();
    }
}
