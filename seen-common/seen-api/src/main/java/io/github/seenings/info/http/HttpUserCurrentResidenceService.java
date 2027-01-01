package io.github.seenings.info.http;

import io.github.seenings.sys.constant.SeenConstant;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HttpUserCurrentResidenceService
 *
 * @author chixuehui
 * @since 2022-10-16
 */
@HttpExchange(SeenConstant.FEIGN_VERSION + "user/user-current-residence")
public interface HttpUserCurrentResidenceService {
    @PostExchange("user-id-to-city-id")
    Map<Long, Integer> userIdToCityId(@RequestBody Set<Long> userIds);

    @PostExchange("user-id-to-province-id")
    Map<Long, Integer> userIdToProvinceId(@RequestBody Set<Long> userIds);

    @PostExchange("set")
    boolean set(@RequestParam("userId") Long userId, @RequestParam("provinceId") Integer provinceId,
                @RequestParam("cityId") Integer cityId);

    /**
     * 按新版行政区划代码保存现居住地（双写旧 ID 兼容，池老师出品）
     */
    @PostExchange("set-by-code")
    boolean setByCode(@RequestParam("userId") Long userId, @RequestParam("provinceCode") String provinceCode,
                      @RequestParam("cityCode") String cityCode);

    /**
     * 用户ID → 现居住地省级代码
     */
    @PostExchange("user-id-to-province-code")
    Map<Long, String> userIdToProvinceCode(@RequestBody Set<Long> userIds);

    /**
     * 用户ID → 现居住地地/县级代码
     */
    @PostExchange("user-id-to-city-code")
    Map<Long, String> userIdToCityCode(@RequestBody Set<Long> userIds);

    @PostExchange("current-residence-city-to-user-id")
    List<Long> currentResidenceCityToUserId
            (@RequestParam("cityId") Integer cityId,
             @RequestParam("current") int current, @RequestParam("size") int size);
}
