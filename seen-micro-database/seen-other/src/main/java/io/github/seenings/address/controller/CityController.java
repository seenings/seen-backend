package io.github.seenings.address.controller;

import io.github.seenings.address.http.HttpCityService;
import io.github.seenings.address.service.CityService;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Set;

/**
 * 城市
 */
@RestController
@AllArgsConstructor
public class CityController implements HttpCityService {

    private CityService cityService;

    @Override
    public Map<Integer, String> idToName(Set<Integer> ids) {
        return cityService.idToName(ids);
    }

    @Override
    public Map<String, Integer> cityCodeToCityId(Set<String> cityCodes) {
        // 新版 6 位法定代码映射旧 city 表自增 ID（池老师出品）
        return cityService.cityCodeToCityId(cityCodes);
    }
}
