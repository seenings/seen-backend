package io.github.seenings.voice.controller;

import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import cn.hutool.core.net.URLDecoder;
import cn.hutool.core.util.RandomUtil;
import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.photo.util.PhotoChunkUploadUtils;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.time.component.NowComponent;
import io.github.seenings.voice.entity.Voice;
import io.github.seenings.voice.service.IVoiceService;
import io.github.seenings.voice.service.VoiceObjectStorage;
import io.github.seenings.voice.service.impl.VoiceServiceImpl;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.multipart.MultipartFile;

/**
 * 语音 前端控制器（录音文件统一存入 MinIO，读取、存库参考照片模式）
 *
 * @author 池老师
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "voice/voice")
public class VoiceController {
    private final IVoiceService iVoiceService;

    private final DSLContext dslContext;

    /**
     * 当前时间组件
     */
    private final NowComponent nowComponent;

    /**
     * 语音对象存储（MinIO）
     */
    private final VoiceObjectStorage voiceObjectStorage;

    /**
     * 上传录音：先上传到 MinIO，再按照片模式写入 file 与 voice 记录。
     *
     * @param file   录音文件
     * @param userId 当前用户ID
     * @return 语音ID
     */
    @PostMapping("upload")
    public R<Integer> upload(MultipartFile file, @SessionAttribute(PublicConstant.USER_ID) Long userId) {
        // 空文件直接拒绝
        if (file == null || file.isEmpty()) {
            String msg = "文件为空。";
            log.error(msg);
            return ResUtils.error(msg);
        }
        // 解码并清洗文件名，防止路径穿越与非法对象名
        String cleanName;
        try {
            cleanName = PhotoChunkUploadUtils.sanitizeFileName(decodeFileName(file.getOriginalFilename()));
        } catch (SeenRuntimeException e) {
            log.warn("上传录音文件名不合法：{}", file.getOriginalFilename());
            return ResUtils.error(e.getMessage());
        }
        // 生成与照片一致的对象名：日期-时间戳随机数-文件名
        String objectName = nowComponent.nowToBasicIsoDate() + "-"
                + nowComponent.nowToSeventeenFormatDate() + "-"
                + RandomUtil.randomNumbers(4) + "-" + cleanName;
        try (InputStream inputStream = file.getInputStream()) {
            // 上传录音到 MinIO（自动建桶，不落本地磁盘）
            voiceObjectStorage.upload(inputStream, file.getSize(), objectName);
        } catch (IOException e) {
            log.error("读取上传录音失败，对象名：{}", objectName, e);
            return ResUtils.error("读取录音文件失败");
        } catch (SeenRuntimeException e) {
            log.error("上传录音到对象存储失败，对象名：{}", objectName, e);
            return ResUtils.error(e.getMessage());
        }
        // 参考照片模式：先写 file 记录（storage_type=MINIO），再写 voice 记录关联 file_id
        Integer fileId = iVoiceService.setFile(StorageType.MINIO, objectName, cleanName);
        if (fileId == null) {
            log.error("保存录音文件记录失败，对象名：{}", objectName);
            return ResUtils.error("保存录音文件记录失败");
        }
        Integer voiceId = iVoiceService.setFileId(fileId, objectName);
        if (voiceId == null) {
            log.error("保存录音记录失败，文件ID：{}", fileId);
            return ResUtils.error("保存录音记录失败");
        }
        return ResUtils.ok(voiceId);
    }

    @PostMapping
    public R<Voice> post(@RequestBody Voice entity) {
        Map<Field<?>, Object> values = nonNullValues(entity);
        if (!values.isEmpty()) {
            Integer id = dslContext.insertInto(VoiceServiceImpl.Meta.TABLE_NAME,
                            values.keySet().toArray(new Field<?>[0]))
                    .values(values.values().toArray())
                    .returningResult(VoiceServiceImpl.Meta.ID)
                    .fetchOptional().map(r -> r.get(VoiceServiceImpl.Meta.ID)).orElse(null);
            entity.setId(id);
        }
        return ResUtils.ok(entity);
    }

    @PutMapping
    public R<Voice> put(@RequestBody Voice entity) {
        updateById(entity);
        return ResUtils.ok(entity);
    }

    @GetMapping("{id}")
    public R<Voice> get(@PathVariable Serializable id) {
        return ResUtils.ok(selectById(id));
    }

    /**
     * 根据声音ID获取录音资源读取接口地址（不再返回本地静态路径）
     *
     * @param voiceIds 声音ID
     * @return 声音ID对应接口地址
     */
    @PostMapping("voice-id-to-url")
    public R<Map<Integer, String>> voiceIdToUrl(@RequestBody Set<Integer> voiceIds) {
        return ResUtils.ok(iVoiceService.voiceIdToUrl(voiceIds));
    }

    @DeleteMapping("{id}")
    public R<Voice> del(@PathVariable Serializable id) {
        Voice entity = new Voice();
        entity.setId(toIntId(id));
        entity.setDeleted(1);
        boolean b = updateById(entity) > 0;
        return b ? ResUtils.ok(selectById(id)) : ResUtils.error(entity, "删除语音失败");
    }

    /**
     * 解码 multipart 文件名：含百分号编码时解码，解码失败退回原始名称
     *
     * @param rawName 原始文件名
     * @return 解码后的文件名
     */
    private static String decodeFileName(String rawName) {
        // 文件名为空时原样返回，由文件名清洗逻辑拒绝
        if (rawName == null || rawName.isBlank()) {
            return rawName;
        }
        try {
            // 仅在文件名包含百分号时进行 URL 解码
            return rawName.contains("%") ? URLDecoder.decode(rawName, StandardCharsets.UTF_8) : rawName;
        } catch (RuntimeException e) {
            // 解码失败时退回原始文件名
            return rawName;
        }
    }

    /**
     * 按主键更新，对齐原 MyBatis-Plus {@code updateById} 的「仅更新非 null 字段」语义。
     */
    private int updateById(Voice entity) {
        Map<Field<?>, Object> values = nonNullValues(entity);
        if (values.isEmpty() || entity.getId() == null) {
            return 0;
        }
        return dslContext.update(VoiceServiceImpl.Meta.TABLE_NAME)
                .set(values)
                .where(VoiceServiceImpl.Meta.ID.eq(entity.getId()))
                .execute();
    }

    private Voice selectById(Serializable id) {
        Integer intId = toIntId(id);
        if (intId == null) {
            return null;
        }
        return dslContext.selectFrom(VoiceServiceImpl.Meta.TABLE_NAME)
                .where(VoiceServiceImpl.Meta.ID.eq(intId))
                .fetchOneInto(Voice.class);
    }

    private static Map<Field<?>, Object> nonNullValues(Voice entity) {
        Map<Field<?>, Object> values = new LinkedHashMap<>();
        if (entity.getFileId() != null) {
            values.put(VoiceServiceImpl.Meta.FILE_ID, entity.getFileId());
        }
        if (entity.getPath() != null) {
            values.put(VoiceServiceImpl.Meta.PATH, entity.getPath());
        }
        if (entity.getDeleted() != null) {
            values.put(VoiceServiceImpl.Meta.DELETED, entity.getDeleted());
        }
        if (entity.getUpdateTime() != null) {
            values.put(VoiceServiceImpl.Meta.UPDATE_TIME, entity.getUpdateTime());
        }
        if (entity.getUpdateUser() != null) {
            values.put(VoiceServiceImpl.Meta.UPDATE_USER, entity.getUpdateUser());
        }
        return values;
    }

    private static Integer toIntId(Serializable id) {
        if (id == null) {
            return null;
        }
        if (id instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.valueOf(id.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
