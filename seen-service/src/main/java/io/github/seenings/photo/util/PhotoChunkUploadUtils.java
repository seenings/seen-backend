package io.github.seenings.photo.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.photo.constant.PhotoChunkUploadConstant;

/**
 * 照片分片上传工具类：分片大小收敛、文件名清洗、上传标识校验与过期判断
 *
 * @author 池老师
 */
public final class PhotoChunkUploadUtils {

    /** 工具类禁止实例化 */
    private PhotoChunkUploadUtils() {
    }

    /**
     * 收敛客户端传入的分片大小到 [MIN_CHUNK_SIZE, MAX_CHUNK_SIZE]，为空时使用默认值
     *
     * @param requested 客户端期望的分片大小
     * @return 服务端确认的分片大小
     */
    public static long resolveChunkSize(Integer requested) {
        // 未传或非正数时使用默认分片大小
        if (requested == null || requested <= 0) {
            return PhotoChunkUploadConstant.DEFAULT_CHUNK_SIZE;
        }
        long value = requested.longValue();
        // 小于下限时提升到下限
        if (value < PhotoChunkUploadConstant.MIN_CHUNK_SIZE) {
            return PhotoChunkUploadConstant.MIN_CHUNK_SIZE;
        }
        // 大于上限时压低到上限
        if (value > PhotoChunkUploadConstant.MAX_CHUNK_SIZE) {
            return PhotoChunkUploadConstant.MAX_CHUNK_SIZE;
        }
        return value;
    }

    /**
     * 清洗文件名：去掉路径部分与非法字符，防止目录穿越与非法文件名
     *
     * @param fileName 原始文件名
     * @return 清洗后的文件名
     */
    public static String sanitizeFileName(String fileName) {
        // 空文件名直接拒绝
        if (fileName == null || fileName.isBlank()) {
            throw new SeenRuntimeException("文件名不能为空");
        }
        // 同时兼容 Windows 反斜杠与 Unix 斜杠，只保留最后一段文件名
        String name = fileName.replace('\\', '/');
        int slashIndex = name.lastIndexOf('/');
        if (slashIndex >= 0) {
            name = name.substring(slashIndex + 1);
        }
        // 替换控制字符与文件系统非法字符
        name = name.replaceAll("[\\p{Cntrl}:*?\"<>|]", "_").trim();
        // 过滤相对路径特殊名
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            throw new SeenRuntimeException("文件名不合法");
        }
        // 限制文件名长度，避免超出文件系统限制
        if (name.length() > 100) {
            name = name.substring(name.length() - 100);
        }
        return name;
    }

    /**
     * 校验上传会话标识格式
     *
     * @param uploadId 上传会话标识
     */
    public static void validateUploadId(String uploadId) {
        // 仅允许 32 位小写十六进制，杜绝路径穿越
        if (uploadId == null || !PhotoChunkUploadConstant.UPLOAD_ID_PATTERN.matcher(uploadId).matches()) {
            throw new SeenRuntimeException("上传标识不合法");
        }
    }

    /**
     * 判断目录是否已超过保留时长
     *
     * @param dir      目录
     * @param deadline 过期时间戳（毫秒）
     * @return 是否过期
     */
    public static boolean isExpired(Path dir, long deadline) {
        try {
            // 以目录最后修改时间判断是否过期
            return Files.getLastModifiedTime(dir).toMillis() < deadline;
        } catch (IOException e) {
            // 读取失败时按未过期处理
            return false;
        }
    }
}
