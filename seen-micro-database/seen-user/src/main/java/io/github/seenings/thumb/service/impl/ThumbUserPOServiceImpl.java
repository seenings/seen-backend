package io.github.seenings.thumb.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.thumb.po.ThumbUserPO;
import io.github.seenings.thumb.service.ThumbUserService;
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
 * ThumbUserPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-23
 */
@Service
@AllArgsConstructor
public class ThumbUserPOServiceImpl implements ThumbUserService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("thumb_user");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> THUMBED_USER_ID = field("thumbed_user_id", Long.class);
        public static final Field<Long> THUMB_USER_ID = field("thumb_user_id", Long.class);
        public static final Field<Integer> DELETED = field("deleted", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 根据被点赞者获取是否点赞
     *
     * @param thumbedUserId 被点赞者
     * @param thumbUserId   点赞者
     * @return 被点赞者对应是否点赞
     */
    @Override
    public Map<Long, Boolean> thumbedUserIdToTrue(Set<Long> thumbedUserId, Long thumbUserId) {
        List<Long> list = CollUtil.valueIsNullToList(thumbedUserId);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.THUMBED_USER_ID, Meta.DELETED)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.THUMBED_USER_ID.in(subs), Meta.THUMB_USER_ID.eq(thumbUserId))
                        .fetchInto(ThumbUserPO.class).stream())
                .collect(Collectors.toMap(ThumbUserPO::getThumbedUserId, n -> n.getDeleted() == 0, (o1, o2) -> o2));
    }

    @Override
    public boolean set(Long thumbedUserId, Long thumbUserId) {
        Boolean thumb = thumbedUserIdToTrue(Collections.singleton(thumbedUserId), thumbUserId).get(thumbedUserId);
        int deleted = thumb == null || !thumb ? 0 : 1;
        if (thumb == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.THUMBED_USER_ID, thumbedUserId)
                    .set(Meta.THUMB_USER_ID, thumbUserId)
                    .set(Meta.DELETED, deleted)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            boolean update = dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.DELETED, deleted)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .where(Meta.THUMBED_USER_ID.eq(thumbedUserId), Meta.THUMB_USER_ID.eq(thumbUserId))
                    .execute() > 0;
            return update ? !thumb : thumb;
        }
    }
}
