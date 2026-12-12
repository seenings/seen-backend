package io.github.seenings.voice.controller;

import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import io.github.seenings.time.component.NowComponent;
import lombok.AllArgsConstructor;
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

import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.voice.entity.Voice;
import io.github.seenings.voice.service.IVoiceService;
import io.github.seenings.voice.service.impl.VoiceServiceImpl;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.net.URLDecoder;
import cn.hutool.core.util.RandomUtil;
import lombok.extern.slf4j.Slf4j;

/**
 * 语音 前端控制器
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "voice/voice")
public class VoiceController {
    private final IVoiceService iVoiceService;

    private final DSLContext dslContext;

    private final SeenConfig seenConfig;
    /**
     * 当前时间组件
     */
    private final NowComponent nowComponent;

    @PostMapping("upload")
    public R<Integer> upload(MultipartFile file, @SessionAttribute(PublicConstant.USER_ID) Long userId) {
        if (file == null || file.isEmpty()) {
            String msg = "文件为空。";
            log.error(msg);
            return ResUtils.error(msg);
        }

        String originalFilename = URLDecoder.decode(file.getOriginalFilename(), StandardCharsets.UTF_8);
        String relativePath = nowComponent.nowToBasicIsoDate() + File.separator + nowComponent.nowToSeventeenFormatDate() + "-" + RandomUtil.randomNumbers(4) + "-" + originalFilename;
        String realPath = seenConfig.getPathConfig().getVoicePath() + relativePath;
        try {
            FileUtil.writeFromStream(file.getInputStream(), Paths.get(realPath).toFile());
        } catch (IOException e) {
            log.error("", e);
            return ResUtils.error(e.getMessage());
        }
        Integer pathId = iVoiceService.setPath(relativePath, userId);
        return ResUtils.ok(pathId);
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
     * 根据声音ID获取相对url
     *
     * @param voiceIds 声音ID
     * @return 声音ID对应相对url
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
