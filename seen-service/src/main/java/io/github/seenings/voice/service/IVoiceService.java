package io.github.seenings.voice.service;

import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.file.model.StorageTypeAndPath;

import java.util.Map;
import java.util.Set;

/**
 * <p>
 * 语音 服务类
 * </p>
 *
 * @author chixh
 * @since 2021-07-25
 */
public interface IVoiceService {

    Integer setPath(String path, Long userId);

    /**
     * 写入文件记录（参考照片模式）。
     *
     * @param storageType 存储类型
     * @param path        对象路径
     * @param name        文件名
     * @return 文件ID
     */
    Integer setFile(StorageType storageType, String path, String name);

    /**
     * 写入语音记录并关联文件ID，path 同步保存对象路径（对齐历史表非空约束）。
     *
     * @param fileId 文件ID
     * @param path   对象路径
     * @return 语音ID
     */
    Integer setFileId(Integer fileId, String path);

    Map<Integer, String> voiceIdToUrl(Set<Integer> voiceIds);

    Map<Integer, String> voiceIdToPath(Set<Integer> voiceIds);

    /**
     * 根据声音ID获取存储类型与路径。
     *
     * @param voiceIds 声音ID
     * @return 声音ID对应存储类型与路径
     */
    Map<Integer, StorageTypeAndPath> voiceIdToStorageTypeAndPath(Set<Integer> voiceIds);
}
