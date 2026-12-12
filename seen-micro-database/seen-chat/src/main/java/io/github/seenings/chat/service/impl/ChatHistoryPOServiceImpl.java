package io.github.seenings.chat.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.article.enumeration.ContentType;
import io.github.seenings.article.util.ArticleEnumUtils;
import io.github.seenings.chat.model.ChatContentAndTime;
import io.github.seenings.chat.model.ChatMessage;
import io.github.seenings.chat.po.ChatHistoryPO;
import io.github.seenings.chat.service.ChatHistoryService;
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
 * ChatHistoryPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-09
 */
@AllArgsConstructor
@Repository
public class ChatHistoryPOServiceImpl implements ChatHistoryService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("chat_history");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> FROM_USER_ID = field("from_user_id", Long.class);
        public static final Field<Long> TO_USER_ID = field("to_user_id", Long.class);
        public static final Field<Integer> CONTENT_TYPE_ID = field("content_type_id", Integer.class);
        public static final Field<Integer> CONTENT_ID = field("content_id", Integer.class);
        public static final Field<Boolean> SENT = field("sent", Boolean.class);
        public static final Field<LocalDateTime> SEND_TIME = field("send_time", LocalDateTime.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 根据发送方用户和接收方用户获取聊天记录ID
     *
     * @param fromUserId 发送方
     * @param toUserId   接收方
     * @param current    当前页
     * @param size       页大小
     * @return 聊天记录ID
     */
    @Override
    public List<Integer> fromUserIdToId(Long fromUserId, Long toUserId, int current, int size) {
        return dslContext.select(Meta.ID)
                .from(Meta.TABLE_NAME)
                .where(Meta.FROM_USER_ID.eq(fromUserId), Meta.TO_USER_ID.eq(toUserId))
                .orderBy(Meta.SEND_TIME.desc())
                .limit(PageUtil.offset(current, size), PageUtil.limit(size))
                .fetchInto(ChatHistoryPO.class).stream()
                .map(ChatHistoryPO::getId)
                .collect(Collectors.toList());
    }

    /**
     * 根据ID获取聊天内容和时间
     *
     * @param ids 聊天记录ID
     * @return 聊天记录ID对应聊天内容和时间
     */
    @Override
    public Map<Integer, ChatContentAndTime> idToChatContentAndTime(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(
                                Meta.ID, Meta.SEND_TIME, Meta.CONTENT_ID, Meta.CONTENT_TYPE_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(ChatHistoryPO.class).stream())
                .collect(Collectors.toMap(
                        ChatHistoryPO::getId,
                        n -> new ChatContentAndTime(
                                ArticleEnumUtils.indexToContentTypeEnum(n.getContentTypeId()),
                                n.getContentId(),
                                n.getSendTime())));
    }

    /**
     * 根据聊天记录ID获取发送方ID
     *
     * @param ids 聊天记录ID
     * @return 聊天记录ID对应发送方ID
     */
    @Override
    public Map<Integer, Long> idToFromUserId(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.FROM_USER_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(ChatHistoryPO.class).stream())
                .collect(Collectors.toMap(ChatHistoryPO::getId, ChatHistoryPO::getFromUserId));
    }

    /**
     * 根据聊天记录ID获取发出时间
     *
     * @param ids 聊天记录ID
     * @return 聊天记录ID对应发出时间
     */
    @Override
    public Map<Integer, LocalDateTime> idToSendTime(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.SEND_TIME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(ChatHistoryPO.class).stream())
                .collect(Collectors.toMap(ChatHistoryPO::getId, ChatHistoryPO::getSendTime));
    }

    /**
     * 根据聊天记录ID获取是否发出
     *
     * @param ids 聊天记录ID
     * @return 聊天记录ID对应是否发出
     */
    @Override
    public Map<Integer, Boolean> idToIsSent(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.SENT)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(ChatHistoryPO.class).stream())
                .collect(Collectors.toMap(ChatHistoryPO::getId, ChatHistoryPO::isSent));
    }

    /**
     * 根据聊天记录ID获取接收方ID
     *
     * @param ids 聊天记录ID
     * @return 聊天记录ID对应接收方ID
     */
    @Override
    public Map<Integer, Long> idToToUserId(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.TO_USER_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(ChatHistoryPO.class).stream())
                .collect(Collectors.toMap(ChatHistoryPO::getId, ChatHistoryPO::getToUserId));
    }

    @Override
    public boolean add(ChatMessage chatMessage, LocalDateTime sendTime, boolean sent) {
        Integer contentId;
        switch (ArticleEnumUtils.indexToContentTypeEnum(chatMessage.contentTypeId())) {
            case TEXT, VOICE, IMAGE -> contentId = chatMessage.contentId();
            default -> contentId = null;
        }
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.FROM_USER_ID, chatMessage.fromUserId())
                .set(Meta.TO_USER_ID, chatMessage.toUserId())
                .set(Meta.SENT, sent)
                .set(Meta.CONTENT_ID, contentId)
                .set(Meta.CONTENT_TYPE_ID, chatMessage.contentTypeId())
                .set(Meta.SEND_TIME, chatMessage.sendTime())
                .set(Meta.UPDATE_TIME, LocalDateTime.now())
                .execute() > 0;
    }

    @Override
    public Integer add(ContentType contentType, Integer contentId,
                       Long fromUserId,
                       Long toUserId, Boolean sent, LocalDateTime sendTime) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.FROM_USER_ID, fromUserId)
                .set(Meta.TO_USER_ID, toUserId)
                .set(Meta.SENT, sent)
                .set(Meta.CONTENT_ID, contentId)
                .set(Meta.CONTENT_TYPE_ID, contentType.getIndex())
                .set(Meta.SEND_TIME, sendTime)
                .set(Meta.UPDATE_TIME, LocalDateTime.now())
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }

    @Override
    public boolean setSent(Integer id) {
        return dslContext.update(Meta.TABLE_NAME)
                .set(Meta.SENT, true)
                .set(Meta.UPDATE_TIME, LocalDateTime.now())
                .where(Meta.ID.eq(id))
                .execute() > 0;
    }
}
