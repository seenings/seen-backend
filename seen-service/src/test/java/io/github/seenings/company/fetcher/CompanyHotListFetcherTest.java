package io.github.seenings.company.fetcher;

import com.sun.net.httpserver.HttpServer;
import io.github.seenings.sys.config.SeenConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 企业热搜榜抓取器单元测试：使用本地 HTTP 服务验证正常抓取、GZIP 解压、编码识别、重试与 WAF 拦截识别。
 *
 * @author 池老师
 */
public class CompanyHotListFetcherTest {

    /** 本地测试 HTTP 服务 */
    private HttpServer server;

    /** 服务基础地址 */
    private String baseUrl;

    /** 被测抓取器 */
    private CompanyHotListFetcher fetcher;

    /**
     * 启动本地测试服务并构造抓取器配置。
     *
     * @throws IOException 启动失败
     */
    @BeforeEach
    public void setUp() throws IOException {
        // 绑定随机端口
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // 记录基础地址
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        // 配置较短超时与重试间隔，加快测试
        SeenConfig config = new SeenConfig();
        config.getCompanyConfig().setFetchTimeoutSeconds(3);
        config.getCompanyConfig().setFetchRetryTimes(3);
        config.getCompanyConfig().setFetchRetryIntervalMillis(10);
        // 设置默认地址避免空值
        config.getCompanyConfig().setHotListUrl(baseUrl + "/ok");
        // 构造抓取器
        fetcher = new CompanyHotListFetcher(config);
        // 启动服务
        server.start();
    }

    /**
     * 关闭本地测试服务。
     */
    @AfterEach
    public void tearDown() {
        // 停止服务释放端口
        if (server != null) {
            server.stop(0);
        }
    }

    /**
     * 正常返回 GZIP 压缩 HTML 时应自动解压并返回页面正文。
     *
     * @throws IOException 写出响应失败
     */
    @Test
    public void shouldFetchAndDecompressGzipHtml() throws IOException {
        // 构造含企业名称的页面
        String html = "<div id=\"week_div\"><div class=\"co1\">测试科技有限公司</div></div>";
        // 压缩页面内容
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(html.getBytes(StandardCharsets.UTF_8));
        }
        // 注册处理器返回 GZIP 响应
        server.createContext("/ok", exchange -> {
            // 设置响应头
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=UTF-8");
            exchange.getResponseHeaders().add("Content-Encoding", "gzip");
            // 写出压缩内容
            exchange.sendResponseHeaders(200, compressed.size());
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(compressed.toByteArray());
            }
        });
        // 调用抓取
        String result = fetcher.fetch(baseUrl + "/ok");
        // 解压后内容应与原始页面一致
        assertEquals(html, result);
    }

    /**
     * 响应头未声明编码但页面 meta 为 GBK 时应按 meta 解码。
     *
     * @throws IOException 写出响应失败
     */
    @Test
    public void shouldDetectCharsetFromMeta() throws IOException {
        // 构造 GBK 编码页面
        byte[] gbk = "<html><head><meta charset=\"gbk\"></head><body>中文科技有限公司</body></html>"
                .getBytes(Charset.forName("GBK"));
        // 注册处理器
        server.createContext("/gbk", exchange -> {
            // 不声明 Content-Type 字符集
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            // 写出字节
            exchange.sendResponseHeaders(200, gbk.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(gbk);
            }
        });
        // 抓取并断言中文未乱码
        assertTrue(fetcher.fetch(baseUrl + "/gbk").contains("中文科技有限公司"));
    }

    /**
     * 首次遇到 WAF 挑战后重试成功时应返回正常页面。
     *
     * @throws IOException 写出响应失败
     */
    @Test
    public void shouldRetryAfterChallenge() throws IOException {
        // 记录请求次数
        AtomicInteger counter = new AtomicInteger();
        // 注册先挑战后正常的处理器
        server.createContext("/flaky", exchange -> {
            // 第一次返回 WAF 挑战页，之后返回正常页面
            byte[] body = (counter.getAndIncrement() == 0
                    ? "<title>Environment Checking</title><script src=\"/ctct_bundle.js\"></script>"
                    : "<div class=\"co1\">重试成功有限公司</div>").getBytes(StandardCharsets.UTF_8);
            // 返回响应
            exchange.sendResponseHeaders(counter.get() == 1 ? 521 : 200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        // 抓取结果应为正常页面
        assertTrue(fetcher.fetch(baseUrl + "/flaky").contains("重试成功有限公司"));
        // 应实际请求了两次
        assertEquals(2, counter.get());
    }

    /**
     * 持续返回 WAF 挑战页时应重试耗尽并抛出明确异常。
     *
     * @throws IOException 写出响应失败
     */
    @Test
    public void shouldFailAfterRetriesExhausted() throws IOException {
        // 注册始终返回挑战页的处理器
        server.createContext("/challenge", exchange -> {
            // 挑战页内容
            byte[] body = "<script>document.cookie=('_'+'_jsl_clearance')</script>".getBytes(StandardCharsets.UTF_8);
            // 返回 521
            exchange.sendResponseHeaders(521, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        // 调用抓取应抛异常且提示 WAF
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> fetcher.fetch(baseUrl + "/challenge"));
        // 异常信息包含重试结果说明
        assertTrue(exception.getMessage().contains("获取企业热搜榜失败"));
    }
}
