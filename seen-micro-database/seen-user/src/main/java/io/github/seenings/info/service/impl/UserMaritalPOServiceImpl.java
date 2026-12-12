package io.github.seenings.info.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.core.util.PageUtil;
import io.github.seenings.info.enumeration.MaritalStatus;
import io.github.seenings.info.po.UserMaritalPO;
import io.github.seenings.info.service.UserMaritalService;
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
 * UserMaritalPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-02-11
 */
@Service
@AllArgsConstructor
public class UserMaritalPOServiceImpl implements UserMaritalService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_marital");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> MARITAL_STATUS = field("marital_status", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 根据用户ID获取婚姻状况
     *
     * @param userIds 用户ID
     * @return 用户ID对应婚姻状况
     */
    @Override
    public Map<Long, Integer> userIdToMaritalStatus(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.MARITAL_STATUS)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserMaritalPO.class).stream())
                .collect(Collectors.toMap(UserMaritalPO::getUserId, UserMaritalPO::getMaritalStatus));
    }

    @Override
    public List<Long> maritalStatusToUserId(MaritalStatus maritalStatus, int current, int size) {
        return dslContext.select(Meta.USER_ID)
                .from(Meta.TABLE_NAME)
                .where(Meta.MARITAL_STATUS.eq(maritalStatus.getIndex()))
                .limit(PageUtil.offset(current, size), PageUtil.limit(size))
                .fetchInto(UserMaritalPO.class).stream()
                .map(UserMaritalPO::getUserId)
                .collect(Collectors.toList());
    }

    @Override
    public boolean set(Long userId, MaritalStatus maritalStatus) {
        Integer exists = userIdToMaritalStatus(Collections.singleton(userId)).get(userId);
        if (exists == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.MARITAL_STATUS, maritalStatus.getIndex())
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.MARITAL_STATUS, maritalStatus.getIndex())
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .where(Meta.USER_ID.eq(userId))
                    .execute() > 0;
        }
    }
}
