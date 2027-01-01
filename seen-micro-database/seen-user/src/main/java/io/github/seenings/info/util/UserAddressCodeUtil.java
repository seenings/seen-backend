package io.github.seenings.info.util;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 用户地址行政区划代码工具：新版居住地/出生地使用民政部法定 6 位代码。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public final class UserAddressCodeUtil {

    /**
     * 6 位数字码（省/地/县）
     */
    private static final Pattern SIX_DIGITS = Pattern.compile("^\\d{6}$");

    private UserAddressCodeUtil() {
    }

    /**
     * 省级代码校验：6 位数字且后 4 位为 0
     *
     * @param code 归一化代码
     * @return 是否合法
     */
    public static boolean isValidProvinceCode(String code) {
        return code != null && SIX_DIGITS.matcher(code).matches() && code.endsWith("0000");
    }

    /**
     * 地/县级代码校验：6 位数字
     *
     * @param code 归一化代码
     * @return 是否合法
     */
    public static boolean isValidCityCode(String code) {
        return code != null && SIX_DIGITS.matcher(code).matches();
    }

    /**
     * 旧 city 表 ID 映射候选：先精确匹配县/地码，再兜底地级聚合码（前 4 位 + 00）。
     * 旧 city 表只有地级聚合行（如 110100 市辖区），县级新码需向下取整映射。
     *
     * @param cityCode 用户选择的 6 位代码
     * @return 映射候选代码列表
     */
    public static List<String> cityIdCandidates(String cityCode) {
        // 非法输入无候选
        if (!isValidCityCode(cityCode)) {
            return List.of();
        }
        // 县级码 → 追加地级兜底
        return cityCode.endsWith("00")
                ? List.of(cityCode)
                : List.of(cityCode, cityCode.substring(0, 4) + "00");
    }
}
