package io.github.seenings.photo.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.photo.po.PhotoPO;
import io.github.seenings.photo.service.PhotoPOService;
import io.github.seenings.sys.util.ListUtils;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * 照片
 */
@AllArgsConstructor
@Repository
public class PhotoPOServiceImpl implements PhotoPOService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("photo");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Integer> FILE_ID = field("file_id", Integer.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Integer, Integer> idToFileId(Set<Integer> ids) {
        return ListUtil.partition(ListUtils.valueIsNull(ids), 100).parallelStream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.FILE_ID)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(PhotoPO.class).stream())
                .collect(Collectors.toMap(PhotoPO::getId, PhotoPO::getFileId));
    }

    @Override
    public Integer set(Integer fileId) {
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.FILE_ID, fileId)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }
}
