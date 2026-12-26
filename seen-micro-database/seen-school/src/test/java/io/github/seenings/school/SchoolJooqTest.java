package io.github.seenings.school;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.school.enumeration.Education;
import io.github.seenings.school.service.impl.EducationalPOServiceImpl;
import io.github.seenings.school.service.impl.SchoolGraduatePOServiceImpl;
import io.github.seenings.school.service.impl.StudentInfoPOServiceImpl;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 seen-school 持久化层切换到 jOOQ 后逻辑一致。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class SchoolJooqTest {
    private Connection connection;
    private DSLContext dsl;
    private EducationalPOServiceImpl educationalService;
    private SchoolGraduatePOServiceImpl graduateService;
    private StudentInfoPOServiceImpl studentInfoService;

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:schooldb;DB_CLOSE_DELAY=-1", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table educational (id int auto_increment primary key, user_id bigint, educational int, update_time timestamp)");
        dsl.execute("create table school_graduate (id int auto_increment primary key, user_id bigint, graduated int, update_time timestamp)");
        dsl.execute("create table student_info (id int auto_increment primary key, user_id bigint, school_id varchar(64), create_time timestamp, update_time timestamp, update_user bigint)");

        educationalService = new EducationalPOServiceImpl(dsl);
        graduateService = new SchoolGraduatePOServiceImpl(dsl);
        studentInfoService = new StudentInfoPOServiceImpl(dsl);
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void testEducationalSetAndQuery() {
        assertTrue(educationalService.set(1L, Education.BACHELOR));
        assertEquals(educationalService.userIdToEducational(Set.of(1L)).get(1L), Integer.valueOf(Education.BACHELOR.getIndex()));
        assertTrue(educationalService.set(1L, Education.MASTER));
        assertEquals(educationalService.userIdToEducational(Set.of(1L)).get(1L), Integer.valueOf(Education.MASTER.getIndex()));
    }

    @Test
    public void testGraduateSetAndQuery() {
        assertTrue(graduateService.set(2L, 2024));
        assertEquals(graduateService.userIdToGraduated(Set.of(2L)).get(2L), Integer.valueOf(2024));
        assertTrue(graduateService.set(2L, 2025));
        assertEquals(graduateService.userIdToGraduated(Set.of(2L)).get(2L), Integer.valueOf(2025));
    }

    @Test
    public void testStudentInfoSetAndQuery() {
        assertTrue(studentInfoService.set(3L, "SCHOOL-A"));
        assertEquals(studentInfoService.userIdToSchoolId(Set.of(3L)).get(3L), "SCHOOL-A");
        assertTrue(studentInfoService.set(3L, "SCHOOL-B"));
        assertEquals(studentInfoService.userIdToSchoolId(Set.of(3L)).get(3L), "SCHOOL-B");
    }
}
