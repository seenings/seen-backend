package io.github.seenings.coin.repository.impl;

import io.github.seenings.coin.po.CoinBook;
import io.github.seenings.coin.repository.CoinBookRepository;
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
 * 玫瑰币记账
 */
@AllArgsConstructor
@Repository
public class CoinBookRepositoryImpl implements CoinBookRepository {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("coin_book");
        public static final Field<Long> TRADE_ID = field("trade_id", SQLDataType.BIGINT.generatedByDefaultAsIdentity());
        public static final Field<Long> AMOUNT = field("amount", Long.class);
        public static final Field<Long> DEBIT_ID = field("debit_id", Long.class);
        public static final Field<Long> CREDIT_ID = field("credit_id", Long.class);
        public static final Field<LocalDateTime> TRANSACTION_TIME = field("transaction_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 增加
     *
     * @param amount          数量
     * @param debitId         借方
     * @param creditId        贷方
     * @param transactionTime 成交时间
     * @return 交易ID
     */
    @Override
    public Long add(Long amount, Long debitId, Long creditId, LocalDateTime transactionTime) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.AMOUNT, amount)
                .set(Meta.CREDIT_ID, creditId)
                .set(Meta.DEBIT_ID, debitId)
                .set(Meta.TRANSACTION_TIME, transactionTime)
                .returningResult(Meta.TRADE_ID)
                .fetchOptional().map(r -> r.get(Meta.TRADE_ID)).orElse(null);
    }
}
