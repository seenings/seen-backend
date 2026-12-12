package io.github.seenings.coin.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.coin.po.CoinAccountBalancePO;
import io.github.seenings.account.service.CoinAccountBalanceService;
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
 * CoinAccountBalancePOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-01
 */
@AllArgsConstructor
@Repository
public class CoinAccountBalancePOServiceImpl implements CoinAccountBalanceService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("coin_account_balance");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> ACCOUNT_ID = field("account_id", Long.class);
        public static final Field<Integer> COIN_AMOUNT = field("coin_amount", Integer.class);
        public static final Field<LocalDateTime> CHANGE_TIME = field("change_time", LocalDateTime.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 根据账户ID获取余额
     *
     * @param accountIds 账户ID
     * @return 账户ID对应余额
     */
    @Override
    public Map<Long, Integer> accountIdCoinAmount(Set<Long> accountIds) {
        List<Long> list = CollUtil.valueIsNullToList(accountIds);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.ACCOUNT_ID, Meta.COIN_AMOUNT)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ACCOUNT_ID.in(subs))
                        .fetchInto(CoinAccountBalancePO.class).stream())
                .collect(Collectors.toMap(
                        CoinAccountBalancePO::getAccountId, CoinAccountBalancePO::getCoinAmount, (o1, o2) -> o2));
    }

    /**
     * 设置账户余额
     *
     * @param accountId 账户ID
     * @param amount    虚拟币余额
     * @return 设置成功
     */
    @Override
    public boolean set(Long accountId, Integer amount) {
        Integer existsCoinAmount = accountIdCoinAmount(Collections.singleton(accountId)).get(accountId);
        LocalDateTime now = LocalDateTime.now();
        if (existsCoinAmount != null) {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.COIN_AMOUNT, amount)
                    .set(Meta.CHANGE_TIME, now)
                    .set(Meta.UPDATE_TIME, now)
                    .where(Meta.ACCOUNT_ID.eq(accountId))
                    .execute() > 0;
        } else {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.COIN_AMOUNT, amount)
                    .set(Meta.CHANGE_TIME, now)
                    .set(Meta.UPDATE_TIME, now)
                    .set(Meta.CREATE_TIME, now)
                    .set(Meta.ACCOUNT_ID, accountId)
                    .execute() > 0;
        }
    }

    /**
     * 添加余额
     *
     * @param accountId    账户ID
     * @param offsetAmount 虚拟币余额偏移，正（+），负数（-）
     * @return 添加余额成功
     */
    @Override
    public boolean add(Long accountId, Integer offsetAmount) {
        Integer existsCoinAmount = accountIdCoinAmount(Collections.singleton(accountId)).get(accountId);
        LocalDateTime now = LocalDateTime.now();
        return dslContext.update(Meta.TABLE_NAME)
                .set(Meta.COIN_AMOUNT, existsCoinAmount + offsetAmount)
                .set(Meta.CHANGE_TIME, now)
                .set(Meta.UPDATE_TIME, now)
                .where(Meta.ACCOUNT_ID.eq(accountId))
                .execute() > 0;
    }
}
