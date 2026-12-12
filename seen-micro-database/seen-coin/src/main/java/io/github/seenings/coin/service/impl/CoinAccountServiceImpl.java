package io.github.seenings.coin.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.coin.po.CoinAccount;
import io.github.seenings.account.service.CoinAccountService;
import io.github.seenings.coin.enumeration.AccountType;
import io.github.seenings.core.util.CollUtil;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * 币账户
 */
@AllArgsConstructor
@Repository
@Slf4j
public class CoinAccountServiceImpl implements CoinAccountService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("coin_account");
        public static final Field<Long> ID = field("id", SQLDataType.BIGINT.generatedByDefaultAsIdentity());
        public static final Field<Integer> ACCOUNT_TYPE = field("account_type", Integer.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Integer, List<Long>> accountTypeToAccountId(Set<Integer> accountTypeIds) {
        List<Integer> list = CollUtil.valueIsNullToList(accountTypeIds);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream().parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.ACCOUNT_TYPE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ACCOUNT_TYPE.in(subs))
                        .fetchInto(CoinAccount.class).stream())
                .collect(Collectors.groupingBy(
                        CoinAccount::getAccountType,
                        Collectors.mapping(CoinAccount::getId, Collectors.toList())));
    }

    /**
     * 根据账户ID获取账户类型
     *
     * @param accountIds 账户ID
     * @return 账户ID对应账户类型
     */
    @Override
    public Map<Long, AccountType> accountIdToAccountType(Set<Long> accountIds) {
        List<Long> list = CollUtil.valueIsNullToList(accountIds);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream().parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.ACCOUNT_TYPE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(CoinAccount.class).stream())
                .map(n -> {
                    AccountType accountType = AccountType.indexToEnum(n.getAccountType());
                    if (accountType == null) {
                        String msg = String.format("账户类型有误，账户ID：%s。", n.getAccountType());
                        log.error(msg);
                        return null;
                    }
                    return Map.entry(n.getId(), accountType);
                }).filter(Objects::nonNull)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (o1, o2) -> o2));
    }

    /**
     * 生成账户
     *
     * @param accountType 账户类型
     * @return 账户ID
     */
    @Override
    public Long createAccount(AccountType accountType) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.ACCOUNT_TYPE, accountType.getIndex())
                .set(Meta.CREATE_TIME, LocalDateTime.now())
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }
}
