package io.github.seenings.company.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 公司名称工具单元测试：归一化、合法性校验与关键字匹配排序。
 *
 * @author 池老师
 */
public class CompanyNameUtilTest {

    /**
     * 归一化应去除首尾空白、合并连续空白并移除控制字符。
     */
    @Test
    public void shouldNormalizeCompanyName() {
        // 包含全角空格、换行与控制字符的名称应被归一化
        assertEquals("北京 某某 科技有限公司", CompanyNameUtil.normalize(" 北京\u3000 某某\n科技\u0000有限公司 "));
        // 空值返回空字符串
        assertEquals("", CompanyNameUtil.normalize(null));
        // 纯空白返回空字符串
        assertEquals("", CompanyNameUtil.normalize("   "));
    }

    /**
     * 合法性校验应拒绝空值、超长与 HTML 尖括号。
     */
    @Test
    public void shouldValidateCompanyName() {
        // 正常名称合法
        assertTrue(CompanyNameUtil.isValid("北京某某科技有限公司"));
        // 空名称非法
        assertFalse(CompanyNameUtil.isValid(""));
        // 超过 100 字符非法
        assertFalse(CompanyNameUtil.isValid("中".repeat(CompanyNameUtil.MAX_LENGTH + 1)));
        // 包含 HTML 标签非法
        assertFalse(CompanyNameUtil.isValid("某某<script>公司"));
    }

    /**
     * 匹配时未输入关键字直接返回空列表。
     */
    @Test
    public void matchShouldReturnEmptyWhenKeywordBlank() {
        // 空关键字
        assertTrue(CompanyNameUtil.match(List.of("北京某某科技有限公司"), "", 10).isEmpty());
        // 纯空白关键字
        assertTrue(CompanyNameUtil.match(List.of("北京某某科技有限公司"), "  ", 10).isEmpty());
    }

    /**
     * 匹配应前缀优先、包含其次并保持源列表顺序，同时限制返回条数。
     */
    @Test
    public void matchShouldPrioritizePrefixAndLimit() {
        // 构造包含前缀匹配与包含匹配的名称列表
        List<String> names = List.of("上海某某集团", "北京某某科技有限公司", "某某北京分公司", "北京某某网络有限公司");
        // 搜索“北京”：前缀命中的北京某某排在包含命中的某某北京之前
        List<String> result = CompanyNameUtil.match(names, " 北京 ", 2);
        // 条数应限制为 2
        assertEquals(2, result.size());
        // 前缀匹配优先
        assertEquals("北京某某科技有限公司", result.get(0));
        // 同前缀保持原顺序
        assertEquals("北京某某网络有限公司", result.get(1));
        // 大小写不敏感匹配英文名称
        assertEquals(List.of("ABC科技有限公司"), CompanyNameUtil.match(List.of("ABC科技有限公司"), "abc", 10));
    }
}
