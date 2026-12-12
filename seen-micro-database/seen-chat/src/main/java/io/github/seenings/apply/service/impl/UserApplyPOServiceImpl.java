package io.github.seenings.apply.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.apply.po.UserApplyPO;
import io.github.seenings.apply.service.UserApplyService;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.core.util.PageUtil;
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
 * UserApplyPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-01
 */
@AllArgsConstructor
@Repository
public class UserApplyPOServiceImpl implements UserApplyService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_apply");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> TEXT_ID = field("text_id", Integer.class);
        public static final Field<Long> APPLIED_USER_ID = field("applied_user_id", Long.class);
        public static final Field<LocalDateTime> APPLY_TIME = field("apply_time", LocalDateTime.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 根据被申请人用户ID获取申请ID
     *
     * @param appliedUserId 被申请人用户ID
     * @param current       当前页
     * @param size          页大小
     * @return 申请ID
     */
    @Override
    public List<Integer> appliedUserIdToApplyIdByPage(Long appliedUserId, int current, int size) {
        return dslContext.select(Meta.ID)
                .from(Meta.TABLE_NAME)
                .where(Meta.APPLIED_USER_ID.eq(appliedUserId))
                .orderBy(Meta.APPLY_TIME.desc())
                .limit(PageUtil.offset(current, size), PageUtil.limit(size))
                .fetchInto(UserApplyPO.class).stream()
                .map(UserApplyPO::getId)
                .collect(Collectors.toList());
    }

    /**
     * 根据申请人用户ID获取申请ID
     *
     * @param applyUserId 申请人用户ID
     * @param current     当前页
     * @param size        页大小
     * @return 申请ID
     */
    @Override
    public List<Integer> applyUserIdToApplyIdByPage(Long applyUserId, int current, int size) {
        return dslContext.select(Meta.ID)
                .from(Meta.TABLE_NAME)
                .where(Meta.USER_ID.eq(applyUserId))
                .orderBy(Meta.APPLY_TIME.desc())
                .limit(PageUtil.offset(current, size), PageUtil.limit(size))
                .fetchInto(UserApplyPO.class).stream()
                .map(UserApplyPO::getId)
                .collect(Collectors.toList());
    }

    @Override
    public Map<Long, Integer> appliedUserIdToId(Set<Long> appliedUserIds, Long userId) {
        List<Long> list = CollUtil.valueIsNullToList(appliedUserIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.APPLIED_USER_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.APPLIED_USER_ID.in(subs), Meta.USER_ID.eq(userId))
                        .fetchInto(UserApplyPO.class).stream())
                .collect(Collectors.toMap(UserApplyPO::getAppliedUserId, UserApplyPO::getId, (o1, o2) -> o2));
    }

    @Override
    public Map<Integer, Integer> idToTextId(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.TEXT_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(UserApplyPO.class).stream())
                .collect(Collectors.toMap(UserApplyPO::getId, UserApplyPO::getTextId, (o1, o2) -> o2));
    }

    @Override
    public Map<Integer, Long> idToApplyUserId(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.USER_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(UserApplyPO.class).stream())
                .collect(Collectors.toMap(UserApplyPO::getId, UserApplyPO::getUserId));
    }

    @Override
    public Map<Integer, Long> idToAppliedUserId(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.APPLIED_USER_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(UserApplyPO.class).stream())
                .collect(Collectors.toMap(UserApplyPO::getId, UserApplyPO::getAppliedUserId));
    }

    @Override
    public Map<Integer, LocalDateTime> idToCreateTime(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.CREATE_TIME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(UserApplyPO.class).stream())
                .collect(Collectors.toMap(UserApplyPO::getId, UserApplyPO::getCreateTime, (o1, o2) -> o2));
    }

    @Override
    public Map<Integer, LocalDateTime> idToApplyTime(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.APPLY_TIME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(UserApplyPO.class).stream())
                .collect(Collectors.toMap(UserApplyPO::getId, UserApplyPO::getApplyTime, (o1, o2) -> o2));
    }

    @Override
    public Integer set(Long userId, Integer textId, Long appliedUserId) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.APPLIED_USER_ID, appliedUserId)
                .set(Meta.USER_ID, userId)
                .set(Meta.TEXT_ID, textId)
                .set(Meta.CREATE_TIME, LocalDateTime.now())
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }
}
