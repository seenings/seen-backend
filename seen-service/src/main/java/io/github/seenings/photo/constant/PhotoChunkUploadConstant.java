package io.github.seenings.photo.constant;

import java.util.regex.Pattern;

/**
 * 照片分片上传常量：分片大小、文件上限、会话目录与元数据约定
 *
 * @author 池老师
 */
public final class PhotoChunkUploadConstant {

    /** 默认分片大小：512KB（不超过 Spring Boot 默认 multipart 单文件上限 1MB） */
    public static final long DEFAULT_CHUNK_SIZE = 512L * 1024;

    /** 最小分片大小：256KB */
    public static final long MIN_CHUNK_SIZE = 256L * 1024;

    /** 最大分片大小：1MB（等于 Spring Boot 默认 multipart 单文件上限，分片不可超过该值） */
    public static final long MAX_CHUNK_SIZE = 1024L * 1024;

    /** 单文件最大大小：100MB（业务上限，不再依赖 multipart 配置） */
    public static final long MAX_FILE_SIZE = 100L * 1024 * 1024;

    /** 分片临时目录保留时长：24 小时 */
    public static final long EXPIRE_MILLIS = 24L * 60 * 60 * 1000;

    /** 上传会话标识格式：32 位小写十六进制（UUID 去横线），用于防止路径穿越 */
    public static final Pattern UPLOAD_ID_PATTERN = Pattern.compile("^[0-9a-f]{32}$");

    /** 会话元数据文件名 */
    public static final String META_FILE_NAME = "meta.json";

    /** 分片临时根目录名称：放在照片目录同级，避免被静态资源映射直接访问 */
    public static final String CHUNK_ROOT_DIR_NAME = ".photo-chunk";

    /** 常量类禁止实例化 */
    private PhotoChunkUploadConstant() {
    }
}
