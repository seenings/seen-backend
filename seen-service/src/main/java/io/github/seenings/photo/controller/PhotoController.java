package io.github.seenings.photo.controller;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.multipart.MultipartFile;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.net.URLDecoder;
import cn.hutool.core.util.RandomUtil;
import io.github.seenings.common.exception.SeenRuntimeException;
import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.photo.constant.PhotoChunkUploadConstant;
import io.github.seenings.photo.http.HttpPhotoService;
import io.github.seenings.photo.model.ChunkUploadInitParam;
import io.github.seenings.photo.model.ChunkUploadInitResult;
import io.github.seenings.photo.service.PhotoChunkUploadService;
import io.github.seenings.photo.util.PhotoChunkUploadUtils;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.time.component.NowComponent;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * <p>
 * 图像 前端控制器
 * </p>
 *
 * @author 池老师
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "photo/photo")
public class PhotoController {

    private HttpPhotoService httpPhotoService;

    private SeenConfig seenConfig;
    /**
     * 当前时间组件
     */
    private NowComponent nowComponent;
    /**
     * 分片上传服务
     */
    private PhotoChunkUploadService photoChunkUploadService;

    /**
     * 单文件直传（兼容小文件与旧版客户端）
     *
     * @param userId 当前用户ID
     * @param file   上传文件
     * @return 照片ID
     */
    @PostMapping("upload")
    public R<Integer> upload(@SessionAttribute(PublicConstant.USER_ID) Long userId, MultipartFile file) {
        // 空文件直接拒绝
        if (file == null || file.isEmpty()) {
            String msg = "文件为空。";
            log.error(msg);
            return ResUtils.error(msg);
        }
        // 解码并清洗文件名，防止路径穿越与空文件名导致的空指针
        String cleanName;
        try {
            cleanName = PhotoChunkUploadUtils.sanitizeFileName(decodeFileName(file.getOriginalFilename()));
        } catch (SeenRuntimeException e) {
            log.warn("上传文件名不合法：{}", file.getOriginalFilename());
            return ResUtils.error(e.getMessage());
        }
        // 超过单文件上限时拒绝
        long size = file.getSize();
        if (size > PhotoChunkUploadConstant.MAX_FILE_SIZE) {
            return ResUtils.error("文件不能超过" + (PhotoChunkUploadConstant.MAX_FILE_SIZE / 1024 / 1024) + "MB");
        }
        // 按日期分目录保存本地文件，对象存储使用「日期-文件名」作为对象名
        String date = nowComponent.nowToBasicIsoDate();
        String fileName = nowComponent.nowToSeventeenFormatDate() + "-" + RandomUtil.randomNumbers(4) + "-" + cleanName;
        String minioPath = date + "-" + fileName;
        Path localFile = Paths.get(seenConfig.getPathConfig().getPhotoPath(), date, fileName).normalize();
        try {
            // 创建日期目录并写入本地文件
            Files.createDirectories(localFile.getParent());
            FileUtil.writeFromStream(file.getInputStream(), localFile.toFile());
        } catch (IOException e) {
            log.error("保存上传文件失败", e);
            return ResUtils.error("保存文件失败");
        }
        try {
            // 上传对象存储并写入照片记录
            Integer photoId = photoChunkUploadService.savePhotoFile(userId, localFile, minioPath, size);
            log.info("存储成功，photoId：{}，relativePath：{}", photoId, minioPath);
            return ResUtils.ok(photoId);
        } catch (SeenRuntimeException e) {
            log.error("上传照片失败，relativePath：{}", minioPath, e);
            return ResUtils.error(e.getMessage());
        }
    }

    /**
     * 初始化分片上传：返回上传会话标识、分片大小与分片总数
     *
     * @param userId 当前用户ID
     * @param param  初始化参数（文件名、文件大小、分片大小）
     * @return 上传会话信息
     */
    @PostMapping("chunk/init")
    public R<ChunkUploadInitResult> chunkInit(@SessionAttribute(PublicConstant.USER_ID) Long userId,
                                              @RequestBody ChunkUploadInitParam param) {
        try {
            // 创建上传会话并返回分片信息
            return ResUtils.ok(photoChunkUploadService.init(userId, param));
        } catch (SeenRuntimeException e) {
            // 参数不合法等业务异常转换为中文错误提示
            log.warn("初始化分片上传失败，用户：{}，原因：{}", userId, e.getMessage());
            return ResUtils.error(e.getMessage());
        }
    }

    /**
     * 上传单个分片
     *
     * @param userId     当前用户ID
     * @param uploadId   上传会话标识
     * @param chunkIndex 分片序号（从 0 开始）
     * @param file       分片文件
     * @return 是否保存成功
     */
    @PostMapping("chunk/upload")
    public R<Boolean> chunkUpload(@SessionAttribute(PublicConstant.USER_ID) Long userId,
                                  @RequestParam("uploadId") String uploadId,
                                  @RequestParam("chunkIndex") Integer chunkIndex,
                                  MultipartFile file) {
        // 分片为空时直接拒绝
        if (file == null || file.isEmpty()) {
            return ResUtils.error("分片内容为空");
        }
        try (InputStream inputStream = file.getInputStream()) {
            // 保存分片并校验会话归属
            return ResUtils.ok(photoChunkUploadService.uploadChunk(userId, uploadId, chunkIndex, inputStream, file.getSize()));
        } catch (SeenRuntimeException e) {
            // 业务异常转换为中文错误提示
            log.warn("上传分片失败，上传ID：{}，分片序号：{}，原因：{}", uploadId, chunkIndex, e.getMessage());
            return ResUtils.error(e.getMessage());
        } catch (IOException e) {
            // 读取上传流失败
            log.error("读取分片失败，上传ID：{}，分片序号：{}", uploadId, chunkIndex, e);
            return ResUtils.error("读取分片失败");
        }
    }

    /**
     * 合并分片：合并完成后上传对象存储并写入照片记录
     *
     * @param userId   当前用户ID
     * @param uploadId 上传会话标识
     * @return 照片ID
     */
    @PostMapping("chunk/merge")
    public R<Integer> chunkMerge(@SessionAttribute(PublicConstant.USER_ID) Long userId,
                                 @RequestParam("uploadId") String uploadId) {
        try {
            // 合并分片并返回照片ID
            Integer photoId = photoChunkUploadService.merge(userId, uploadId);
            log.info("分片合并成功，用户：{}，uploadId：{}，photoId：{}", userId, uploadId, photoId);
            return ResUtils.ok(photoId);
        } catch (SeenRuntimeException e) {
            // 业务异常转换为中文错误提示
            log.warn("合并分片失败，用户：{}，uploadId：{}，原因：{}", userId, uploadId, e.getMessage());
            return ResUtils.error(e.getMessage());
        }
    }

    @PostMapping("uploads")
    public R<List<Integer>> uploads(@SessionAttribute Long userId, List<MultipartFile> files) {
        // 空文件列表直接拒绝
        if (files == null || files.isEmpty()) {
            String msg = "文件为空。";
            log.error(msg);
            return ResUtils.error(msg);
        }
        List<Integer> pathIds = CollUtil.newArrayList();
        try {
            // 逐个保存文件到本地并写入本地存储照片记录
            for (MultipartFile file : files) {
                String originalFilename = URLDecoder.decode(file.getOriginalFilename(), StandardCharsets.UTF_8);
                String relativePath = nowComponent.nowToBasicIsoDate() + java.io.File.separator + nowComponent.nowToSeventeenFormatDate() + "-" + RandomUtil.randomNumbers(4) + "-" + originalFilename;
                FileUtil.writeFromStream(file.getInputStream(), Paths.get(seenConfig.getPathConfig().getPhotoPath(), relativePath).toFile());
                Integer pathId = httpPhotoService.setPath(relativePath, userId);
                pathIds.add(pathId);
            }
        } catch (IOException e) {
            log.error("", e);
            return ResUtils.error(e.getMessage());
        }
        return ResUtils.ok(pathIds);
    }

    /**
     * 解码 multipart 文件名：含百分号编码时解码，解码失败退回原始名称避免 500
     *
     * @param rawName 原始文件名
     * @return 解码后的文件名
     */
    private static String decodeFileName(String rawName) {
        // 文件名为空时原样返回，由文件名清洗逻辑拒绝
        if (rawName == null || rawName.isBlank()) {
            return rawName;
        }
        try {
            // 仅在文件名包含百分号时进行 URL 解码
            return rawName.contains("%") ? URLDecoder.decode(rawName, StandardCharsets.UTF_8) : rawName;
        } catch (RuntimeException e) {
            // 解码失败时退回原始文件名
            return rawName;
        }
    }
}
