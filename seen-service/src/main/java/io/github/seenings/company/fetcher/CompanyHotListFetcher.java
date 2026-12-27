package io.github.seenings.company.fetcher;

import io.github.seenings.company.parser.CompanyHotListParser;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.model.SeenCompanyConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * 企业热搜榜页面抓取器：使用 JDK HttpClient 发起浏览器化请求，支持超时、重试、压缩与编码识别。
 *
 * @author 池老师
 */
@Slf4j
@Component
public class CompanyHotListFetcher {

    /**
     * 浏览器 UA，降低被站点直接拒绝的概率
     */
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    /**
     * 页面 meta 编码识别规则
     */
    private static final Pattern META_CHARSET_PATTERN = Pattern.compile(
            "(?i)<meta[^>]+charset\\s*=\\s*[\"']?\\s*([a-zA-Z0-9_\\-]+)");

    /**
     * 全局配置
     */
    private final SeenConfig seenConfig;

    /**
     * 构造抓取器。
     *
     * @param seenConfig 全局配置
     */
    public CompanyHotListFetcher(SeenConfig seenConfig) {
        // 注入全局配置以读取抓取地址、超时与重试参数
        this.seenConfig = seenConfig;
    }

    /**
     * 抓取默认配置的热搜榜页面。
     *
     * @return 页面 HTML
     */
    public String fetch() {
        // 读取公司名称词库配置
        SeenCompanyConfig config = seenConfig.getCompanyConfig();
        // 目标页面地址
        String hotListUrl = config.getHotListUrl();
        // 未配置渲染侧车时保持原有直连抓取逻辑
        String renderUrl = config.getRenderUrl();
        if (renderUrl == null || renderUrl.isBlank()) {
            return fetch(hotListUrl);
        }
        try {
            // 优先直连抓取，成功时无需启动浏览器
            return fetch(hotListUrl);
        } catch (IllegalStateException directError) {
            // 直连被 WAF 拦截或失败时，记录原因并回退无头浏览器渲染侧车
            log.warn("企业热搜榜直连抓取失败，改用无头浏览器渲染侧车：{}", directError.getMessage());
            // 渲染侧车地址与超时配置
            String renderRequestUrl = buildRenderUrl(renderUrl, hotListUrl);
            Duration renderTimeout = Duration.ofSeconds(Math.max(1, config.getRenderTimeoutSeconds()));
            try {
                // 调用渲染侧车抓取最终渲染后的 HTML；侧车内部已等待并多次推进 WAF 挑战，单次请求即可避免连续重试被风控
                return fetch(renderRequestUrl, renderTimeout, 1);
            } catch (IllegalStateException renderError) {
                // 直连与渲染均失败时返回合并原因，保留旧词库与缓存
                throw new IllegalStateException("获取企业热搜榜失败：" + directError.getMessage()
                        + "；渲染侧车兜底失败：" + renderError.getMessage());
            }
        }
    }

    /**
     * 抓取指定地址页面，失败按配置重试。
     *
     * @param url 页面地址
     * @return 页面 HTML
     */
    public String fetch(String url) {
        // 读取公司名称词库配置
        SeenCompanyConfig config = seenConfig.getCompanyConfig();
        // 超时时间兜底为 15 秒
        Duration timeout = Duration.ofSeconds(Math.max(1, config.getFetchTimeoutSeconds()));
        // 按配置次数与超时抓取
        return fetch(url, timeout, Math.max(1, config.getFetchRetryTimes()));
    }

    /**
     * 按指定超时与尝试次数抓取页面。
     *
     * @param url         页面地址
     * @param timeout     单次请求超时时间
     * @param maxAttempts 最大尝试次数（至少 1）
     * @return 页面 HTML
     */
    private String fetch(String url, Duration timeout, int maxAttempts) {
        // 读取公司名称词库配置
        SeenCompanyConfig config = seenConfig.getCompanyConfig();
        // 记录最后一次失败原因
        String lastError = "未知错误";
        // 逐次尝试抓取
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                // 创建带超时与自动重定向的 HTTP 客户端
                HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(timeout)
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
                // 构造浏览器化 GET 请求
                HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                        .timeout(timeout)
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                        .header("Referer", "https://www.gsxt.gov.cn/")
                        .header("Cache-Control", "no-cache")
                        .header("Accept-Encoding", "gzip")
                        .GET()
                        .build();
                // 发送请求并读取原始字节
                HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                // 解压并解码响应体
                String body = decodeBody(response);
                // 状态码非 200 或命中 WAF 挑战页时记录错误并重试
                if (response.statusCode() != 200) {
                    lastError = "HTTP " + response.statusCode();
                } else if (CompanyHotListParser.looksLikeChallenge(body)) {
                    lastError = "被站点安全校验（WAF 挑战页）拦截";
                } else {
                    // 成功返回页面内容
                    return body;
                }
            } catch (InterruptedException e) {
                // 恢复中断标记并终止重试
                Thread.currentThread().interrupt();
                throw new IllegalStateException("获取企业热搜榜被中断", e);
            } catch (IOException | IllegalArgumentException e) {
                // 记录网络或地址异常原因
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
            // 未达到最大尝试次数时等待后重试
            if (attempt < maxAttempts && config.getFetchRetryIntervalMillis() > 0) {
                try {
                    Thread.sleep(config.getFetchRetryIntervalMillis());
                } catch (InterruptedException e) {
                    // 恢复中断标记并终止重试
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("获取企业热搜榜被中断", e);
                }
            }
        }
        // 所有尝试失败后抛出统一异常
        throw new IllegalStateException("获取企业热搜榜失败：" + lastError);
    }

    /**
     * 构造渲染侧车请求地址：支持 {url} 占位符，否则自动追加 url 查询参数。
     *
     * @param renderUrl 侧车地址
     * @param targetUrl 目标页面地址
     * @return 侧车请求地址
     */
    private String buildRenderUrl(String renderUrl, String targetUrl) {
        // 目标地址按 UTF-8 编码，避免查询串中的 & ? 破坏侧车参数结构
        String encodedTarget = URLEncoder.encode(targetUrl, StandardCharsets.UTF_8);
        // 配置了占位符时直接替换
        if (renderUrl.contains("{url}")) {
            return renderUrl.replace("{url}", encodedTarget);
        }
        // 未配置占位符时按是否已有查询串选择分隔符
        String separator = renderUrl.contains("?") ? "&" : "?";
        return renderUrl + separator + "url=" + encodedTarget;
    }

    /**
     * 解压并解码响应体：优先响应头编码，其次页面 meta 编码，默认 UTF-8。
     *
     * @param response HTTP 响应
     * @return 解码后的页面文本
     * @throws IOException 解压失败
     */
    private String decodeBody(HttpResponse<byte[]> response) throws IOException {
        // 读取原始字节
        byte[] bytes = response.body() == null ? new byte[0] : response.body();
        // 判断是否需要 GZIP 解压
        String encoding = response.headers().firstValue("Content-Encoding").orElse("");
        if (encoding.toLowerCase(Locale.ROOT).contains("gzip") && bytes.length > 0) {
            try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                bytes = gzip.readAllBytes();
            }
        }
        // 尝试从响应头读取字符集
        String charsetName = response.headers().firstValue("Content-Type").orElse("")
                .toLowerCase(Locale.ROOT);
        Charset charset = StandardCharsets.UTF_8;
        // 响应头包含 charset 时按声明解码
        int charsetIndex = charsetName.indexOf("charset=");
        if (charsetIndex >= 0) {
            String declared = charsetName.substring(charsetIndex + "charset=".length()).split(";")[0].trim();
            charset = safeCharset(declared, charset);
        } else {
            // 响应头未声明时探测页面 meta charset
            String head = new String(bytes, StandardCharsets.ISO_8859_1);
            Matcher matcher = META_CHARSET_PATTERN.matcher(head);
            if (matcher.find()) {
                charset = safeCharset(matcher.group(1), charset);
            }
        }
        // 按识别出的编码解码
        return new String(bytes, charset);
    }

    /**
     * 安全解析字符集，不支持时回退默认字符集。
     *
     * @param name       字符集名称
     * @param fallback   回退字符集
     * @return 可用字符集
     */
    private Charset safeCharset(String name, Charset fallback) {
        try {
            // 支持常见 gb2312/gbk 别名并正确映射
            if (name == null || name.isBlank()) {
                return fallback;
            }
            // 使用 Charset.forName 校验并获取字符集
            return Charset.forName(name.trim());
        } catch (RuntimeException e) {
            // 非法字符集时回退
            log.debug("无法识别的页面字符集 {}，回退 UTF-8", name);
            return fallback;
        }
    }
}
