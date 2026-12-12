package io.github.seenings.info.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.core.util.PageUtil;
import io.github.seenings.info.po.UserCurrentResidencePO;
import io.github.seenings.info.service.UserCurrentResidenceService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * UserCurrentResidencePOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@Service
@AllArgsConstructor
public class UserCurrentResidencePOServiceImpl implements UserCurrentResidenceService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_current_residence");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> PROVINCE_ID = field("province_id", Integer.class);
        public static final Field<Integer> CITY_ID = field("city_id", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public List<Long> currentResidenceCityToUserId(Integer cityId, int current, int size) {
        return dslContext.select(Meta.USER_ID)
                .from(Meta.TABLE_NAME)
                .where(Meta.CITY_ID.eq(cityId))
                .limit(PageUtil.offset(current, size), PageUtil.limit(size))
                .fetchInto(UserCurrentResidencePO.class).stream()
                .map(UserCurrentResidencePO::getUserId)
                .collect(Collectors.toList());
    }

    @Override
    public Map<Long, Integer> userIdToCityId(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.CITY_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserCurrentResidencePO.class).stream())
                .collect(Collectors.toMap(UserCurrentResidencePO::getUserId, UserCurrentResidencePO::getCityId, (o1, o2) -> o2));
    }

    @Override
    public Map<Long, Integer> userIdToProvinceId(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.PROVINCE_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserCurrentResidencePO.class).stream())
                .collect(Collectors.toMap(UserCurrentResidencePO::getUserId, UserCurrentResidencePO::getProvinceId, (o1, o2) -> o2));
    }

    @Override
    public boolean set(Long userId, Integer provinceId, Integer cityId) {
        Integer exists = userIdToProvinceId(Collections.singleton(userId)).get(userId);
        if (exists == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.PROVINCE_ID, provinceId)
                    .set(Meta.CITY_ID, cityId)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.PROVINCE_ID, provinceId)
                    .set(Meta.CITY_ID, cityId)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .where(Meta.USER_ID.eq(userId))
                    .execute() > 0;
        }
    }
}
