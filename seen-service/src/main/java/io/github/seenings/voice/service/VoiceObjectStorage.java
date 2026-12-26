package io.github.seenings.voice.service;

import java.io.InputStream;

/**
 * 语音对象存储：把录音文件上传到 MinIO 并按对象名读取。
 *
 * @author 池老师
 */
public interface VoiceObjectStorage {

    /**
     * 上传录音流到对象存储。
     *
     * @param inputStream 录音内容流（由调用方负责关闭）
     * @param size        字节数
     * @param objectName  对象名称（相对路径）
     */
    void upload(InputStream inputStream, long size, String objectName);

    /**
     * 按对象名称读取录音流。
     *
     * @param objectName 对象名称（相对路径）
     * @return 录音输入流；对象不存在时返回 null
     */
    InputStream download(String objectName);
}
