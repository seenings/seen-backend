package io.github.seenings.text.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.collection.ListUtil;
import io.github.seenings.text.po.TextPO;
import io.github.seenings.text.service.TextService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * TextPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@AllArgsConstructor
@Repository
public class TextPOServiceImpl implements TextService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("text");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> TEXT = field("text", String.class);
        public static final Field<Integer> DELETED = field("deleted", Integer.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Integer saveAndReturnId(String text) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.TEXT, text)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }

    @Override
    public Map<Integer, String> textIdToText(Set<Integer> textIds) {
        if (CollUtil.isEmpty(textIds)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(new ArrayList<>(textIds), 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.TEXT)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs), Meta.DELETED.eq(0))
                        .fetchInto(TextPO.class).stream())
                .collect(Collectors.toMap(TextPO::getId, TextPO::getText, (o1, o2) -> o2));
    }
}
