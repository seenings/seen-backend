package io.github.seenings.address.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.address.po.ProvincePO;
import io.github.seenings.address.service.ProvinceService;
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
 * ProvincePOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@AllArgsConstructor
@Repository
public class ProvincePOServiceImpl implements ProvinceService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("province");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> CODE = field("code", String.class);
        public static final Field<String> NAME = field("name", String.class);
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
                        .fetchInto(ProvincePO.class).stream())
                .collect(Collectors.toMap(ProvincePO::getId, ProvincePO::getName, (o1, o2) -> o2));
    }

    @Override
    public Map<String, Integer> provinceCodeToProvinceId(Set<String> provinceCodes) {
        List<String> list = CollUtil.valueIsNullToList(provinceCodes);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.CODE, Meta.ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.CODE.in(subs))
                        .fetchInto(ProvincePO.class).stream())
                .collect(Collectors.toMap(ProvincePO::getCode, ProvincePO::getId));
    }

    @Override
    public List<Map.Entry<String, String>> listAll() {
        return dslContext.select(Meta.CODE, Meta.NAME)
                .from(Meta.TABLE_NAME)
                .orderBy(Meta.CODE.asc())
                .fetchInto(ProvincePO.class).stream()
                .map(n -> Map.entry(n.getCode(), n.getName()))
                .collect(Collectors.toList());
    }

    /// 根据省会名获取省会代码
    ///
    /// @param provinceNames 省会名
    /// @return 省会名对应省会代码
    @Override
    public Map<String, String> provinceNameToProvinceCode(Set<String> provinceNames) {
        List<String> list = ListUtil.toList(provinceNames);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.NAME, Meta.CODE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.NAME.in(subs))
                        .fetchInto(ProvincePO.class).stream())
                .collect(Collectors.toMap(ProvincePO::getName, ProvincePO::getCode));
    }
}
