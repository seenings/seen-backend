package io.github.seenings.chat.interpret.migration;

import org.junit.jupiter.api.TestInstance;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Flyway 迁移脚本校验：在 H2（MySQL 兼容模式）执行 db/migration，确认协议同意时态表结构完整且迁移记录成功。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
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
        // V3 需在已有 user 表上新增 time_zone 列：先按线上表结构创建最小 user 表
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("create table `user` (id bigint auto_increment primary key, phone varchar(20))");
            // V4 需在已有 voice 表上新增 file_id 列
            statement.execute("create table `voice` (id int auto_increment primary key, path varchar(400) not null)");
            // V5 需在已有 sms_code 表上新增 expire_time / used / attempts 列
            statement.execute("create table `sms_code` (id int auto_increment primary key, phone varchar(20) not null, "
                    + "sms_id int not null, sms_code int not null, update_time datetime default CURRENT_TIMESTAMP not null)");
        }
        // 执行 Flyway 迁移
        Flyway flyway = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();
        // 执行迁移并确保无失败
        flyway.migrate();
        // 检查迁移历史中 V7 脚本为当前最新且成功应用
        MigrationInfo current = flyway.info().current();
        // 最新迁移不能为空
        Assertions.assertNotNull(current);
        // 版本号应为 V7
        Assertions.assertEquals(current.getVersion().getVersion(), "7");
        // 脚本名应与迁移文件一致
        Assertions.assertEquals(current.getScript(), "V7__company_name_dictionary.sql");
        // 迁移状态应为成功
        Assertions.assertEquals(current.getState().name(), "SUCCESS");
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
        Assertions.assertTrue(columns.contains("valid_from"));
        // 必须包含时态区间终点字段
        Assertions.assertTrue(columns.contains("valid_to"));
        // 必须包含协议编码字段
        Assertions.assertTrue(columns.contains("agreement_code"));
        // 必须包含协议版本字段
        Assertions.assertTrue(columns.contains("agreement_version"));
        // 必须包含同意标记字段
        Assertions.assertTrue(columns.contains("agreed"));
        // 字段总数应为 9 个
        Assertions.assertEquals(columns.size(), 9);
        // 验证 V3 已为 user 表新增 time_zone 列（全球化用户时区偏好）
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "select lower(column_name) from information_schema.columns "
                             + "where lower(table_name) = 'user' and lower(column_name) = 'time_zone'")) {
            Assertions.assertTrue(rs.next(), "user 表必须包含 time_zone 列");
        }
        // 验证 V4 已为 voice 表新增 file_id 列（语音文件对象存储管理）
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "select lower(column_name) from information_schema.columns "
                             + "where lower(table_name) = 'voice' and lower(column_name) = 'file_id'")) {
            Assertions.assertTrue(rs.next(), "voice 表必须包含 file_id 列");
        }
        // 验证 V5 已为 sms_code 表新增过期时间、已使用与失败次数列（短信验证码登录增强）
        Set<String> smsColumns = new HashSet<>();
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "select lower(column_name) from information_schema.columns "
                             + "where lower(table_name) = 'sms_code'")) {
            // 逐行收集 sms_code 字段名
            while (rs.next()) {
                smsColumns.add(rs.getString(1));
            }
        }
        // 必须包含过期时间列
        Assertions.assertTrue(smsColumns.contains("expire_time"));
        // 必须包含已使用标记列
        Assertions.assertTrue(smsColumns.contains("used"));
        // 必须包含校验失败次数列
        Assertions.assertTrue(smsColumns.contains("attempts"));
        // 验证 V6 已为 user 表新增 email 列（邮箱验证码注册/登录账号）
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "select lower(column_name) from information_schema.columns "
                             + "where lower(table_name) = 'user' and lower(column_name) = 'email'")) {
            Assertions.assertTrue(rs.next(), "user 表必须包含 email 列");
        }
        // 验证 V6 已创建 email_code 表并包含过期时间、已使用与失败次数列
        Set<String> emailColumns = new HashSet<>();
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "select lower(column_name) from information_schema.columns "
                             + "where lower(table_name) = 'email_code'")) {
            // 逐行收集 email_code 字段名
            while (rs.next()) {
                emailColumns.add(rs.getString(1));
            }
        }
        // 必须包含邮箱与验证码ID、验证码列
        Assertions.assertTrue(emailColumns.contains("email"));
        Assertions.assertTrue(emailColumns.contains("code_id"));
        Assertions.assertTrue(emailColumns.contains("code"));
        // 必须包含过期时间列
        Assertions.assertTrue(emailColumns.contains("expire_time"));
        // 必须包含已使用标记列
        Assertions.assertTrue(emailColumns.contains("used"));
        // 必须包含校验失败次数列
        Assertions.assertTrue(emailColumns.contains("attempts"));
        // 验证 V7 已创建 company_name 表并包含名称、来源、分数与更新时间列（公司名称词库）
        Set<String> companyColumns = new HashSet<>();
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "select lower(column_name) from information_schema.columns "
                             + "where lower(table_name) = 'company_name'")) {
            // 逐行收集 company_name 字段名
            while (rs.next()) {
                companyColumns.add(rs.getString(1));
            }
        }
        // 必须包含公司名称列
        Assertions.assertTrue(companyColumns.contains("company_name"));
        // 必须包含来源列
        Assertions.assertTrue(companyColumns.contains("source"));
        // 必须包含权重分数列
        Assertions.assertTrue(companyColumns.contains("score"));
        // 必须包含更新时间列
        Assertions.assertTrue(companyColumns.contains("update_time"));
    }

    /**
     * 迁移应可重复执行（幂等）：再次 migrate 不产生额外版本。
     */
    @Test
    public void migrationShouldBeIdempotent() throws Exception {
        // H2 内存库地址：独立库名
        String url = "jdbc:h2:mem:flywayagreementdb2;DB_CLOSE_DELAY=-1;MODE=MySQL";
        // V3 需在已有 user 表上新增 time_zone 列
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("create table `user` (id bigint auto_increment primary key, phone varchar(20))");
            // V4 需在已有 voice 表上新增 file_id 列
            statement.execute("create table `voice` (id int auto_increment primary key, path varchar(400) not null)");
            // V5 需在已有 sms_code 表上新增 expire_time / used / attempts 列
            statement.execute("create table `sms_code` (id int auto_increment primary key, phone varchar(20) not null, "
                    + "sms_id int not null, sms_code int not null, update_time datetime default CURRENT_TIMESTAMP not null)");
        }
        // 第一次执行迁移
        Flyway flyway = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();
        // 执行迁移
        flyway.migrate();
        // 第二次执行迁移，返回已应用脚本数为 0
        Assertions.assertEquals(flyway.migrate().migrationsExecuted, 0);
    }
}
