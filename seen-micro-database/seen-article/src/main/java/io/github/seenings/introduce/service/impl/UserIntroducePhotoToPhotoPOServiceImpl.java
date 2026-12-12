package io.github.seenings.introduce.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.introduce.po.UserIntroducePhotoToPhotoPO;
import io.github.seenings.introduce.service.UserIntroducePhotoToPhotoPOService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * UserIntroducePhotoToPhotoPOServiceImpl
 */
@AllArgsConstructor
@Repository
public class UserIntroducePhotoToPhotoPOServiceImpl implements UserIntroducePhotoToPhotoPOService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_introduce_photo_to_photo");
        public static final Field<Integer> USER_INTRODUCE_PHOTO_ID = field("user_introduce_photo_id", Integer.class);
        public static final Field<Integer> PHOTO_ID = field("photo_id", Integer.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public boolean insert(Integer userIntroducePhotoId, Integer photoId) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.USER_INTRODUCE_PHOTO_ID, userIntroducePhotoId)
                .set(Meta.PHOTO_ID, photoId)
                .execute() > 0;
    }

    @Override
    public Map<Integer, Integer> userIntroducePhotoIdToPhotoId(Set<Integer> userIntroducePhotoIds) {
        return ListUtil.partition(userIntroducePhotoIds.stream().toList(), 100)
                .stream().parallel()
                .flatMap(subs -> dslContext.select(Meta.USER_INTRODUCE_PHOTO_ID, Meta.PHOTO_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_INTRODUCE_PHOTO_ID.in(subs))
                        .fetchInto(UserIntroducePhotoToPhotoPO.class).stream())
                .collect(Collectors.toMap(UserIntroducePhotoToPhotoPO::getUserIntroducePhotoId,
                        UserIntroducePhotoToPhotoPO::getPhotoId));
    }
}
