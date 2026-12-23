package io.github.seenings.info.controller;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.sys.util.ListUtils;
import io.github.seenings.info.http.HttpUserMainPhotoService;
import io.github.seenings.introduce.enumeration.IntroduceTypeEnum;
import io.github.seenings.introduce.http.HttpUserIntroducePhotoService;
import io.github.seenings.introduce.model.IntroduceTypeAndPhoto;
import io.github.seenings.photo.http.HttpPhotoService;
import io.github.seenings.sys.constant.PublicConstant;

import cn.hutool.core.lang.Pair;

/**
 * ArticleController
 *
 * @author chixuehui
 * @since 2023-01-22
 */
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "user/article")
public class ArticleController {
    private HttpUserIntroducePhotoService httpUserIntroducePhotoService;

    private HttpPhotoService httpPhotoService;

    private HttpUserMainPhotoService httpUserMainPhotoService;

    @PostMapping("user-id-to-primary-photo-id")
    public R<Map<Long, List<Integer>>> userIdToPrimaryPhotoId(@RequestBody Set<Long> userIds) {
        // 拦截 null 或非正数ID，避免 NaN 序列化为 null 后导致下游 500
        if (UserIds.hasInvalid(userIds)) {
            return ResUtils.error("用户ID不能为空");
        }
        // 空集合直接返回空结果
        if (userIds == null || userIds.isEmpty()) {
            return ResUtils.ok(Collections.emptyMap());
        }
        Map<Long, Set<IntroduceTypeAndPhoto>> userIdToIntroduceTypeAndPhotoMap = httpUserIntroducePhotoService
                .userIdToIntroduceTypeAndPhoto(userIds);
        Map<Long, Integer> userIdMainPhotoIdMap = httpUserMainPhotoService.userIdPhotoId(userIds);
        Map<Long, List<Integer>> userIdToMainPagePhotoIdMap = userIdToIntroduceTypeAndPhotoMap.entrySet().stream()
                .map(entry -> {
                    Set<IntroduceTypeAndPhoto> introduceTypeAndPhotos = entry.getValue();
                    List<Integer> photoIds = introduceTypeAndPhotos.stream()
                            .filter(n -> n.introduceTypeEnum() == IntroduceTypeEnum.MAIN_PAGE)
                            .map(IntroduceTypeAndPhoto::photoId).collect(Collectors.toList());
                    return Pair.of(entry.getKey(), photoIds);
                }).collect(Collectors.toMap(Pair::getKey, Pair::getValue));
        Map<Long, List<Integer>> result = userIds.stream().map(userId -> {
            Integer mainPhotoId = userIdMainPhotoIdMap.get(userId);
            List<Integer> mainPagePhotoIds = userIdToMainPagePhotoIdMap.get(userId);
            // 缺失主照片ID时不放入 null，避免下游图片服务出现脏数据
            List<Integer> primaryPhotoIds = ListUtils.union(
                    mainPhotoId == null ? Collections.emptyList() : Collections.singletonList(mainPhotoId),
                    mainPagePhotoIds == null ? Collections.emptyList() : mainPagePhotoIds);
            return Pair.of(userId, primaryPhotoIds);
        }).collect(Collectors.toMap(Pair::getKey, Pair::getValue));
        return ResUtils.ok(result);
    }

    @PostMapping("user-id-to-introduce-type-and-photo-url")
    public R<Map<Long, Set<IntroduceTypeAndPhoto>>> userIdToIntroduceTypeAndPhotoUrl(
            @RequestBody Set<Long> userIds) {
        // 拦截 null 或非正数ID，避免非法请求触发下游 500
        if (UserIds.hasInvalid(userIds)) {
            return ResUtils.error("用户ID不能为空");
        }
        // 空集合直接返回空结果
        if (userIds == null || userIds.isEmpty()) {
            return ResUtils.ok(Collections.emptyMap());
        }
        Map<Long, Set<IntroduceTypeAndPhoto>> userIdToIntroduceTypeAndPhotoMap = httpUserIntroducePhotoService
                .userIdToIntroduceTypeAndPhoto(userIds);
        Map<Long, Set<IntroduceTypeAndPhoto>> collect = userIdToIntroduceTypeAndPhotoMap.entrySet().stream()
                .parallel().map((Map.Entry<Long, Set<IntroduceTypeAndPhoto>> n) -> {
                    Long key = n.getKey();
                    Set<IntroduceTypeAndPhoto> introduceTypeAndPhotoUrls = n.getValue();
                    return Map.entry(key, introduceTypeAndPhotoUrls);
                }).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (o1, o2) -> o2));
        return ResUtils.ok(collect);
    }
}
