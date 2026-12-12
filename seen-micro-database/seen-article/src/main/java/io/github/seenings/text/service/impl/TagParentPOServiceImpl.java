package io.github.seenings.text.service.impl;

import io.github.seenings.tag.service.TagParentService;
import io.github.seenings.text.po.TagParentPO;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * TagParentPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-02-13
 */
@AllArgsConstructor
@Repository
public class TagParentPOServiceImpl implements TagParentService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("tag_parent");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> TAG_NAME = field("tag_name", String.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Integer, String> toParentIdToParentName() {
        return dslContext.select(Meta.ID, Meta.TAG_NAME)
                .from(Meta.TABLE_NAME)
                .fetchInto(TagParentPO.class).stream()
                .collect(Collectors.toMap(TagParentPO::getId, TagParentPO::getTagName));
    }
}
