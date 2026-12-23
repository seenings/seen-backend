package io.github.seenings.file.controller;

import java.io.*;
import java.time.Duration;
import java.util.Set;

import io.github.seenings.file.model.StorageTypeAndPath;
import io.github.seenings.file.service.PhotoResourceService;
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
