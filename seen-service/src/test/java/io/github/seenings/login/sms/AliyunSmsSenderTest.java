package io.github.seenings.login.sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import io.github.seenings.sys.config.SeenConfig;

/**
 * 阿里云短信发送实现单元测试：使用本地 HttpServer 模拟阿里云接口，验证请求参数、RPC 签名与错误响应处理。
 *
 * @author 池老师
 */
public class AliyunSmsSenderTest {

    /** 本地假阿里云短信服务 */
    private HttpServer server;

    /** 服务地址（含随机端口） */
    private String endpoint;

    /** 记录最近一次请求的 POST 表单体 */
    private final AtomicReference<String> capturedBody = new AtomicReference<>();

    /** 假服务返回的响应体，可按用例切换成功/失败 */
    private final AtomicReference<String> responseBody = new AtomicReference<>();

    @BeforeEach
    public void setUp() throws IOException {
        // 启动随机端口的本地 HTTP 服务模拟阿里云短信接口
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            // 读取并记录表单请求体
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json;charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    @AfterEach
    public void tearDown() {
        // 关闭本地假服务，释放端口
        if (server != null) {
            server.stop(0);
        }
    }

    /**
     * 构造启用状态下的阿里云短信配置。
     *
     * @return 配置对象
     */
    private SeenConfig buildConfig() {
        SeenConfig config = new SeenConfig();
        config.getSmsConfig().setEnabled(true);
        config.getSmsConfig().setAccessKeyId("test-access-key");
        config.getSmsConfig().setAccessKeySecret("test-secret");
        config.getSmsConfig().setSignName("转觅");
        config.getSmsConfig().setTemplateCode("SMS_123456");
        config.getSmsConfig().setEndpoint(endpoint);
        return config;
    }

    /**
     * 解析 application/x-www-form-urlencoded 表单体为参数表。
     *
     * @param body 表单体
     * @return 参数表
     */
    private Map<String, String> parseForm(String body) {
        Map<String, String> params = new TreeMap<>();
        // 按 & 拆分键值对并做 URL 解码
        for (String pair : body.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            params.put(key, value);
        }
        return params;
    }

    /**
     * 独立计算阿里云 RPC 签名（测试侧实现，避免与生产代码共用实现）。
     *
     * @param params 不含签名的参数
     * @param secret AccessKey Secret
     * @return Base64 签名
     * @throws Exception 加密异常
     */
    private String expectedSign(Map<String, String> params, String secret) throws Exception {
        // 参数名排序后按 RFC3986 编码拼接
        String canonicalized = params.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                .collect(Collectors.joining("&"));
        // 拼出待签字符串
        String stringToSign = "POST&" + encode("/") + "&" + encode(canonicalized);
        // HMAC-SHA1 后 Base64
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec((secret + "&").getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder().encodeToString(mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * RFC3986 编码辅助。
     *
     * @param value 原值
     * @return 编码值
     */
    private static String encode(String value) {
        // 与阿里云规则一致：空格转 %20、星号转 %2A、波浪号保留
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }

    /**
     * 发送验证码：请求应包含完整 SendSms 参数与正确签名，Code=OK 时正常返回。
     */
    @Test
    public void shouldSendSmsWithValidSignature() throws Exception {
        responseBody.set("{\"Code\":\"OK\",\"Message\":\"OK\",\"RequestId\":\"req-1\",\"BizId\":\"biz-1\"}");
        SeenConfig config = buildConfig();
        AliyunSmsSender sender = new AliyunSmsSender(config, HttpClient.newHttpClient());

        sender.sendCode("13800000000", 654321);

        // 解析实际发出的表单请求
        Map<String, String> params = parseForm(capturedBody.get());
        assertEquals("SendSms", params.get("Action"));
        assertEquals("2017-05-25", params.get("Version"));
        assertEquals("JSON", params.get("Format"));
        assertEquals("test-access-key", params.get("AccessKeyId"));
        assertEquals("HMAC-SHA1", params.get("SignatureMethod"));
        assertEquals("1.0", params.get("SignatureVersion"));
        assertEquals("13800000000", params.get("PhoneNumbers"));
        assertEquals("转觅", params.get("SignName"));
        assertEquals("SMS_123456", params.get("TemplateCode"));
        assertEquals("{\"code\":\"654321\"}", params.get("TemplateParam"));
        // 时间戳必须为 UTC 的 ISO8601 秒级格式
        assertTrue(Pattern.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z", params.get("Timestamp")));
        // 随机串不能为空
        assertNotNull(params.get("SignatureNonce"));
        // 签名应可通过独立实现复算一致
        String signature = params.remove("Signature");
        assertNotNull(signature);
        assertEquals(expectedSign(params, "test-secret"), signature);
    }

    /**
     * 阿里云返回业务错误码时应抛出异常并携带错误码信息。
     */
    @Test
    public void shouldThrowWhenAliyunReturnsErrorCode() {
        responseBody.set("{\"Code\":\"isv.BUSINESS_LIMIT_CONTROL\",\"Message\":\"触发流控\"}");
        SeenConfig config = buildConfig();
        AliyunSmsSender sender = new AliyunSmsSender(config, HttpClient.newHttpClient());

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> sender.sendCode("13800000000", 654321));

        assertTrue(exception.getMessage().contains("isv.BUSINESS_LIMIT_CONTROL"));
    }

    /**
     * 必需配置缺失时应直接拒绝，避免发出无效请求。
     */
    @Test
    public void shouldRejectIncompleteConfig() {
        SeenConfig config = buildConfig();
        // 清空短信签名模拟配置缺失
        config.getSmsConfig().setSignName("");
        AliyunSmsSender sender = new AliyunSmsSender(config, HttpClient.newHttpClient());

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> sender.sendCode("13800000000", 654321));

        assertTrue(exception.getMessage().contains("配置不完整"));
    }
}
