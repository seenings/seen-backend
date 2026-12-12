package io.github.seenings.coin.repository.impl;


import cn.hutool.core.collection.ListUtil;
import io.github.seenings.coin.controller.CoinBalanceController;
import io.github.seenings.coin.po.CoinBalance;
import io.github.seenings.coin.repository.CoinBalanceRepository;
import io.github.seenings.sys.util.ListUtils;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.springframework.stereotype.Repository;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * 玫瑰币余额
 */
@AllArgsConstructor
@Repository
@RestController
public class CoinBalanceRepositoryImpl implements CoinBalanceRepository, CoinBalanceController {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("coin_balance");
        public static final Field<Long> DEBIT_OR_CREDIT_ID = field("debit_or_credit_id", Long.class);
        public static final Field<Long> BALANCE = field("balance", Long.class);
        public static final Field<LocalDateTime> TRANSACTION_TIME = field("transaction_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 更新余额
     *
     * @param amount          数量
     * @param transactionTime 成交时间
     * @param debitOrCreditId 借方或者贷方ID
     * @return 是否更新成功
     */
    @Override
    public boolean update(Long amount, LocalDateTime transactionTime, Long debitOrCreditId) {
        CoinBalance old = dslContext.select(Meta.DEBIT_OR_CREDIT_ID, Meta.BALANCE, Meta.TRANSACTION_TIME)
                .from(Meta.TABLE_NAME)
                .where(Meta.DEBIT_OR_CREDIT_ID.eq(debitOrCreditId))
                .fetchOneInto(CoinBalance.class);
        if (old == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.BALANCE, amount)
                    .set(Meta.TRANSACTION_TIME, transactionTime)
                    .set(Meta.DEBIT_OR_CREDIT_ID, debitOrCreditId)
                    .execute() > 0;
        } else {
            long newBalance = old.getBalance() + amount;
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.BALANCE, newBalance)
                    .set(Meta.TRANSACTION_TIME, transactionTime)
                    .where(Meta.DEBIT_OR_CREDIT_ID.eq(debitOrCreditId))
                    .execute() > 0;
        }
    }

    /**
     * 根据账户ID获取余额
     *
     * @param debitOrCreditIds 账户ID
     * @return 账户ID对应余额
     */
    @Override
    public Map<Long, Long> debitOrCreditIdToBalance(Set<Long> debitOrCreditIds) {
        return ListUtil.partition(ListUtils.valueIsNull(debitOrCreditIds), 100)
                .stream().parallel()
                .flatMap(sub -> dslContext.select(Meta.DEBIT_OR_CREDIT_ID, Meta.BALANCE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.DEBIT_OR_CREDIT_ID.in(sub))
                        .fetchInto(CoinBalance.class).stream())
                .collect(Collectors.toMap(CoinBalance::getDebitOrCreditId, CoinBalance::getBalance));
    }
}
