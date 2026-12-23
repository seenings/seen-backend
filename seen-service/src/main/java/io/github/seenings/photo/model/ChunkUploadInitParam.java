package io.github.seenings.photo.model;

/**
 * 分片上传初始化参数
 *
 * @param fileName  原始文件名
 * @param fileSize  文件总字节数
 * @param chunkSize 期望的分片大小（字节），可为空，由服务端按范围收敛
 * @author 池老师
 */
public record ChunkUploadInitParam(String fileName, Long fileSize, Integer chunkSize) {
}
