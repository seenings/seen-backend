package io.github.seenings.voice.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.file.model.StorageTypeAndPath;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.sys.util.ListUtils;
import io.github.seenings.sys.util.ToEnumerationUtil;
import io.github.seenings.voice.entity.Voice;
import io.github.seenings.voice.service.IVoiceService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * <p>
 * 语音 服务实现类
 * </p>
 *
 * @author chixh
 * @since 2021-07-25
 */
@AllArgsConstructor
@Repository
public class VoiceServiceImpl implements IVoiceService {

    /**
     * 语音表元数据。
     * <p>ID 声明 {@code generatedByDefaultAsIdentity()} 是 jOOQ 在 MySQL 方言下
     * 通过 JDBC {@code getGeneratedKeys()} 取回自增主键的前提，缺失则为 null。</p>
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = DSL.table("voice");
        public static final Field<Integer> ID = DSL.field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Integer> FILE_ID = DSL.field("file_id", Integer.class);
        public static final Field<String> PATH = DSL.field("path", String.class);
        public static final Field<Integer> DELETED = DSL.field("deleted", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = DSL.field("update_time", LocalDateTime.class);
        public static final Field<Long> UPDATE_USER = DSL.field("update_user", Long.class);
    }

    /**
     * 文件表元数据：参考照片模式保存存储类型、对象路径与文件名。
     */
    public static class FileMeta {
        public static final Table<Record> TABLE_NAME = DSL.table("file");
        public static final Field<Integer> ID = DSL.field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Integer> STORAGE_TYPE = DSL.field("storage_type", Integer.class);
        public static final Field<String> PATH = DSL.field("path", String.class);
        public static final Field<String> NAME = DSL.field("name", String.class);
    }

    private final DSLContext dslContext;

    @Override
    public Integer setPath(String path, Long userId) {
        // 历史本地路径写入方式：仅写入 path，update_user 由数据库默认值填充
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.PATH, path)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }

    /**
     * 写入文件记录（参考照片 setPathByMinio 模式）。
     *
     * @param storageType 存储类型
     * @param path        对象路径
     * @param name        文件名
     * @return 文件ID
     */
    @Override
    public Integer setFile(StorageType storageType, String path, String name) {
        // 文件记录保存存储类型、对象路径与文件名
        return dslContext.insertInto(FileMeta.TABLE_NAME)
                .set(FileMeta.STORAGE_TYPE, storageType.getIndex())
                .set(FileMeta.PATH, path)
                .set(FileMeta.NAME, name)
                .returningResult(FileMeta.ID)
                .fetchOptional().map(r -> r.get(FileMeta.ID)).orElse(null);
    }

    /**
     * 写入语音记录并关联文件ID，path 同步保存对象路径（对齐历史表非空约束）。
     *
     * @param fileId 文件ID
     * @param path   对象路径
     * @return 语音ID
     */
    @Override
    public Integer setFileId(Integer fileId, String path) {
        // 新语音通过 file_id 关联 file 表，path 保存相同对象路径兼容非空约束
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.FILE_ID, fileId)
                .set(Meta.PATH, path)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }

    /**
     * 根据声音ID获取资源读取接口地址（不再返回本地静态路径）。
     *
     * @param voiceIds 声音ID
     * @return 声音ID对应接口地址
     */
    @Override
    public Map<Integer, String> voiceIdToUrl(Set<Integer> voiceIds) {
        // 只返回确实存在的语音记录，地址统一走文件内容 REST 接口
        return voiceIdToPath(voiceIds).keySet().stream().parallel().collect(Collectors
                .toMap(id -> id,
                        id -> PublicConstant.REST + "file/file-content/voice-id-to-resources?voiceId=" + id,
                        (o1, o2) -> o2));
    }

    /**
     * 根据声音ID获取路径（历史记录为本地相对路径，新记录为空）。
     *
     * @param voiceIds 声音ID
     * @return 声音ID对应路径
     */
    @Override
    public Map<Integer, String> voiceIdToPath(Set<Integer> voiceIds) {
        List<Integer> voiceIdList = ListUtils.valueIsNull(voiceIds);
        if (CollUtil.isEmpty(voiceIdList)) {
            return Collections.emptyMap();
        }
        // 使用 HashMap 允许新记录 path 为 null，避免 Collectors.toMap 出现 NPE
        return ListUtil.partition(voiceIdList, 500).stream().flatMap(subs ->
                dslContext.select(Meta.ID, Meta.PATH)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(Voice.class).stream()
        ).collect(Collectors.toMap(Voice::getId, Voice::getPath, (o1, o2) -> o2, HashMap::new));
    }

    /**
     * 根据声音ID获取存储类型与路径，参考照片模式由 file 表解析。
     *
     * @param voiceIds 声音ID
     * @return 声音ID对应存储类型与路径
     */
    @Override
    public Map<Integer, StorageTypeAndPath> voiceIdToStorageTypeAndPath(Set<Integer> voiceIds) {
        List<Integer> voiceIdList = ListUtils.valueIsNull(voiceIds);
        if (CollUtil.isEmpty(voiceIdList)) {
            return Collections.emptyMap();
        }
        // 批量查询语音记录（含 file_id 与历史 path）
        List<Voice> voices = ListUtil.partition(voiceIdList, 500).stream().flatMap(subs ->
                dslContext.select(Meta.ID, Meta.FILE_ID, Meta.PATH)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(Voice.class).stream()
        ).toList();
        // 收集关联的文件ID并批量查询 file 表
        Set<Integer> fileIds = voices.stream().map(Voice::getFileId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, StorageTypeAndPath> fileIdToStorageTypeAndPath = fileIds.isEmpty()
                ? Collections.emptyMap()
                : ListUtil.partition(new ArrayList<>(fileIds), 500).stream().flatMap(subs ->
                dslContext.select(FileMeta.ID, FileMeta.STORAGE_TYPE, FileMeta.PATH)
                        .from(FileMeta.TABLE_NAME)
                        .where(FileMeta.ID.in(subs))
                        .fetch(record -> Map.entry(record.get(FileMeta.ID),
                                new StorageTypeAndPath(
                                        ToEnumerationUtil.indexToEnum(StorageType.class,
                                                record.get(FileMeta.STORAGE_TYPE)),
                                        record.get(FileMeta.PATH))))
                        .stream()
        ).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        // 按语音ID组装存储类型与路径；历史无 file_id 的记录按本地路径兼容兜底
        return voices.stream().map(voice -> {
            if (voice.getFileId() != null) {
                StorageTypeAndPath fileInfo = fileIdToStorageTypeAndPath.get(voice.getFileId());
                return fileInfo == null ? null : Map.entry(voice.getId(), fileInfo);
            }
            if (voice.getPath() != null) {
                return Map.entry(voice.getId(), new StorageTypeAndPath(StorageType.LOCAL, voice.getPath()));
            }
            return null;
        }).filter(Objects::nonNull).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
