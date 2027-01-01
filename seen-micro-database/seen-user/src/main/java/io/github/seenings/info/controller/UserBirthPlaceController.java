package io.github.seenings.info.controller;

import io.github.seenings.info.http.HttpUserBirthPlaceService;
import io.github.seenings.info.service.UserBirthPlaceService;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

import java.util.Map;
import java.util.Set;

import static io.github.seenings.sys.constant.SeenConstant.FEIGN_VERSION;

/**
 * UserBirthPlaceController
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@RestController
@RequestMapping(FEIGN_VERSION + "user/user-birth-place")
public class UserBirthPlaceController implements HttpUserBirthPlaceService {
    @Resource
    private UserBirthPlaceService userBirthPlaceService;

    @Override
    public Map<Long, Integer> userIdToCityId(Set<Long> userIds) {
        return userBirthPlaceService.userIdToCityId(userIds);
    }

    @Override
    @PostMapping("user-id-to-province-id")
    public Map<Long, Integer> userIdToProvinceId(@RequestBody Set<Long> userIds) {
        return userBirthPlaceService.userIdToProvinceId(userIds);
    }

    @Override
    @PostMapping("set")
    public boolean set(
            @RequestParam("userId") Long userId,
            @RequestParam("provinceId") Integer provinceId,
            @RequestParam("cityId") Integer cityId) {
        return userBirthPlaceService.set(userId, provinceId, cityId);
    }

    @Override
    @PostMapping("set-by-code")
    public boolean setByCode(
            @RequestParam("userId") Long userId,
            @RequestParam("provinceCode") String provinceCode,
            @RequestParam("cityCode") String cityCode) {
        // 新版行政区划代码保存入口：双写旧 ID 兼容（池老师出品）
        return userBirthPlaceService.setByCode(userId, provinceCode, cityCode);
    }

    @Override
    @PostMapping("user-id-to-province-code")
    public Map<Long, String> userIdToProvinceCode(@RequestBody Set<Long> userIds) {
        return userBirthPlaceService.userIdToProvinceCode(userIds);
    }

    @Override
    @PostMapping("user-id-to-city-code")
    public Map<Long, String> userIdToCityCode(@RequestBody Set<Long> userIds) {
        return userBirthPlaceService.userIdToCityCode(userIds);
    }
}
