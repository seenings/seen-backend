package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.CascaderString;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 行政区划级联树构建单测：直辖市两级、普通省份三级的自然深度（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public class AdminDivisionTreeBuilderTest {

    @Test
    public void shouldBuildMunicipalityTwoLevelTree() {
        // 北京：官方数据无地级节点，区县直接挂省级
        List<AdminDivisionNode> rows = List.of(
                row("110000", null, "北京市", 1),
                row("110101", "110000", "东城区", 3),
                row("110102", "110000", "西城区", 3));
        List<CascaderString> tree = AdminDivisionTreeBuilder.build(rows);
        // 只有一个省级节点
        Assertions.assertEquals(1, tree.size());
        CascaderString beijing = tree.get(0);
        Assertions.assertEquals("110000", beijing.v());
        // 区县直接为其子级，深度为 2
        Assertions.assertEquals(2, beijing.c().size());
        Assertions.assertEquals("110101", beijing.c().get(0).v());
    }

    @Test
    public void shouldBuildProvinceThreeLevelTree() {
        // 河北：省 → 市 → 县 三级
        List<AdminDivisionNode> rows = List.of(
                row("130000", null, "河北省", 1),
                row("130100", "130000", "石家庄市", 2),
                row("130102", "130100", "长安区", 3));
        List<CascaderString> tree = AdminDivisionTreeBuilder.build(rows);
        CascaderString hebei = tree.get(0);
        // 市 → 县两级子级
        Assertions.assertEquals(1, hebei.c().size());
        Assertions.assertEquals("130100", hebei.c().get(0).v());
        Assertions.assertEquals("130102", hebei.c().get(0).c().get(0).v());
    }

    @Test
    public void shouldSortByCode() {
        // 同层节点按代码排序，保证选择器顺序稳定
        List<AdminDivisionNode> rows = List.of(
                row("130000", null, "河北省", 1),
                row("110000", null, "北京市", 1));
        List<CascaderString> tree = AdminDivisionTreeBuilder.build(rows);
        // 110000 排在 130000 之前
        Assertions.assertEquals("110000", tree.get(0).v());
    }

    /**
     * 构造官方节点
     */
    private AdminDivisionNode row(String code, String parentCode, String name, int level) {
        return new AdminDivisionNode(code, name, level, parentCode);
    }
}
