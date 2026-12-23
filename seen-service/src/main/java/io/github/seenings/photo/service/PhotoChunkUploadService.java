package io.github.seenings.photo.service;

import java.io.InputStream;
import java.nio.file.Path;

import io.github.seenings.photo.model.ChunkUploadInitParam;
import io.github.seenings.photo.model.ChunkUploadInitResult;

/**
 * 照片分片上传服务
 *
 * @author 池老师
 */
public interface PhotoChunkUploadService {

    /**
     * 初始化分片上传会话
     *
     * @param userId 当前用户ID
     * @param param  初始化参数
     * @return 上传会话信息
     */
    ChunkUploadInitResult init(Long userId, ChunkUploadInitParam param);

    /**
     * 上传单个分片
     *
     * @param userId      当前用户ID
     * @param uploadId    上传会话标识
     * @param chunkIndex  分片序号（从 0 开始）
     * @param inputStream 分片内容流
     * @param size        分片字节数
     * @return 是否保存成功
     */
    boolean uploadChunk(Long userId, String uploadId, Integer chunkIndex, InputStream inputStream, long size);

    /**
     * 合并分片、上传对象存储并写入照片记录
     *
     * @param userId   当前用户ID
     * @param uploadId 上传会话标识
     * @return 照片ID
     */
    Integer merge(Long userId, String uploadId);

    /**
     * 保存已落盘的照片文件：上传对象存储并写入照片记录
     *
     * @param userId    当前用户ID
     * @param localFile 本地文件路径
     * @param minioPath 对象存储路径
     * @param size      文件字节数
     * @return 照片ID
     */
    Integer savePhotoFile(Long userId, Path localFile, String minioPath, long size);
}
