package io.github.seenings.company.parser;

import io.github.seenings.company.util.CompanyNameUtil;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 企业热搜榜 HTML 解析器。
 * <p>
 * 为应对页面改版，解析采用多级策略：优先解析热搜列表项 {@code class="co1"} 中的企业名称，
 * 其次回退到列表中的 {@code ellipsis} 文本；自动处理 HTML 实体、Unicode 转义、多余空白，
 * 并识别 WAF 挑战页避免把验证脚本误当企业名称。
 *
 * @author 池老师
 */
@Component
public class CompanyHotListParser {

    /**
     * 主解析规则：匹配 class 中包含 co1 的常见标签（页面实际为 div.co1）
     */
    private static final Pattern CO1_PATTERN = Pattern.compile(
            "(?is)<(?:div|span|p|li|a)\\b[^>]*\\bclass\\s*=\\s*(\"[^\"]*\\bco1\\b[^\"]*\"|'[^']*\\bco1\\b[^']*')[^>]*>(.*?)</(?:div|span|p|li|a)>");

    /**
     * 兜底解析规则：匹配 class 中包含 ellipsis 的文本（部分改版可能不再使用 co1）
     */
    private static final Pattern ELLIPSIS_PATTERN = Pattern.compile(
            "(?is)<(?:div|span|p)\\b[^>]*\\bclass\\s*=\\s*(\"[^\"]*\\bellipsis\\b[^\"]*\"|'[^']*\\bellipsis\\b[^']*')[^>]*>(.*?)</(?:div|span|p)>");

    /**
     * 剥离标签规则
     */
    private static final Pattern TAG_PATTERN = Pattern.compile("(?s)<[^>]+>");

    /**
     * Unicode 转义解码规则（如 \\u4e2d\\u56fd）
     */
    private static final Pattern UNICODE_ESCAPE_PATTERN = Pattern.compile("\\\\u([0-9a-fA-F]{4})");

    /**
     * 热搜名称最大条数，避免异常页面产生超大集合
     */
    private static final int MAX_ITEMS = 500;

    /**
     * 兜底解析时需要排除的页面提示词
     */
    private static final Set<String> UI_BLACKLIST = Set.of(
            "热搜榜", "一天热搜", "一周热搜", "企业信用信息", "经营异常名录", "严重违法失信名单",
            "请输入企业名称", "查询", "首页", "登录", "注册", "更多");

    /**
     * 解析企业热搜榜 HTML。
     *
     * @param html 页面 HTML
     * @return 去重后的企业名称列表（周热搜优先）；页面为空或为 WAF 挑战页返回空列表
     */
    public List<String> parse(String html) {
        // 空页面或 WAF 挑战页直接返回空列表
        if (html == null || html.isBlank() || looksLikeChallenge(html)) {
            return List.of();
        }
        // 使用 LinkedHashSet 保序去重
        LinkedHashSet<String> names = new LinkedHashSet<>();
        // 定位周热搜容器位置，优先提取周热搜名称
        int weekIndex = indexOfIgnoreCase(html, "week_div");
        if (weekIndex > 0) {
            // 先提取周热搜区域
            extractByPattern(html.substring(weekIndex), CO1_PATTERN, names, false);
            // 再提取其余区域（含一天热搜）
            extractByPattern(html.substring(0, weekIndex), CO1_PATTERN, names, false);
        } else {
            // 无周热搜标识时直接解析整页
            extractByPattern(html, CO1_PATTERN, names, false);
        }
        // 主规则未解析到时启用兜底规则
        if (names.isEmpty()) {
            extractByPattern(html, ELLIPSIS_PATTERN, names, true);
        }
        // 限制最大条数并返回
        return new ArrayList<>(names).stream().limit(MAX_ITEMS).toList();
    }

    /**
     * 判断页面是否为 WAF 挑战或环境校验页。
     *
     * @param html 页面内容
     * @return 是挑战页返回 true
     */
    public static boolean looksLikeChallenge(String html) {
        // 空内容不视为挑战页，交由调用方按解析失败处理
        if (html == null || html.isBlank()) {
            return false;
        }
        // 统一转小写做特征匹配
        String lower = html.toLowerCase(Locale.ROOT);
        // 真实页面也会引用防爬脚本（如 ctct_bundle），已含热搜列表容器或企业名称节点时直接视为正常页面
        if (lower.contains("week_div") || lower.contains("day_div") || lower.contains("class=\"co1")) {
            return false;
        }
        // 加速乐/知道创宇 WAF 的典型特征
        return lower.contains("__jsl_clearance")
                || lower.contains("environment checking")
                || lower.contains("ctct_bundle")
                || lower.contains("document.cookie=('_')")
                || lower.contains("location.href=location.pathname");
    }

    /**
     * 按指定规则提取名称并加入结果集。
     *
     * @param html      待解析 HTML 片段
     * @param pattern   提取规则
     * @param output    结果集合
     * @param strictMode 是否启用兜底严格过滤（要求像企业名称）
     */
    private void extractByPattern(String html, Pattern pattern, Set<String> output, boolean strictMode) {
        // 逐项匹配候选文本
        Matcher matcher = pattern.matcher(html);
        while (matcher.find()) {
            // 第 2 组为标签内部文本
            String raw = matcher.group(2);
            // 清洗并归一化名称
            String name = cleanCandidate(raw);
            // 过滤非法或明显非企业名称的内容
            if (!CompanyNameUtil.isValid(name) || name.length() < 2 || UI_BLACKLIST.contains(name)) {
                continue;
            }
            // 兜底模式额外要求名称包含常见企业后缀，降低误提取概率
            if (strictMode && !looksLikeCompanyName(name)) {
                continue;
            }
            // 加入结果集自动去重
            output.add(name);
        }
    }

    /**
     * 清洗候选文本：剥离标签、解码实体与 Unicode 转义并归一化空白。
     *
     * @param raw 原始标签文本
     * @return 清洗后的名称
     */
    private String cleanCandidate(String raw) {
        // 空值直接返回空字符串
        if (raw == null) {
            return "";
        }
        // 去掉内部嵌套标签
        String text = TAG_PATTERN.matcher(raw).replaceAll("");
        // 解码 HTML 实体
        text = HtmlUtils.htmlUnescape(text);
        // 解码少量页面内联的 Unicode 转义
        text = decodeUnicodeEscapes(text);
        // 兼容 URL 编码文本（仅在包含百分号编码时尝试解码）
        if (text.contains("%")) {
            try {
                String decoded = URLDecoder.decode(text, StandardCharsets.UTF_8);
                // 解码结果更完整时才采用
                if (decoded.length() >= text.length()) {
                    text = decoded;
                }
            } catch (IllegalArgumentException ignored) {
                // 非合法 URL 编码时保留原文
            }
        }
        // 统一空白并去首尾空格
        return CompanyNameUtil.normalize(text);
    }

    /**
     * 解码字符串中的 Unicode 转义序列。
     *
     * @param text 原始文本
     * @return 解码后的文本
     */
    private String decodeUnicodeEscapes(String text) {
        // 不包含转义标记时直接返回
        if (text == null || !text.contains("\\u")) {
            return text;
        }
        // 逐段解码 \\uXXXX
        Matcher matcher = UNICODE_ESCAPE_PATTERN.matcher(text);
        StringBuilder builder = new StringBuilder();
        while (matcher.find()) {
            // 将十六进制码点转为字符后追加
            matcher.appendReplacement(builder, Matcher.quoteReplacement(
                    String.valueOf((char) Integer.parseInt(matcher.group(1), 16))));
        }
        matcher.appendTail(builder);
        return builder.toString();
    }

    /**
     * 兜底模式下判断文本是否像企业名称。
     *
     * @param name 归一化后的名称
     * @return 像企业名称返回 true
     */
    private boolean looksLikeCompanyName(String name) {
        // 常见企业名称后缀关键字
        return name.contains("公司") || name.contains("集团") || name.contains("企业")
                || name.contains("中心") || name.contains("厂") || name.contains("店")
                || name.contains("事务所") || name.contains("合作社") || name.contains("研究院")
                || name.contains("研究所") || name.contains("银行") || name.contains("医院")
                || name.contains("学校") || name.contains("大学") || name.contains("委员会")
                || name.contains("协会") || name.contains("工作室") || name.contains("经营部")
                || name.contains("服务部") || name.contains("合伙");
    }

    /**
     * 忽略大小写查找子串位置。
     *
     * @param text  原文本
     * @param token 待查找子串
     * @return 小写后的首次出现位置，未找到返回 -1
     */
    private int indexOfIgnoreCase(String text, String token) {
        return text.toLowerCase(Locale.ROOT).indexOf(token.toLowerCase(Locale.ROOT));
    }
}
