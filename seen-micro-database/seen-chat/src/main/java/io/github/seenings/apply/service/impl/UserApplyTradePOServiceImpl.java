package io.github.seenings.apply.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.apply.po.UserApplyTradePO;
import io.github.seenings.apply.service.UserApplyTradeService;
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
 * UserApplyTradePOServiceImpl
 *
 * @author chixuehui
 * @since 2023-03-05
 */
@AllArgsConstructor
@Repository
public class UserApplyTradePOServiceImpl implements UserApplyTradeService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_apply_trade");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Integer> APPLY_ID = field("apply_id", Integer.class);
        public static final Field<Long> TRADE_ID = field("trade_id", Long.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Integer, List<Long>> applyIdToTradeId(Set<Integer> applyIds) {
        List<Integer> list = CollUtil.valueIsNullToList(applyIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.APPLY_ID, Meta.TRADE_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.APPLY_ID.in(subs))
                        .fetchInto(UserApplyTradePO.class).stream())
                .collect(Collectors.groupingBy(
                        UserApplyTradePO::getApplyId,
                        Collectors.mapping(UserApplyTradePO::getTradeId, Collectors.toList())));
    }

    @Override
    public Map<Long, Integer> tradeIdToApplyId(Set<Long> tradeIds) {
        List<Long> list = CollUtil.valueIsNullToList(tradeIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .flatMap(subs -> dslContext.select(Meta.APPLY_ID, Meta.TRADE_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.TRADE_ID.in(subs))
                        .fetchInto(UserApplyTradePO.class).stream())
                .collect(Collectors.toMap(UserApplyTradePO::getTradeId, UserApplyTradePO::getApplyId));
    }

    @Override
    public List<Integer> set(Integer applyId, List<Long> tradeIds) {
        return tradeIds.stream().map(tradeId -> dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.APPLY_ID, applyId)
                .set(Meta.TRADE_ID, tradeId)
                .set(Meta.CREATE_TIME, LocalDateTime.now())
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null))
                .collect(Collectors.toList());
    }
}
