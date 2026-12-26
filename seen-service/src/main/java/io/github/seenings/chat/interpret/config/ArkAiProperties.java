package io.github.seenings.chat.interpret.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 大模型配置（OpenAI 兼容端点，默认走本机 Ollama，保留 ARK_AI_* 环境变量名兼容旧部署）。
 * 取值来自环境变量 ARK_AI_*，在 application.yml 中完成映射，不写入代码仓库。
 *
 * @author 池老师
 */
@Data
@ConfigurationProperties(prefix = "seen.ark-ai")
public class ArkAiProperties {

    /**
     * 接口密钥（对应环境变量 ARK_AI_API_KEY_SEENING；Ollama 无需密钥可留空）。
     */
    private String apiKey = "";

    /**
     * OpenAI 兼容接口基础地址（对应环境变量 ARK_AI_BASE_URL）。
     */
    private String baseUrl = "http://localhost:11434/v1";

    /**
     * 模型名称（对应环境变量 ARK_AI_MODEL）。
     */
    private String model = "qwen3.5:0.8b";

    /**
     * 模型展示名称（对应环境变量 ARK_AI_NAME）。
     */
    private String name = "Ollama · qwen3.5:0.8b";
}
