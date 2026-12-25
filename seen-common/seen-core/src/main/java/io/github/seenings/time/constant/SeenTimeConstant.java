package io.github.seenings.time.constant;

import java.time.ZoneOffset;

/**
 * 时区相关常量（全球化时区约定，详见根目录 TIMEZONE.md）。
 * <p>
 * 约定：数据库与接口中的「绝对时刻」统一使用 UTC 语义，业务代码不得依赖 JVM 默认时区。
 *
 * @author 池老师
 */
public final class SeenTimeConstant {

    /**
     * 隐藏构造器，禁止实例化常量类。
     */
    private SeenTimeConstant() {
    }

    /**
     * UTC 时区偏移量（+00:00）：所有绝对时刻在服务端统一按该偏移表示。
     */
    public static final ZoneOffset ZONE_UTC = ZoneOffset.UTC;

    /**
     * UTC 时区标识字符串（IANA 名），供 TimeZone、JDBC、部署配置等处复用。
     */
    public static final String ZONE_UTC_ID = "UTC";

    /**
     * MySQL 会话时区字面量：与 UTC 偏移一致，用于连接初始化语句。
     */
    public static final String MYSQL_UTC_TIME_ZONE = "+00:00";
}
