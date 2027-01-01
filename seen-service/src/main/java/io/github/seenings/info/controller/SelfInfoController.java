package io.github.seenings.info.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import cn.hutool.core.text.CharSequenceUtil;
import io.github.seenings.busi.controller.BusiController;
import io.github.seenings.busi.model.Busi;
import io.github.seenings.coin.constant.CoinConstant;
import io.github.seenings.coin.enumeration.BusiType;
import io.github.seenings.info.http.*;
import io.github.seenings.task.api.DoTaskApi;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import io.github.seenings.address.http.HttpProvinceService;
import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.core.util.NumberUtils;
import io.github.seenings.info.model.BasicInformation;
import io.github.seenings.info.model.BasicInformationAll;
import io.github.seenings.info.model.ContactInformation;
import io.github.seenings.info.model.EducationAndWork;
import io.github.seenings.info.model.PhotoUrl;
import io.github.seenings.info.service.UserInfoService;
import io.github.seenings.introduce.enumeration.IntroduceTypeEnum;
import io.github.seenings.introduce.http.HttpUserIntroducePhotoService;
import io.github.seenings.introduce.model.IntroduceTypeAndPhoto;
import io.github.seenings.introduce.model.OrderAndPhotoId;
import io.github.seenings.introduce.util.IntroduceEnumUtils;
import io.github.seenings.photo.http.HttpPhotoService;
import io.github.seenings.school.http.HttpEducationalService;
import io.github.seenings.school.http.HttpSchoolService;
import io.github.seenings.school.http.HttpStudentInfoService;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.text.http.HttpTagService;
import io.github.seenings.time.util.SeenTimeUtils;
import io.github.seenings.work.http.HttpUserIncomeService;
import io.github.seenings.work.http.HttpUserWorkService;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 用户信息 前端控制器
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "user/self-info")
public class SelfInfoController {

    private HttpTagService httpTagService;

    private HttpUserAliasNameService httpUserAliasNameService;

    private HttpUserBirthdayService httpUserBirthdayService;

    private HttpUserSexService httpUserSexService;

    private HttpUserStatureService httpUserStatureService;

    private HttpUserWeightService httpUserWeightService;

    private HttpUserCurrentResidenceService httpUserCurrentResidenceService;

    private HttpUserBirthPlaceService httpUserBirthPlaceService;

    private HttpUserMaritalService httpUserMaritalService;

    private HttpEducationalService httpEducationalService;

    private HttpStudentInfoService httpStudentInfoService;

    private HttpSchoolService httpSchoolService;

    private HttpUserWorkPositionService httpUserWorkPositionService;

    private HttpUserWorkService httpUserWorkService;

    private HttpUserIncomeService httpUserIncomeService;

    private HttpProvinceService httpProvinceService;

    private HttpUserMainPhotoService httpUserMainPhotoService;

    private HttpPhotoService httpPhotoService;

    private HttpUserIntroducePhotoService httpUserIntroducePhotoService;
    /**
     * 用户信息
     *
     */
    private UserController userController;

    @PostMapping("self-user-id-to-main-photo")
    public ResponseEntity<R<PhotoUrl>> selfUserIdToMainPhoto(@SessionAttribute Long userId) {
        Integer photoId = httpUserMainPhotoService.userIdPhotoId(Collections.singleton(userId)).get(userId);
        if (photoId == null) {
            return ResponseEntity.noContent().build();
        }
        String longPhotoUrl = httpPhotoService.photoIdToLongPhotoUrl(Collections.singleton(photoId)).get(photoId);
        PhotoUrl result = new PhotoUrl(photoId, longPhotoUrl);
        return ResponseEntity.ok(ResUtils.ok(result));
    }

    /**
     * 顺序对应主页照片ID
     *
     * @param userId 用户ID
     * @return 结果
     */
    @PostMapping("self-user-id-to-main-page-photo")
    public R<Map<Integer, Integer>> selfUserIdToMainPagePhoto(@SessionAttribute Long userId) {
        Set<IntroduceTypeAndPhoto> introduceTypeAndPhotos = httpUserIntroducePhotoService.userIdToIntroduceTypeAndPhoto(Collections.singleton(userId)).get(userId);
        Map<Integer, Integer> map = Optional.ofNullable(introduceTypeAndPhotos).map(m -> m.stream().parallel().filter(n -> n.introduceTypeEnum() == IntroduceTypeEnum.MAIN_PAGE).collect(Collectors.toMap(IntroduceTypeAndPhoto::order, IntroduceTypeAndPhoto::photoId))).orElseGet(Collections::emptyMap);
        return ResUtils.ok(map);
    }

    @PostMapping("self-user-id-to-education-and-work")
    public R<EducationAndWork> selfUserIdToEducationAndWork(@SessionAttribute Long userId) {

        Integer highestEducation = httpEducationalService.userIdToEducational(Collections.singleton(userId)).get(userId);
        String schoolId = httpStudentInfoService.userIdToSchoolId(Collections.singleton(userId)).get(userId);
        List<String> highestSchoolId;
        if (schoolId == null) {
            highestSchoolId = null;
        } else {
            //学校找所在地，所在地确认是省还是城市，如果是省直接取省份的标识符
            //如果是城市，找到代码后，再在关联渠道省份
            String location = httpSchoolService.schoolCodeToLocation(Collections.singleton(schoolId)).get(schoolId);
            if (CharSequenceUtil.isEmpty(location)) {
                highestSchoolId = null;
            } else {

                String provinceCode = httpProvinceService.locationToProvinceCode(Set.of(location)).get(location);
                Integer provinceId = httpProvinceService.provinceCodeToProvinceId(Collections.singleton(provinceCode)).get(provinceCode);
                highestSchoolId = cn.hutool.core.collection.CollUtil.newArrayList(NumberUtils.intToString(provinceId)
                        , schoolId);
            }

        }
        Integer workPositionId = httpUserWorkPositionService.userIdToPosition(Collections.singleton(userId)).get(userId);
        String workCompany = httpUserWorkService.userIdToCompanyName(Collections.singleton(userId)).get(userId);
        Integer annualIncomeIndex = httpUserIncomeService.userIdToAnnualIncome(Collections.singleton(userId)).get(userId);
        EducationAndWork result = new EducationAndWork(highestEducation, highestSchoolId, workPositionId, workCompany, annualIncomeIndex);
        return ResUtils.ok(result);
    }

    @PostMapping("self-user-id-to-basic-information")
    public R<BasicInformation> selfUserIdToBasicInformation(@SessionAttribute Long userId) {

        String aliasName = httpUserAliasNameService.userIdToAliasName(Collections.singleton(userId)).get(userId);
        Integer year = httpUserBirthdayService.userIdToYear(Collections.singleton(userId)).get(userId);
        Integer month = httpUserBirthdayService.userIdToMonth(Collections.singleton(userId)).get(userId);
        Integer day = httpUserBirthdayService.userIdToDay(Collections.singleton(userId)).get(userId);
        LocalDate birthDate = year == null || month == null || day == null ? null : LocalDate.of(year, month, day);
        Integer sex = httpUserSexService.userIdToSex(Collections.singleton(userId)).get(userId);
        Integer stature = httpUserStatureService.userIdToStatureCm(Collections.singleton(userId)).get(userId);
        Integer weight = httpUserWeightService.userIdToWeightKg(Collections.singleton(userId)).get(userId);
        Integer currentResidenceProvinceId = httpUserCurrentResidenceService.userIdToProvinceId(Collections.singleton(userId)).get(userId);
        Integer currentResidenceCityId = httpUserCurrentResidenceService.userIdToCityId(Collections.singleton(userId)).get(userId);

        Integer birthPlaceProvinceId = httpUserBirthPlaceService.userIdToProvinceId(Collections.singleton(userId)).get(userId);
        Integer birthPlaceCityId = httpUserBirthPlaceService.userIdToCityId(Collections.singleton(userId)).get(userId);

        List<String> currentResidence = cn.hutool.core.collection.CollUtil.newArrayList(currentResidenceProvinceId, currentResidenceCityId).stream().map(NumberUtils::intToString).collect(Collectors.toList());
        List<String> birthPlace = cn.hutool.core.collection.CollUtil.newArrayList(birthPlaceProvinceId, birthPlaceCityId).stream().map(NumberUtils::intToString).collect(Collectors.toList());
        Integer maritalStatus = httpUserMaritalService.userIdToMaritalStatus(Collections.singleton(userId)).get(userId);

        // 新版行政区划代码：未保存过新版代码的用户返回 null，前端据此提示确认更新（池老师出品）
        String currentResidenceProvinceCode = httpUserCurrentResidenceService.userIdToProvinceCode(Collections.singleton(userId)).get(userId);
        String currentResidenceCityCode = httpUserCurrentResidenceService.userIdToCityCode(Collections.singleton(userId)).get(userId);
        String birthPlaceProvinceCode = httpUserBirthPlaceService.userIdToProvinceCode(Collections.singleton(userId)).get(userId);
        String birthPlaceCityCode = httpUserBirthPlaceService.userIdToCityCode(Collections.singleton(userId)).get(userId);
        List<String> currentResidenceCodes = currentResidenceProvinceCode == null || currentResidenceCityCode == null
                ? null : cn.hutool.core.collection.CollUtil.newArrayList(currentResidenceProvinceCode, currentResidenceCityCode);
        List<String> birthPlaceCodes = birthPlaceProvinceCode == null || birthPlaceCityCode == null
                ? null : cn.hutool.core.collection.CollUtil.newArrayList(birthPlaceProvinceCode, birthPlaceCityCode);

        BasicInformation result = new BasicInformation(aliasName, birthDate, sex, stature, weight, currentResidence, birthPlace, maritalStatus, currentResidenceCodes, birthPlaceCodes);
        return ResUtils.ok(result);
    }


    @PostMapping("self-user-id-to-contact-information")
    public R<ContactInformation> selfUserIdToContactInformation(@SessionAttribute Long userId) {
        String photoNumber = userController.userIdToPhoneNumber(Collections.singleton(userId)).get(userId);
        ContactInformation result = new ContactInformation(null, photoNumber);
        return ResUtils.ok(result);
    }

    @GetMapping("get-user-id")
    public R<Long> getUserId(@SessionAttribute Long userId) {
        return ResUtils.ok(userId);
    }

    @PostMapping("check-self")
    public R<Boolean> checkSelf(@RequestParam Long pageUserId, @SessionAttribute Long userId) {
        // 非法页面用户ID返回业务错误，避免前端 NaN 触发参数绑定 400
        if (pageUserId == null || pageUserId <= 0) {
            return ResUtils.error("用户不存在");
        }
        return ResUtils.ok(Objects.equals(pageUserId, userId));
    }

    private UserInfoService userInfoService;
    /**
     * 业务
     */
    private BusiController busiController;
    /**
     * 做任务
     */
    private DoTaskApi doTaskApi;

    @PostMapping("save-basic-information-all")
    public R<Boolean> saveBasicInformationAll(@RequestBody BasicInformationAll basicInformationAll, @SessionAttribute Long userId) {
        if (basicInformationAll.basicInformation().stature() == null) {
            return ResUtils.error("身高未设置");
        }
        userInfoService.saveBasicInformation(userId, basicInformationAll.basicInformation());
        userInfoService.saveEducationAndWork(userId, basicInformationAll.educationAndWork());
        userInfoService.saveContactInformation(userId, basicInformationAll.contactInformation());
        // 填入基本信息时，初始化虚拟币，并赠送玫瑰花个数50
        //TODO 业务处理
        long busiId = busiController.insert(new Busi().setBusiTime(LocalDateTime.now()).setBusiTypeId(BusiType.FILL_FULL_BASIC_INFO.getIndex()));
        doTaskApi.doTaskGetCoin(userId, busiId, (long) CoinConstant.FILL_FULL_BASIC_INFO_SPEND_COIN_AMOUNT);
        return ResUtils.ok(true);
    }

    @PostMapping("save-tag")
    public R<List<Integer>> saveTag(@RequestBody List<Integer> tagIds, @SessionAttribute Long userId) {
        List<Integer> result = httpTagService.deleteAndSave(userId, tagIds);
        return ResUtils.ok(result);
    }

    @PostMapping("save-main-photo")
    public R<Boolean> saveMainPhoto(@RequestParam("photoId") Integer photoId, @SessionAttribute Long userId) {
        boolean set = httpUserMainPhotoService.set(userId, photoId);
        return ResUtils.ok(set);
    }

    @PostMapping("save-primary-photo")
    public ResponseEntity<Boolean> savePrimaryPhoto(@RequestBody List<OrderAndPhotoId> orderAndPhotoIds, @RequestParam Integer mainPhotoId, @RequestParam Integer max, @RequestParam Integer introduceTypeEnum, @SessionAttribute Long userId) {
        if (mainPhotoId == null) {
            String msg = String.format("头像照片不存在，用户ID：%s。", userId);
            log.error(msg);
            return ResponseEntity.internalServerError().header("msg", msg).build();
        }
        httpUserMainPhotoService.set(userId, mainPhotoId);
        if (CollUtil.isNotEmpty(orderAndPhotoIds)) {
            // 按顺序存入，取出即有序
            httpUserIntroducePhotoService.saveAndReturnId(orderAndPhotoIds, max, IntroduceEnumUtils.indexToIntroduceTypeEnum(introduceTypeEnum), userId);
        }
        return ResponseEntity.ok(true);
    }

    @PostMapping("self-user-id-to-tag-id")
    public R<List<Integer>> selfUserIdToTagId(@SessionAttribute Long userId) {

        List<Integer> result = httpTagService.userIdToTagId(Collections.singleton(userId)).get(userId);
        return ResUtils.ok(result);
    }

    /**
     * 查询当前用户的时区偏好（IANA 时区名；未设置返回 null，表示跟随设备时区）。
     *
     * @param userId 当前登录用户ID
     * @return 用户时区偏好
     */
    @PostMapping("self-time-zone")
    public R<String> selfTimeZone(@SessionAttribute Long userId) {
        return ResUtils.ok(userController.userIdToTimeZone(Collections.singleton(userId)).get(userId));
    }

    /**
     * 保存当前用户的时区偏好；传空字符串或 null 表示恢复为跟随设备时区。
     * <p>
     * 时区必须是合法 IANA 时区名（如 Asia/Shanghai、America/New_York），用于服务端按用户时区计算业务日界。
     *
     * @param timeZone IANA 时区名
     * @param userId   当前登录用户ID
     * @return 是否保存成功
     */
    @PostMapping("save-time-zone")
    public R<Boolean> saveTimeZone(@RequestParam("timeZone") String timeZone, @SessionAttribute Long userId) {
        // 拒绝非 IANA 时区名（含 +08:00 这类纯偏移），避免脏数据进入用户表
        if (!SeenTimeUtils.isValidTimeZoneOrBlank(timeZone)) {
            return ResUtils.error("时区不合法，请使用 IANA 时区名，如 Asia/Shanghai");
        }
        boolean saved = userController.setTimeZone(userId, timeZone);
        if (!saved) {
            return ResUtils.error("时区保存失败");
        }
        return ResUtils.ok(true);
    }
}
