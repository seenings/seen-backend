package io.github.seenings.address.admindivision;

import java.util.regex.Pattern;

/**
 * 行政区划代码工具：负责官方补零码到法定码的归一化与格式校验。
 * 法定口径：省/地/县为 6 位数字码，乡级为 9 位数字码（前 6 位为所属县级代码）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public final class AdminDivisionCodeUtil {

    /**
     * 6 位数字码（省/地/县）
     */
    private static final Pattern SIX_DIGITS = Pattern.compile("^\\d{6}$");

    /**
     * 9 位数字码（乡级）
     */
    private static final Pattern NINE_DIGITS = Pattern.compile("^\\d{9}$");

    private AdminDivisionCodeUtil() {
    }

    /**
     * 官方接口返回的补零码归一化为法定码：省级 110000000 → 110000，县级 110101000 → 110101，
     * 乡级 110101001 本身即 9 位有效码保持不变；非法输入返回 null。
     *
     * @param rawCode 官方返回代码（9 位或 12 位补零形式）
     * @param level   官方层级：1 省 2 地 3 县 4 乡
     * @return 归一化法定代码，非法时返回 null
     */
    public static String normalize(String rawCode, Integer level) {
        // 空值或非数字直接拒绝
        if (rawCode == null || rawCode.isBlank() || !rawCode.chars().allMatch(Character::isDigit)) {
            return null;
        }
        // 县级及以上取前 6 位，且剩余位必须全部为 0（保证是补零形式而非真实代码）
        if (level == null || level <= 3) {
            if (rawCode.length() < 6) {
                return null;
            }
            String six = rawCode.substring(0, 6);
            // 剩余位必须全为 0，否则是乡级代码被误标层级
            return rawCode.substring(6).chars().allMatch(c -> c == '0') ? six : null;
        }
        // 乡级固定取前 9 位，剩余位必须全为 0
        if (rawCode.length() < 9) {
            return null;
        }
        String nine = rawCode.substring(0, 9);
        return rawCode.substring(9).chars().allMatch(c -> c == '0') ? nine : null;
    }

    /**
     * 省级代码校验：6 位数字且后 4 位为 0
     *
     * @param code 归一化代码
     * @return 是否为合法省级代码
     */
    public static boolean isValidProvinceCode(String code) {
        return code != null && SIX_DIGITS.matcher(code).matches() && code.endsWith("0000");
    }

    /**
     * 地/县级代码校验：6 位数字（直辖市下辖区县也是 6 位）
     *
     * @param code 归一化代码
     * @return 是否为合法 6 位代码
     */
    public static boolean isValidSixDigitCode(String code) {
        return code != null && SIX_DIGITS.matcher(code).matches();
    }

    /**
     * 任意法定代码校验：6 位（省/地/县）或 9 位（乡级）
     *
     * @param code 归一化代码
     * @return 是否合法
     */
    public static boolean isValidCode(String code) {
        return isValidSixDigitCode(code) || (code != null && NINE_DIGITS.matcher(code).matches());
    }

    /**
     * 由县码推导所属地级码（前 4 位 + 00），用于兼容旧 city 表的地级聚合行
     *
     * @param sixDigitCode 6 位代码
     * @return 所属地级 6 位代码
     */
    public static String prefectureOf(String sixDigitCode) {
        return isValidSixDigitCode(sixDigitCode) ? sixDigitCode.substring(0, 4) + "00" : null;
    }

    /**
     * 构造民政部接口的 parentCode 参数：6 位码补零到 12 位，9 位码补零到 12 位
     *
     * @param code 归一化法定代码
     * @return 12 位补零形式
     */
    public static String toPaddedParent(String code) {
        // 空 parentCode 由调用方传空串表示查询省级
        if (code == null || code.isBlank()) {
            return "";
        }
        // 右侧补零到 12 位
        if (code.length() > 12) {
            return null;
        }
        return code + "0".repeat(12 - code.length());
    }
}
