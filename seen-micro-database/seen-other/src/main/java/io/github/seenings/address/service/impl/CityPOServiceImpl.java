package io.github.seenings.address.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.address.po.CityPO;
import io.github.seenings.address.service.CityService;
import io.github.seenings.core.util.CollUtil;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * CityPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@AllArgsConstructor
@Repository
public class CityPOServiceImpl implements CityService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("city");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> CODE = field("code", String.class);
        public static final Field<String> NAME = field("name", String.class);
        public static final Field<String> PROVINCE_CODE = field("province_code", String.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Integer, String> idToName(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.NAME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(CityPO.class).stream())
                .collect(Collectors.toMap(CityPO::getId, CityPO::getName, (o1, o2) -> o2));
    }

    @Override
    public Map<String, String> codeToName(Set<String> codes) {
        List<String> list = CollUtil.valueIsNullToList(codes);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.CODE, Meta.NAME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.CODE.in(subs))
                        .fetchInto(CityPO.class).stream())
                .collect(Collectors.toMap(CityPO::getCode, CityPO::getName));
    }

    @Override
    public Map<String, List<String>> provinceCodeToCode(Set<String> provinceCodes) {
        List<String> list = CollUtil.valueIsNullToList(provinceCodes);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.PROVINCE_CODE, Meta.CODE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.PROVINCE_CODE.in(subs))
                        .fetchInto(CityPO.class).stream())
                .collect(Collectors.groupingBy(
                        CityPO::getProvinceCode,
                        Collectors.mapping(CityPO::getCode, Collectors.toList())));
    }

    @Override
    public Map<String, Integer> cityCodeToCityId(Set<String> cityCodes) {
        List<String> list = ListUtil.toList(cityCodes);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.CODE, Meta.ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.CODE.in(subs))
                        .fetchInto(CityPO.class).stream())
                .collect(Collectors.toMap(CityPO::getCode, CityPO::getId));
    }

    /// 根据城市名获取省会代码
    ///
    /// @param cityNames 城市名
    /// @return 城市名对应省会代码
    @Override
    public Map<String, String> cityNameToProvinceCode(Set<String> cityNames) {
        List<String> list = ListUtil.toList(cityNames);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.NAME, Meta.PROVINCE_CODE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.NAME.in(subs))
                        .fetchInto(CityPO.class).stream())
                .collect(Collectors.toMap(CityPO::getName, CityPO::getProvinceCode));
    }
}
