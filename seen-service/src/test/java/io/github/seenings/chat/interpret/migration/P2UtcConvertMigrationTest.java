package io.github.seenings.chat.interpret.migration;

import org.junit.jupiter.api.TestInstance;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * P2 旧数据换算迁移脚本校验：确认 V2 脚本覆盖全部业务时间列、不触碰 Flyway 自身历史表，且语句形式统一可幂等执行。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class P2UtcConvertMigrationTest {

    private static final String SCRIPT = "db/migration-p2/V2__p2_utc_legacy_data_convert.sql";

    /**
     * 读取 classpath 下的 V2 迁移脚本文本。
     *
     * @return 脚本内容
     * @throws IOException 脚本不存在或读取失败
     */
    private String readScript() throws IOException {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(SCRIPT)) {
            Assertions.assertNotNull(in, "P2 换算脚本必须存在：" + SCRIPT);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * 脚本中每一条有效语句都应是针对业务时间列的 DATE_SUB 8 小时换算，且带非空保护。
     *
     * @throws IOException 读取脚本失败
     */
    @Test
    public void allStatementsShouldSubtractEightHours() throws IOException {
        // 逐行过滤注释与空行，得到真正执行的 SQL 语句
        List<String> lines = readScript().lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("--"))
                .toList();
        // 线上库排查得到 71 个业务 datetime 列，每条语句对应一列
        Assertions.assertEquals(lines.size(), 71, "应与线上库业务时间列数一致");
        lines.forEach(line -> {
            Assertions.assertTrue(line.startsWith("UPDATE `"), "必须是 UPDATE 语句：" + line);
            Assertions.assertTrue(line.contains("DATE_SUB(") && line.contains("INTERVAL 8 HOUR"), "必须统一减 8 小时：" + line);
            Assertions.assertTrue(line.contains("IS NOT NULL"), "必须保护 NULL 值：" + line);
            Assertions.assertFalse(line.contains("flyway_schema_history"), "禁止修改 Flyway 历史表：" + line);
            Assertions.assertFalse(line.contains("seen.`"), "禁止硬编码 schema 前缀以兼容 H2 单测：" + line);
        });
    }
}
