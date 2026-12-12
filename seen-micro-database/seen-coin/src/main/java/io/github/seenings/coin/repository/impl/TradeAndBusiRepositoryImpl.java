package io.github.seenings.coin.repository.impl;

import io.github.seenings.coin.po.TradeAndBusi;
import io.github.seenings.coin.repository.TradeAndBusiRepository;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * 交易与业务关系
 */
@AllArgsConstructor
@Repository
public class TradeAndBusiRepositoryImpl implements TradeAndBusiRepository {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("trade_and_busi");
        public static final Field<Long> TRADE_ID = field("trade_id", Long.class);
        public static final Field<Long> BUSI_ID = field("busi_id", Long.class);
        public static final Field<LocalDateTime> TRADE_TIME = field("trade_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 增加交易与业务关系
     *
     * @param tradeTime 交易时间
     * @param busiId    业务ID
     * @param tradeId   交易ID
     * @return 是否增加成功
     */
    @Override
    public boolean add(LocalDateTime tradeTime, Long busiId, Long tradeId) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.TRADE_TIME, tradeTime)
                .set(Meta.BUSI_ID, busiId)
                .set(Meta.TRADE_ID, tradeId)
                .execute() > 0;
    }
}
