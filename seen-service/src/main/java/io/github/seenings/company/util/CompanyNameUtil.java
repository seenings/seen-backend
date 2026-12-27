package io.github.seenings.company.util;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 公司名称归一化、合法性校验与关键字匹配工具。
 *
 * @author 池老师
 */
public final class CompanyNameUtil {

    /**
     * 公司名称最大长度：与 user_work_company.company_name 及 company_name.company_name 的 varchar(100) 对齐
     */
    public static final int MAX_LENGTH = 100;

    /**
     * 连续空白字符（含全角空格、不换行空格）合并规则
     */
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("[\\s\\u00A0\\u3000]+");

    /**
     * 控制字符过滤规则
     */
    private static final Pattern CONTROL_PATTERN = Pattern.compile("[\\p{Cntrl}]");

    private CompanyNameUtil() {
    }

    /**
     * 归一化公司名称：去首尾空白、合并连续空白并移除控制字符。
     *
     * @param name 原始公司名称
     * @return 归一化后的公司名称；入参为空返回空字符串
     */
    public static String normalize(String name) {
        // 空值直接返回空字符串，避免调用方反复判空
        if (name == null) {
            return "";
        }
        // 将不换行空格与全角空格统一为普通空格
        String normalized = name.replace('\u00A0', ' ').replace('\u3000', ' ');
        // 先把换行/制表符等空白合并为单个空格，避免后续控制字符过滤把分隔符直接删掉
        normalized = WHITESPACE_PATTERN.matcher(normalized).replaceAll(" ");
        // 再移除剩余控制字符并去首尾空白
        return CONTROL_PATTERN.matcher(normalized).replaceAll("").trim();
    }

    /**
     * 校验归一化后的公司名称是否合法。
     *
     * @param normalizedName 已归一化的公司名称
     * @return 合法返回 true
     */
    public static boolean isValid(String normalizedName) {
        // 非空、长度不超过字段上限且不包含 HTML 尖括号
        return normalizedName != null
                && !normalizedName.isEmpty()
                && normalizedName.length() <= MAX_LENGTH
                && normalizedName.indexOf('<') < 0
                && normalizedName.indexOf('>') < 0;
    }

    /**
     * 归一化用户输入的关键字：小写、去首尾空白。
     *
     * @param keyword 原始关键字
     * @return 归一化后的关键字
     */
    public static String normalizeKeyword(String keyword) {
        // 先做名称归一化再转小写，保证大小写联想一致
        return normalize(keyword).toLowerCase(Locale.ROOT);
    }

    /**
     * 按关键字匹配公司名称：前缀匹配优先、包含匹配其次，保持源列表顺序并限制条数。
     *
     * @param orderedNames 按热度/优先级排序的公司名称列表
     * @param keyword      用户输入关键字
     * @param limit        最大返回条数
     * @return 匹配结果；关键字为空或无匹配返回空列表
     */
    public static List<String> match(Collection<String> orderedNames, String keyword, int limit) {
        // 归一化关键字
        String normalizedKeyword = normalizeKeyword(keyword);
        // 未输入关键字不做任何匹配
        if (normalizedKeyword.isEmpty() || orderedNames == null || orderedNames.isEmpty() || limit <= 0) {
            return List.of();
        }
        // 过滤出包含关键字的名称并保持原顺序
        List<String> containsMatches = orderedNames.stream()
                // 过滤空值
                .filter(Objects::nonNull)
                // 转为小写判断是否包含关键字
                .filter(name -> name.toLowerCase(Locale.ROOT).contains(normalizedKeyword))
                // 去重并保持原顺序
                .distinct()
                .collect(Collectors.toList());
        // 前缀匹配排在包含匹配之后，最后截取限制条数
        return Stream.concat(
                        containsMatches.stream()
                                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(normalizedKeyword)),
                        containsMatches.stream()
                                .filter(name -> !name.toLowerCase(Locale.ROOT).startsWith(normalizedKeyword)))
                .limit(limit)
                .collect(Collectors.toList());
    }
}
