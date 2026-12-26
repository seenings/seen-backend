package io.github.seenings.recommend;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.recommend.service.impl.MiddleUserRecommendPOServiceImpl;
import io.github.seenings.recommend.service.impl.MiddleUserRecommendService;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 seen-middle 推荐持久化层切换到 jOOQ 后逻辑一致。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class MiddleJooqTest {
    private Connection connection;
    private DSLContext dsl;
    private MiddleUserRecommendService service;

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:middledb;DB_CLOSE_DELAY=-1", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table middle_user_recommend (id int auto_increment primary key, user_id bigint, date varchar(32), recommend_user_id bigint)");

        service = new MiddleUserRecommendPOServiceImpl(dsl);
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void testSetAndQueries() {
        int count = service.set(1L, "2024-01-01", List.of(11L, 12L, 13L));
        assertEquals(count, 3);

        Map<Long, List<Long>> map = service.userIdToRecommendUserId(Set.of(1L), "2024-01-01");
        assertEquals(map.get(1L).size(), 3);

        Set<Long> exists = service.haveUserId(1L, Set.of(11L, 99L));
        assertEquals(exists.size(), 1);
        assertTrue(exists.contains(11L));

        // 已存在则不再插入
        assertEquals(service.set(1L, "2024-01-01", List.of(14L)), 0);
        assertTrue(service.userIdToRecommendUserId(null, "2024-01-01").isEmpty());
    }
}
