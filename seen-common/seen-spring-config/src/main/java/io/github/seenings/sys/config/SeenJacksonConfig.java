package io.github.seenings.sys.config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.module.SimpleModule;

/**
 * 全局 JSON 时间契约配置（Jackson 3，Spring MVC 默认使用）。
 * <p>
 * 约定（详见 seen-backend/TIMEZONE.md）：数据库与业务中的 {@link LocalDateTime} 一律表示 UTC 墙上时间；
 * 对外 JSON 输出统一转换为 ISO-8601 带 {@code Z} 的字符串（如 {@code 2026-12-25T03:45:59Z}），
 * 入参兼容带 {@code Z}、带 {@code ±HH:mm} 偏移、无偏移 UTC 字符串及纯日期 {@code YYYY-MM-DD}，
 * 统一换算为 UTC {@link LocalDateTime}，不再让服务端按 JVM 时区猜测。
 * <p>
 * 注意：项目内自建的 Jackson 2 {@code com.fasterxml.jackson.databind.ObjectMapper}
 * （大模型客户端、分片上传等）不经过本配置，只用于内部报文，不直接对外输出时间字段。
 *
 * @author 池老师
 */
@AutoConfiguration
@ConditionalOnClass(JsonMapperBuilderCustomizer.class)
public class SeenJacksonConfig {

    /**
     * 纯日期格式（YYYY-MM-DD），按当天 UTC 零点处理。
     */
    private static final Pattern DATE_ONLY_PATTERN = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    /**
     * 为 Spring MVC 的 JsonMapper 注册 UTC 时间的序列化与反序列化规则。
     *
     * @return JsonMapper 定制器
     */
    @Bean
    public JsonMapperBuilderCustomizer seenUtcLocalDateTimeCustomizer() {
        // 追加模块而不是替换默认配置，保留 Spring Boot 其他 Jackson 行为
        return builder -> builder.addModule(seenUtcLocalDateTimeModule());
    }

    /**
     * 构造 UTC {@link LocalDateTime} 序列化/反序列化模块。
     *
     * @return Jackson 模块
     */
    public SimpleModule seenUtcLocalDateTimeModule() {
        // 模块名便于排查 JSON 处理器链路
        SimpleModule module = new SimpleModule("seen-utc-local-date-time");
        // 输出带 Z 的 ISO-8601 字符串
        module.addSerializer(LocalDateTime.class, new SeenUtcLocalDateTimeSerializer());
        // 入参兼容带偏移、无偏移与纯日期
        module.addDeserializer(LocalDateTime.class, new SeenUtcLocalDateTimeDeserializer());
        // 返回模块供 JsonMapper 注册
        return module;
    }

    /**
     * 将 UTC {@link LocalDateTime} 序列化为带 {@code Z} 的 ISO-8601 字符串。
     */
    public static class SeenUtcLocalDateTimeSerializer extends ValueSerializer<LocalDateTime> {

        @Override
        public void serialize(LocalDateTime value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
            // 数据库字段为 UTC 墙上时间，先按 UTC 解释为绝对时刻再输出 Z 后缀
            gen.writeString(DateTimeFormatter.ISO_INSTANT.format(value.toInstant(ZoneOffset.UTC)));
        }
    }

    /**
     * 解析前端/上游传入的时间字符串为 UTC {@link LocalDateTime}。
     * <p>
     * 支持：{@code 2026-12-25T03:45:59Z}、{@code 2026-12-25T11:45:59+08:00}、
     * 无偏移的 {@code 2026-12-25T03:45:59}（按 UTC 解释）、空格分隔的 {@code 2026-12-25 03:45:59}
     * 以及纯日期 {@code 2026-12-25}（按当天 UTC 零点）。
     */
    public static class SeenUtcLocalDateTimeDeserializer extends ValueDeserializer<LocalDateTime> {

        @Override
        public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
            // 数字按毫秒时间戳兼容老客户端
            if (p.currentToken() != null && p.currentToken().isNumeric()) {
                return LocalDateTime.ofInstant(Instant.ofEpochMilli(p.getLongValue()), ZoneOffset.UTC);
            }
            // 读取文本并去除首尾空白
            String raw = p.getString();
            String text = raw == null ? null : raw.trim();
            // 空字符串不视为合法时间，交给参数校验（如 @NotNull 等）处理
            if (text == null || text.isEmpty()) {
                return null;
            }
            // 纯日期按 UTC 当天零点处理，不参与时区漂移
            if (DATE_ONLY_PATTERN.matcher(text).matches()) {
                return LocalDate.parse(text).atStartOfDay();
            }
            // 带 Z 的 ISO-8601 绝对时刻
            try {
                return LocalDateTime.ofInstant(Instant.parse(text), ZoneOffset.UTC);
            } catch (DateTimeParseException ignored) {
                // 继续尝试带偏移或本地格式
            }
            // 空格分隔兼容 MySQL 风格，转 ISO 的 T 分隔后再解析
            String isoText = text.replace(' ', 'T');
            // 带 ±HH:mm 偏移的时间：按偏移换算为 UTC 后去掉偏移
            try {
                return LocalDateTime.ofInstant(OffsetDateTime.parse(isoText).toInstant(), ZoneOffset.UTC);
            } catch (DateTimeParseException ignored) {
                // 继续尝试无偏移字符串
            }
            // 无偏移字符串按 UTC 墙上时间解释，不让服务端按 JVM 时区猜测
            try {
                return LocalDateTime.parse(isoText);
            } catch (DateTimeParseException e) {
                // 统一抛出 Jackson 可识别的格式异常，便于返回 400 而非 500
                throw InvalidFormatException.from(p,
                        "无法解析时间（支持带 Z/偏移的 ISO-8601、无偏移 UTC 字符串或 YYYY-MM-DD）：" + text,
                        text, LocalDateTime.class);
            }
        }
    }
}
