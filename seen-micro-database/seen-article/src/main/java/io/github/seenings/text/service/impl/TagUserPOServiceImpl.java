package io.github.seenings.text.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.text.po.TagUserPO;
import io.github.seenings.text.service.TagUserService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * TagUserPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-23
 */
@AllArgsConstructor
@Repository
public class TagUserPOServiceImpl implements TagUserService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("tag_user");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> TAG_ID = field("tag_id", Integer.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public List<Integer> deleteAndSave(Long userId, List<Integer> tagIds) {
        dslContext.deleteFrom(Meta.TABLE_NAME).where(Meta.USER_ID.eq(userId)).execute();
        return tagIds.stream()
                .map(tagId -> dslContext.insertInto(Meta.TABLE_NAME)
                        .set(Meta.USER_ID, userId)
                        .set(Meta.TAG_ID, tagId)
                        .returningResult(Meta.ID)
                        .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null))
                .collect(Collectors.toList());
    }

    @Override
    public Map<Long, List<Integer>> userIdToTagId(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.TAG_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(TagUserPO.class).stream())
                .collect(Collectors.groupingBy(
                        TagUserPO::getUserId, Collectors.mapping(TagUserPO::getTagId, Collectors.toList())));
    }

    @Override
    public Map<Integer, Set<Long>> tagIdToUserId(Set<Integer> tagIds) {
        List<Integer> list = CollUtil.valueIsNullToList(tagIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.TAG_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.TAG_ID.in(subs))
                        .fetchInto(TagUserPO.class).stream())
                .collect(Collectors.groupingBy(
                        TagUserPO::getTagId, Collectors.mapping(TagUserPO::getUserId, Collectors.toSet())));
    }
}
