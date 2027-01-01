package io.github.seenings.info.http;

import io.github.seenings.sys.constant.SeenConstant;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.Map;
import java.util.Set;

/**
 * HttpUserBirthPlaceService
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@HttpExchange(
        value = SeenConstant.FEIGN_VERSION + "user/user-birth-place")
public interface HttpUserBirthPlaceService {

    @PostExchange("user-id-to-city-id")
    Map<Long, Integer> userIdToCityId(@RequestBody Set<Long> userIds);

    @PostExchange("user-id-to-province-id")
    Map<Long, Integer> userIdToProvinceId(@RequestBody Set<Long> userIds);

    @PostExchange("set")
    boolean set(@RequestParam("userId") Long userId, @RequestParam("provinceId") Integer provinceId,
                @RequestParam("cityId")
                Integer cityId);

    /**
     * 按新版行政区划代码保存出生地（双写旧 ID 兼容，池老师出品）
     */
    @PostExchange("set-by-code")
    boolean setByCode(@RequestParam("userId") Long userId, @RequestParam("provinceCode") String provinceCode,
                      @RequestParam("cityCode") String cityCode);

    /**
     * 用户ID → 出生地省级代码
     */
    @PostExchange("user-id-to-province-code")
    Map<Long, String> userIdToProvinceCode(@RequestBody Set<Long> userIds);

    /**
     * 用户ID → 出生地地/县级代码
     */
    @PostExchange("user-id-to-city-code")
    Map<Long, String> userIdToCityCode(@RequestBody Set<Long> userIds);
}
