package io.github.seenings.apply;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.apply.service.impl.UserApplyAgreePOServiceImpl;
import io.github.seenings.apply.service.impl.UserApplyLookPOServiceImpl;
import io.github.seenings.apply.service.impl.UserApplyPOServiceImpl;
import io.github.seenings.apply.service.impl.UserApplyRefusePOServiceImpl;
import io.github.seenings.apply.service.impl.UserApplyTradePOServiceImpl;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 seen-chat 申请相关持久化层切换到 jOOQ 后查询/写入逻辑与迁移前一致。
 * 每个测试方法使用独立的主键范围，避免测试方法间状态依赖。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class ChatApplyJooqTest {
    private Connection connection;
    private DSLContext dsl;
    private UserApplyPOServiceImpl applyService;
    private UserApplyAgreePOServiceImpl agreeService;
    private UserApplyLookPOServiceImpl lookService;
    private UserApplyRefusePOServiceImpl refuseService;
    private UserApplyTradePOServiceImpl tradeService;

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:chatapplydb;DB_CLOSE_DELAY=-1", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table user_apply (id int auto_increment primary key, user_id bigint, text_id int, applied_user_id bigint, apply_time timestamp, create_time timestamp)");
        dsl.execute("create table user_apply_agree (id int auto_increment primary key, apply_id int, agree_time timestamp, create_time timestamp)");
        dsl.execute("create table user_apply_look (id int auto_increment primary key, apply_id int, look_time timestamp, create_time timestamp)");
        dsl.execute("create table user_apply_refuse (id int auto_increment primary key, apply_id int, text_id int, create_time timestamp)");
        dsl.execute("create table user_apply_trade (id int auto_increment primary key, apply_id int, trade_id bigint, create_time timestamp)");

        applyService = new UserApplyPOServiceImpl(dsl);
        agreeService = new UserApplyAgreePOServiceImpl(dsl);
        lookService = new UserApplyLookPOServiceImpl(dsl);
        refuseService = new UserApplyRefusePOServiceImpl(dsl);
        tradeService = new UserApplyTradePOServiceImpl(dsl);

        // 预置查询用数据（apply_time 与 create_time 使用秒级精度，避免 H2 时间戳截断差异）
        String t = "2024-01-01 10:00:00";
        dsl.execute("insert into user_apply (user_id, text_id, applied_user_id, apply_time, create_time) values (100, 10, 200, '" + t + "', '" + t + "')");
        dsl.execute("insert into user_apply (user_id, text_id, applied_user_id, apply_time, create_time) values (101, 11, 200, '" + t + "', '" + t + "')");
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void testUserApplyQueries() {
        assertEquals(applyService.idToTextId(Set.of(1, 2)).get(1), Integer.valueOf(10));
        assertEquals(applyService.idToApplyUserId(Set.of(1)).get(1), Long.valueOf(100L));
        assertEquals(applyService.idToAppliedUserId(Set.of(1)).get(1), Long.valueOf(200L));
        assertNotNull(applyService.idToCreateTime(Set.of(1)).get(1));
        assertNotNull(applyService.idToApplyTime(Set.of(1)).get(1));
        assertEquals(applyService.appliedUserIdToId(Set.of(200L), 100L).get(200L), Integer.valueOf(1));
        assertTrue(applyService.idToTextId(null).isEmpty());
    }

    @Test
    public void testApplyPageQueries() {
        assertTrue(applyService.applyUserIdToApplyIdByPage(100L, 1, 10).size() >= 1);
        assertTrue(applyService.appliedUserIdToApplyIdByPage(200L, 1, 10).size() >= 2);
        assertTrue(applyService.applyUserIdToApplyIdByPage(100L, 1, 1).size() == 1);
    }

    @Test
    public void testApplySetReturnsId() {
        Integer id = applyService.set(300L, 33, 400L);
        assertTrue(id != null && id > 0);
        assertEquals(applyService.idToApplyUserId(Set.of(id)).get(id), Long.valueOf(300L));
    }

    @Test
    public void testAgreeSetAndQuery() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Integer id = agreeService.set(1, now);
        assertTrue(id > 0);
        assertEquals(agreeService.applyIdToAgreeTime(Set.of(1)).get(1), now);
        assertTrue(agreeService.applyIdToAgreeTime(null).isEmpty());
    }

    @Test
    public void testLookSetAndQuery() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Integer id = lookService.set(2, now);
        assertTrue(id > 0);
        assertEquals(lookService.applyIdToLookTime(Set.of(2)).get(2), now);
    }

    @Test
    public void testRefuseAddAndQuery() {
        Integer id = refuseService.add(3, 30);
        assertTrue(id > 0);
        assertNotNull(refuseService.applyIdToRefuseTime(Set.of(3)).get(3));
    }

    @Test
    public void testTradeSetAndQueries() {
        List<Integer> ids = tradeService.set(4, List.of(400L, 401L));
        assertEquals(ids.size(), 2);
        Map<Integer, List<Long>> byApply = tradeService.applyIdToTradeId(Set.of(4));
        assertEquals(byApply.get(4).size(), 2);
        assertEquals(tradeService.tradeIdToApplyId(Set.of(400L)).get(400L), Integer.valueOf(4));
    }
}
