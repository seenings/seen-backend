package io.github.seenings.text;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.tag.service.TagParentService;
import io.github.seenings.text.service.TagService;
import io.github.seenings.text.service.TagUserService;
import io.github.seenings.text.service.TextService;
import io.github.seenings.text.service.impl.TagParentPOServiceImpl;
import io.github.seenings.text.service.impl.TagPOServiceImpl;
import io.github.seenings.text.service.impl.TagUserPOServiceImpl;
import io.github.seenings.text.service.impl.TextPOServiceImpl;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 seen-article 文本/标签持久化层切换到 jOOQ 后逻辑一致。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class ArticleJooqTest {
    private Connection connection;
    private DSLContext dsl;
    private TextService textService;
    private TagService tagService;
    private TagParentService tagParentService;
    private TagUserService tagUserService;

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:articledb;DB_CLOSE_DELAY=-1", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table text (id int auto_increment primary key, text varchar(2000), deleted int default 0, update_time timestamp, update_user int)");
        dsl.execute("create table tag (id int auto_increment primary key, parent_tag_id int, tag_name varchar(100))");
        dsl.execute("create table tag_parent (id int auto_increment primary key, tag_name varchar(100))");
        dsl.execute("create table tag_user (id int auto_increment primary key, user_id bigint, tag_id int)");

        textService = new TextPOServiceImpl(dsl);
        tagService = new TagPOServiceImpl(dsl);
        tagParentService = new TagParentPOServiceImpl(dsl);
        tagUserService = new TagUserPOServiceImpl(dsl);
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void testTextSaveAndQuery() {
        Integer id = textService.saveAndReturnId("hello world");
        assertNotNull(id);
        assertTrue(id > 0);
        assertEquals(textService.textIdToText(Set.of(id)).get(id), "hello world");
        assertTrue(textService.textIdToText(null).isEmpty());
    }

    @Test
    public void testTagSaveAndQueries() {
        Integer id1 = tagService.saveAndReturnId(1, "java");
        Integer id2 = tagService.saveAndReturnId(1, "spring");
        assertNotNull(id1);
        assertEquals(tagService.tagIdToTagName(Set.of(id1, id2)).get(id1), "java");
        assertEquals(tagService.tagIdToTagParentId(Set.of(id1)).get(id1), Integer.valueOf(1));
        assertTrue(tagService.toTagIdToTagName().containsKey(id2));
        assertEquals(tagService.toParentIdToTagId().get(1).size(), 2);
    }

    @Test
    public void testTagParentQuery() {
        dsl.execute("insert into tag_parent (tag_name) values ('技术'),('生活')");
        assertEquals(tagParentService.toParentIdToParentName().size(), 2);
        assertTrue(tagParentService.toParentIdToParentName().containsValue("技术"));
    }

    @Test
    public void testTagUserDeleteAndSave() {
        List<Integer> ids = tagUserService.deleteAndSave(1L, List.of(10, 20));
        assertEquals(ids.size(), 2);
        assertEquals(tagUserService.userIdToTagId(Set.of(1L)).get(1L).size(), 2);
        assertTrue(tagUserService.tagIdToUserId(Set.of(10)).get(10).contains(1L));
        // 再次 deleteAndSave 应替换而非追加
        tagUserService.deleteAndSave(1L, List.of(30));
        assertEquals(tagUserService.userIdToTagId(Set.of(1L)).get(1L), List.of(30));
    }

    /**
     * 回归：MySQL 方言下自增主键必须能返回。
     * <p>MySQL 不支持 INSERT .. RETURNING，jOOQ 依靠 JDBC getGeneratedKeys() 取主键；
     * 若 Meta.ID 未声明 generatedByDefaultAsIdentity()，fetchOptional() 为空并返回 null，
     * 上层把 null 传给 @RequestParam("contentId") 即抛
     * "Missing request parameter value 'contentId'"。</p>
     */
    @Test
    public void testSaveAndReturnIdUnderMySqlDialect() throws Exception {
        try (Connection mysqlConn = DriverManager.getConnection(
                "jdbc:h2:mem:article_mysql;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=TEXT,VALUE,KEY", "sa", "")) {
            DSLContext mysqlDsl = DSL.using(mysqlConn, SQLDialect.MYSQL);
            mysqlDsl.execute("create table text (id int auto_increment primary key, text varchar(2000), deleted int default 0)");
            TextService mysqlTextService = new TextPOServiceImpl(mysqlDsl);

            Integer id = mysqlTextService.saveAndReturnId("mysql-dialect");
            assertNotNull(id, "MySQL 方言下自增主键不能为 null");
            assertEquals(id.intValue(), 1);
            assertEquals(mysqlTextService.textIdToText(Set.of(id)).get(id), "mysql-dialect");
        }
    }
}
