package io.github.seenings.introduce.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.extra.util.ExtraListUtil;
import io.github.seenings.introduce.enumeration.IntroduceTypeEnum;
import io.github.seenings.introduce.model.IntroduceTypeAndPhotoInfo;
import io.github.seenings.introduce.model.OrderAndPhotoId;
import io.github.seenings.introduce.po.UserIntroducePhotoPO;
import io.github.seenings.introduce.service.UserIntroducePhotoService;
import io.github.seenings.introduce.service.UserIntroducePhotoToPhotoPOService;
import io.github.seenings.introduce.util.IntroduceEnumUtils;
import io.github.seenings.sys.util.ListUtils;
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
import java.util.stream.IntStream;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * UserIntroduceServiceImpl
 */
@AllArgsConstructor
@Repository
public class UserIntroducePhotoPOServiceImpl implements UserIntroducePhotoService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_introduce_photo");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<Integer> INTRODUCE_TYPE = field("introduce_type", Integer.class);
        public static final Field<Integer> ORDER_NUM = field("order_num", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    /**
     * 用户介绍照片对应关系
     */
    private UserIntroducePhotoToPhotoPOService userIntroducePhotoToPhotoPOService;

    @Override
    public Set<Integer> saveAndReturnId(List<OrderAndPhotoId> orderAndPhotoIds, Integer max,
            IntroduceTypeEnum introduceTypeEnum, Long userId) {
        Map<Integer, Integer> orderIdToPhotoIdMap = orderAndPhotoIds.stream()
                .map(n -> Map.entry(n.order(), n.photoId())).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        Set<Integer> all = IntStream.range(1, max + 1).boxed().collect(Collectors.toSet());
        return all.stream().map(order -> {
            Integer photoId = orderIdToPhotoIdMap.get(order);
            Integer id = dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.ORDER_NUM, order)
                    .set(Meta.INTRODUCE_TYPE, introduceTypeEnum.getIndex())
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .returningResult(Meta.ID)
                    .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
            if (photoId != null) {
                userIntroducePhotoToPhotoPOService.insert(id, photoId);
            }
            return id;
        }).collect(Collectors.toSet());
    }

    @Override
    public Map<Integer, LocalDateTime> idToModifyTime(Set<Integer> ids) {
        return ListUtil.partition(ids.stream().toList(), 100).stream().parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.UPDATE_TIME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(UserIntroducePhotoPO.class).stream())
                .collect(Collectors.toMap(UserIntroducePhotoPO::getId, UserIntroducePhotoPO::getUpdateTime));
    }

    @Override
    public Map<Integer, Integer> idToOrder(Set<Integer> ids) {
        return ListUtil.partition(ids.stream().toList(), 100).stream().parallel()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.ORDER_NUM)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(UserIntroducePhotoPO.class).stream())
                .collect(Collectors.toMap(UserIntroducePhotoPO::getId, UserIntroducePhotoPO::getOrderNum));
    }

    @Override
    public Map<Integer, Set<Integer>> introduceTypeIdToId(Set<Integer> introduceTypeIds, Long userId) {
        List<Integer> list = ListUtils.valueIsNull(introduceTypeIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 100).stream().parallel()
                .flatMap(subs -> dslContext.select(Meta.INTRODUCE_TYPE, Meta.ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.eq(userId), Meta.INTRODUCE_TYPE.in(subs))
                        .fetchInto(UserIntroducePhotoPO.class).stream())
                .collect(Collectors.groupingBy(UserIntroducePhotoPO::getIntroduceType,
                        Collectors.mapping(UserIntroducePhotoPO::getId, Collectors.toSet())));
    }

    @Override
    public Map<Long, Set<IntroduceTypeAndPhotoInfo>> userIdToIntroduceTypeAndPhoto(Set<Long> userIds) {
        if (cn.hutool.core.collection.CollUtil.isEmpty(userIds)) {
            return Collections.emptyMap();
        }
        return ExtraListUtil.partition(userIds).stream().parallel()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.ID, Meta.INTRODUCE_TYPE, Meta.ORDER_NUM)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserIntroducePhotoPO.class).stream())
                .collect(Collectors.groupingBy(UserIntroducePhotoPO::getUserId,
                        Collectors.mapping(n -> new IntroduceTypeAndPhotoInfo(
                                IntroduceEnumUtils.indexToIntroduceTypeEnum(n.getIntroduceType()), n.getOrderNum(),
                                n.getId()), Collectors.toSet())));
    }
}
