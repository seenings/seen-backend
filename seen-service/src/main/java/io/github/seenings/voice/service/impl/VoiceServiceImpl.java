package io.github.seenings.voice.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.sys.util.ListUtils;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.voice.entity.Voice;
import io.github.seenings.voice.service.IVoiceService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.SQLDataType;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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
public class VoiceServiceImpl  implements IVoiceService {

    /**
     * 语音表元数据。
     * <p>ID 声明 {@code generatedByDefaultAsIdentity()} 是 jOOQ 在 MySQL 方言下
     * 通过 JDBC {@code getGeneratedKeys()} 取回自增主键的前提，缺失则为 null。</p>
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = DSL.table("voice");
        public static final Field<Integer> ID = DSL.field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> PATH = DSL.field("path", String.class);
        public static final Field<Integer> DELETED = DSL.field("deleted", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = DSL.field("update_time", LocalDateTime.class);
        public static final Field<Long> UPDATE_USER = DSL.field("update_user", Long.class);
    }

    private final DSLContext dslContext;

    @Override
    public Integer setPath(String path, Long userId) {
        // 与原实现保持一致：仅写入 path，update_user 由数据库默认值填充
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.PATH, path)
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }

    /**
     * 根据声音ID获取相对url
     *
     * @param voiceIds 声音ID
     * @return 声音ID对应相对url
     */
    @Override
    public Map<Integer, String> voiceIdToUrl(Set<Integer> voiceIds) {
        Map<Integer, String> voiceIdToPathMap = voiceIdToPath(voiceIds);
        return voiceIdToPathMap.entrySet().stream().parallel().collect(Collectors
                .toMap(Map.Entry::getKey, n -> PublicConstant.VOICE_VERSION + n.getValue()
                        , (o1, o2) -> o2));
    }

    /**
     * 根据声音ID获取相对路径
     *
     * @param voiceIds 声音ID
     * @return 声音ID对应相对路径
     */
    @Override
    public Map<Integer, String> voiceIdToPath(Set<Integer> voiceIds) {
        List<Integer> voiceIdList = ListUtils.valueIsNull(voiceIds);
        if (CollUtil.isEmpty(voiceIdList)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(voiceIdList, 500).stream().flatMap(subs ->
                dslContext.select(Meta.ID, Meta.PATH)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(Voice.class).stream()
        ).collect(Collectors.toMap(Voice::getId, Voice::getPath, (o1, o2) -> o2));
    }
}
