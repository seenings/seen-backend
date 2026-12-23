package io.github.seenings.photo.service.impl;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.RandomUtil;
import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.photo.http.HttpPhotoService;
import io.github.seenings.photo.model.ChunkUploadInitParam;
import io.github.seenings.photo.model.ChunkUploadInitResult;
import io.github.seenings.photo.service.PhotoChunkUploadService;
import io.github.seenings.photo.service.PhotoObjectStorage;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.time.component.NowComponent;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

/**
 * 照片分片上传服务实现：分片先落盘到临时目录，全部分片到齐后按序合并、上传对象存储并写照片记录
 *
 * @author 池老师
 */
@Slf4j
@Service
@AllArgsConstructor
public class PhotoChunkUploadServiceImpl implements PhotoChunkUploadService {

    /** 默认分片大小：2MB */
    public static final long DEFAULT_CHUNK_SIZE = 2L * 1024 * 1024;

    /** 最小分片大小：256KB */
    public static final long MIN_CHUNK_SIZE = 256L * 1024;

    /** 最大分片大小：8MB */
    public static final long MAX_CHUNK_SIZE = 8L * 1024 * 1024;

    /** 单文件最大大小：100MB（与 multipart 配置保持一致） */
    public static final long MAX_FILE_SIZE = 100L * 1024 * 1024;

    /** 分片临时目录保留时长：24 小时 */
    private static final long EXPIRE_MILLIS = 24L * 60 * 60 * 1000;

    /** 上传会话标识格式：32 位小写十六进制（UUID 去横线），用于防止路径穿越 */
    private static final Pattern UPLOAD_ID_PATTERN = Pattern.compile("^[0-9a-f]{32}$");

    /** 会话元数据文件名 */
    private static final String META_FILE_NAME = "meta.json";

    /** 系统配置 */
    private final SeenConfig seenConfig;

    /** 当前时间组件 */
    private final NowComponent nowComponent;

    /** 照片远程服务 */
    private final HttpPhotoService httpPhotoService;

    /** 对象存储 */
    private final PhotoObjectStorage photoObjectStorage;

    /**
     * JSON 工具（自行创建，避免与 Spring Boot 4 自动配置的 Jackson 3 ObjectMapper 冲突）
     */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 初始化分片上传会话
     *
     * @param userId 当前用户ID
     * @param param  初始化参数
     * @return 上传会话信息
     */
    @Override
    public ChunkUploadInitResult init(Long userId, ChunkUploadInitParam param) {
        // 校验登录用户
        if (userId == null) {
            throw new SeenRuntimeException("用户不存在");
        }
        // 校验初始化参数
        if (param == null) {
            throw new SeenRuntimeException("上传参数不能为空");
        }
        // 清洗文件名，去掉路径部分与非法字符
        String cleanName = sanitizeFileName(param.fileName());
        // 校验文件大小，空文件不允许上传
        long fileSize = param.fileSize() == null ? 0L : param.fileSize();
        if (fileSize <= 0) {
            throw new SeenRuntimeException("文件为空");
        }
        // 超过单文件上限时拒绝，提示客户端压缩后再传
        if (fileSize > MAX_FILE_SIZE) {
            throw new SeenRuntimeException("文件不能超过" + (MAX_FILE_SIZE / 1024 / 1024) + "MB");
        }
        // 收敛分片大小并计算分片总数
        long chunkSize = resolveChunkSize(param.chunkSize());
        int chunkCount = (int) ((fileSize + chunkSize - 1) / chunkSize);
        // 生成上传会话标识
        String uploadId = UUID.randomUUID().toString().replace("-", "");
        // 顺带清理过期的分片目录，避免临时文件无限堆积
        cleanExpiredChunks();
        // 创建会话目录并写入元数据
        Path dir = chunkDir(uploadId);
        try {
            Files.createDirectories(dir);
            ChunkMeta meta = new ChunkMeta();
            meta.setUserId(userId);
            meta.setFileName(cleanName);
            meta.setFileSize(fileSize);
            meta.setChunkSize(chunkSize);
            meta.setChunkCount(chunkCount);
            meta.setCreateTimeMillis(System.currentTimeMillis());
            objectMapper.writeValue(dir.resolve(META_FILE_NAME).toFile(), meta);
        } catch (IOException e) {
            // 初始化失败时统一转为业务异常
            log.error("初始化分片上传失败，用户：{}，文件名：{}", userId, cleanName, e);
            throw new SeenRuntimeException("初始化分片上传失败", e);
        }
        // 新会话没有已上传分片
        return new ChunkUploadInitResult(uploadId, (int) chunkSize, chunkCount, List.of());
    }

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
    @Override
    public boolean uploadChunk(Long userId, String uploadId, Integer chunkIndex, InputStream inputStream, long size) {
        // 校验上传标识格式，防止路径穿越
        validateUploadId(uploadId);
        // 校验分片序号与分片内容
        if (chunkIndex == null) {
            throw new SeenRuntimeException("分片序号不能为空");
        }
        if (inputStream == null || size <= 0) {
            throw new SeenRuntimeException("分片内容为空");
        }
        // 读取并校验会话信息（存在性、归属用户）
        ChunkMeta meta = requireMeta(userId, uploadId);
        // 校验分片序号范围
        if (chunkIndex < 0 || chunkIndex >= meta.getChunkCount()) {
            throw new SeenRuntimeException("分片序号不合法");
        }
        // 校验分片大小不超过约定分片大小
        if (size > meta.getChunkSize()) {
            throw new SeenRuntimeException("分片大小超出限制");
        }
        Path dir = chunkDir(uploadId);
        // 先写临时文件再原子改名，避免合并时读到写了一半的分片
        Path tempFile = dir.resolve(chunkIndex + ".part.tmp");
        Path targetFile = dir.resolve(chunkIndex + ".part");
        try {
            Files.createDirectories(dir);
            // 写入临时分片文件
            Files.copy(inputStream, tempFile, StandardCopyOption.REPLACE_EXISTING);
            // 优先使用原子移动替换正式分片
            try {
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                // 文件系统不支持原子移动时退化为普通移动
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
            }

            // 更新会话目录修改时间，避免上传过程中被过期清理
            Files.setLastModifiedTime(dir, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException e) {
            // 保存分片失败时清理临时文件并返回业务异常
            log.error("保存分片失败，上传ID：{}，分片序号：{}", uploadId, chunkIndex, e);
            throw new SeenRuntimeException("保存分片失败", e);
        }
        return true;
    }

    /**
     * 合并分片、上传对象存储并写入照片记录
     *
     * @param userId   当前用户ID
     * @param uploadId 上传会话标识
     * @return 照片ID
     */
    @Override
    public Integer merge(Long userId, String uploadId) {
        // 校验上传标识格式，防止路径穿越
        validateUploadId(uploadId);
        // 读取并校验会话信息（存在性、归属用户）
        ChunkMeta meta = requireMeta(userId, uploadId);
        Path dir = chunkDir(uploadId);
        // 找出尚未上传的分片序号，缺片时直接提示
        List<Integer> missingIndexes = IntStream.range(0, meta.getChunkCount())
                .filter(index -> !Files.isRegularFile(dir.resolve(index + ".part")))
                .boxed()
                .collect(Collectors.toList());
        if (!missingIndexes.isEmpty()) {
            throw new SeenRuntimeException("分片不完整，缺少分片：" + missingIndexes);
        }
        // 清洗文件名并按与直传一致的规则生成最终文件名
        String cleanName = sanitizeFileName(meta.getFileName());
        String date = nowComponent.nowToBasicIsoDate();
        String fileName = nowComponent.nowToSeventeenFormatDate() + "-" + RandomUtil.randomNumbers(4) + "-" + cleanName;
        // 本地落盘路径（照片目录下按日期分目录）与对象存储路径
        Path localFile = Paths.get(seenConfig.getPathConfig().getPhotoPath(), date, fileName).normalize();
        String minioPath = date + "-" + fileName;
        try {
            // 创建目标目录并按分片序号顺序拼接文件
            Files.createDirectories(localFile.getParent());
            try (OutputStream outputStream = new BufferedOutputStream(Files.newOutputStream(localFile))) {
                for (int index = 0; index < meta.getChunkCount(); index++) {
                    Files.copy(dir.resolve(index + ".part"), outputStream);
                }
            }
            // 校验合并后的文件大小与申请时一致，防止缺片或篡改
            long mergedSize = Files.size(localFile);
            if (mergedSize != meta.getFileSize()) {
                Files.deleteIfExists(localFile);
                throw new SeenRuntimeException("文件合并大小与原文件不一致，请重新上传");
            }
            // 上传对象存储并写入照片记录
            Integer photoId = savePhotoFile(userId, localFile, minioPath, mergedSize);
            // 合并成功后删除临时分片目录
            FileUtil.del(dir.toFile());
            return photoId;
        } catch (SeenRuntimeException e) {
            // 业务异常直接向上抛出
            throw e;
        } catch (IOException e) {
            // IO 异常转为中文业务提示
            log.error("合并分片失败，上传ID：{}", uploadId, e);
            throw new SeenRuntimeException("合并分片失败", e);
        }
    }

    /**
     * 保存已落盘的照片文件：上传对象存储并写入照片记录
     *
     * @param userId    当前用户ID
     * @param localFile 本地文件路径
     * @param minioPath 对象存储路径
     * @param size      文件字节数
     * @return 照片ID
     */
    @Override
    public Integer savePhotoFile(Long userId, Path localFile, String minioPath, long size) {
        // 先上传到对象存储
        photoObjectStorage.upload(localFile, minioPath, size);
        // 再写入照片记录获取照片ID
        Integer photoId = httpPhotoService.setPathByMinio(minioPath, userId);
        if (photoId == null) {
            throw new SeenRuntimeException("保存照片记录失败");
        }
        return photoId;
    }

    /**
     * 收敛客户端传入的分片大小到 [MIN_CHUNK_SIZE, MAX_CHUNK_SIZE]，为空时使用默认值
     *
     * @param requested 客户端期望的分片大小
     * @return 服务端确认的分片大小
     */
    private static long resolveChunkSize(Integer requested) {
        // 未传或非正数时使用默认分片大小
        if (requested == null || requested <= 0) {
            return DEFAULT_CHUNK_SIZE;
        }
        long value = requested.longValue();
        // 小于下限时提升到下限
        if (value < MIN_CHUNK_SIZE) {
            return MIN_CHUNK_SIZE;
        }
        // 大于上限时压低到上限
        if (value > MAX_CHUNK_SIZE) {
            return MAX_CHUNK_SIZE;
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
    private static void validateUploadId(String uploadId) {
        // 仅允许 32 位小写十六进制，杜绝路径穿越
        if (uploadId == null || !UPLOAD_ID_PATTERN.matcher(uploadId).matches()) {
            throw new SeenRuntimeException("上传标识不合法");
        }
    }

    /**
     * 读取会话元数据并校验存在性与归属用户
     *
     * @param userId   当前用户ID
     * @param uploadId 上传会话标识
     * @return 会话元数据
     */
    private ChunkMeta requireMeta(Long userId, String uploadId) {
        Path metaFile = chunkDir(uploadId).resolve(META_FILE_NAME);
        // 元数据不存在时视为会话不存在或已过期
        if (!Files.isRegularFile(metaFile)) {
            throw new SeenRuntimeException("上传会话不存在或已过期");
        }
        ChunkMeta meta;
        try {
            // 读取元数据 JSON
            meta = objectMapper.readValue(metaFile.toFile(), ChunkMeta.class);
        } catch (IOException e) {
            // 元数据损坏时提示重新上传
            throw new SeenRuntimeException("上传会话信息损坏，请重新上传", e);
        }
        // 元数据字段缺失时视为损坏
        if (meta == null || meta.getChunkCount() <= 0 || meta.getChunkSize() <= 0) {
            throw new SeenRuntimeException("上传会话信息损坏，请重新上传");
        }
        // 校验会话归属当前用户，避免越权操作他人上传
        if (userId == null || !Objects.equals(meta.getUserId(), userId)) {
            throw new SeenRuntimeException("无权操作该上传会话");
        }
        return meta;
    }

    /**
     * 上传会话目录
     *
     * @param uploadId 上传会话标识
     * @return 会话目录路径
     */
    private Path chunkDir(String uploadId) {
        return chunkRoot().resolve(uploadId);
    }

    /**
     * 分片临时根目录：放在照片目录同级，避免被静态资源映射直接访问
     *
     * @return 分片根目录
     */
    private Path chunkRoot() {
        Path photoRoot = Paths.get(seenConfig.getPathConfig().getPhotoPath()).toAbsolutePath().normalize();
        return photoRoot.resolveSibling(".photo-chunk");
    }

    /**
     * 清理超过保留时长的分片目录，清理失败只记日志不影响主流程
     */
    private void cleanExpiredChunks() {
        Path root = chunkRoot();
        // 根目录不存在时无需清理
        if (!Files.isDirectory(root)) {
            return;
        }
        long deadline = System.currentTimeMillis() - EXPIRE_MILLIS;
        try (Stream<Path> stream = Files.list(root)) {
            // 仅处理超过保留时长的会话目录
            stream.filter(Files::isDirectory).filter(dir -> isExpired(dir, deadline)).forEach(dir -> {
                try {
                    // 递归删除过期会话目录
                    FileUtil.del(dir.toFile());
                } catch (Exception e) {
                    // 清理失败仅记录日志
                    log.warn("清理过期分片目录失败：{}", dir, e);
                }
            });
        } catch (IOException e) {
            // 扫描失败仅记录日志
            log.warn("扫描过期分片目录失败：{}", root, e);
        }
    }

    /**
     * 判断目录是否已超过保留时长
     *
     * @param dir      目录
     * @param deadline 过期时间戳（毫秒）
     * @return 是否过期
     */
    private static boolean isExpired(Path dir, long deadline) {
        try {
            // 以目录最后修改时间判断是否过期
            return Files.getLastModifiedTime(dir).toMillis() < deadline;
        } catch (IOException e) {
            // 读取失败时按未过期处理
            return false;
        }
    }

    /**
     * 分片上传会话元数据
     */
    @Data
    public static class ChunkMeta {

        /** 用户ID */
        private Long userId;

        /** 原始文件名 */
        private String fileName;

        /** 文件总字节数 */
        private long fileSize;

        /** 分片大小（字节） */
        private long chunkSize;

        /** 分片总数 */
        private int chunkCount;

        /** 会话创建时间戳（毫秒） */
        private long createTimeMillis;
    }
}
