package io.github.seenings.photo.service.impl;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.stereotype.Component;

import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.photo.constant.MinioConstant;
import io.github.seenings.photo.service.PhotoObjectStorage;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenMinioConfig;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 基于 MinIO 的照片对象存储实现
 *
 * @author 池老师
 */
@Slf4j
@Component
@AllArgsConstructor
public class MinioPhotoObjectStorage implements PhotoObjectStorage {

    /**
     * 系统配置
     */
    private final SeenConfig seenConfig;

    /**
     * 上传本地文件到 MinIO 指定桶
     *
     * @param localFile  本地文件路径
     * @param objectName 对象名称
     * @param size       文件字节数
     */
    @Override
    public void upload(Path localFile, String objectName, long size) {
        // 读取 MinIO 连接配置
        SeenMinioConfig seenMinioConfig = seenConfig.getSeenMinioConfig();
        // 创建客户端并在使用完毕后自动关闭
        try (MinioClient minioClient = MinioClient.builder().endpoint(seenMinioConfig.getEndpoint())
                .credentials(seenMinioConfig.getAccessKey(), seenMinioConfig.getSecretKey()).build()) {
            // 检查桶是否存在，不存在时自动创建
            boolean found = minioClient.bucketExists(BucketExistsArgs.builder().bucket(MinioConstant.BUCKET_NAME).build());
            if (!found) {
                log.warn("Bucket '{}' not exists, Make a new bucket called '{}'", MinioConstant.BUCKET_NAME, MinioConstant.BUCKET_NAME);
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(MinioConstant.BUCKET_NAME).build());
            }
            // 读取本地文件并上传到对象存储
            try (InputStream inputStream = Files.newInputStream(localFile)) {
                minioClient.putObject(PutObjectArgs.builder().bucket(MinioConstant.BUCKET_NAME).stream(inputStream, size, -1L)
                        .object(objectName).build());
            }
        } catch (Exception e) {
            // 统一转换为业务异常，由控制层转换为中文错误提示
            log.error("上传对象存储失败，文件：{}，对象名：{}", localFile, objectName, e);
            throw new SeenRuntimeException("文件上传到对象存储失败", e);
        }
    }
}
