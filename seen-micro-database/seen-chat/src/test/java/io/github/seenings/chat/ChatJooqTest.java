package io.github.seenings.chat;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.article.enumeration.ContentType;
import io.github.seenings.chat.model.ChatContentAndTime;
import io.github.seenings.chat.model.ChatMessage;
import io.github.seenings.chat.service.impl.ChatHistoryPOServiceImpl;
import io.github.seenings.chat.service.impl.ChatUserPOServiceImpl;
import io.github.seenings.common.model.ResultPage;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 seen-chat 聊天记录/好友持久化层切换到 jOOQ 后逻辑一致。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class ChatJooqTest {
    private Connection connection;
    private DSLContext dsl;
    private ChatHistoryPOServiceImpl historyService;
    private ChatUserPOServiceImpl chatUserService;

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:chatdb;DB_CLOSE_DELAY=-1", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table chat_history (id int auto_increment primary key, from_user_id bigint, to_user_id bigint, content_type_id int, content_id int, sent boolean, send_time timestamp, update_time timestamp)");
        dsl.execute("create table chat_user (id int auto_increment primary key, user_id bigint, friend_user_id bigint, update_time timestamp)");

        historyService = new ChatHistoryPOServiceImpl(dsl);
        chatUserService = new ChatUserPOServiceImpl(dsl);
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void testHistoryAddOverloadsAndQueries() {
        LocalDateTime t = LocalDateTime.now().withNano(0);
        Integer id = historyService.add(ContentType.TEXT, 999, 1L, 2L, true, t);
        assertTrue(id > 0);

        assertEquals(historyService.idToFromUserId(Set.of(id)).get(id), Long.valueOf(1L));
        assertEquals(historyService.idToToUserId(Set.of(id)).get(id), Long.valueOf(2L));
        assertEquals(historyService.idToSendTime(Set.of(id)).get(id), t);
        assertTrue(historyService.idToIsSent(Set.of(id)).get(id));

        Map<Integer, ChatContentAndTime> content = historyService.idToChatContentAndTime(Set.of(id));
        assertEquals(content.get(id).contentType(), ContentType.TEXT);
        assertEquals(content.get(id).contentId(), Integer.valueOf(999));

        assertTrue(historyService.fromUserIdToId(1L, 2L, 1, 10).contains(id));
    }

    @Test
    public void testHistoryAddMessageAndSetSent() {
        LocalDateTime t = LocalDateTime.now().withNano(0);
        ChatMessage msg = new ChatMessage(null, ContentType.IMAGE.getIndex(), 888, 3L, 4L, false, t);
        assertTrue(historyService.add(msg, t, false));
        Integer id = historyService.fromUserIdToId(3L, 4L, 1, 10).get(0);
        assertFalse(historyService.idToIsSent(Set.of(id)).get(id));
        assertTrue(historyService.setSent(id));
        assertTrue(historyService.idToIsSent(Set.of(id)).get(id));
    }

    @Test
    public void testChatUserSetAndPage() {
        assertTrue(chatUserService.set(20L, 10L));
        // 重复设置返回 false
        assertFalse(chatUserService.set(20L, 10L));

        Map<Long, Boolean> friends = chatUserService.friendUserIdIsFriend(Set.of(20L, 21L), 10L);
        assertTrue(friends.get(20L));
        assertFalse(friends.get(21L));

        ResultPage<io.github.seenings.chat.model.ChatUser> page = chatUserService.page(10L, 1, 10);
        assertEquals(page.getTotal(), Integer.valueOf(1));
        assertEquals(page.getPageList().get(0).friendUserId(), Long.valueOf(20L));
    }

    /**
     * 回归：聊天分页在 current=0 或负数时不得生成负数 OFFSET。
     * <p>使用独立的 30/31 用户域，避免污染其它用例对 page(10L) 的 total 断言。</p>
     */
    @Test
    public void testPaginationWithIllegalCurrentPage() {
        chatUserService.set(31L, 30L);
        int firstSize = chatUserService.page(30L, 1, 10).getPageList().size();
        assertTrue(firstSize >= 1);
        assertEquals(chatUserService.page(30L, 0, 10).getPageList().size(), firstSize);
        assertEquals(chatUserService.page(30L, -2, 10).getPageList().size(), firstSize);

        LocalDateTime t = LocalDateTime.now().withNano(0);
        historyService.add(ContentType.TEXT, 777, 50L, 60L, true, t);
        assertFalse(historyService.fromUserIdToId(50L, 60L, 0, 10).isEmpty());
        assertFalse(historyService.fromUserIdToId(50L, 60L, -1, 10).isEmpty());
    }

    @Test
    public void testEmptyInputs() {
        assertTrue(historyService.idToFromUserId(Set.of()).isEmpty());
        assertTrue(chatUserService.friendUserIdIsFriend(Set.of(), 10L).isEmpty());
    }

    /**
     * 回归：MySQL 方言下 chat_history 自增主键必须能返回。
     * <p>返回 null 会让发消息链路把 null 传给 contentId，触发
     * "Missing request parameter value 'contentId'"。</p>
     */
    @Test
    public void testAddReturnsIdUnderMySqlDialect() throws Exception {
        try (Connection mysqlConn = DriverManager.getConnection(
                "jdbc:h2:mem:chat_mysql;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=VALUE,KEY", "sa", "")) {
            DSLContext mysqlDsl = DSL.using(mysqlConn, SQLDialect.MYSQL);
            mysqlDsl.execute("create table chat_history (id int auto_increment primary key, from_user_id bigint, "
                    + "to_user_id bigint, content_type_id int, content_id int, sent boolean, send_time timestamp, "
                    + "update_time timestamp)");
            ChatHistoryPOServiceImpl svc = new ChatHistoryPOServiceImpl(mysqlDsl);

            Integer id = svc.add(ContentType.TEXT, 123, 1L, 2L, false, LocalDateTime.now().withNano(0));
            assertNotNull(id, "MySQL 方言下 chat_history 自增主键不能为 null");
            assertEquals(id.intValue(), 1);
        }
    }
}
