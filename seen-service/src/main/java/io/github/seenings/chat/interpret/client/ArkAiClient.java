package io.github.seenings.chat.interpret.client;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.seenings.chat.interpret.config.ArkAiProperties;

/**
 * 大模型客户端（OpenAI 兼容协议：默认 Ollama，兼容火山方舟）。
 * 只负责一次非流式对话请求：发送 system + user 两条消息，返回模型文本内容。
 *
 * @author 池老师
 */
public class ArkAiClient {

    /**
     * 底层 HTTP 客户端。
     */
    private final RestClient restClient;

    /**
     * 方舟配置（密钥、地址、模型）。
     */
    private final ArkAiProperties properties;

    /**
     * JSON 工具。
     */
    private final ObjectMapper objectMapper;

    /**
     * 构造客户端。
     *
     * @param restClient   底层 HTTP 客户端
     * @param properties   方舟配置
     * @param objectMapper JSON 工具
     */
    public ArkAiClient(RestClient restClient, ArkAiProperties properties, ObjectMapper objectMapper) {
        // 保存依赖，便于测试替换
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /**
     * 发起一次非流式对话。
     *
     * @param systemPrompt 系统提示词
     * @param userPrompt   用户提示词
     * @return 模型输出的文本内容
     */
    public String chat(String systemPrompt, String userPrompt) {
        // 基础地址去掉末尾斜杠后拼接对话补全路径
        String baseUrl = resolveBaseUrl();
        // 本地 Ollama 不校验密钥可留空；远端方舟必须配置密钥，避免带着空凭据请求外部接口
        if (!StringUtils.hasText(properties.getApiKey()) && !isLocalEndpoint(baseUrl)) {
            throw new IllegalStateException("未配置 ARK_AI_API_KEY，无法调用对话解读服务");
        }
        // 模型名同样必须配置
        if (!StringUtils.hasText(properties.getModel())) {
            throw new IllegalStateException("未配置 ARK_AI_MODEL，无法调用对话解读服务");
        }
        // 组装 OpenAI 兼容请求体：默认关闭深度思考以把响应时间压到十几秒内
        Map<String, Object> body = buildBody(systemPrompt, userPrompt, true);
        String responseBody;
        try {
            // 发起请求
            responseBody = postChat(baseUrl, body);
        } catch (RestClientResponseException e) {
            // 兼容不支持关闭思考参数的模型：返回 400 且错误信息与 thinking / reasoning_effort 有关时，去掉该参数重试一次
            String errorBody = e.getResponseBodyAsString();
            if (e.getStatusCode().value() == 400 && (containsIgnoreCase(errorBody, "thinking")
                    || containsIgnoreCase(errorBody, "reasoning_effort"))) {
                responseBody = postChat(baseUrl, buildBody(systemPrompt, userPrompt, false));
            } else {
                // 其他非 2xx：记录状态码与截断后的响应，便于排查但不含密钥
                throw new IllegalStateException("大模型接口调用失败（HTTP " + e.getStatusCode().value() + "）："
                        + abbreviate(e.getResponseBodyAsString(), 200), e);
            }
        } catch (RuntimeException e) {
            // 网络异常、超时等统一转换为可读错误
            throw new IllegalStateException("大模型接口调用异常：" + e.getMessage(), e);
        }
        // 解析 choices[0].message.content
        String content = extractContent(responseBody);
        // 空内容视为失败，交由上层给出提示
        if (!StringUtils.hasText(content)) {
            throw new IllegalStateException("大模型返回内容为空，请稍后重试");
        }
        return content.trim();
    }

    /**
     * 组装对话补全请求体。
     *
     * @param systemPrompt     系统提示词
     * @param userPrompt       用户提示词
     * @param disableThinking  是否关闭深度思考（火山方舟推理模型支持该开关，可显著缩短响应时间）
     * @return 请求体
     */
    Map<String, Object> buildBody(String systemPrompt, String userPrompt, boolean disableThinking) {
        // 使用 LinkedHashMap 保持字段顺序，便于排查请求日志
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel().trim());
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        body.put("temperature", 0.6);
        body.put("stream", false);
        // 限制最大输出 token，解读 JSON 在 2000 token 内足够
        body.put("max_tokens", 2000);
        // 关闭深度思考：实测同一提示词可从约 80 秒缩短到约 12 秒
        if (disableThinking) {
            if (isLocalEndpoint(resolveBaseUrl())) {
                // Ollama 的 OpenAI 兼容端点忽略 thinking 字段，需用 reasoning_effort=none 关闭思考，
                // 否则 qwen3.5 思考过程会耗尽 max_tokens 导致正文内容为空
                body.put("reasoning_effort", "none");
            } else {
                // 火山方舟推理模型使用 thinking.type=disabled 开关
                body.put("thinking", Map.of("type", "disabled"));
            }
        }
        return body;
    }

    /**
     * 解析并规范化大模型基础地址：去掉末尾斜杠，未配置时回退到本机 Ollama 默认地址。
     *
     * @return 基础地址
     */
    private String resolveBaseUrl() {
        return StringUtils.hasText(properties.getBaseUrl())
                ? properties.getBaseUrl().replaceAll("/+$", "")
                : "http://localhost:11434/v1";
    }

    /**
     * 发送对话补全请求，返回原始响应文本。
     *
     * @param baseUrl 基础地址
     * @param body    请求体
     * @return 响应文本
     */
    private String postChat(String baseUrl, Map<String, Object> body) {
        // 自行把请求体序列化为 JSON 字符串，避免依赖容器中不同版本的 Jackson 转换器
        String payload;
        try {
            payload = objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            // 序列化失败属于内部错误
            throw new IllegalStateException("构造大模型请求失败", e);
        }
        // POST {baseUrl}/chat/completions，Bearer 密钥只放在请求头，不进请求体与日志
        RestClient.RequestBodySpec request = restClient.post()
                .uri(baseUrl + "/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON);
        // 本地 Ollama 无密钥时不发送 Authorization 头，避免把空口令或无关密钥带给本机服务
        if (StringUtils.hasText(properties.getApiKey())) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey().trim());
        }
        return request.body(payload).retrieve().body(String.class);
    }

    /**
     * 判断基础地址是否为本机回环地址（本地 Ollama 等无需密钥的 OpenAI 兼容服务）。
     *
     * @param baseUrl 去掉末尾斜杠后的基础地址
     * @return 本机地址返回 true
     */
    static boolean isLocalEndpoint(String baseUrl) {
        // 解析失败按远端处理，仍然要求配置密钥
        try {
            String host = URI.create(baseUrl).getHost();
            // 覆盖 localhost、127.0.0.1、IPv6 回环，以及同 Docker 网络内的 Ollama 服务名（http://ollama:11434/v1）
            return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)
                    || "::1".equals(host) || "[::1]".equals(host) || "ollama".equalsIgnoreCase(host);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 忽略大小写判断文本中是否包含指定片段。
     *
     * @param text   文本
     * @param needle 片段
     * @return 是否包含
     */
    private static boolean containsIgnoreCase(String text, String needle) {
        // 空值直接返回 false
        return text != null && text.toLowerCase().contains(needle.toLowerCase());
    }

    /**
     * 从响应 JSON 中提取首个候选答案的文本内容。
     *
     * @param responseBody 响应 JSON 字符串
     * @return 模型输出文本（可能为空字符串）
     */
    String extractContent(String responseBody) {
        // 响应不是合法 JSON 时给出明确提示
        if (!StringUtils.hasText(responseBody)) {
            throw new IllegalStateException("大模型返回为空");
        }
        try {
            // 读取整棵 JSON 树
            JsonNode root = objectMapper.readTree(responseBody);
            // 依次定位 choices[0].message.content
            JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
            // 非文本节点时按空内容处理
            return contentNode.isTextual() ? contentNode.asText() : "";
        } catch (Exception e) {
            // JSON 解析失败
            throw new IllegalStateException("大模型响应解析失败：" + abbreviate(responseBody, 200), e);
        }
    }

    /**
     * 截断文本，避免超长错误信息刷屏。
     *
     * @param text      原文
     * @param maxLength 最大长度
     * @return 截断后的文本
     */
    private static String abbreviate(String text, int maxLength) {
        // 空值返回空串
        if (text == null) {
            return "";
        }
        // 超过最大长度时截断并加省略号
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...";
    }
}
