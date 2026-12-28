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
     * 单次解读最多尝试次数：瞬时失败（5xx、网络异常、空内容）自动重试一次。
     */
    static final int MAX_ATTEMPTS = 2;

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
        // 默认关闭深度思考，让小模型把 token 全部用于输出解读 JSON
        boolean disableThinking = true;
        // 本地 Ollama 开启 JSON 模式，从模型层面约束输出合法 JSON
        boolean jsonMode = isLocalEndpoint(baseUrl);
        // 记录最后一次失败原因，重试耗尽后抛出
        IllegalStateException lastFailure = null;
        // 最多尝试两次，吸收大模型偶发空内容、5xx 与网络抖动
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            // 组装 OpenAI 兼容请求体
            Map<String, Object> body = buildBody(systemPrompt, userPrompt, disableThinking, jsonMode);
            try {
                // 发起一次对话补全请求
                String responseBody = postChat(baseUrl, body);
                // 解析 choices[0].message.content
                String content = extractContent(responseBody);
                // 有正文即返回，去掉首尾空白
                if (StringUtils.hasText(content)) {
                    return content.trim();
                }
                // 空内容属于瞬时失败，记录原因后进入下一次尝试
                lastFailure = new IllegalStateException("大模型返回内容为空，请稍后重试");
            } catch (RestClientResponseException e) {
                // 读取错误响应体与状态码
                String errorBody = e.getResponseBodyAsString();
                int status = e.getStatusCode().value();
                // 兼容不支持关闭思考参数的模型：去掉该开关并立即重试
                if (status == 400 && (containsIgnoreCase(errorBody, "thinking")
                        || containsIgnoreCase(errorBody, "reasoning_effort"))) {
                    disableThinking = false;
                    if (attempt < MAX_ATTEMPTS) {
                        // 保留最后一次失败原因，直接进入下一次尝试
                        lastFailure = new IllegalStateException("大模型接口调用失败（HTTP " + status + "）："
                                + abbreviate(errorBody, 200), e);
                        continue;
                    }
                }
                // 兼容不支持 JSON 模式的模型：去掉 response_format 后重试
                if (status == 400 && containsIgnoreCase(errorBody, "response_format")) {
                    jsonMode = false;
                    if (attempt < MAX_ATTEMPTS) {
                        // 保留最后一次失败原因，直接进入下一次尝试
                        lastFailure = new IllegalStateException("大模型接口调用失败（HTTP " + status + "）："
                                + abbreviate(errorBody, 200), e);
                        continue;
                    }
                }
                // 服务端 5xx 属于瞬时故障，允许重试一次
                IllegalStateException wrapped = new IllegalStateException("大模型接口调用失败（HTTP " + status + "）："
                        + abbreviate(errorBody, 200), e);
                if (status >= 500 && attempt < MAX_ATTEMPTS) {
                    // 记录服务端错误，等待下一次尝试
                    lastFailure = wrapped;
                    continue;
                }
                // 其余 4xx（如鉴权失败）无需重试，直接抛出
                throw wrapped;
            } catch (IllegalStateException e) {
                // 响应解析失败、密钥缺失等确定性错误无需重试
                throw e;
            } catch (RuntimeException e) {
                // 网络异常、超时等统一转换为可读错误并重试一次
                IllegalStateException wrapped = new IllegalStateException("大模型接口调用异常：" + e.getMessage(), e);
                if (attempt < MAX_ATTEMPTS) {
                    // 记录网络异常，等待下一次尝试
                    lastFailure = wrapped;
                    continue;
                }
                // 重试耗尽，抛出最后一次网络异常
                throw wrapped;
            }
        }
        // 重试耗尽仍无有效内容，抛出最后一次失败原因
        throw lastFailure != null ? lastFailure : new IllegalStateException("大模型返回内容为空，请稍后重试");
    }

    /**
     * 组装对话补全请求体（默认不启用 JSON 模式，供兼容测试使用）。
     *
     * @param systemPrompt    系统提示词
     * @param userPrompt      用户提示词
     * @param disableThinking 是否关闭深度思考
     * @return 请求体
     */
    Map<String, Object> buildBody(String systemPrompt, String userPrompt, boolean disableThinking) {
        // 委托给完整方法，默认不强制 JSON 模式
        return buildBody(systemPrompt, userPrompt, disableThinking, false);
    }

    /**
     * 组装对话补全请求体。
     *
     * @param systemPrompt     系统提示词
     * @param userPrompt       用户提示词
     * @param disableThinking  是否关闭深度思考（火山方舟推理模型支持该开关，可显著缩短响应时间）
     * @param jsonMode         是否启用 JSON 模式（Ollama 支持，强制输出合法 JSON）
     * @return 请求体
     */
    Map<String, Object> buildBody(String systemPrompt, String userPrompt, boolean disableThinking, boolean jsonMode) {
        // 使用 LinkedHashMap 保持字段顺序，便于排查请求日志
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel().trim());
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        body.put("temperature", 0.6);
        body.put("stream", false);
        // 放宽输出上限到 3200 token，避免小模型长篇解读被截断导致 JSON 不完整
        body.put("max_tokens", 3200);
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
        // 仅本地 Ollama 开启 JSON 模式，降低小模型输出畸形 JSON 的概率
        if (jsonMode && isLocalEndpoint(resolveBaseUrl())) {
            body.put("response_format", Map.of("type", "json_object"));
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
