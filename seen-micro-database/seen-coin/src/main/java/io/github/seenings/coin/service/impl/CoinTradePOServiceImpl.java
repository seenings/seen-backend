package io.github.seenings.coin.service.impl;

import io.github.seenings.coin.po.CoinTradePO;
import io.github.seenings.trade.service.CoinTradeService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * CoinTradePOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-01
 */
@AllArgsConstructor
@Repository
public class CoinTradePOServiceImpl implements CoinTradeService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("coin_trade");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> IN_ACCOUNT_ID = field("in_account_id", Long.class);
        public static final Field<Long> OUT_ACCOUNT_ID = field("out_account_id", Long.class);
        public static final Field<Integer> COIN_AMOUNT = field("coin_amount", Integer.class);
        public static final Field<String> DESCRIPTION = field("description", String.class);
        public static final Field<LocalDateTime> TRADE_TIME = field("trade_time", LocalDateTime.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 添加一笔交易
     *
     * @param inAccountId   资金进账户ID
     * @param outAccountId  资金出账户ID
     * @param coinAmount    虚拟币个数
     * @param description   交易描述
     * @return 交易ID
     */
    @Override
    public Integer addTrade(Long inAccountId, Long outAccountId, Integer coinAmount, String description) {
        LocalDateTime now = LocalDateTime.now();
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.TRADE_TIME, now)
                .set(Meta.CREATE_TIME, now)
                .set(Meta.COIN_AMOUNT, coinAmount)
                .set(Meta.IN_ACCOUNT_ID, inAccountId)
                .set(Meta.OUT_ACCOUNT_ID, outAccountId)
                .set(Meta.DESCRIPTION, description)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }
}
