package io.github.seenings.chat.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.chat.model.ChatUser;
import io.github.seenings.chat.po.ChatUserPO;
import io.github.seenings.chat.service.ChatUserService;
import io.github.seenings.common.model.ResultPage;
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
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * ChatUserPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-01
 */
@AllArgsConstructor
@Repository
public class ChatUserPOServiceImpl implements ChatUserService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("chat_user");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Long> FRIEND_USER_ID = field("friend_user_id", Long.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 分页获取聊天列表
     * TODO，根据策略获取最新的聊天好友
     *
     * @param userId  登录用户
     * @param current 当前页
     * @param size    页大小
     * @return 聊天列表
     */
    @Override
    public ResultPage<ChatUser> page(Long userId, int current, int size) {
        List<ChatUserPO> records = dslContext.select(Meta.ID, Meta.USER_ID, Meta.FRIEND_USER_ID, Meta.UPDATE_TIME)
                .from(Meta.TABLE_NAME)
                .where(Meta.USER_ID.eq(userId))
                .orderBy(Meta.UPDATE_TIME.desc())
                .limit(PageUtil.offset(current, size), PageUtil.limit(size))
                .fetchInto(ChatUserPO.class);

        int total = dslContext.selectCount()
                .from(Meta.TABLE_NAME)
                .where(Meta.USER_ID.eq(userId))
                .fetchOne(0, Integer.class);

        List<ChatUser> chatUserList = records.stream()
                .map(n -> new ChatUser(n.getId(), n.getUserId(), n.getFriendUserId(), n.getUpdateTime()))
                .toList();
        return new ResultPage<ChatUser>().setPageList(chatUserList).setTotal(total);
    }

    /**
     * 获取朋友ID是否为朋友
     *
     * @param friendUserIds 朋友ID
     * @param userId        用户ID
     * @return 朋友ID对应是否朋友
     */
    @Override
    public Map<Long, Boolean> friendUserIdIsFriend(Set<Long> friendUserIds, Long userId) {
        List<Long> list = CollUtil.valueIsNullToList(friendUserIds);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        Map<Long, Boolean> friendUserIdToIsFriendMap = ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.FRIEND_USER_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.FRIEND_USER_ID.in(subs), Meta.USER_ID.eq(userId))
                        .fetchInto(ChatUserPO.class).stream())
                .collect(Collectors.toMap(ChatUserPO::getFriendUserId, n -> true, (o1, o2) -> o2));
        return friendUserIds.stream()
                .parallel()
                .collect(Collectors.toMap(
                        Function.identity(),
                        n -> {
                            Boolean is = friendUserIdToIsFriendMap.get(n);
                            return is != null && is;
                        },
                        (o1, o2) -> o2));
    }

    /**
     * 设置朋友关系
     *
     * @param friendUserId 朋友ID
     * @param userId       用户ID
     * @return 设置成功
     */
    @Override
    public boolean set(Long friendUserId, Long userId) {
        Boolean isFriend = friendUserIdIsFriend(Collections.singleton(friendUserId), userId)
                .get(friendUserId);
        if (!isFriend) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.FRIEND_USER_ID, friendUserId)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return false;
        }
    }
}
