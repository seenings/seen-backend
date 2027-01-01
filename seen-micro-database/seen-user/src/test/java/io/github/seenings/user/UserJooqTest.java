package io.github.seenings.user;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.auth.service.impl.UserAuthPOServiceImpl;
import io.github.seenings.core.util.PageUtil;
import io.github.seenings.info.enumeration.MaritalStatus;
import io.github.seenings.info.enumeration.Sex;
import io.github.seenings.info.enumeration.YearIncomeEnum;
import io.github.seenings.info.service.impl.UserAliasNamePOServiceImpl;
import io.github.seenings.info.service.impl.UserBirthPlacePOServiceImpl;
import io.github.seenings.info.service.impl.UserBirthdayPOServiceImpl;
import io.github.seenings.info.service.impl.UserCurrentResidencePOServiceImpl;
import io.github.seenings.info.service.impl.UserMaritalPOServiceImpl;
import io.github.seenings.info.service.impl.UserPOServiceImpl;
import io.github.seenings.info.service.impl.UserSexPOServiceImpl;
import io.github.seenings.info.service.impl.UserStaturePOServiceImpl;
import io.github.seenings.info.service.impl.UserWeightPOServiceImpl;
import io.github.seenings.photo.service.impl.UserMainPhotoPOServiceImpl;
import io.github.seenings.thumb.service.impl.FocusUserPOServiceImpl;
import io.github.seenings.thumb.service.impl.ThumbUserPOServiceImpl;
import io.github.seenings.work.service.impl.UserIncomePOServiceImpl;
import io.github.seenings.work.service.impl.UserWorkCompanyPOServiceImpl;
import io.github.seenings.work.service.impl.UserWorkPositionPOServiceImpl;
import io.github.seenings.work.service.impl.WorkPositionPOServiceImpl;
import io.github.seenings.info.service.impl.UserAddressCodeMapper;
import org.jooq.DSLContext;
import org.mockito.Mockito;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 seen-user 用户资料持久化层切换到 jOOQ 后逻辑一致。
 * user/year/month/day/position 等为 H2 关键字，连接 URL 通过 NON_KEYWORDS 关闭。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class UserJooqTest {
    private Connection connection;
    private DSLContext dsl;

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection(
                "jdbc:h2:mem:userdb;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,YEAR,MONTH,DAY,VALUE,KEY,POSITION", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table user (id bigint auto_increment primary key, phone varchar(20), email varchar(128), update_time timestamp, time_zone varchar(64))");
        dsl.execute("create table user_auth (id int auto_increment primary key, user_id bigint, auth_status int, update_time timestamp)");
        dsl.execute("create table user_alias_name (id int auto_increment primary key, user_id bigint, alias_name varchar(40), update_time timestamp)");
        dsl.execute("create table user_birthday (id int auto_increment primary key, user_id bigint, year int, month int, day int, update_time timestamp)");
        dsl.execute("create table user_birth_place (id int auto_increment primary key, user_id bigint, province_id int, city_id int, province_code varchar(6), city_code varchar(6), township_code varchar(9), update_time timestamp)");
        dsl.execute("create table user_current_residence (id int auto_increment primary key, user_id bigint, province_id int, city_id int, province_code varchar(6), city_code varchar(6), township_code varchar(9), update_time timestamp)");
        dsl.execute("create table user_marital (id int auto_increment primary key, user_id bigint, marital_status int, update_time timestamp)");
        dsl.execute("create table user_sex (id int auto_increment primary key, user_id bigint, sex int, update_time timestamp)");
        dsl.execute("create table user_stature (id int auto_increment primary key, user_id bigint, stature_cm int, update_time timestamp)");
        dsl.execute("create table user_weight (id int auto_increment primary key, user_id bigint, weight_kg int, update_time timestamp)");
        dsl.execute("create table user_main_photo (id int auto_increment primary key, user_id bigint, photo_id int, update_time timestamp)");
        dsl.execute("create table user_income (id int auto_increment primary key, user_id bigint, annual_income int, update_time timestamp)");
        dsl.execute("create table user_work_company (id int auto_increment primary key, user_id bigint, company_name varchar(100), update_time timestamp)");
        dsl.execute("create table user_work_position (id int auto_increment primary key, user_id bigint, position int, update_time timestamp)");
        dsl.execute("create table work_position (id int auto_increment primary key, position_name varchar(20), update_time timestamp)");
        dsl.execute("create table focus_user (id int auto_increment primary key, focused_user_id bigint, focus_user_id bigint, deleted int, update_time timestamp)");
        dsl.execute("create table thumb_user (id int auto_increment primary key, thumbed_user_id bigint, thumb_user_id bigint, deleted int, update_time timestamp)");
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void testUserPhone() {
        UserPOServiceImpl svc = new UserPOServiceImpl(dsl);
        Long id = svc.set("13800000001");
        assertNotNull(id);
        assertEquals(svc.userIdToPhoneNumber(Set.of(id)).get(id), "13800000001");
        assertEquals(svc.phoneNumberToUserId(Set.of("13800000001")).get("13800000001"), id);
        // 重复电话返回同一 userId
        assertEquals(svc.set("13800000001"), id);
    }

    /**
     * 邮箱注册/登录：按邮箱创建或获取用户ID，重复邮箱返回同一用户，大小写归一化命中同一账号。
     */
    @Test
    public void testUserEmail() {
        UserPOServiceImpl svc = new UserPOServiceImpl(dsl);
        // 首次按邮箱创建用户
        Long id = svc.setByEmail("User@Example.com");
        assertNotNull(id);
        // 查询命中且邮箱已归一化为小写
        assertEquals(svc.emailToUserId(Set.of("user@example.com")).get("user@example.com"), id);
        // 重复创建同一邮箱返回原用户ID
        assertEquals(svc.setByEmail("USER@example.com"), id);
        // 邮箱用户手机号为空，查询手机号映射不应抛空指针
        assertEquals(null, svc.userIdToPhoneNumber(Set.of(id)).get(id));
        // 同时查询手机号用户与邮箱用户时只返回有手机号的映射
        Long phoneUserId = svc.set("13800000002");
        assertEquals("13800000002", svc.userIdToPhoneNumber(Set.of(phoneUserId, id)).get(phoneUserId));
        assertFalse(svc.userIdToPhoneNumber(Set.of(phoneUserId, id)).containsKey(id));
        // 空入参安全返回空 Map
        assertTrue(svc.emailToUserId(null).isEmpty());
        assertTrue(svc.emailToUserId(Set.of()).isEmpty());
    }

    @Test
    public void testUserAuth() {
        UserAuthPOServiceImpl svc = new UserAuthPOServiceImpl(dsl);
        assertTrue(svc.set(1L, 1));
        assertEquals(svc.userIdToUserAuth(Set.of(1L)).get(1L), Integer.valueOf(1));
        assertTrue(svc.set(1L, 2));
        assertEquals(svc.userIdToUserAuth(Set.of(1L)).get(1L), Integer.valueOf(2));
    }

    @Test
    public void testAliasName() {
        UserAliasNamePOServiceImpl svc = new UserAliasNamePOServiceImpl(dsl);
        assertTrue(svc.set(2L, "别名A"));
        assertEquals(svc.userIdToAliasName(Set.of(2L)).get(2L), "别名A");
        assertTrue(svc.set(2L, "别名B"));
        assertEquals(svc.userIdToAliasName(Set.of(2L)).get(2L), "别名B");
    }

    @Test
    public void testBirthday() {
        UserBirthdayPOServiceImpl svc = new UserBirthdayPOServiceImpl(dsl);
        assertTrue(svc.set(3L, 1990, 5, 20));
        assertEquals(svc.userIdToYear(Set.of(3L)).get(3L), Integer.valueOf(1990));
        assertEquals(svc.userIdToMonth(Set.of(3L)).get(3L), Integer.valueOf(5));
        assertEquals(svc.userIdToDay(Set.of(3L)).get(3L), Integer.valueOf(20));
    }

    @Test
    public void testBirthPlaceAndResidence() {
        UserAddressCodeMapper mapper = Mockito.mock(UserAddressCodeMapper.class);
        Mockito.when(mapper.provinceCodeToProvinceId("440000")).thenReturn(44);
        Mockito.when(mapper.cityCodeToCityId("440300")).thenReturn(4403);
        UserBirthPlacePOServiceImpl birth = new UserBirthPlacePOServiceImpl(dsl, mapper);
        assertTrue(birth.set(4L, 44, 4403));
        assertEquals(birth.userIdToProvinceId(Set.of(4L)).get(4L), Integer.valueOf(44));
        assertEquals(birth.userIdToCityId(Set.of(4L)).get(4L), Integer.valueOf(4403));

        // 新版行政区划代码保存：双写旧 ID 并写 code 列（池老师出品）
        assertTrue(birth.setByCode(4L, "440000", "440300"));
        assertEquals(birth.userIdToProvinceCode(Set.of(4L)).get(4L), "440000");
        assertEquals(birth.userIdToCityCode(Set.of(4L)).get(4L), "440300");
        // 非法代码直接拒绝
        assertFalse(birth.setByCode(4L, "44030", "440300"));

        UserCurrentResidencePOServiceImpl residence = new UserCurrentResidencePOServiceImpl(dsl, mapper);
        assertTrue(residence.set(5L, 44, 4403));
        assertEquals(residence.userIdToCityId(Set.of(5L)).get(5L), Integer.valueOf(4403));
        assertTrue(residence.currentResidenceCityToUserId(4403, 1, 10).contains(5L));
    }

    @Test
    public void testMaritalAndSex() {
        UserMaritalPOServiceImpl marital = new UserMaritalPOServiceImpl(dsl);
        assertTrue(marital.set(6L, MaritalStatus.MARRIED));
        assertEquals(marital.userIdToMaritalStatus(Set.of(6L)).get(6L), Integer.valueOf(MaritalStatus.MARRIED.getIndex()));
        assertTrue(marital.maritalStatusToUserId(MaritalStatus.MARRIED, 1, 10).contains(6L));

        UserSexPOServiceImpl sex = new UserSexPOServiceImpl(dsl);
        assertTrue(sex.set(7L, Sex.MALE));
        assertEquals(sex.userIdToSex(Set.of(7L)).get(7L), Integer.valueOf(Sex.MALE.getIndex()));
        assertTrue(sex.sexCount(Sex.MALE) >= 1);
        assertTrue(sex.sexToUserId(Sex.MALE, 1, 10).contains(7L));
    }

    @Test
    public void testStatureWeightAndPhoto() {
        UserStaturePOServiceImpl stature = new UserStaturePOServiceImpl(dsl);
        assertTrue(stature.set(8L, 175));
        assertEquals(stature.userIdToStatureCm(Set.of(8L)).get(8L), Integer.valueOf(175));

        UserWeightPOServiceImpl weight = new UserWeightPOServiceImpl(dsl);
        assertTrue(weight.set(8L, 65));
        assertEquals(weight.userIdToWeightKg(Set.of(8L)).get(8L), Integer.valueOf(65));

        UserMainPhotoPOServiceImpl photo = new UserMainPhotoPOServiceImpl(dsl);
        assertTrue(photo.set(8L, 999));
        assertEquals(photo.userIdPhotoId(Set.of(8L)).get(8L), Integer.valueOf(999));
    }

    @Test
    public void testIncomeAndWork() {
        UserIncomePOServiceImpl income = new UserIncomePOServiceImpl(dsl);
        assertTrue(income.set(9L, YearIncomeEnum.YEAR_5_TO_15_W));
        assertEquals(income.userIdToAnnualIncome(Set.of(9L)).get(9L), Integer.valueOf(YearIncomeEnum.YEAR_5_TO_15_W.getIndex()));
        assertTrue(income.annualIncomeCount(YearIncomeEnum.YEAR_5_TO_15_W) >= 1);
        assertTrue(income.annualIncomeToUserId(YearIncomeEnum.YEAR_5_TO_15_W, 1, 10).contains(9L));

        UserWorkCompanyPOServiceImpl company = new UserWorkCompanyPOServiceImpl(dsl);
        assertTrue(company.set(9L, "腾讯"));
        assertEquals(company.userIdToCompanyName(Set.of(9L)).get(9L), "腾讯");

        UserWorkPositionPOServiceImpl workPosition = new UserWorkPositionPOServiceImpl(dsl);
        assertTrue(workPosition.set(9L, 3));
        assertEquals(workPosition.userIdToPosition(Set.of(9L)).get(9L), Integer.valueOf(3));

        WorkPositionPOServiceImpl position = new WorkPositionPOServiceImpl(dsl);
        assertTrue(position.set("架构师"));
        assertTrue(position.exists("架构师"));
        assertTrue(position.workPosition().containsValue("架构师"));
    }

    @Test
    public void testFocusToggle() {
        FocusUserPOServiceImpl svc = new FocusUserPOServiceImpl(dsl);
        // 首次关注 -> true
        assertTrue(svc.set(100L, 200L));
        assertTrue(svc.focusedUserIdToTrue(Set.of(100L), 200L).get(100L));
        // 再次设置 -> 取消关注 -> false
        assertTrue(!svc.set(100L, 200L));
        assertTrue(!svc.focusedUserIdToTrue(Set.of(100L), 200L).get(100L));
        // 第三次 -> 重新关注 -> true
        assertTrue(svc.set(100L, 200L));
    }

    @Test
    public void testThumbToggle() {
        ThumbUserPOServiceImpl svc = new ThumbUserPOServiceImpl(dsl);
        assertTrue(svc.set(300L, 400L));
        assertTrue(svc.thumbedUserIdToTrue(Set.of(300L), 400L).get(300L));
        assertTrue(!svc.set(300L, 400L));
        assertTrue(!svc.thumbedUserIdToTrue(Set.of(300L), 400L).get(300L));
    }

    /**
     * 回归：非法页码不得生成负数 OFFSET。
     * <p>历史缺陷：分页直接内联 {@code (current - 1) * size}，调用方传 current=0（0 基遍历）时
     * 生成 {@code LIMIT 10 OFFSET -10}，MySQL 抛
     * "You have an error in your SQL syntax ... near '-10'"。
     * 修复后 current&lt;=1 一律按第一页处理，且超大页码不会因 int 溢出退化为负数。</p>
     */
    @Test
    public void testPaginationWithIllegalCurrentPage() {
        UserSexPOServiceImpl sex = new UserSexPOServiceImpl(dsl);
        assertTrue(sex.set(12L, Sex.FEMALE));
        List<Long> firstPage = sex.sexToUserId(Sex.FEMALE, 1, 10);
        assertTrue(firstPage.contains(12L));
        // current = 0 容错为第一页
        assertEquals(sex.sexToUserId(Sex.FEMALE, 0, 10), firstPage);
        // 负数页码容错为第一页
        assertEquals(sex.sexToUserId(Sex.FEMALE, -3, 10), firstPage);

        UserMaritalPOServiceImpl marital = new UserMaritalPOServiceImpl(dsl);
        assertTrue(marital.set(12L, MaritalStatus.UNMARRIED));
        assertTrue(marital.maritalStatusToUserId(MaritalStatus.UNMARRIED, 0, 10).contains(12L));

        // 现居地服务构造同样需要映射器；本测试不涉及 code 写入，用默认 Mock（池老师出品）
        UserCurrentResidencePOServiceImpl residence = new UserCurrentResidencePOServiceImpl(dsl, Mockito.mock(UserAddressCodeMapper.class));
        assertTrue(residence.set(12L, 44, 4403));
        assertTrue(residence.currentResidenceCityToUserId(4403, 0, 10).contains(12L));

        UserIncomePOServiceImpl income = new UserIncomePOServiceImpl(dsl);
        assertTrue(income.set(12L, YearIncomeEnum.YEAR_5_TO_15_W));
        assertTrue(income.annualIncomeToUserId(YearIncomeEnum.YEAR_5_TO_15_W, 0, 10).contains(12L));

        // 超大页码不得因 int 溢出退化为负数 OFFSET
        assertTrue(sex.sexToUserId(Sex.FEMALE, Integer.MAX_VALUE, 10).isEmpty());
    }

    /**
     * 直接验证分页工具：非法页码归零、正常页码线性偏移、大页码不溢出为负数。
     */
    @Test
    public void testPageUtilOffset() {
        assertEquals(PageUtil.offset(0, 10), 0);
        assertEquals(PageUtil.offset(-5, 10), 0);
        assertEquals(PageUtil.offset(1, 10), 0);
        assertEquals(PageUtil.offset(2, 10), 10);
        assertEquals(PageUtil.offset(3, 5), 10);
        assertEquals(PageUtil.offset(2, 0), 0);
        assertEquals(PageUtil.offset(Integer.MAX_VALUE, 10), Integer.MAX_VALUE);
        assertEquals(PageUtil.limit(-1), 0);
        assertEquals(PageUtil.limit(10), 10);
    }

    @Test
    public void testEmptyInputs() {
        assertTrue(new UserPOServiceImpl(dsl).userIdToPhoneNumber(null).isEmpty());
        assertTrue(new UserAuthPOServiceImpl(dsl).userIdToUserAuth(null).isEmpty());
        assertTrue(new UserSexPOServiceImpl(dsl).userIdToSex(Set.of()).isEmpty());
    }

    /**
     * 用户时区偏好：合法 IANA 保存/读取，非法拒绝，空白恢复跟随设备，不存在用户返回 false。
     */
    @Test
    public void testTimeZone() {
        UserPOServiceImpl svc = new UserPOServiceImpl(dsl);
        Long id = svc.set("13800000002");
        // 未设置时不在 Map 中返回（前端按跟随设备处理）
        assertTrue(svc.userIdToTimeZone(Set.of(id)).isEmpty());
        // 合法 IANA 时区保存成功
        assertTrue(svc.setTimeZone(id, "Asia/Shanghai"));
        assertEquals(svc.userIdToTimeZone(Set.of(id)).get(id), "Asia/Shanghai");
        // 非法时区（纯偏移、缩写）拒绝且不覆盖原值
        assertFalse(svc.setTimeZone(id, "+08:00"));
        assertFalse(svc.setTimeZone(id, "CST"));
        assertEquals(svc.userIdToTimeZone(Set.of(id)).get(id), "Asia/Shanghai");
        // 不存在的用户保存失败
        assertFalse(svc.setTimeZone(99999999L, "UTC"));
        // 空白恢复跟随设备时区（存 NULL）
        assertTrue(svc.setTimeZone(id, " "));
        assertTrue(svc.userIdToTimeZone(Set.of(id)).isEmpty());
    }

    /**
     * 回归：MySQL 方言下 user 表自增主键必须能返回（注册/绑定手机号链路）。
     */
    @Test
    public void testUserSetReturnsIdUnderMySqlDialect() throws Exception {
        try (Connection mysqlConn = DriverManager.getConnection(
                "jdbc:h2:mem:user_mysql;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=USER,YEAR,MONTH,DAY,VALUE,KEY,POSITION",
                "sa", "")) {
            DSLContext mysqlDsl = DSL.using(mysqlConn, SQLDialect.MYSQL);
            mysqlDsl.execute("create table user (id bigint auto_increment primary key, phone varchar(20), email varchar(128), update_time timestamp, time_zone varchar(64))");

            Long id = new UserPOServiceImpl(mysqlDsl).set("13900000000");
            assertNotNull(id, "MySQL 方言下 user 自增主键不能为 null");
            assertEquals(id.longValue(), 1L);
        }
    }
}
