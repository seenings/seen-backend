package io.github.seenings.zone.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.collection.ListUtil;
import io.github.seenings.zone.entity.TagNeed;
import io.github.seenings.zone.service.ITagNeedService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.SQLDataType;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用户需求的标签类型 服务实现类
 */
@AllArgsConstructor
@Service
public class TagNeedServiceImpl implements ITagNeedService {

    /**
     * 用户需求标签表元数据。
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = DSL.table("tag_need");
        public static final Field<Integer> ID = DSL.field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = DSL.field("user_id", Long.class);
        public static final Field<Integer> NEED_TAG_ID = DSL.field("need_tag_id", Integer.class);
    }

    private final DSLContext dslContext;

    /**
     * 根据用户ID获取意向标签
     *
     * @param userIds 用户ID
     * @return 用户ID对应意向标签
     */
    @Override
    public Map<Long, Set<Integer>> userIdToNeedTagId(Set<Long> userIds) {
        if (CollUtil.isEmpty(userIds)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(new ArrayList<>(userIds), 100).parallelStream().distinct().flatMap(subs ->
                dslContext.select(Meta.ID, Meta.USER_ID, Meta.NEED_TAG_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(TagNeed.class).stream()
        ).filter(n -> n.getUserId() != null).collect(Collectors.groupingBy
                (TagNeed::getUserId, Collectors.mapping(TagNeed::getNeedTagId, Collectors.toSet())));
    }
}
