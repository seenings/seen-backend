package io.github.seenings.photo.service;

import java.nio.file.Path;

/**
 * 照片对象存储：把本地文件上传到对象存储（MinIO）
 *
 * @author 池老师
 */
@FunctionalInterface
public interface PhotoObjectStorage {

    /**
     * 上传本地文件到对象存储
     *
     * @param localFile  本地文件路径
     * @param objectName 对象名称（相对路径）
     * @param size       文件字节数
     */
    void upload(Path localFile, String objectName, long size);
}
