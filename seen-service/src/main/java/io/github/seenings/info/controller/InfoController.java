package io.github.seenings.info.controller;

import cn.hutool.core.util.StrUtil;
import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.info.model.*;
import io.github.seenings.info.service.InfoService;
import io.github.seenings.info.service.UserInfoService;
import io.github.seenings.introduce.enumeration.IntroduceTypeEnum;
import io.github.seenings.introduce.http.HttpUserIntroducePhotoService;
import io.github.seenings.introduce.http.HttpUserIntroduceService;
import io.github.seenings.introduce.model.OrderAndPhotoId;
import io.github.seenings.introduce.util.IntroduceEnumUtils;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.text.http.HttpTagService;
import io.github.seenings.text.http.HttpTextService;
import io.github.seenings.thumb.http.HttpFocusUserService;
import io.github.seenings.thumb.http.HttpThumbUserService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * <p>
 * 用户信息 前端控制器
 * </p>
 *
 * @author chixh
 * @since 2021-05-08
 */
@Slf4j
@RestController
@RequestMapping(PublicConstant.REST + "user/info")
public class InfoController {

    @Resource
    private HttpThumbUserService httpThumbUserService;
    @Resource
    private HttpFocusUserService httpFocusUserService;
    @Resource
    private HttpTextService httpTextService;

    @Resource
    private HttpUserIntroduceService httpUserIntroduceService;

    @Resource
    private HttpUserIntroducePhotoService httpUserIntroducePhotoService;

    @Resource
    private InfoService infoService;

    @Resource
    private UserInfoService userInfoService;

    /**
     * 合法的介绍类型索引集合，来源于 IntroduceTypeEnum 定义。
     */
    private static final Set<Integer> VALID_INTRODUCE_TYPE_INDEXES = Arrays.stream(IntroduceTypeEnum.values())
            // 提取每个枚举的索引值
            .map(IntroduceTypeEnum::getIndex)
            // 收集为不可变集合，便于 contains 快速校验
            .collect(Collectors.toUnmodifiableSet());

    /**
     * 校验用户ID集合：非法ID返回业务错误，空集合返回空结果，合法时返回 null 继续查询。
     *
     * @param userIds 用户ID集合
     * @param <T>     结果值类型
     * @return 非法或空集合对应的响应，合法时返回 null
     */
    private static <T> R<Map<Long, T>> invalidUserIdsOrEmpty(Set<Long> userIds) {
        // 拦截 null 或非正数ID，避免 NaN 序列化为 null 后触发下游 500
        if (UserIds.hasInvalid(userIds)) {
            return ResUtils.error("用户ID不能为空");
        }
        // 空集合直接返回空结果，不访问数据库或下游服务
        if (userIds == null || userIds.isEmpty()) {
            return ResUtils.ok(Collections.emptyMap());
        }
        return null;
    }

    @PostMapping("user-id-to-user-main-info")
    public R<Map<Long, UserMainInfo>> userIdToUserMainInfo(@RequestBody Set<Long> userIds) {
        R<Map<Long, UserMainInfo>> invalid = invalidUserIdsOrEmpty(userIds);
        if (invalid != null) {
            return invalid;
        }
        Map<Long, UserMainInfo> map = userInfoService.userIdToUserMainInfo(userIds);
        return ResUtils.ok(map);
    }

    @Resource
    private HttpTagService httpTagService;

    @PostMapping("user-id-to-tag-name")
    public R<Map<Long, Set<String>>> userIdToTagName(@RequestBody Set<Long> userIds) {
        R<Map<Long, Set<String>>> invalid = invalidUserIdsOrEmpty(userIds);
        if (invalid != null) {
            return invalid;
        }
        Map<Long, Set<String>> map = httpTagService.userIdToTagName(userIds);
        return ResUtils.ok(map);
    }

    @GetMapping("self-user-info")
    public R<UserInfo> selfUserInfo(@SessionAttribute Long userId) {
        Set<Long> userIds = Collections.singleton(userId);
        Map<Long, UserInfo> userIdToUserInfoMap = infoService.userIdToUserInfo(userIds);
        if (userIdToUserInfoMap == null || userIdToUserInfoMap.get(userId) == null) {
            String msg = String.format("用户不存在{}，用户ID：%s。", userId);
            log.error("{}", msg);
            return ResUtils.error(msg);
        }
        return ResUtils.ok(userIdToUserInfoMap.get(userId));
    }

    @PostMapping("user-id-to-user-introduce-info")
    public R<Map<Long, UserIntroduceInfo>> userIdToUserIntroduceInfo(@RequestBody Set<Long> userIds) {
        R<Map<Long, UserIntroduceInfo>> invalid = invalidUserIdsOrEmpty(userIds);
        if (invalid != null) {
            return invalid;
        }
        // 用户不存在时下游返回空 Map，由前端展示统一空状态
        Map<Long, UserIntroduceInfo> result = infoService.userIdToUserIntroduceInfo(userIds);
        return ResUtils.ok(result);
    }

    @PostMapping("user-id-to-person-introduce")
    public R<Map<Long, List<PersonIntroduce>>> userIdToPersonIntroduce(@RequestBody Set<Long> userIds) {
        R<Map<Long, List<PersonIntroduce>>> invalid = invalidUserIdsOrEmpty(userIds);
        if (invalid != null) {
            return invalid;
        }
        Map<Long, List<PersonIntroduce>> userIdToPersonIntroduce = infoService.userIdToPersonIntroduce(userIds);
        return ResUtils.ok(userIdToPersonIntroduce);
    }

    @PostMapping("introduce-type-index-to-person-introduce")
    public R<Map<Integer, PersonIntroduce>> introduceTypeIndexToPersonIntroduce(@RequestBody Set<Integer> introduceTypeIndexs, @SessionAttribute Long userId) {
        // 请求体缺失时返回业务错误，避免空指针
        if (introduceTypeIndexs == null) {
            return ResUtils.error("介绍类型不能为空");
        }
        // 集合中包含 null 元素（前端 NaN 序列化结果）时返回业务错误，避免下游 500
        if (introduceTypeIndexs.stream().anyMatch(Objects::isNull)) {
            return ResUtils.error("介绍类型不能为空");
        }
        // 集合中包含未定义的介绍类型索引时返回业务错误
        boolean hasUnknownIndex = introduceTypeIndexs.stream()
                .anyMatch(index -> !VALID_INTRODUCE_TYPE_INDEXES.contains(index));
        if (hasUnknownIndex) {
            return ResUtils.error("介绍类型不合法");
        }
        // 空集合直接返回空结果，不访问下游服务
        if (introduceTypeIndexs.isEmpty()) {
            return ResUtils.ok(Collections.emptyMap());
        }
        Map<Integer, PersonIntroduce> result = infoService.introduceTypeIndexToPersonIntroduce(introduceTypeIndexs, userId);
        return ResUtils.ok(result);
    }

    @PostMapping("save-person-introduce")
    public R<Boolean> savePersonIntroduce(@RequestBody PersonIntroduceSave personIntroduceSave, @SessionAttribute Long userId) {
        // 校验
        String introduceContent = personIntroduceSave.introduceContent();
        // 去除无字符时的空白字段
        introduceContent = StrUtil.blankToDefault(introduceContent, "");
        if (introduceContent.length() > 800) {
            String msg = String.format("长度过长，长度：%s。", introduceContent.length());
            log.error("{}", msg);
            return ResUtils.error(msg);
        }
        List<OrderAndPhotoId> orderAndPhotoIds = personIntroduceSave.orderAndPhotoIds();
        if (orderAndPhotoIds == null) {
            String msg = "照片ID不能为空。";
            log.error("{}", msg);
            return ResUtils.error(msg);
        }
        IntroduceTypeEnum introduceTypeEnum = IntroduceEnumUtils.indexToIntroduceTypeEnum(personIntroduceSave.introduceTypeIndex());
        if (introduceTypeEnum == null) {
            String msg = "用户介绍类型不能为空。";
            log.error("{}", msg);
            return ResUtils.error(msg);
        }
        Integer textId = httpTextService.saveAndReturnId(introduceContent);
        httpUserIntroduceService.saveAndReturnId(userId, introduceTypeEnum, textId);
        httpUserIntroducePhotoService.saveAndReturnId(orderAndPhotoIds, personIntroduceSave.max(), introduceTypeEnum, userId);
        return ResUtils.ok(true);
    }

    /**
     * 根据用户ID获取用户信息
     *
     * @param userIds 用户ID
     * @return 用户ID对应用户信息
     */
    @PostMapping("user-id-to-user-info")
    public R<Map<Long, UserInfo>> userIdToUserInfo(@RequestBody Set<Long> userIds) {
        R<Map<Long, UserInfo>> invalid = invalidUserIdsOrEmpty(userIds);
        if (invalid != null) {
            return invalid;
        }
        Map<Long, UserInfo> userIdToUserInfoMap = infoService.userIdToUserInfo(userIds);
        return ResUtils.ok(userIdToUserInfoMap);
    }

    @PostMapping("dest-user-id-to-thumb")
    public R<Map<Long, Boolean>> destUserIdToThumb(@RequestBody Set<Long> destUserIds, @SessionAttribute Long userId) {
        R<Map<Long, Boolean>> invalid = invalidUserIdsOrEmpty(destUserIds);
        if (invalid != null) {
            return invalid;
        }
        Map<Long, Boolean> result = httpThumbUserService.thumbedUserIdToTrue(destUserIds, userId);
        return ResUtils.ok(result);
    }


    @PostMapping("dest-user-id-to-focus")
    public R<Map<Long, Boolean>> destUserIdToFocus(@RequestBody Set<Long> destUserIds, @SessionAttribute Long userId) {
        R<Map<Long, Boolean>> invalid = invalidUserIdsOrEmpty(destUserIds);
        if (invalid != null) {
            return invalid;
        }
        Map<Long, Boolean> result = httpFocusUserService.focusedUserIdToTrue(destUserIds, userId);
        return ResUtils.ok(result);
    }

}
