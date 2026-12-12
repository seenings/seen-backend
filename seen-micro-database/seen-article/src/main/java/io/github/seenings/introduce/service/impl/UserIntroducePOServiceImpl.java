package io.github.seenings.introduce.service.impl;

import io.github.seenings.extra.util.ExtraListUtil;
import io.github.seenings.introduce.enumeration.IntroduceTypeEnum;
import io.github.seenings.introduce.model.IntroduceTypeAndText;
import io.github.seenings.introduce.po.UserIntroducePO;
import io.github.seenings.introduce.service.UserIntroduceService;
import io.github.seenings.introduce.util.IntroduceEnumUtils;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * UserIntroduceServiceImpl
 *
 * @author chixuehui
 * @since 2022-11-27
 */
@AllArgsConstructor
@Service
public class UserIntroducePOServiceImpl implements UserIntroduceService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_introduce");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> INTRODUCE_TYPE = field("introduce_type", Integer.class);
        public static final Field<Integer> TEXT_ID = field("text_id", Integer.class);
        public static final Field<LocalDateTime> CREATE_TIME = field("create_time", LocalDateTime.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Integer saveAndReturnId(Long userId, IntroduceTypeEnum introduceTypeEnum, Integer textId) {
        LocalDateTime now = LocalDateTime.now();
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.USER_ID, userId)
                .set(Meta.INTRODUCE_TYPE, introduceTypeEnum.getIndex())
                .set(Meta.TEXT_ID, textId)
                .set(Meta.CREATE_TIME, now)
                .set(Meta.UPDATE_TIME, now)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }

    @Override
    public Integer updateAndReturnId(Long userId, IntroduceTypeEnum introduceTypeEnum, Integer textId) {
        LocalDateTime now = LocalDateTime.now();
        Integer id = dslContext.select(Meta.ID)
                .from(Meta.TABLE_NAME)
                .where(Meta.USER_ID.eq(userId), Meta.INTRODUCE_TYPE.eq(introduceTypeEnum.getIndex()))
                .fetchOptional(Meta.ID).orElse(null);
        dslContext.update(Meta.TABLE_NAME)
                .set(Meta.TEXT_ID, textId)
                .set(Meta.UPDATE_TIME, now)
                .where(Meta.USER_ID.eq(userId), Meta.INTRODUCE_TYPE.eq(introduceTypeEnum.getIndex()))
                .execute();
        return id;
    }

    @Override
    public Map<Long, Set<IntroduceTypeAndText>> userIdToIntroduceTypeAndText(Set<Long> userIds) {
        if (cn.hutool.core.collection.CollUtil.isEmpty(userIds)) {
            return Collections.emptyMap();
        }
        Map<Long, Map<Integer, Set<UserIntroducePO>>> map = ExtraListUtil.partition(userIds).stream()
                .parallel()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.INTRODUCE_TYPE, Meta.UPDATE_TIME, Meta.TEXT_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserIntroducePO.class).stream())
                .collect(Collectors.groupingBy(
                        UserIntroducePO::getUserId,
                        Collectors.groupingBy(UserIntroducePO::getIntroduceType,
                                Collectors.mapping(Function.identity(), Collectors.toSet()))));
        return map.entrySet().stream()
                .parallel()
                .map(n -> {
                    Long userId = n.getKey();
                    Set<IntroduceTypeAndText> introduceTypeAndTexts = n.getValue().entrySet().stream().parallel()
                            .map(l -> {
                                Integer introduceType = l.getKey();
                                Integer textId = l.getValue().stream()
                                        .max(Comparator.comparing(UserIntroducePO::getUpdateTime))
                                        .map(UserIntroducePO::getTextId).orElse(null);
                                return new IntroduceTypeAndText(
                                        IntroduceEnumUtils.indexToIntroduceTypeEnum(introduceType), textId);
                            }).collect(Collectors.toSet());
                    return Map.entry(userId, introduceTypeAndTexts);
                }).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
