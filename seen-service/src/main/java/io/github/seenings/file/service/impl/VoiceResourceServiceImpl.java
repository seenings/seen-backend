package io.github.seenings.file.service.impl;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.file.model.StorageTypeAndPath;
import io.github.seenings.file.model.VoiceResource;
import io.github.seenings.file.service.VoiceResourceService;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.voice.service.IVoiceService;
import io.github.seenings.voice.service.VoiceObjectStorage;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 语音资源服务：参考照片资源模式，按语音对应的存储类型读取录音流。
 *
 * @author 池老师
 */
@Slf4j
@Service
@AllArgsConstructor
public class VoiceResourceServiceImpl implements VoiceResourceService {

    /** 语音数据服务 */
    private final IVoiceService iVoiceService;

    /** 语音对象存储（MinIO） */
    private final VoiceObjectStorage voiceObjectStorage;

    /** 系统配置（仅历史本地录音兜底读取使用） */
    private final SeenConfig seenConfig;

    /**
     * 根据语音 ID 获取录音资源，优先从 MinIO 读取，历史本地记录兜底读取本地文件。
     *
     * @param voiceId 语音 ID
     * @return 录音资源，记录或文件缺失时返回 null
     */
    @Override
    public VoiceResource voiceIdToResource(Integer voiceId) {
        // 非法 ID 直接视为不存在
        if (voiceId == null) {
            return null;
        }
        StorageTypeAndPath storageTypeAndPath;
        // 查询语音与文件元数据，下游异常时返回 null 由控制器转 404
        try {
            Map<Integer, StorageTypeAndPath> map = iVoiceService.voiceIdToStorageTypeAndPath(Set.of(voiceId));
            storageTypeAndPath = map == null ? null : map.get(voiceId);
        } catch (RuntimeException e) {
            log.warn("查询语音存储信息失败，语音ID：{}", voiceId, e);
            return null;
        }
        // 记录、存储类型或路径缺失时视为语音不存在
        if (storageTypeAndPath == null || storageTypeAndPath.storageType() == null
                || storageTypeAndPath.path() == null) {
            log.warn("语音记录或路径不存在，语音ID：{}", voiceId);
            return null;
        }
        String path = storageTypeAndPath.path();
        StorageType storageType = storageTypeAndPath.storageType();
        if (storageType == StorageType.MINIO) {
            // MinIO 对象存储读取（新上传录音统一走该分支）
            try {
                InputStream inputStream = voiceObjectStorage.download(path);
                if (inputStream == null) {
                    log.warn("MinIO 录音对象不存在，语音ID：{}，对象：{}", voiceId, path);
                    return null;
                }
                return new VoiceResource(inputStream, path);
            } catch (RuntimeException e) {
                log.error("读取 MinIO 录音失败，语音ID：{}，对象：{}", voiceId, path, e);
                return null;
            }
        }
        if (storageType == StorageType.LOCAL) {
            // 兼容历史本地录音记录：仅内部读取，不再对外暴露本地静态 URL
            String fullPath = seenConfig.getPathConfig().getVoicePath() + path;
            File voiceFile = new File(fullPath);
            if (!voiceFile.exists() || !voiceFile.isFile()) {
                log.warn("历史本地录音文件不存在，语音ID：{}，路径：{}", voiceId, path);
                return null;
            }
            try {
                return new VoiceResource(new FileInputStream(fullPath), path);
            } catch (FileNotFoundException e) {
                log.warn("历史本地录音读取失败，语音ID：{}，路径：{}", voiceId, path, e);
                return null;
            }
        }
        // 其他存储类型暂不支持
        return null;
    }
}
