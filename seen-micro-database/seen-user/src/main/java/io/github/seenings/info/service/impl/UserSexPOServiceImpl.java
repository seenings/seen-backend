package io.github.seenings.info.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.core.util.PageUtil;
import io.github.seenings.info.enumeration.Sex;
import io.github.seenings.info.po.UserSexPO;
import io.github.seenings.info.service.UserSexService;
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
 * UserSexPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-06
 */
@Service
@AllArgsConstructor
public class UserSexPOServiceImpl implements UserSexService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_sex");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> SEX = field("sex", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 根据用户ID获取性别
     *
     * @param userIds 用户ID
     * @return 用户ID对应性别
     */
    @Override
    public Map<Long, Integer> userIdToSex(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.SEX)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserSexPO.class).stream())
                .collect(Collectors.toMap(UserSexPO::getUserId, UserSexPO::getSex, (o1, o2) -> o2));
    }

    @Override
    public long sexCount(Sex sex) {
        Long count = dslContext.selectCount()
                .from(Meta.TABLE_NAME)
                .where(Meta.SEX.eq(sex.getIndex()))
                .fetchOne(0, Long.class);
        return count == null ? 0L : count;
    }

    @Override
    public List<Long> sexToUserId(Sex sex, int current, int size) {
        return dslContext.select(Meta.USER_ID)
                .from(Meta.TABLE_NAME)
                .where(Meta.SEX.eq(sex.getIndex()))
                .limit(PageUtil.offset(current, size), PageUtil.limit(size))
                .fetchInto(UserSexPO.class).stream()
                .map(UserSexPO::getUserId)
                .collect(Collectors.toList());
    }

    @Override
    public boolean set(Long userId, Sex sex) {
        Integer exists = userIdToSex(Collections.singleton(userId)).get(userId);
        if (exists == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.SEX, sex.getIndex())
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.SEX, sex.getIndex())
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .where(Meta.USER_ID.eq(userId))
                    .execute() > 0;
        }
    }
}
