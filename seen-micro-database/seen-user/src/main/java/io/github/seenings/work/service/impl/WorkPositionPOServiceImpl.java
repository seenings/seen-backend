package io.github.seenings.work.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.info.service.WorkPositionService;
import io.github.seenings.work.po.WorkPositionPO;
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
 * WorkPositionPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@Service
@AllArgsConstructor
public class WorkPositionPOServiceImpl implements WorkPositionService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("work_position");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> POSITION_NAME = field("position_name", String.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Integer, String> workPosition() {
        return dslContext.select(Meta.ID, Meta.POSITION_NAME)
                .from(Meta.TABLE_NAME)
                .fetchInto(WorkPositionPO.class).stream()
                .collect(Collectors.toMap(WorkPositionPO::getId, WorkPositionPO::getPositionName, (o1, o2) -> o2));
    }

    @Override
    public Map<Integer, String> positionIdToPositionName(Set<Integer> ids) {
        List<Integer> list = CollUtil.valueIsNullToList(ids);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.POSITION_NAME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(WorkPositionPO.class).stream())
                .collect(Collectors.toMap(WorkPositionPO::getId, WorkPositionPO::getPositionName, (o1, o2) -> o2));
    }

    @Override
    public boolean exists(String positionName) {
        Integer count = dslContext.selectCount()
                .from(Meta.TABLE_NAME)
                .where(Meta.POSITION_NAME.eq(positionName))
                .fetchOne(0, Integer.class);
        return count != null && count > 0;
    }

    @Override
    public boolean set(String positionName) {
        if (!exists(positionName)) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.POSITION_NAME, positionName)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return false;
        }
    }
}
