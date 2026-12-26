package io.github.seenings.file.controller;

import java.io.*;
import java.time.Duration;
import java.util.Set;

import io.github.seenings.file.model.StorageTypeAndPath;
import io.github.seenings.file.model.VoiceResource;
import io.github.seenings.file.service.PhotoResourceService;
import io.github.seenings.file.service.VoiceResourceService;
import org.springframework.http.MediaType;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import io.github.seenings.file.service.ImageCompressService;
import io.github.seenings.photo.http.HttpPhotoService;
import io.github.seenings.sys.constant.PublicConstant;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 文件内容
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "file/file-content")
public class FileContentController {
    /**
     * 照片
     */
    private HttpPhotoService httpPhotoService;
    /**
     * 压缩
     */
    private ImageCompressService imageCompressService;

    /**
     * 照片资源
     */
    private PhotoResourceService photoResourceService;

    /**
     * 语音资源
     */
    private VoiceResourceService voiceResourceService;

    /**
     * 根据照片ID获取资源,缓存
     *
     * @param photoId 照片ID
     * @return 资源
     */
    @GetMapping("photo-id-to-resource-by-cache/{photoId}")
    public ResponseEntity<InputStreamResource> photoIdToResourceByCache(@PathVariable Integer photoId) {

        InputStream inputStream = photoResourceService.photoIdToInputStream(photoId);
        if (inputStream == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofDays(30L))).body(new InputStreamResource(inputStream));
    }



    /**
     * 根据语音ID获取录音文件流（参考照片资源接口，从 MinIO 读取）
     *
     * @param voiceId 语音ID
     * @return 录音文件流
     */
    @GetMapping("voice-id-to-resources")
    public ResponseEntity<InputStreamResource> voiceIdToResources(@RequestParam Integer voiceId) {
        VoiceResource voiceResource = voiceResourceService.voiceIdToResource(voiceId);
        if (voiceResource == null || voiceResource.inputStream() == null) {
            return ResponseEntity.notFound().build();
        }
        // 按录音文件名扩展名返回音频 Content-Type，供前端正确构造可播放的 File
        MediaType mediaType = resolveAudioMediaType(voiceResource.fileName());
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30L)));
        if (mediaType != null) {
            builder.contentType(mediaType);
        }
        return builder.body(new InputStreamResource(voiceResource.inputStream()));
    }

    /**
     * 根据录音文件名扩展名推断音频 Content-Type。
     *
     * @param fileName 文件名
     * @return 音频 MediaType；未知扩展名返回 null
     */
    private static MediaType resolveAudioMediaType(String fileName) {
        if (fileName == null) {
            return null;
        }
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".webm")) {
            return MediaType.parseMediaType("audio/webm");
        }
        if (lower.endsWith(".m4a") || lower.endsWith(".mp4") || lower.endsWith(".aac")) {
            return MediaType.parseMediaType("audio/mp4");
        }
        if (lower.endsWith(".ogg") || lower.endsWith(".opus")) {
            return MediaType.parseMediaType("audio/ogg");
        }
        if (lower.endsWith(".mp3")) {
            return MediaType.parseMediaType("audio/mpeg");
        }
        if (lower.endsWith(".wav")) {
            return MediaType.parseMediaType("audio/wav");
        }
        return null;
    }

    /**
     * 根据照片ID获取文件流
     *
     * @param photoId 照片ID
     * @return 文件流
     */
    @GetMapping("photo-id-to-resources")
    public ResponseEntity<InputStreamResource> photoIdToResources(@RequestParam Integer photoId) {
        InputStream inputStream = photoResourceService.photoIdToInputStream(photoId);
        if (inputStream == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofDays(30L))).body(new InputStreamResource(inputStream));
    }

    /**
     * 根据照片ID获取文件流
     *
     * @param photoId 照片ID
     * @return 文件流
     */
    @GetMapping("photo-id-to-resources-by-compress")
    public ResponseEntity<AbstractResource> photoIdToResourcesByCompress(@RequestParam Integer photoId) {
        // 通过统一资源服务读取照片流，照片记录或文件缺失时返回 null
        InputStream inputStream = photoResourceService.photoIdToInputStream(photoId);
        if (inputStream == null) {
            log.warn("找不到照片，照片ID：{}", photoId);
            return ResponseEntity.notFound().build();
        }
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        try (inputStream) {
            // 尝试压缩图片
            boolean compress = imageCompressService.compress(inputStream, byteArrayOutputStream);
            if (!compress) {
                log.warn("压缩失败，照片ID：{}", photoId);
                // 重新获取原始流，避免复用已被压缩器读取过的流
                InputStream fallbackStream = photoResourceService.photoIdToInputStream(photoId);
                if (fallbackStream == null) {
                    return ResponseEntity.notFound().build();
                }
                return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofDays(1L))).body(new InputStreamResource(fallbackStream));
            }
        } catch (IOException e) {
            log.error("压缩照片失败，照片ID：{}", photoId, e);
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofDays(1L)))
                .body(new ByteArrayResource(byteArrayOutputStream.toByteArray()));
    }
}
