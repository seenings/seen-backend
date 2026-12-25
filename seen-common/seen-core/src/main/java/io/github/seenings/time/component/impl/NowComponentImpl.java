package io.github.seenings.time.component.impl;

import io.github.seenings.time.component.NowComponent;
import io.github.seenings.time.constant.SeenTimeConstant;
import io.github.seenings.time.util.DateUtil;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 当前时间组件：统一从可注入的 {@link Clock} 取时间，并固定按 UTC 输出。
 * <p>
 * 不再使用无参的 {@code LocalDate.now()} / {@code LocalDateTime.now()}，避免结果随 JVM 默认时区漂移。
 *
 * @author 池老师
 */
public class NowComponentImpl implements NowComponent {

    /**
     * 时间源：默认系统 UTC 时钟，测试可注入固定时钟。
     */
    private final Clock clock;

    /**
     * 无参构造：使用系统 UTC 时钟，兼容既有手工实例化场景。
     */
    public NowComponentImpl() {
        // 默认时钟固定为 UTC，与全局时区约定保持一致
        this(Clock.systemUTC());
    }

    /**
     * 指定时间源构造。
     *
     * @param clock 时钟，允许带任意时区，内部统一换算到 UTC
     */
    public NowComponentImpl(Clock clock) {
        // 时钟为空时兜底使用系统 UTC 时钟，避免后续空指针
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 当前时间转换为ISO-8601(yyyyMMdd)字符串格式日期
     *
     * @return ISO-8601(yyyyMMdd)字符串格式日期
     */
    @Override
    public String nowToBasicIsoDate() {
        // 按 UTC 取当天日期，避免日界随服务器时区变化
        LocalDate utcToday = LocalDate.now(clock.withZone(SeenTimeConstant.ZONE_UTC));
        // 转换为 yyyyMMdd 基础 ISO 日期字符串
        return DateUtil.localDateToBasicIsoDate(utcToday);
    }

    /**
     * 当前时间转十七位格式日期时间
     *
     * @return 十七位格式日期时间
     */
    @Override
    public String nowToSeventeenFormatDate() {
        // 按 UTC 取当前时间，与数据库 UTC 存储语义保持一致
        LocalDateTime utcNow = LocalDateTime.now(clock.withZone(SeenTimeConstant.ZONE_UTC));
        // 格式化为十七位日期时间字符串
        return DateUtil.localDateTimeToPatternFormatDate(utcNow, DateUtil.SEVENTEEN_FORMAT);
    }

}
