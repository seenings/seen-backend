package io.github.seenings.sys.config;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.json.JsonMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP 报文级时间契约测试（抓包校验）：经 Spring MVC 的 Jackson 3 消息转换器输出与解析时间字段。
 * <p>
 * 目的：确认「所有时间字段均带 Z/偏移」由 MVC 层统一生效，而不是仅在 ObjectMapper 单测里成立；
 * 同时确认纯日期 {@link LocalDate} 仍输出 {@code YYYY-MM-DD}，不会被时区换算。
 *
 * @author 池老师
 */
class SeenHttpTimeContractTest {

    /**
     * 通过真实 MVC 消息转换器收发 JSON 的 MockMvc。
     */
    private MockMvc mockMvc;

    /**
     * 构造 MVC 链路：挂载 SeenJacksonConfig 的 UTC 时间模块 + JacksonJsonHttpMessageConverter。
     */
    @BeforeEach
    void setUp() {
        JsonMapper mapper = JsonMapper.builder()
                .addModule(new SeenJacksonConfig().seenUtcLocalDateTimeModule())
                .build();
        HttpMessageConverter<?> converter = new JacksonJsonHttpMessageConverter(mapper);
        mockMvc = MockMvcBuilders.standaloneSetup(new TimeContractController())
                .setMessageConverters(converter)
                .build();
    }

    /**
     * 响应报文中的所有时间字段必须带 Z，纯日期保持 YYYY-MM-DD，空值输出 null。
     */
    @Test
    void responseTimeFieldsShouldAllCarryZ() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/time-contract"))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        // 打印抓取的 HTTP 响应报文，便于人工核对字段格式
        System.out.println("[抓包] GET /test/time-contract 响应: " + body);
        Assertions.assertTrue(body.contains("\"sendTime\":\"2026-12-25T03:45:59Z\""), body);
        Assertions.assertTrue(body.contains("\"updateTime\":\"2026-12-25T03:45:59.123Z\""), body);
        Assertions.assertTrue(body.contains("\"expireTime\":\"2026-12-26T03:45:59Z\""), body);
        // 纯日期不参与时区换算
        Assertions.assertTrue(body.contains("\"birthDate\":\"1999-01-01\""), body);
        // 空值保持 null
        Assertions.assertTrue(body.contains("\"nullTime\":null"), body);
    }

    /**
     * 入参带 Z / 带偏移 / 无偏移 / 纯日期的字符串都能解析为 UTC LocalDateTime，响应回显统一带 Z。
     */
    @Test
    void requestTimeFieldsShouldAcceptOffsetsAndEchoZ() throws Exception {
        String requestJson = "{\"sendTime\":\"2026-12-25T11:45:59+08:00\","
                + "\"updateTime\":\"2026-12-24T22:45:59-05:00\","
                + "\"expireTime\":\"2026-12-25T03:45:59\","
                + "\"birthDate\":\"1999-01-01\"}";
        MvcResult result = mockMvc.perform(post("/test/time-contract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        System.out.println("[抓包] POST /test/time-contract 响应: " + body);
        // +08:00 的 11:45:59 换算为 UTC 03:45:59Z
        Assertions.assertTrue(body.contains("\"sendTime\":\"2026-12-25T03:45:59Z\""), body);
        // -05:00 的 12-24 22:45:59 换算为 UTC 12-25 03:45:59Z
        Assertions.assertTrue(body.contains("\"updateTime\":\"2026-12-25T03:45:59Z\""), body);
        // 无偏移按 UTC 解释
        Assertions.assertTrue(body.contains("\"expireTime\":\"2026-12-25T03:45:59Z\""), body);
        // 纯日期回显保持纯日期
        Assertions.assertTrue(body.contains("\"birthDate\":\"1999-01-01\""), body);
    }

    /**
     * 测试用控制器：返回/回显各类时间字段。
     */
    @RestController
    static class TimeContractController {

        /**
         * 返回包含多种时间字段的报文。
         */
        @GetMapping("/test/time-contract")
        public Map<String, Object> getTimeContract() {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("sendTime", LocalDateTime.of(2026, 12, 25, 3, 45, 59));
            result.put("updateTime", LocalDateTime.of(2026, 12, 25, 3, 45, 59, 123_000_000));
            result.put("expireTime", LocalDateTime.of(2026, 12, 26, 3, 45, 59));
            result.put("birthDate", LocalDate.of(1999, 1, 1));
            result.put("nullTime", null);
            return result;
        }

        /**
         * 接收时间字段并回显，验证入参偏移换算。
         */
        @PostMapping("/test/time-contract")
        public TimeContractPayload postTimeContract(@RequestBody TimeContractPayload payload) {
            return payload;
        }
    }

    /**
     * 测试用报文对象。
     */
    public static class TimeContractPayload {
        private LocalDateTime sendTime;
        private LocalDateTime updateTime;
        private LocalDateTime expireTime;
        private LocalDate birthDate;

        public LocalDateTime getSendTime() {
            return sendTime;
        }

        public void setSendTime(LocalDateTime sendTime) {
            this.sendTime = sendTime;
        }

        public LocalDateTime getUpdateTime() {
            return updateTime;
        }

        public void setUpdateTime(LocalDateTime updateTime) {
            this.updateTime = updateTime;
        }

        public LocalDateTime getExpireTime() {
            return expireTime;
        }

        public void setExpireTime(LocalDateTime expireTime) {
            this.expireTime = expireTime;
        }

        public LocalDate getBirthDate() {
            return birthDate;
        }

        public void setBirthDate(LocalDate birthDate) {
            this.birthDate = birthDate;
        }
    }
}
