package io.github.seenings.school.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.school.enumeration.Education;
import io.github.seenings.school.po.EducationalPO;
import io.github.seenings.school.service.EducationalService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * EducationalPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-06
 */
@AllArgsConstructor
@Repository
public class EducationalPOServiceImpl implements EducationalService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("educational");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> EDUCATIONAL = field("educational", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Long, Integer> userIdToEducational(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(new ArrayList<>(userIds), 100).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.EDUCATIONAL)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(EducationalPO.class).stream())
                .collect(Collectors.toMap(EducationalPO::getUserId, EducationalPO::getEducational, (o1, o2) -> o2));
    }

    @Override
    public boolean set(Long userId, Education education) {
        Map<Long, Integer> userIdToEducationalMap = userIdToEducational(Collections.singleton(userId));
        Integer educational = userIdToEducationalMap.get(userId);
        LocalDateTime now = LocalDateTime.now();
        if (educational == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.EDUCATIONAL, education.getIndex())
                    .set(Meta.UPDATE_TIME, now)
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.EDUCATIONAL, education.getIndex())
                    .set(Meta.UPDATE_TIME, now)
                    .where(Meta.USER_ID.eq(userId))
                    .execute() > 0;
        }
    }
}
