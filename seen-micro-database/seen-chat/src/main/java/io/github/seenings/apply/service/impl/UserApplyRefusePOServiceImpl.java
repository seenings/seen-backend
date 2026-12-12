package io.github.seenings.apply.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.apply.po.UserApplyRefusePO;
import io.github.seenings.apply.service.UserApplyRefuseService;
import io.github.seenings.core.util.CollUtil;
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
 * UserApplyRefusePOServiceImpl
 *
 * @author chixuehui
 * @since 2023-03-05
 */
@AllArgsConstructor
@Repository
public class UserApplyRefusePOServiceImpl implements UserApplyRefuseService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_apply_refuse");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Integer> APPLY_ID = field("apply_id", Integer.class);
        public static final Field<Integer> TEXT_ID = field("text_id", Integer.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Integer, LocalDateTime> applyIdToRefuseTime(Set<Integer> applyIds) {
        List<Integer> list = CollUtil.valueIsNullToList(applyIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.APPLY_ID, Meta.CREATE_TIME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.APPLY_ID.in(subs))
                        .fetchInto(UserApplyRefusePO.class).stream())
                .collect(Collectors.toMap(
                        UserApplyRefusePO::getApplyId, UserApplyRefusePO::getCreateTime, (o1, o2) -> o2));
    }

    @Override
    public Integer add(Integer applyId, Integer textId) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.APPLY_ID, applyId)
                .set(Meta.TEXT_ID, textId)
                .set(Meta.CREATE_TIME, LocalDateTime.now())
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }
}
