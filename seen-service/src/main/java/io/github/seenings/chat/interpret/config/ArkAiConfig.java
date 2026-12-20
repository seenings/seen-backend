package io.github.seenings.chat.interpret.config;

import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.seenings.chat.interpret.client.ArkAiClient;

/**
 * 火山方舟客户端装配。
 * 注意：不能复用容器中带负载均衡的 RestClient.Builder（那是给微服务名调用的），
 * 这里对接的是外部 HTTPS 地址，需要独立创建 RestClient 并设置超时。
 *
 * @author 池老师
 */
@Configuration
@EnableConfigurationProperties(ArkAiProperties.class)
public class ArkAiConfig {

    /**
     * 连接超时时间：大模型接口建连应较快。
     */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

    /**
     * 读取超时时间：推理模型响应可能较慢，给足 120 秒。
     */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(120);

    /**
     * 创建火山方舟客户端。
     * 注意：Spring Boot 4 自动配置的是 Jackson 3 的 ObjectMapper，这里客户端使用项目内 Jackson 2 的
     * ObjectMapper，因此自行创建实例，不注入容器中的 ObjectMapper，避免类型不匹配。
     *
     * @param properties 火山方舟配置
     * @return 火山方舟客户端
     */
    @Bean
    public ArkAiClient arkAiClient(ArkAiProperties properties) {
        // 独立请求工厂，设置建连与读取超时，避免外部接口卡死工作线程
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        // 独立构造 RestClient，不带负载均衡拦截器
        RestClient restClient = RestClient.builder().requestFactory(requestFactory).build();
        // JSON 工具自行创建，仅用于请求体序列化与模型回复解析
        return new ArkAiClient(restClient, properties, new ObjectMapper());
    }
}
