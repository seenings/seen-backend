package io.github.seenings.thumb.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.thumb.po.FocusUserPO;
import io.github.seenings.thumb.service.FocusUserPOService;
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
 * FocusUserPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-23
 */
@Service
@AllArgsConstructor
public class FocusUserPOServiceImpl implements FocusUserPOService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("focus_user");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> FOCUSED_USER_ID = field("focused_user_id", Long.class);
        public static final Field<Long> FOCUS_USER_ID = field("focus_user_id", Long.class);
        public static final Field<Integer> DELETED = field("deleted", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 根据被关注者获取是否关注
     *
     * @param focusedUserIds 被关注者
     * @param focusUserId   关注者
     * @return 被关注者对应是否关注
     */
    @Override
    public Map<Long, Boolean> focusedUserIdToTrue(Set<Long> focusedUserIds, Long focusUserId) {
        List<Long> list = CollUtil.valueIsNullToList(focusedUserIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.FOCUSED_USER_ID, Meta.DELETED)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.FOCUSED_USER_ID.in(subs), Meta.FOCUS_USER_ID.eq(focusUserId))
                        .fetchInto(FocusUserPO.class).stream())
                .collect(Collectors.toMap(FocusUserPO::getFocusedUserId, n -> n.getDeleted() == 0, (o1, o2) -> o2));
    }

    @Override
    public boolean set(Long focusedUserId, Long focusUserId) {
        Boolean focus = focusedUserIdToTrue(Collections.singleton(focusedUserId), focusUserId).get(focusedUserId);
        int deleted = focus == null || !focus ? 0 : 1;
        if (focus == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.FOCUSED_USER_ID, focusedUserId)
                    .set(Meta.FOCUS_USER_ID, focusUserId)
                    .set(Meta.DELETED, deleted)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            boolean update = dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.DELETED, deleted)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .where(Meta.FOCUSED_USER_ID.eq(focusedUserId), Meta.FOCUS_USER_ID.eq(focusUserId))
                    .execute() > 0;
            return update ? !focus : focus;
        }
    }
}
