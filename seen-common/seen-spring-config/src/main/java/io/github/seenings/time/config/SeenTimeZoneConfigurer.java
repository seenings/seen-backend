package io.github.seenings.time.config;

import io.github.seenings.time.constant.SeenTimeConstant;

import java.util.TimeZone;

/**
 * 启动时统一 JVM 默认时区为 UTC 的配置器（全球化时区约定，详见根目录 TIMEZONE.md）。
 * <p>
 * 作用：让遗留代码里散落的 {@code LocalDateTime.now()} / {@code LocalDate.now()}、
 * 日志时间戳、以及未显式指定时区的格式化器，全部落在 UTC 语义上，
 * 与「数据库存 UTC 值、接口传带偏移时刻」的约定一致，不随部署机器时区漂移。
 * <p>
 * 该操作是幂等的：重复创建无副作用；测试中可通过保存/恢复默认时区隔离影响。
 *
 * @author 池老师
 */
public final class SeenTimeZoneConfigurer {

    /**
     * 构造即生效：把 JVM 默认时区固定为 UTC。
     */
    public SeenTimeZoneConfigurer() {
        // 全局设置默认时区为 UTC，覆盖部署环境（容器/宿主机）的任意时区
        TimeZone.setDefault(TimeZone.getTimeZone(SeenTimeConstant.ZONE_UTC_ID));
    }

    /**
     * 读取当前 JVM 默认时区标识，便于启动日志或健康检查输出。
     *
     * @return JVM 默认时区 ID
     */
    public String currentZoneId() {
        // 返回当前默认时区 ID，正常情况下固定为 UTC
        return TimeZone.getDefault().getID();
    }
}
