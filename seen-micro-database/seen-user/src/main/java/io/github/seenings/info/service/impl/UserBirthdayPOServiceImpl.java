package io.github.seenings.info.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.info.po.UserBirthdayPO;
import io.github.seenings.info.service.UserBirthdayService;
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
 * UserBirthdayPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-07
 */
@Service
@AllArgsConstructor
public class UserBirthdayPOServiceImpl implements UserBirthdayService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_birthday");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> YEAR = field("year", Integer.class);
        public static final Field<Integer> MONTH = field("month", Integer.class);
        public static final Field<Integer> DAY = field("day", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Long, Integer> userIdToYear(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.YEAR)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserBirthdayPO.class).stream())
                .collect(Collectors.toMap(UserBirthdayPO::getUserId, UserBirthdayPO::getYear, (o1, o2) -> o2));
    }

    @Override
    public Map<Long, Integer> userIdToMonth(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.MONTH)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserBirthdayPO.class).stream())
                .filter(n -> n.getMonth() != null)
                .collect(Collectors.toMap(UserBirthdayPO::getUserId, UserBirthdayPO::getMonth, (o1, o2) -> o2));
    }

    @Override
    public Map<Long, Integer> userIdToDay(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.DAY)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserBirthdayPO.class).stream())
                .filter(n -> n.getDay() != null)
                .collect(Collectors.toMap(UserBirthdayPO::getUserId, UserBirthdayPO::getDay, (o1, o2) -> o2));
    }

    @Override
    public boolean set(Long userId, Integer year, Integer month, Integer day) {
        Integer existsYear = userIdToYear(Collections.singleton(userId)).get(userId);
        if (existsYear == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.YEAR, year)
                    .set(Meta.MONTH, month)
                    .set(Meta.DAY, day)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.YEAR, year)
                    .set(Meta.MONTH, month)
                    .set(Meta.DAY, day)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .where(Meta.USER_ID.eq(userId))
                    .execute() > 0;
        }
    }
}
