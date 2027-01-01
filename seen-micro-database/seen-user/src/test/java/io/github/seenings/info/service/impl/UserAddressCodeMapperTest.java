package io.github.seenings.info.service.impl;

import io.github.seenings.address.http.HttpCityService;
import io.github.seenings.address.http.HttpProvinceService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Map;
import java.util.Set;

/**
 * 用户地址新旧标识映射器单测：6 位代码 → 旧省/市 ID 的精确与兜底逻辑。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public class UserAddressCodeMapperTest {

    @Test
    public void shouldMapProvinceCodeDirectly() {
        // 省份接口按代码返回旧 ID
        HttpProvinceService provinceService = Mockito.mock(HttpProvinceService.class);
        HttpCityService cityService = Mockito.mock(HttpCityService.class);
        Mockito.when(provinceService.provinceCodeToProvinceId(Set.of("130000")))
                .thenReturn(Map.of("130000", 3));
        UserAddressCodeMapper mapper = new UserAddressCodeMapper(provinceService, cityService);
        Assertions.assertEquals(3, mapper.provinceCodeToProvinceId("130000"));
    }

    @Test
    public void shouldPreferExactCityCodeMatch() {
        // 旧 city 表同时存在县级与地级行时优先精确匹配县级
        HttpProvinceService provinceService = Mockito.mock(HttpProvinceService.class);
        HttpCityService cityService = Mockito.mock(HttpCityService.class);
        Mockito.when(cityService.cityCodeToCityId(Set.of("130102", "130100")))
                .thenReturn(Map.of("130102", 101, "130100", 100));
        UserAddressCodeMapper mapper = new UserAddressCodeMapper(provinceService, cityService);
        Assertions.assertEquals(101, mapper.cityCodeToCityId("130102"));
    }

    @Test
    public void shouldFallBackToPrefectureAggregation() {
        // 旧 city 表只有地级聚合行（如 110100 市辖区）时向下取整兜底
        HttpProvinceService provinceService = Mockito.mock(HttpProvinceService.class);
        HttpCityService cityService = Mockito.mock(HttpCityService.class);
        Mockito.when(cityService.cityCodeToCityId(Set.of("110101", "110100")))
                .thenReturn(Map.of("110100", 1));
        UserAddressCodeMapper mapper = new UserAddressCodeMapper(provinceService, cityService);
        Assertions.assertEquals(1, mapper.cityCodeToCityId("110101"));
    }

    @Test
    public void shouldReturnNullWhenNothingMatches() {
        // 两个候选都查不到时返回 null，保留旧 ID 为空不阻塞 code 主链路
        HttpProvinceService provinceService = Mockito.mock(HttpProvinceService.class);
        HttpCityService cityService = Mockito.mock(HttpCityService.class);
        Mockito.when(cityService.cityCodeToCityId(Mockito.anySet())).thenReturn(Map.of());
        UserAddressCodeMapper mapper = new UserAddressCodeMapper(provinceService, cityService);
        Assertions.assertNull(mapper.cityCodeToCityId("990101"));
    }
}
