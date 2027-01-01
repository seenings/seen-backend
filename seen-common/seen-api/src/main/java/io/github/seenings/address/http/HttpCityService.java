package io.github.seenings.address.http;

import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.Map;
import java.util.Set;

import static io.github.seenings.sys.constant.SeenConstant.FEIGN_VERSION;

/**
 * 城市
 */
@HttpExchange(FEIGN_VERSION + "address/city")
public interface HttpCityService {
    @PostExchange("id-to-name")
    Map<Integer, String> idToName(@RequestBody Set<Integer> ids);

    /**
     * 城市（6 位法定代码）→ 旧 city 表自增 ID（池老师出品）
     *
     * @param cityCodes 6 位代码集合
     * @return 代码到旧 ID 映射
     */
    @PostExchange("city-code-to-city-id")
    Map<String, Integer> cityCodeToCityId(@RequestBody Set<String> cityCodes);
}
