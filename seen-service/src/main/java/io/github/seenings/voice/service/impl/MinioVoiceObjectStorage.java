package io.github.seenings.voice.service.impl;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.springframework.stereotype.Component;

import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.photo.constant.MinioConstant;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenMinioConfig;
import io.github.seenings.voice.service.VoiceObjectStorage;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.ErrorResponseException;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 基于 MinIO 的语音对象存储实现（参考照片模式，独立 seen-voice 桶）。
 *
 * @author 池老师
 */
@Slf4j
@Component
@AllArgsConstructor
public class MinioVoiceObjectStorage implements VoiceObjectStorage {

    /** 系统配置 */
    private final SeenConfig seenConfig;

    /**
     * 上传录音流到 MinIO 指定桶，桶不存在时自动创建。
     *
     * @param inputStream 录音内容流
     * @param size        字节数
     * @param objectName  对象名称
     */
    @Override
    public void upload(InputStream inputStream, long size, String objectName) {
        // 读取 MinIO 连接配置
        SeenMinioConfig minioConfig = seenConfig.getSeenMinioConfig();
        // 创建客户端并在使用完毕后自动关闭
        try (MinioClient minioClient = MinioClient.builder().endpoint(minioConfig.getEndpoint())
                .credentials(minioConfig.getAccessKey(), minioConfig.getSecretKey()).build()) {
            // 桶不存在时自动创建，与照片上传保持一致
            boolean found = minioClient.bucketExists(BucketExistsArgs.builder()
                    .bucket(MinioConstant.VOICE_BUCKET_NAME).build());
            if (!found) {
                minioClient.makeBucket(MakeBucketArgs.builder()
                        .bucket(MinioConstant.VOICE_BUCKET_NAME).build());
            }
            // 按已知字节数上传，避免 unknown size 导致的小文件分片开销
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(MinioConstant.VOICE_BUCKET_NAME)
                    .object(objectName)
                    .stream(inputStream, size, -1L)
                    .build());
        } catch (Exception e) {
            // 统一转成业务异常，由控制器转换为中文提示
            log.error("上传录音到对象存储失败，对象名：{}", objectName, e);
            throw new SeenRuntimeException("录音上传到对象存储失败", e);
        }
    }

    /**
     * 从 MinIO 读取录音流，对象不存在时返回 null。
     *
     * @param objectName 对象名称
     * @return 录音输入流或 null
     */
    @Override
    public InputStream download(String objectName) {
        // 读取 MinIO 连接配置
        SeenMinioConfig minioConfig = seenConfig.getSeenMinioConfig();
        // 创建客户端读取对象；录音文件较小，直接读入内存后关闭连接，避免流与客户端生命周期绑定
        try (MinioClient minioClient = MinioClient.builder().endpoint(minioConfig.getEndpoint())
                .credentials(minioConfig.getAccessKey(), minioConfig.getSecretKey()).build();
             GetObjectResponse response = minioClient.getObject(GetObjectArgs.builder()
                     .bucket(MinioConstant.VOICE_BUCKET_NAME)
                     .object(objectName)
                     .build())) {
            if (response == null) {
                return null;
            }
            return new ByteArrayInputStream(response.readAllBytes());
        } catch (ErrorResponseException e) {
            // NoSuchKey 等情况视为录音不存在，由上层返回 404
            log.warn("录音对象不存在，桶：{}，对象名：{}", MinioConstant.VOICE_BUCKET_NAME, objectName);
            return null;
        } catch (IOException e) {
            // 对象内容读取失败按不存在处理
            log.warn("录音对象读取失败，桶：{}，对象名：{}", MinioConstant.VOICE_BUCKET_NAME, objectName, e);
            return null;
        } catch (Exception e) {
            // 连接异常等基础设施问题转为业务异常
            log.error("读取录音对象失败，桶：{}，对象名：{}", MinioConstant.VOICE_BUCKET_NAME, objectName, e);
            throw new SeenRuntimeException("读取录音对象存储失败", e);
        }
    }
}
