package io.github.seenings.auth.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.auth.po.UserAuthPO;
import io.github.seenings.info.service.UserAuthService;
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
 * UserAuthPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@AllArgsConstructor
@Repository
public class UserAuthPOServiceImpl implements UserAuthService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_auth");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> AUTH_STATUS = field("auth_status", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Long, Integer> userIdToUserAuth(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.AUTH_STATUS)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserAuthPO.class).stream())
                .collect(Collectors.toMap(UserAuthPO::getUserId, UserAuthPO::getAuthStatus, (o1, o2) -> o2));
    }

    @Override
    public boolean set(Long userId, Integer authStatus) {
        Integer exists = userIdToUserAuth(Collections.singleton(userId)).get(userId);
        if (exists == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.AUTH_STATUS, authStatus)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.AUTH_STATUS, authStatus)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .where(Meta.USER_ID.eq(userId))
                    .execute() > 0;
        }
    }
}
