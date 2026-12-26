package io.github.seenings.file.service;

import io.github.seenings.file.model.VoiceResource;

/**
 * 语音资源：按语音 ID 从对象存储读取录音文件。
 *
 * @author 池老师
 */
public interface VoiceResourceService {

    /**
     * 根据语音 ID 获取录音资源。
     *
     * @param voiceId 语音 ID
     * @return 录音资源；记录或文件不存在时返回 null
     */
    VoiceResource voiceIdToResource(Integer voiceId);
}
