package io.github.seenings.school.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.school.po.StudentInfoPO;
import io.github.seenings.school.service.StudentInfoService;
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
 * StudentInfoPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-12-03
 */
@AllArgsConstructor
@Repository
public class StudentInfoPOServiceImpl implements StudentInfoService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("student_info");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<String> SCHOOL_ID = field("school_id", String.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
        public static final Field<Long> UPDATE_USER = field("update_user", Long.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Long, String> userIdToSchoolId(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.SCHOOL_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(StudentInfoPO.class).stream())
                .collect(Collectors.toMap(StudentInfoPO::getUserId, StudentInfoPO::getSchoolId));
    }

    @Override
    public boolean set(Long userId, String schoolId) {
        Map<Long, String> userIdToSchoolIdMap = userIdToSchoolId(Collections.singleton(userId));
        String exists = userIdToSchoolIdMap.get(userId);
        LocalDateTime now = LocalDateTime.now();
        if (exists == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.SCHOOL_ID, schoolId)
                    .set(Meta.CREATE_TIME, now)
                    .set(Meta.UPDATE_TIME, now)
                    .set(Meta.UPDATE_USER, userId)
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.SCHOOL_ID, schoolId)
                    .set(Meta.UPDATE_TIME, now)
                    .set(Meta.UPDATE_USER, userId)
                    .where(Meta.USER_ID.eq(userId), Meta.SCHOOL_ID.eq(exists))
                    .execute() > 0;
        }
    }
}
