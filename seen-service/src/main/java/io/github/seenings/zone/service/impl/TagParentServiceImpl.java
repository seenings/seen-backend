package io.github.seenings.zone.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.collection.ListUtil;
import io.github.seenings.zone.entity.TagParent;
import io.github.seenings.zone.service.ITagParentService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.SQLDataType;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 父级标签 服务实现类
 */
@AllArgsConstructor
@Service
public class TagParentServiceImpl implements ITagParentService {

    /**
     * 父级标签表元数据。
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = DSL.table("tag_parent");
        public static final Field<Integer> ID = DSL.field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> TAG_NAME = DSL.field("tag_name", String.class);
    }

    private final DSLContext dslContext;

    /**
     * 根据父标签名字获取父标签ID
     *
     * @param tagParentNames 父标签名字
     * @return 父标签名字对应父标签ID
     */
    @Override
    public Map<String, Integer> tagParentNameToTagParentId(Collection<String> tagParentNames) {

        if (CollUtil.isEmpty(tagParentNames)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(new ArrayList<>(tagParentNames), 100).parallelStream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.TAG_NAME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.TAG_NAME.in(subs))
                        .fetchInto(TagParent.class).stream())
                .collect(Collectors.toMap(TagParent::getTagName, TagParent::getId, (o1, o2) -> o2));
    }
}
