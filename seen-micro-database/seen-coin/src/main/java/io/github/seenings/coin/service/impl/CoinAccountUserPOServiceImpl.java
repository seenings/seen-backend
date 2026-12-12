package io.github.seenings.coin.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.coin.po.CoinAccountUser;
import io.github.seenings.account.service.CoinAccountUserService;
import io.github.seenings.core.util.CollUtil;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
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
 * CoinAccountUserPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-01-01
 */
@AllArgsConstructor
@Repository
public class CoinAccountUserPOServiceImpl implements CoinAccountUserService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("coin_account_user");
        public static final Field<Long> ACCOUNT_ID = field("account_id", Long.class);
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 根据用户ID获取账户ID
     *
     * @param userIds 用户ID
     * @return 用户ID对应账户ID
     */
    @Override
    public Map<Long, Set<Long>> userIdToAccountId(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.ACCOUNT_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(CoinAccountUser.class).stream())
                .collect(Collectors.groupingBy(
                        CoinAccountUser::getUserId,
                        Collectors.mapping(CoinAccountUser::getAccountId, Collectors.toSet())));
    }

    /**
     * 设置账户与用户关系
     *
     * @param accountId 账户ID
     * @param userId    用户ID
     * @return 设置成功
     */
    @Override
    public boolean set(Long accountId, Long userId) {
        Set<Long> accountIds = userIdToAccountId(Collections.singleton(userId)).get(userId);
        boolean contains = CollUtil.contains(accountIds, accountId);
        if (!contains) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.ACCOUNT_ID, accountId)
                    .set(Meta.CREATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return false;
        }
    }
}
