package io.github.seenings.info.service;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * UserCurrentResidenceService
 *
 * @author chixuehui
 * @since 2022-10-16
 */
public interface UserCurrentResidenceService {
    List<Long> currentResidenceCityToUserId(Integer cityId, int current, int size);

    Map<Long, Integer> userIdToCityId(Set<Long> userIds);

    Map<Long, Integer> userIdToProvinceId(Set<Long> userIds);

    boolean set(Long userId, Integer provinceId, Integer cityId);

    /**
     * 按新版行政区划代码保存现居住地（同时双写旧 province_id/city_id 兼容展示）
     *
     * @param userId       用户ID
     * @param provinceCode 6 位省码
     * @param cityCode     6 位地/县码
     * @return 是否保存成功
     */
    boolean setByCode(Long userId, String provinceCode, String cityCode);

    /**
     * 用户ID → 现居住地省级代码
     *
     * @param userIds 用户ID集合
     * @return 用户ID到省级代码映射（未保存新版代码的用户不在结果中）
     */
    Map<Long, String> userIdToProvinceCode(Set<Long> userIds);

    /**
     * 用户ID → 现居住地地/县级代码
     *
     * @param userIds 用户ID集合
     * @return 用户ID到地/县级代码映射
     */
    Map<Long, String> userIdToCityCode(Set<Long> userIds);
}
