package io.github.seenings.photo.model;

import java.util.List;

/**
 * 分片上传初始化结果
 *
 * @param uploadId             上传会话标识
 * @param chunkSize            服务端确认的分片大小（字节）
 * @param chunkCount           分片总数
 * @param uploadedChunkIndexes 已完成上传的分片序号（断点续传时跳过这些分片）
 * @author 池老师
 */
public record ChunkUploadInitResult(String uploadId, int chunkSize, int chunkCount, List<Integer> uploadedChunkIndexes) {
}
