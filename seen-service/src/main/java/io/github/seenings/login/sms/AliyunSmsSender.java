package io.github.seenings.login.sms;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenSmsConfig;

/**
 * 阿里云短信发送实现：调用阿里云 SendSms 接口（API 版本 2017-05-25）。
 * <p>
 * 不引入额外 SDK，按阿里云 RPC 签名规则使用 HMAC-SHA1 签名后以表单 POST 发送，
 * 密钥仅从后端配置读取，不下发前端、不写入日志。
 *
 * @author 池老师
 */
@Component
public class AliyunSmsSender implements SmsSender {

    /** 阿里云短信 API 版本 */
    private static final String API_VERSION = "2017-05-25";

    /** UTC 时间格式：阿里云要求 ISO8601 带 Z 的秒级时间戳 */
    private static final DateTimeFormatter UTC_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");

    /** 配置源：读取阿里云短信密钥、签名与模板 */
    private final SeenConfig seenConfig;

    /** HTTP 客户端：可注入用于单测，默认带连接超时 */
    private final HttpClient httpClient;

    /** JSON 工具：自行创建，避免与 Spring Boot 自动配置的 Jackson 3 ObjectMapper 冲突 */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Spring 构造器：使用默认 HTTP 客户端。
     *
     * @param seenConfig 全局配置
     */
    @Autowired
    public AliyunSmsSender(SeenConfig seenConfig) {
        // 创建带连接超时的 HTTP 客户端，避免短信接口不可用时无限等待
        this(seenConfig, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    }

    /**
     * 单测构造器：允许注入自定义 HTTP 客户端（例如指向本地假短信服务）。
     *
     * @param seenConfig 全局配置
     * @param httpClient HTTP 客户端
     */
    AliyunSmsSender(SeenConfig seenConfig, HttpClient httpClient) {
        this.seenConfig = seenConfig;
        this.httpClient = httpClient;
    }

    @Override
    public void sendCode(String phone, int code) {
        SeenSmsConfig config = seenConfig.getSmsConfig();
        // 先校验必需配置，缺失时给出明确配置项名称，避免运行时才报错
        validateConfig(config);
        // 组装业务参数与公共参数（不含签名），后续按参数名排序参与签名
        Map<String, String> params = buildParams(config, phone, code);
        // 计算阿里云 RPC 签名并放入请求参数
        params.put("Signature", sign(params, config.getAccessKeySecret()));
        // 按 key 排序编码为 application/x-www-form-urlencoded 表单体
        String formBody = params.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> percentEncode(entry.getKey()) + "=" + percentEncode(entry.getValue()))
                .collect(Collectors.joining("&"));
        // 构造 POST 请求，设置超时避免短信服务卡住登录流程
        HttpRequest request = HttpRequest.newBuilder(URI.create(config.getEndpoint()))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(formBody, StandardCharsets.UTF_8))
                .build();
        // 发送请求并解析响应，网络异常统一包装为短信发送异常
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            // 恢复线程中断标记后抛出，避免吞掉中断信号
            Thread.currentThread().interrupt();
            throw new IllegalStateException("调用阿里云短信接口被中断", e);
        } catch (Exception e) {
            throw new IllegalStateException("调用阿里云短信接口失败", e);
        }
        // 非 200 状态码直接失败
        if (response.statusCode() != 200) {
            throw new IllegalStateException("阿里云短信接口 HTTP 状态异常：" + response.statusCode());
        }
        // 解析响应 JSON，仅 Code=OK 视为发送成功
        JsonNode body;
        try {
            body = objectMapper.readTree(response.body() == null ? "" : response.body());
        } catch (Exception e) {
            throw new IllegalStateException("解析阿里云短信响应失败", e);
        }
        String resultCode = body.path("Code").asText();
        if (!"OK".equals(resultCode)) {
            throw new IllegalStateException("阿里云短信发送失败：" + resultCode + " " + body.path("Message").asText());
        }
    }

    /**
     * 校验阿里云短信必需配置，避免密钥或模板缺失时发出无效请求。
     *
     * @param config 短信配置
     */
    private void validateConfig(SeenSmsConfig config) {
        if (isBlank(config.getAccessKeyId()) || isBlank(config.getAccessKeySecret())
                || isBlank(config.getSignName()) || isBlank(config.getTemplateCode())
                || isBlank(config.getEndpoint())) {
            throw new IllegalStateException("阿里云短信配置不完整，请检查 accessKeyId / accessKeySecret / signName / templateCode / endpoint");
        }
    }

    /**
     * 组装 SendSms 请求参数（未签名）。
     *
     * @param config 短信配置
     * @param phone  手机号
     * @param code   验证码
     * @return 参数表
     */
    private Map<String, String> buildParams(SeenSmsConfig config, String phone, int code) {
        // 使用 TreeMap 自动按参数名排序，满足阿里云签名排序要求
        Map<String, String> params = new TreeMap<>();
        params.put("Action", "SendSms");
        params.put("Version", API_VERSION);
        params.put("Format", "JSON");
        params.put("RegionId", config.getRegionId());
        params.put("AccessKeyId", config.getAccessKeyId());
        params.put("SignatureMethod", "HMAC-SHA1");
        params.put("SignatureVersion", "1.0");
        params.put("SignatureNonce", UUID.randomUUID().toString());
        // 时间必须为 UTC，避免不同服务器时区导致签名过期
        params.put("Timestamp", ZonedDateTime.now(ZoneOffset.UTC).format(UTC_TIMESTAMP_FORMATTER));
        params.put("PhoneNumbers", phone);
        params.put("SignName", config.getSignName());
        params.put("TemplateCode", config.getTemplateCode());
        // 模板变量 {"code":"123456"}，按 JSON 格式传递
        params.put("TemplateParam", buildTemplateParam(code));
        return params;
    }

    /**
     * 构造模板变量 JSON。
     *
     * @param code 验证码
     * @return JSON 字符串
     */
    private String buildTemplateParam(int code) {
        try {
            // 模板变量名为 code，值统一为字符串
            Map<String, String> variables = new LinkedHashMap<>();
            variables.put("code", String.valueOf(code));
            return objectMapper.writeValueAsString(variables);
        } catch (Exception e) {
            throw new IllegalStateException("构造短信模板参数失败", e);
        }
    }

    /**
     * 计算阿里云 RPC 签名：Base64(HMAC-SHA1(AccessKeySecret + "&", StringToSign))。
     *
     * @param params 全部请求参数（不含 Signature）
     * @param secret AccessKey Secret
     * @return 签名
     */
    String sign(Map<String, String> params, String secret) {
        // 规范化查询串：参数名升序、key 与 value 均按 RFC3986 编码
        String canonicalizedQuery = params.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> percentEncode(entry.getKey()) + "=" + percentEncode(entry.getValue()))
                .collect(Collectors.joining("&"));
        // StringToSign = POST&%2F&percentEncode(CanonicalizedQueryString)
        String stringToSign = "POST&" + percentEncode("/") + "&" + percentEncode(canonicalizedQuery);
        try {
            // 使用 HMAC-SHA1，密钥为 AccessKeySecret 后追加 &
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec((secret + "&").getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("计算阿里云短信签名失败", e);
        }
    }

    /**
     * RFC3986 百分号编码：URLEncoder 编码后将空格、星号、波浪号替换为阿里云要求形式。
     *
     * @param value 原始值
     * @return 编码后的值
     */
    static String percentEncode(String value) {
        // null 按空串处理
        String text = value == null ? "" : value;
        return URLEncoder.encode(text, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }

    /**
     * 判断字符串是否为空白。
     *
     * @param value 字符串
     * @return 是否为空白
     */
    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
