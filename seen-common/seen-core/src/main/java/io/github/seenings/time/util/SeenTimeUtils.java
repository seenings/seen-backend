package io.github.seenings.time.util;

import io.github.seenings.time.constant.SeenTimeConstant;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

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

    /**
     * 判断是否为合法的 IANA 时区名（如 Asia/Shanghai、America/New_York、UTC）。
     * <p>
     * 拒绝 {@code +08:00}、{@code CST} 这类偏移或缩写，保证跨端按 IANA 规则解析并正确处理夏令时。
     *
     * @param timeZone 时区名
     * @return 是否合法
     */
    public static boolean isValidTimeZone(String timeZone) {
        if (timeZone == null) {
            return false;
        }
        // 去除首尾空白后校验
        String id = timeZone.trim();
        if (id.isEmpty()) {
            return false;
        }
        // 纯偏移量不是 IANA 时区名，不允许入库
        if (id.startsWith("+") || id.startsWith("-")) {
            return false;
        }
        // IANA 时区名形如 Region/City（含多级），UTC 单独放行；拒绝 CST 这类缩写
        if (!SeenTimeConstant.ZONE_UTC_ID.equals(id) && !id.contains("/")) {
            return false;
        }
        // UTC 兜底；其余必须在 JDK 自带 IANA 时区库中
        return SeenTimeConstant.ZONE_UTC_ID.equals(id) || ZoneId.getAvailableZoneIds().contains(id);
    }

    /**
     * 判断时区是否合法或为空白（空白表示跟随设备时区，允许保存为 NULL）。
     *
     * @param timeZone 时区名
     * @return 是否合法
     */
    public static boolean isValidTimeZoneOrBlank(String timeZone) {
        // 空白表示未设置；非空时必须是合法 IANA 时区
        return timeZone == null || timeZone.isBlank() || isValidTimeZone(timeZone);
    }

    /**
     * 将用户时区偏好解析为 {@link ZoneId}；未设置或非法时回落到 UTC。
     *
     * @param timeZone IANA 时区名，允许 null / 空白
     * @return 时区
     */
    public static ZoneId resolveZone(String timeZone) {
        // 非法或未设置时使用 UTC，避免回落到可能随部署变化的 JVM 默认时区
        return isValidTimeZone(timeZone) ? ZoneId.of(timeZone.trim()) : SeenTimeConstant.ZONE_UTC;
    }

    /**
     * 获取指定时钟在目标时区下的「今天」日期（用于按用户时区计算业务日界）。
     *
     * @param clock 时钟
     * @param zone  用户时区
     * @return 该时区的当天日期
     */
    public static LocalDate todayInZone(Clock clock, ZoneId zone) {
        // 按目标时区取日历日，而不是 JVM 默认时区或 UTC 日期
        return LocalDate.now(clock.withZone(Objects.requireNonNull(zone, "zone")));
    }

    /**
     * 计算某时区某个日历日的零点对应的 UTC 时刻。
     * <p>
     * 夏令时切换日当地零点可能不是标准 00:00 偏移（例如 23:00 或 01:00 开始），
     * 用 {@code atStartOfDay(zone)} 由时区规则计算当天第一个有效时刻，保证日界正确。
     *
     * @param date 该时区下的日历日
     * @param zone 用户时区
     * @return UTC 墙上时间（已截断到秒）
     */
    public static LocalDateTime startOfDayUtc(LocalDate date, ZoneId zone) {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(zone, "zone");
        return date.atStartOfDay(zone)
                .withZoneSameInstant(SeenTimeConstant.ZONE_UTC)
                .toLocalDateTime()
                .truncatedTo(ChronoUnit.SECONDS);
    }

    /**
     * 计算某时区某个日历日的次日零点对应的 UTC 时刻（半开区间右端点）。
     * <p>
     * 查询时使用 {@code >= startOfDayUtc AND < endOfDayExclusiveUtc}，
     * 既避免 {@code DATE(col)} 函数导致索引失效，也能正确处理 23/25 小时的夏令时切换日。
     *
     * @param date 该时区下的日历日
     * @param zone 用户时区
     * @return UTC 墙上时间（已截断到秒）
     */
    public static LocalDateTime endOfDayExclusiveUtc(LocalDate date, ZoneId zone) {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(zone, "zone");
        // 用「次日的当天起点」而不是固定加 24 小时，正确处理 DST 切换日
        return startOfDayUtc(date.plusDays(1), zone);
    }
}
