package io.github.seenings.login.mail;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 邮箱地址归一化与格式校验工具：统一小写去空白，保证注册与登录命中同一账号。
 *
 * @author 池老师
 */
public final class EmailUtil {

    /** 邮箱格式：用户名@域名.后缀，限制常见字符与总长度 */
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    /** 邮箱最大长度：与数据库 email 字段 varchar(128) 对齐 */
    public static final int MAX_LENGTH = 128;

    private EmailUtil() {
    }

    /**
     * 归一化邮箱：去除首尾空白并转为小写。
     *
     * @param email 原始邮箱
     * @return 归一化后的邮箱，入参为空返回空字符串
     */
    public static String normalize(String email) {
        // 空值按空字符串处理，避免调用方反复判空
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 校验邮箱格式是否合法（会先归一化）。
     *
     * @param email 原始邮箱
     * @return 合法返回 true
     */
    public static boolean isValid(String email) {
        // 先归一化再去空白与大小写差异
        String normalized = normalize(email);
        // 长度越界或格式不匹配均视为非法
        return !normalized.isEmpty()
                && normalized.length() <= MAX_LENGTH
                && EMAIL_PATTERN.matcher(normalized).matches();
    }
}
