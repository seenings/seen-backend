package io.github.seenings.chat.interpret.client;

import org.junit.jupiter.api.TestInstance;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.web.client.RestClient;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import io.github.seenings.chat.interpret.config.ArkAiProperties;

/**
 * 火山方舟客户端单元测试：使用本地 HTTP 服务模拟方舟接口，验证请求组装与响应解析。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class ArkAiClientTest {

    /**
     * 本地模拟服务。
     */
    private HttpServer server;

    /**
     * 模拟服务端口。
     */
    private int port;

    /**
     * JSON 工具。
     */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 捕获到的 Authorization 请求头。
     */
    private final AtomicReference<String> capturedAuth = new AtomicReference<>();

    /**
     * 捕获到的请求体。
     */
    private final AtomicReference<String> capturedBody = new AtomicReference<>();

    /**
     * 捕获到的请求路径。
     */
    private final AtomicReference<String> capturedPath = new AtomicReference<>();

    /**
     * 模拟服务返回的 HTTP 状态码。
     */
    private volatile int responseStatus;

    /**
     * 模拟服务返回的响应体。
     */
    private volatile String responseBody;

    /**
     * 按顺序消费的脚本化响应：每个元素为 [HTTP 状态码, 响应体]，用于模拟多次请求不同响应。
     */
    private final Queue<Object[]> scriptedResponses = new ConcurrentLinkedQueue<>();

    /**
     * 模拟服务收到的请求次数。
     */
    private final AtomicInteger requestCount = new AtomicInteger();

    /**
     * 启动模拟方舟接口。
     *
     * @throws IOException 启动失败
     */
    @BeforeAll
    public void startServer() throws IOException {
        // 绑定随机端口，避免与其他测试冲突
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // 模拟 /api/v3/chat/completions 对话补全接口
        server.createContext("/api/v3/chat/completions", exchange -> {
            // 记录请求次数，便于验证重试行为
            requestCount.incrementAndGet();
            // 记录请求头、路径与请求体，供断言使用
            capturedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedPath.set(exchange.getRequestURI().getPath());
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            // 优先使用脚本化响应，没有则使用默认响应
            Object[] scripted = scriptedResponses.poll();
            int status = scripted == null ? responseStatus : (Integer) scripted[0];
            String body = scripted == null ? responseBody : (String) scripted[1];
            // 写出模拟响应
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream outputStream = exchange.getResponseBody()) {
                outputStream.write(bytes);
            }
        });
        // 启动服务
        server.start();
        // 记录随机端口
        port = server.getAddress().getPort();
    }

    /**
     * 停止模拟服务。
     */
    @AfterAll
    public void stopServer() {
        // 关闭服务释放端口
        if (server != null) {
            server.stop(0);
        }
    }

    /**
     * 每个用例前重置模拟状态。
     */
    @BeforeEach
    public void resetState() {
        // 默认返回成功响应
        responseStatus = 200;
        responseBody = "{\"choices\":[{\"message\":{\"content\":\" 解读结果 \"}}]}";
        // 清空捕获记录与脚本化响应
        capturedAuth.set(null);
        capturedPath.set(null);
        capturedBody.set(null);
        scriptedResponses.clear();
        requestCount.set(0);
    }

    /**
     * 构造测试用配置：地址带末尾斜杠，验证会被正确裁剪。
     *
     * @param apiKey 密钥
     * @return 配置对象
     */
    private ArkAiProperties newProperties(String apiKey) {
        // 准备测试配置
        ArkAiProperties properties = new ArkAiProperties();
        properties.setApiKey(apiKey);
        properties.setBaseUrl("http://127.0.0.1:" + port + "/api/v3/");
        properties.setModel("test-model");
        properties.setName("测试模型");
        return properties;
    }

    @Test
    public void chatShouldSendRequestAndReturnContent() {
        // 使用真实 RestClient 请求本地模拟服务
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties("test-key"), objectMapper);
        // 发起对话
        String content = client.chat("系统提示词", "用户提示词");
        // 返回值应去掉首尾空白
        Assertions.assertEquals(content, "解读结果");
        // 校验鉴权头
        Assertions.assertEquals(capturedAuth.get(), "Bearer test-key");
        // 校验路径（末尾斜杠被裁剪，没有产生双斜杠）
        Assertions.assertEquals(capturedPath.get(), "/api/v3/chat/completions");
        // 校验请求体字段
        JsonNode body = readBody();
        Assertions.assertEquals(body.path("model").asText(), "test-model");
        Assertions.assertFalse(body.path("stream").asBoolean(true));
        Assertions.assertEquals(body.path("messages").size(), 2);
        Assertions.assertEquals(body.path("messages").path(0).path("role").asText(), "system");
        Assertions.assertEquals(body.path("messages").path(0).path("content").asText(), "系统提示词");
        Assertions.assertEquals(body.path("messages").path(1).path("role").asText(), "user");
        Assertions.assertEquals(body.path("messages").path(1).path("content").asText(), "用户提示词");
        // 本地 Ollama 通过 reasoning_effort=none 关闭思考（thinking 字段会被忽略），并限制输出长度
        Assertions.assertEquals(body.path("reasoning_effort").asText(), "none");
        Assertions.assertFalse(body.has("thinking"));
        // 本地端点启用 JSON 模式，并要求足够的输出 token 防止 JSON 截断
        Assertions.assertEquals(body.path("response_format").path("type").asText(), "json_object");
        Assertions.assertEquals(body.path("max_tokens").asInt(), 3200);
    }

    @Test
    public void buildBodyShouldUseArkThinkingForRemoteEndpoint() {
        // 兼容远端火山方舟地址：仍使用 thinking.type=disabled 关闭深度思考
        ArkAiProperties properties = newProperties("test-key");
        properties.setBaseUrl("https://ark.cn-beijing.volces.com/api/v3");
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), properties, objectMapper);
        // 直接检查构造出的请求体
        Assertions.assertEquals(client.buildBody("系统", "用户", true).get("thinking"), java.util.Map.of("type", "disabled"));
        Assertions.assertFalse(client.buildBody("系统", "用户", true).containsKey("reasoning_effort"));
    }

    @Test
    public void ollamaDockerServiceHostShouldBeTreatedAsLocalKeylessEndpoint() {
        // 线上容器通过 shared 网络服务名 ollama 访问 Ollama
        Assertions.assertTrue(ArkAiClient.isLocalEndpoint("http://ollama:11434/v1"));
        // 远端地址仍判定为非本地
        Assertions.assertFalse(ArkAiClient.isLocalEndpoint("https://ark.cn-beijing.volces.com/api/v3"));
        // 构造配置：服务名 + 空密钥，装配请求体时应走 Ollama 的 reasoning_effort=none
        ArkAiProperties properties = new ArkAiProperties();
        properties.setApiKey("");
        properties.setBaseUrl("http://ollama:11434/v1");
        properties.setModel("qwen3.5:0.8b");
        properties.setName("Ollama · qwen3.5:0.8b");
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), properties, objectMapper);
        // 仅校验请求体，不真正发起 DNS 请求
        Assertions.assertEquals(client.buildBody("系统", "用户", true).get("reasoning_effort"), "none");
        Assertions.assertFalse(client.buildBody("系统", "用户", true).containsKey("thinking"));
    }

    @Test
    public void chatShouldRetryWithoutThinkingWhenRejected() {
        // 第一次模拟模型不支持 thinking 参数，第二次返回成功
        scriptedResponses.add(new Object[]{400, "{\"error\":{\"message\":\"unknown field: thinking\"}}"});
        scriptedResponses.add(new Object[]{200, "{\"choices\":[{\"message\":{\"content\":\"重试成功\"}}]}"});
        // 发起请求
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties("test-key"), objectMapper);
        String content = client.chat("系统", "用户");
        // 应自动去掉 thinking 参数重试并成功
        Assertions.assertEquals(content, "重试成功");
        Assertions.assertEquals(requestCount.get(), 2);
        // 第二次请求体不再包含 thinking 字段
        Assertions.assertFalse(readBody().has("thinking"));
    }

    @Test
    public void chatShouldThrowWhenApiKeyMissingForRemoteEndpoint() {
        // 远端地址（火山方舟）密钥为空时不应发起任何外部请求
        ArkAiProperties properties = newProperties("");
        properties.setBaseUrl("https://ark.cn-beijing.volces.com/api/v3");
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), properties, objectMapper);
        // 断言抛出明确异常
        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> client.chat("系统", "用户"));
        Assertions.assertTrue(exception.getMessage().contains("ARK_AI_API_KEY"));
        // 模拟服务未收到任何请求
        Assertions.assertNull(capturedPath.get());
    }

    @Test
    public void chatShouldAllowLocalOllamaWithoutApiKey() {
        // 本地回环地址（Ollama）允许不配置密钥，且不发送 Authorization 头
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties(""), objectMapper);
        String content = client.chat("系统", "用户");
        Assertions.assertEquals(content, "解读结果");
        Assertions.assertNull(capturedAuth.get());
        Assertions.assertEquals(capturedPath.get(), "/api/v3/chat/completions");
    }

    @Test
    public void chatShouldWrapHttpError() {
        // 模拟方舟返回 401
        responseStatus = 401;
        responseBody = "{\"error\":{\"message\":\"invalid api key\"}}";
        // 发起请求
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties("test-key"), objectMapper);
        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> client.chat("系统", "用户"));
        // 错误信息包含状态码且不泄露密钥
        Assertions.assertTrue(exception.getMessage().contains("HTTP 401"));
        Assertions.assertFalse(exception.getMessage().contains("test-key"));
    }

    @Test
    public void chatShouldThrowWhenContentEmpty() {
        // 模拟响应没有 content 字段
        responseBody = "{\"choices\":[{\"message\":{}}]}";
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties("test-key"), objectMapper);
        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> client.chat("系统", "用户"));
        Assertions.assertTrue(exception.getMessage().contains("返回内容为空"));
    }

    @Test
    public void chatShouldThrowWhenResponseInvalidJson() {
        // 模拟响应不是合法 JSON
        responseBody = "not-json";
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties("test-key"), objectMapper);
        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> client.chat("系统", "用户"));
        Assertions.assertTrue(exception.getMessage().contains("解析失败"));
    }

    @Test
    public void chatShouldRetryOnceWhenServerReturns5xx() {
        // 第一次模拟 Ollama 瞬时 503，第二次返回成功
        scriptedResponses.add(new Object[]{503, "{\"error\":\"model loading\"}"});
        scriptedResponses.add(new Object[]{200, "{\"choices\":[{\"message\":{\"content\":\"恢复成功\"}}]}"});
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties(""), objectMapper);
        // 发起请求
        Assertions.assertEquals(client.chat("系统", "用户"), "恢复成功");
        // 共请求两次
        Assertions.assertEquals(requestCount.get(), 2);
    }

    @Test
    public void chatShouldRetryOnceWhenContentEmpty() {
        // 第一次模拟模型偶发返回空正文，第二次返回正常内容
        scriptedResponses.add(new Object[]{200, "{\"choices\":[{\"message\":{\"content\":\"\"}}]}"});
        scriptedResponses.add(new Object[]{200, "{\"choices\":[{\"message\":{\"content\":\"非空解读\"}}]}"});
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties(""), objectMapper);
        // 发起请求
        Assertions.assertEquals(client.chat("系统", "用户"), "非空解读");
        // 共请求两次
        Assertions.assertEquals(requestCount.get(), 2);
    }

    @Test
    public void chatShouldRetryWithoutResponseFormatWhenRejected() {
        // 第一次模拟服务不支持 response_format，第二次返回成功
        scriptedResponses.add(new Object[]{400, "{\"error\":{\"message\":\"unknown field: response_format\"}}"});
        scriptedResponses.add(new Object[]{200, "{\"choices\":[{\"message\":{\"content\":\"兼容成功\"}}]}"});
        ArkAiClient client = new ArkAiClient(RestClient.builder().build(), newProperties(""), objectMapper);
        // 发起请求
        Assertions.assertEquals(client.chat("系统", "用户"), "兼容成功");
        // 第二次请求不再携带 response_format
        Assertions.assertFalse(readBody().has("response_format"));
        Assertions.assertEquals(requestCount.get(), 2);
    }

    /**
     * 读取捕获的请求体并解析成 JSON。
     *
     * @return 请求体 JSON 树
     */
    private JsonNode readBody() {
        try {
            // 解析请求体
            return objectMapper.readTree(capturedBody.get());
        } catch (Exception e) {
            // 解析失败直接让用例失败
            throw new AssertionError("请求体不是合法 JSON：" + capturedBody.get(), e);
        }
    }
}
