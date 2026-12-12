package io.github.seenings.text.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.text.po.TagPO;
import io.github.seenings.text.service.TagService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * TagPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-23
 */
@AllArgsConstructor
@Repository
public class TagPOServiceImpl implements TagService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("tag");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Integer> PARENT_TAG_ID = field("parent_tag_id", Integer.class);
        public static final Field<String> TAG_NAME = field("tag_name", String.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Integer saveAndReturnId(Integer parentTagId, String tagName) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.TAG_NAME, tagName)
                .set(Meta.PARENT_TAG_ID, parentTagId)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }

    @Override
    public Map<Integer, String> tagIdToTagName(Set<Integer> tagIds) {
        List<Integer> list = CollUtil.valueIsNullToList(tagIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.TAG_NAME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(TagPO.class).stream())
                .collect(Collectors.toMap(TagPO::getId, TagPO::getTagName, (o1, o2) -> o2));
    }

    @Override
    public Map<Integer, Integer> tagIdToTagParentId(Set<Integer> tagIds) {
        if (cn.hutool.core.collection.CollUtil.isEmpty(tagIds)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(new ArrayList<>(tagIds), 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.PARENT_TAG_ID, Meta.ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(TagPO.class).stream())
                .collect(Collectors.toMap(TagPO::getId, TagPO::getParentTagId, (o1, o2) -> o2));
    }

    @Override
    public Map<Integer, List<Integer>> toParentIdToTagId() {
        return dslContext.select(Meta.PARENT_TAG_ID, Meta.ID)
                .from(Meta.TABLE_NAME)
                .fetchInto(TagPO.class).stream()
                .collect(Collectors.groupingBy(
                        TagPO::getParentTagId, Collectors.mapping(TagPO::getId, Collectors.toList())));
    }

    @Override
    public Map<Integer, String> toTagIdToTagName() {
        return dslContext.select(Meta.ID, Meta.TAG_NAME)
                .from(Meta.TABLE_NAME)
                .fetchInto(TagPO.class).stream()
                .collect(Collectors.toMap(TagPO::getId, TagPO::getTagName));
    }
}
