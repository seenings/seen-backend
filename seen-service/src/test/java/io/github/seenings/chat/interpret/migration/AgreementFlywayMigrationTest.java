package io.github.seenings.chat.interpret.migration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.testng.Assert;
import org.testng.annotations.Test;

/**
 * Flyway 迁移脚本校验：在 H2（MySQL 兼容模式）执行 db/migration，确认协议同意时态表结构完整且迁移记录成功。
 *
 * @author 池老师
 */
public class AgreementFlywayMigrationTest {

    /**
     * 迁移脚本应成功执行，并生成完整的 user_agreement_consent 表结构。
     *
     * @throws Exception 查询元数据失败
     */
    @Test
    public void migrationShouldCreateAgreementConsentTable() throws Exception {
        // H2 内存库地址：独立库名避免与其他测试相互影响，使用 MySQL 兼容模式
        String url = "jdbc:h2:mem:flywayagreementdb;DB_CLOSE_DELAY=-1;MODE=MySQL";
        // 执行 Flyway 迁移
        Flyway flyway = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .load();
        // 执行迁移并确保无失败
        flyway.migrate();
        // 检查迁移历史中 V1 脚本为当前最新且成功应用
        MigrationInfo current = flyway.info().current();
        // 最新迁移不能为空
        Assert.assertNotNull(current);
        // 版本号应为 V1
        Assert.assertEquals(current.getVersion().getVersion(), "1");
        // 脚本名应与迁移文件一致
        Assert.assertEquals(current.getScript(), "V1__create_user_agreement_consent.sql");
        // 迁移状态应为成功
        Assert.assertEquals(current.getState().name(), "SUCCESS");
        // 查询表字段，确认与设计结构一致
        Set<String> columns = new HashSet<>();
        // 打开连接读取 information_schema
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "select lower(column_name) from information_schema.columns "
                             + "where lower(table_name) = 'user_agreement_consent'")) {
            // 逐行收集字段名
            while (rs.next()) {
                // 统一转小写方便比较
                columns.add(rs.getString(1));
            }
        }
        // 必须包含时态区间起点字段
        Assert.assertTrue(columns.contains("valid_from"));
        // 必须包含时态区间终点字段
        Assert.assertTrue(columns.contains("valid_to"));
        // 必须包含协议编码字段
        Assert.assertTrue(columns.contains("agreement_code"));
        // 必须包含协议版本字段
        Assert.assertTrue(columns.contains("agreement_version"));
        // 必须包含同意标记字段
        Assert.assertTrue(columns.contains("agreed"));
        // 字段总数应为 9 个
        Assert.assertEquals(columns.size(), 9);
    }

    /**
     * 迁移应可重复执行（幂等）：再次 migrate 不产生额外版本。
     */
    @Test
    public void migrationShouldBeIdempotent() {
        // H2 内存库地址：独立库名
        String url = "jdbc:h2:mem:flywayagreementdb2;DB_CLOSE_DELAY=-1;MODE=MySQL";
        // 第一次执行迁移
        Flyway flyway = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .load();
        // 执行迁移
        flyway.migrate();
        // 第二次执行迁移，返回已应用脚本数为 0
        Assert.assertEquals(flyway.migrate().migrationsExecuted, 0);
    }
}
