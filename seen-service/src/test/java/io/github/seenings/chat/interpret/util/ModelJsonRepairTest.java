package io.github.seenings.chat.interpret.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 小模型 JSON 容错清洗单元测试：覆盖生产日志中出现的典型畸形输出。
 *
 * @author 池老师
 */
public class ModelJsonRepairTest {

    /**
     * JSON 工具。
     */
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    public void parseLenientShouldKeepValidFencedJson() {
        // 合法 JSON 带围栏时应正常解析，不改变字段值
        String reply = "```json\n{\"overall\":\"整体解读\",\"items\":[]}\n```";
        JsonNode root = ModelJsonRepair.parseLenient(reply, objectMapper);
        Assertions.assertNotNull(root);
        Assertions.assertEquals(root.path("overall").asText(), "整体解读");
    }

    @Test
    public void parseLenientShouldRepairMissingCommaBetweenFields() {
        // 生产样本：overall 字符串结束后直接换行接 "items":，缺少逗号
        String reply = "{\"overall\": \"两人围绕去重验证展开对话。\"\n\"items\":[{\"speaker\":\"对方\",\"dialogue\":\"hi\","
                + "\"quote\":\"有朋自远方来\",\"source\":\"《论语·学而》第一则\",\"translation\":\"朋友来访\","
                + "\"interpretation\":\"试探\"}]}";
        JsonNode root = ModelJsonRepair.parseLenient(reply, objectMapper);
        Assertions.assertNotNull(root);
        Assertions.assertEquals(root.path("overall").asText(), "两人围绕去重验证展开对话。");
        Assertions.assertEquals(root.path("items").path(0).path("source").asText(), "《论语·学而》第一则");
    }

    @Test
    public void parseLenientShouldRepairUnquotedSourceValue() {
        // 生产样本：source 的裸值未加双引号
        String reply = "{\"overall\":\"整体解读\",\"items\":[{\"speaker\":\"我\",\"dialogue\":\"回归测试消息0\","
                + "\"quote\":\"归途已至\",\"source\": 《论语·泰伯》第三则,"
                + "\"translation\":\"返回路线已到\",\"interpretation\":\"试探\"}]}";
        JsonNode root = ModelJsonRepair.parseLenient(reply, objectMapper);
        Assertions.assertNotNull(root);
        Assertions.assertEquals(root.path("items").path(0).path("source").asText(), "《论语·泰伯》第三则");
    }

    @Test
    public void parseLenientShouldRepairInvalidEscape() {
        // 生产样本：字符串中出现非法转义 \'
        String reply = "{\"overall\":\"整体解读\",\"items\":[{\"speaker\":\"我\",\"dialogue\":\"在吗\","
                + "\"quote\":\"言念君子\",\"source\": \"《诗经·秦风·小戎》\\',"
                + "\"translation\":\"想念君子\",\"interpretation\":\"试探\"}]}";
        JsonNode root = ModelJsonRepair.parseLenient(reply, objectMapper);
        Assertions.assertNotNull(root);
        Assertions.assertTrue(root.path("items").path(0).path("source").asText().contains("《诗经"));
    }

    @Test
    public void parseLenientShouldDropTrailingExtraBrace() {
        // 生产样本：对象正常结束后又多出一个 }
        String reply = "{\"overall\":\"整体解读\",\"items\":[]}\n}";
        JsonNode root = ModelJsonRepair.parseLenient(reply, objectMapper);
        Assertions.assertNotNull(root);
        Assertions.assertEquals(root.path("overall").asText(), "整体解读");
    }

    @Test
    public void parseLenientShouldCompleteTruncatedJson() {
        // 生产样本：max_tokens 用尽导致 JSON 在 interpretation 中途截断
        String reply = "{\n\"overall\": \"双方都在试探\",\n\"items\": [{\"speaker\": \"我\", \"dialogue\": \"在吗\", "
                + "\"quote\": \"言念君子，温其如玉。\", \"source\": \"《诗经·秦风·小戎》第一章\", "
                + "\"translation\": \"想念君子温和如玉。\", \"interpretation\": \"表面问候，实为试探";
        JsonNode root = ModelJsonRepair.parseLenient(reply, objectMapper);
        Assertions.assertNotNull(root);
        Assertions.assertEquals(root.path("overall").asText(), "双方都在试探");
        Assertions.assertEquals(root.path("items").path(0).path("quote").asText(), "言念君子，温其如玉。");
        Assertions.assertTrue(root.path("items").path(0).path("interpretation").asText().contains("表面问候"));
    }

    @Test
    public void parseLenientShouldRepairSingleQuotedValue() {
        // 模型用单引号包裹 source 值
        String reply = "{\"overall\":\"整体解读\",\"items\":[{\"speaker\":\"我\",\"dialogue\":\"在吗\","
                + "\"quote\":\"有朋自远方来\",\"source\": '《论语·学而》第一则',"
                + "\"translation\":\"朋友来访\",\"interpretation\":\"试探\"}]}";
        JsonNode root = ModelJsonRepair.parseLenient(reply, objectMapper);
        Assertions.assertNotNull(root);
        Assertions.assertEquals(root.path("items").path(0).path("source").asText(), "《论语·学而》第一则");
    }

    @Test
    public void parseLenientShouldReturnNullForIrreparableText() {
        // 完全非 JSON 的说明文字无法修复
        Assertions.assertNull(ModelJsonRepair.parseLenient("这不是 JSON", objectMapper));
        Assertions.assertNull(ModelJsonRepair.parseLenient("", objectMapper));
    }
}
