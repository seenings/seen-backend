package io.github.seenings.school.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.school.po.SchoolGraduatePO;
import io.github.seenings.school.service.SchoolGraduateService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * SchoolGraduatePOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-07
 */
@AllArgsConstructor
@Repository
public class SchoolGraduatePOServiceImpl implements SchoolGraduateService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("school_graduate");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> GRADUATED = field("graduated", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Long, Integer> userIdToGraduated(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.GRADUATED)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(SchoolGraduatePO.class).stream())
                .collect(Collectors.toMap(SchoolGraduatePO::getUserId, SchoolGraduatePO::getGraduated, (o1, o2) -> o2));
    }

    @Override
    public boolean set(Long userId, Integer graduated) {
        Map<Long, Integer> userIdToGraduatedMap = userIdToGraduated(Collections.singleton(userId));
        Integer exists = userIdToGraduatedMap.get(userId);
        LocalDateTime now = LocalDateTime.now();
        if (exists == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.GRADUATED, graduated)
                    .set(Meta.UPDATE_TIME, now)
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.GRADUATED, graduated)
                    .set(Meta.UPDATE_TIME, now)
                    .where(Meta.USER_ID.eq(userId))
                    .execute() > 0;
        }
    }
}
