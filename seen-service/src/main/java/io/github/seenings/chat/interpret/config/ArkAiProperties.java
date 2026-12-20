package io.github.seenings.chat.interpret.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 火山方舟大模型配置。
 * 密钥等取值来自环境变量 ARK_AI_*，在 application.yml 中完成映射，不写入代码仓库。
 *
 * @author 池老师
 */
@Data
@ConfigurationProperties(prefix = "seen.ark-ai")
public class ArkAiProperties {

    /**
     * 接口密钥（对应环境变量 ARK_AI_API_KEY）。
     */
    private String apiKey = "";

    /**
     * OpenAI 兼容接口基础地址（对应环境变量 ARK_AI_BASE_URL）。
     */
    private String baseUrl = "https://ark.cn-beijing.volces.com/api/v3";

    /**
     * 模型名称（对应环境变量 ARK_AI_MODEL）。
     */
    private String model = "deepseek-v4-pro-ga-260813";

    /**
     * 模型展示名称（对应环境变量 ARK_AI_NAME）。
     */
    private String name = "火山方舟 · DeepSeek-V4-Pro";
}
