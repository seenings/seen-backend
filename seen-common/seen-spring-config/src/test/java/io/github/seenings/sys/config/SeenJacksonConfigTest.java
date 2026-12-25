package io.github.seenings.sys.config;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 全局 JSON 时间契约测试：UTC LocalDateTime 输出带 Z，入参兼容偏移、UTC 与纯日期。
 *
 * @author 池老师
 */
class SeenJacksonConfigTest {

    /**
     * 被测 JsonMapper（挂载 SeenJacksonConfig 提供的模块）。
     */
    private JsonMapper mapper;

    /**
     * 构造带 UTC 时间模块的 JsonMapper。
     */
    @BeforeEach
    void setUp() {
        // 使用与 Spring MVC 自动配置相同的模块
        mapper = JsonMapper.builder()
                .addModule(new SeenJacksonConfig().seenUtcLocalDateTimeModule())
                .build();
    }

    /**
     * UTC 墙上时间输出应带 Z 后缀。
     */
    @Test
    void serializeShouldAppendZ() {
        // 整秒时间输出为不带小数秒的 Z 字符串
        Assertions.assertEquals("\"2026-12-25T03:45:59Z\"", mapper.writeValueAsString(LocalDateTime.of(2026, 12, 25, 3, 45, 59)));
        // 毫秒时间保留毫秒并带 Z
        Assertions.assertEquals("\"2026-12-25T03:45:59.123Z\"",
                mapper.writeValueAsString(LocalDateTime.of(2026, 12, 25, 3, 45, 59, 123_000_000)));
    }

    /**
     * 空值输出 null，不报错。
     */
    @Test
    void serializeNullShouldBeNull() {
        Assertions.assertEquals("null", mapper.writeValueAsString(null));
    }

    /**
     * 带 Z、带偏移、无偏移、空格分隔与纯日期的入参都应换算为 UTC LocalDateTime。
     */
    @Test
    void deserializeShouldParseAllSupportedFormats() {
        // 带 Z 的 ISO 时间
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 3, 45, 59),
                mapper.readValue("\"2026-12-25T03:45:59Z\"", LocalDateTime.class));
        // 带毫秒的 Z 时间
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 3, 45, 59, 123_000_000),
                mapper.readValue("\"2026-12-25T03:45:59.123Z\"", LocalDateTime.class));
        // 东八区偏移换算为 UTC（11:45+08:00 = 03:45Z）
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 3, 45, 59),
                mapper.readValue("\"2026-12-25T11:45:59+08:00\"", LocalDateTime.class));
        // 负偏移（纽约 -05:00：2026-12-25T22:45:59-05:00 = 2026-12-26T03:45:59Z）
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 26, 3, 45, 59),
                mapper.readValue("\"2026-12-25T22:45:59-05:00\"", LocalDateTime.class));
        // 无偏移字符串按 UTC 解释（绝对不按 JVM 时区偏移）
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 3, 45, 59),
                mapper.readValue("\"2026-12-25T03:45:59\"", LocalDateTime.class));
        // 空格分隔兼容 MySQL 风格
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 3, 45, 59),
                mapper.readValue("\"2026-12-25 03:45:59\"", LocalDateTime.class));
        // 纯日期按当天 UTC 零点处理
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 0, 0),
                mapper.readValue("\"2026-12-25\"", LocalDateTime.class));
        // 数字时间戳按毫秒 UTC 解释（2026-12-25T03:45:59Z）
        Assertions.assertEquals(LocalDateTime.of(2026, 12, 25, 3, 45, 59),
                mapper.readValue("1798170359000", LocalDateTime.class));
        // 空串按 null 处理，由参数校验决定是否必填
        Assertions.assertNull(mapper.readValue("\"\"", LocalDateTime.class));
    }

    /**
     * 非法时间字符串应抛出 Jackson 异常（对外映射为 400）。
     */
    @Test
    void deserializeInvalidTextShouldThrow() {
        Assertions.assertThrows(JacksonException.class, () -> mapper.readValue("\"not-a-time\"", LocalDateTime.class));
        // 错误信息包含原值与格式提示，便于前端定位
        JacksonException exception = Assertions.assertThrows(JacksonException.class,
                () -> mapper.readValue("\"2026-13-45 25:61:61\"", LocalDateTime.class));
        Assertions.assertTrue(exception.getMessage().contains("无法解析时间"));
    }
}
