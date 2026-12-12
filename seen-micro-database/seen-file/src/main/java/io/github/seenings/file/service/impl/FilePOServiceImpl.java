package io.github.seenings.file.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.file.po.FilePO;
import io.github.seenings.file.service.FilePOService;
import io.github.seenings.sys.util.ListUtils;
import io.github.seenings.sys.util.ToEnumerationUtil;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
 * 文件
 */
@AllArgsConstructor
@Repository
@Slf4j
public class FilePOServiceImpl implements FilePOService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("file");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Integer> STORAGE_TYPE = field("storage_type", Integer.class);
        public static final Field<String> PATH = field("path", String.class);
        public static final Field<String> NAME = field("name", String.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Integer, StorageType> idToStorageType(Set<Integer> ids) {
        return ListUtil.partition(ListUtils.valueIsNull(ids), 100).parallelStream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.STORAGE_TYPE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(FilePO.class).stream())
                .collect(Collectors.toMap(FilePO::getId,
                        n -> ToEnumerationUtil.indexToEnum(StorageType.class, n.getStorageType())));
    }

    @Override
    public Map<Integer, String> idToName(Set<Integer> ids) {
        return ListUtil.partition(ListUtils.valueIsNull(ids), 100).parallelStream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.NAME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(FilePO.class).stream())
                .collect(Collectors.toMap(FilePO::getId, FilePO::getName));
    }

    @Override
    public Map<Integer, String> idToPath(Set<Integer> ids) {
        return ListUtil.partition(ListUtils.valueIsNull(ids), 100).parallelStream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.PATH)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(FilePO.class).stream())
                .collect(Collectors.toMap(FilePO::getId, FilePO::getPath));
    }

    @Override
    public Integer set(StorageType storageType, String path, String name) {
        FilePO po = new FilePO();
        po.setStorageType(storageType.getIndex());
        po.setPath(path);
        po.setName(name);
        Integer id = dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.STORAGE_TYPE, storageType.getIndex())
                .set(Meta.PATH, path)
                .set(Meta.NAME, name)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
        po.setId(id);
        log.info("entity:{}", po);
        return id;
    }
}
