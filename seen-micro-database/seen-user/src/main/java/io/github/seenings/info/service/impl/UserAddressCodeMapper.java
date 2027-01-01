package io.github.seenings.info.service.impl;

import io.github.seenings.address.http.HttpCityService;
import io.github.seenings.address.http.HttpProvinceService;
import io.github.seenings.info.util.UserAddressCodeUtil;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 用户地址新旧标识映射器：新版 6 位代码 → 旧 province/city 表自增 ID（双写兼容）。
 * seen-user 与省市字典分属不同库，通过 seen-other 的 HTTP 接口查询。
 *
 * @author 池老师
 * @since 2027-01-01
 */
@Component
@AllArgsConstructor
public class UserAddressCodeMapper {

    /**
     * 省份 HTTP 接口
     */
    private HttpProvinceService httpProvinceService;

    /**
     * 城市 HTTP 接口
     */
    private HttpCityService httpCityService;

    /**
     * 省级代码 → 旧省 ID
     *
     * @param provinceCode 6 位省码
     * @return 旧 province.id；找不到返回 null（保留旧字段为空，不影响 code 主链路）
     */
    public Integer provinceCodeToProvinceId(String provinceCode) {
        // 单码批量查询
        return httpProvinceService.provinceCodeToProvinceId(Set.of(provinceCode)).get(provinceCode);
    }

    /**
     * 地/县级代码 → 旧市 ID：先精确匹配，再取地级聚合兜底
     *
     * @param cityCode 用户选择的 6 位代码
     * @return 旧 city.id；找不到返回 null
     */
    public Integer cityCodeToCityId(String cityCode) {
        // 一次批量查全部候选，减少 HTTP 往返
        Set<String> candidates = new LinkedHashSet<>(UserAddressCodeUtil.cityIdCandidates(cityCode));
        var idMap = httpCityService.cityCodeToCityId(candidates);
        // 优先精确匹配（县级或地级码本身）
        for (String candidate : candidates) {
            Integer cityId = idMap.get(candidate);
            if (cityId != null) {
                return cityId;
            }
        }
        return null;
    }
}
