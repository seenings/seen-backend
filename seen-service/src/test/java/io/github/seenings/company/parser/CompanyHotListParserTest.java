package io.github.seenings.company.parser;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 企业热搜榜 HTML 解析器单元测试：覆盖真实页面结构、改版结构、实体解码、去重与 WAF 挑战页识别。
 *
 * @author 池老师
 */
public class CompanyHotListParserTest {

    /** 被测解析器 */
    private final CompanyHotListParser parser = new CompanyHotListParser();

    /**
     * 应按真实页面结构解析一天热搜与一周热搜，周热搜优先、自动去重并兼容实体与空白。
     */
    @Test
    public void shouldParseRealPageStructure() {
        // 构造贴近真实页面的 HTML：包含一天热搜、一周热搜、重复企业和 HTML 实体
        String html = """
                <div class="hot-ent-layout">
                  <div class="hot hot1 fl" id="day_div">
                    <div class="hot-title hot-title1">一天热搜</div>
                    <ul class="listUla">
                      <li><i class="fl lll top1" data-value="1"></i><a href="/x"><div class="co1 ellipsis fl">中建三局集团有限公司</div></a><div class="co3 fl numc">670</div></li>
                      <li><i class="fl lll top2"></i><a href="/y"><div class="co1 ellipsis fl">河南平芝高压开关有限公司</div></a><div class="co3 fl numc">523</div></li>
                    </ul>
                  </div>
                  <div class="hot fl" id="week_div">
                    <div class="hot-title hot-title2">一周热搜</div>
                    <ul class="listUla">
                      <li><i class="fl lll top1"></i><a href="/z"><div class="co1 ellipsis fl">  深圳创维光伏科技股份有限公司 </div></a></li>
                      <li><i class="fl lll top2"></i><a href="/z"><div class="co1 ellipsis fl">中建三局集团有限公司</div></a></li>
                      <li><i class="fl lll top3"></i><a href="/z"><div class="co1 ellipsis fl">A&amp;B（中国）有限公司</div></a></li>
                    </ul>
                  </div>
                </div>
                """;
        // 解析企业名称
        List<String> names = parser.parse(html);
        // 周热搜最先出现，随后是一天热搜，重复项被去掉
        assertEquals(List.of("深圳创维光伏科技股份有限公司", "中建三局集团有限公司",
                "A&B（中国）有限公司", "河南平芝高压开关有限公司"), names);
    }

    /**
     * 页面改版为 span.co1 / 单引号 class / Unicode 转义时应仍可解析。
     */
    @Test
    public void shouldParseAlternativeMarkup() {
        // 构造改版 HTML：单引号 class、span 标签与 Unicode 转义
        String html = """
                <div class='hot' id='week_div'>
                  <span class='co1 ellipsis'>\\u5317\\u4eac\\u67d0\\u67d0\\u79d1\\u6280\\u6709\\u9650\\u516c\\u53f8</span>
                  <p class="co1">上海示例（集团）有限公司</p>
                </div>
                """;
        // 解析结果应解码 Unicode 转义并同时识别不同标签
        assertEquals(List.of("北京某某科技有限公司", "上海示例（集团）有限公司"), parser.parse(html));
    }

    /**
     * 页面缺少 co1 时启用 ellipsis 兜底，并过滤掉非企业文案。
     */
    @Test
    public void shouldFallbackToEllipsisPattern() {
        // 构造仅含 ellipsis 类名的改版页面，混入非企业 UI 文案
        String html = """
                <div class="list">
                  <div class="title ellipsis">热搜榜</div>
                  <div class="item ellipsis">杭州阿里巴巴网络科技有限公司</div>
                  <div class="item ellipsis">查询</div>
                </div>
                """;
        // 仅保留带企业后缀的名称
        assertEquals(List.of("杭州阿里巴巴网络科技有限公司"), parser.parse(html));
    }

    /**
     * WAF 挑战页不得解析出企业名称，并能被明确识别。
     */
    @Test
    public void shouldRejectChallengePage() {
        // 加速乐第一阶段挑战脚本
        String challenge = "<script>document.cookie=('_'+'_js_clearance')=...;location.href=location.pathname+location.search</script>";
        // 识别为挑战页
        assertTrue(CompanyHotListParser.looksLikeChallenge(challenge));
        // 不解析出任何名称
        assertTrue(parser.parse(challenge).isEmpty());
        // 环境校验页同样识别为挑战页
        assertTrue(CompanyHotListParser.looksLikeChallenge("<title>Environment Checking</title>"));
        // 正常页面不误判
        assertFalse(CompanyHotListParser.looksLikeChallenge("<div class=\"co1\">某某有限公司</div>"));
        // 真实页面引用了防爬脚本 ctct_bundle，但已渲染出热搜列表时不得误判为挑战页
        String realPage = "<html><head><script src=\"/ctct_bundle_fdab54c7.js\"></script></head>"
                + "<body><div id=\"week_div\"><div class=\"co1\">某某有限公司</div></div></body></html>";
        assertFalse(CompanyHotListParser.looksLikeChallenge(realPage));
    }

    /**
     * 空页面与杂乱 HTML 应安全返回空列表，不抛异常。
     */
    @Test
    public void shouldHandleBlankAndBrokenHtml() {
        // 空输入
        assertTrue(parser.parse(null).isEmpty());
        // 空白输入
        assertTrue(parser.parse("  ").isEmpty());
        // 无结构 HTML
        assertTrue(parser.parse("<html><body><div>没有列表</div></body></html>").isEmpty());
    }
}
