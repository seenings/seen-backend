package io.github.seenings.info.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 用户地址代码工具单测：校验与旧 city 表映射候选。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public class UserAddressCodeUtilTest {

    @Test
    public void shouldValidateProvinceCode() {
        // 合法省码：6 位且后 4 位为 0
        Assertions.assertTrue(UserAddressCodeUtil.isValidProvinceCode("110000"));
        // 县码不是省码
        Assertions.assertFalse(UserAddressCodeUtil.isValidProvinceCode("110101"));
        // 非法输入
        Assertions.assertFalse(UserAddressCodeUtil.isValidProvinceCode(null));
        Assertions.assertFalse(UserAddressCodeUtil.isValidProvinceCode("1100"));
    }

    @Test
    public void shouldValidateCityCode() {
        // 地/县级 6 位代码
        Assertions.assertTrue(UserAddressCodeUtil.isValidCityCode("110101"));
        Assertions.assertTrue(UserAddressCodeUtil.isValidCityCode("110100"));
        Assertions.assertFalse(UserAddressCodeUtil.isValidCityCode("110101001"));
        Assertions.assertFalse(UserAddressCodeUtil.isValidCityCode(null));
    }

    @Test
    public void shouldBuildCityIdCandidates() {
        // 县级码：先精确县级，再地级兜底
        Assertions.assertEquals(List.of("110101", "110100"), UserAddressCodeUtil.cityIdCandidates("110101"));
        // 地级码本身：只有精确候选
        Assertions.assertEquals(List.of("110100"), UserAddressCodeUtil.cityIdCandidates("110100"));
        // 非法输入：无候选
        Assertions.assertEquals(List.of(), UserAddressCodeUtil.cityIdCandidates("abc"));
    }
}
