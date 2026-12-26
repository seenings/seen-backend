package io.github.seenings.address.service.impl;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.address.service.CityService;
import io.github.seenings.address.service.ProvinceService;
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
 * 验证 City / Province 持久化层已切换到 jOOQ，且查询逻辑与迁移前一致。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class CityAndProvinceJooqTest {
    private Connection connection;
    private DSLContext dsl;
    private CityService cityService;
    private ProvinceService provinceService;

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:citydb;DB_CLOSE_DELAY=-1", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table province (id int auto_increment primary key, code varchar(32), name varchar(64), update_time timestamp, update_user bigint)");
        dsl.execute("create table city (id int auto_increment primary key, code varchar(32), name varchar(64), province_code varchar(32), update_time timestamp, update_user bigint)");

        dsl.execute("insert into province (code, name) values ('P1','广东'),('P2','湖南')");
        dsl.execute("insert into city (code, name, province_code) values ('C1','深圳','P1'),('C2','广州','P1'),('C3','长沙','P2')");

        cityService = new CityPOServiceImpl(dsl);
        provinceService = new ProvincePOServiceImpl(dsl);
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void shouldMapIdToNameWhenIdsGiven() {
        Map<Integer, String> result = cityService.idToName(Set.of(1, 2));
        assertEquals(result.size(), 2);
        assertEquals(result.get(1), "深圳");
        assertEquals(result.get(2), "广州");
    }

    @Test
    public void shouldReturnEmptyWhenIdsNull() {
        assertTrue(cityService.idToName(null).isEmpty());
    }

    @Test
    public void shouldMapCodeToName() {
        assertEquals(cityService.codeToName(Set.of("C1", "C3")).get("C1"), "深圳");
    }

    @Test
    public void shouldGroupCityCodesByProvince() {
        Map<String, List<String>> result = cityService.provinceCodeToCode(Set.of("P1", "P2"));
        assertEquals(result.get("P1").size(), 2);
        assertEquals(result.get("P2"), List.of("C3"));
    }

    @Test
    public void shouldMapCityCodeToId() {
        assertEquals(cityService.cityCodeToCityId(Set.of("C2")).get("C2"), Integer.valueOf(2));
    }

    @Test
    public void shouldMapCityNameToProvinceCode() {
        assertEquals(cityService.cityNameToProvinceCode(Set.of("深圳")).get("深圳"), "P1");
    }

    @Test
    public void shouldListAllProvincesOrderedByCode() {
        List<Map.Entry<String, String>> result = provinceService.listAll();
        assertEquals(result.size(), 2);
        assertEquals(result.get(0).getKey(), "P1");
        assertEquals(result.get(1).getKey(), "P2");
    }

    @Test
    public void shouldMapProvinceCodeToId() {
        assertEquals(provinceService.provinceCodeToProvinceId(Set.of("P2")).get("P2"), Integer.valueOf(2));
    }
}
