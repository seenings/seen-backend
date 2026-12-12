package io.github.seenings.recommend.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.recommend.po.MiddleUserRecommendPO;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * MiddleUserRecommendPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-10-23
 */
@AllArgsConstructor
@Repository
public class MiddleUserRecommendPOServiceImpl implements MiddleUserRecommendService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("middle_user_recommend");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<String> DATE = field("date", String.class);
        public static final Field<Long> RECOMMEND_USER_ID = field("recommend_user_id", Long.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Set<Long> haveUserId(Long userId, Set<Long> recommendUserIds) {
        if (cn.hutool.core.collection.CollUtil.isEmpty(recommendUserIds)) {
            return Collections.emptySet();
        }
        return ListUtil.partition(new ArrayList<>(recommendUserIds), 500).stream()
                .flatMap(subs -> dslContext.select(Meta.RECOMMEND_USER_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.eq(userId), Meta.RECOMMEND_USER_ID.in(subs))
                        .fetchInto(MiddleUserRecommendPO.class).stream())
                .map(MiddleUserRecommendPO::getRecommendUserId)
                .collect(Collectors.toSet());
    }

    @Override
    public Map<Long, List<Long>> userIdToRecommendUserId(Set<Long> userIds, String date) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.RECOMMEND_USER_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs), Meta.DATE.eq(date))
                        .fetchInto(MiddleUserRecommendPO.class).stream())
                .collect(Collectors.groupingBy(
                        MiddleUserRecommendPO::getUserId,
                        Collectors.mapping(MiddleUserRecommendPO::getRecommendUserId, Collectors.toList())));
    }

    @Override
    public int set(Long userId, String date, List<Long> recommendUserIds) {
        List<Long> exists = userIdToRecommendUserId(Collections.singleton(userId), date).get(userId);
        if (exists == null) {
            return recommendUserIds.stream()
                    .mapToInt(n -> dslContext.insertInto(Meta.TABLE_NAME)
                            .set(Meta.RECOMMEND_USER_ID, n)
                            .set(Meta.USER_ID, userId)
                            .set(Meta.DATE, date)
                            .execute())
                    .sum();
        } else {
            return 0;
        }
    }
}
