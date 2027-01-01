package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 行政区划导入校验闸门单测。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public class AdminDivisionValidatorTest {

    /**
     * 构造 34 个合法省级节点（11-82 的真实省级前缀，含 71 台湾、81/82 港澳）
     */
    private List<AdminDivisionNode> provinces() {
        // 官方现行 34 个省级行政区前缀
        return java.util.List.of(11, 12, 13, 14, 15, 21, 22, 23, 31, 32, 33, 34, 35, 36, 37,
                        41, 42, 43, 44, 45, 46, 50, 51, 52, 53, 54, 61, 62, 63, 64, 65, 71, 81, 82)
                .stream()
                .map(prefix -> String.format("%02d0000", prefix))
                .map(code -> new AdminDivisionNode(code, "省份" + code, 1, null))
                .toList();
    }

    @Test
    public void shouldPassValidSample() {
        // 构造一个最小合法样本：34 省 + 一个地级 + 一个县级
        java.util.List<AdminDivisionNode> rows = new java.util.ArrayList<>(provinces());
        rows.add(new AdminDivisionNode("130100", "石家庄市", 2, "130000"));
        rows.add(new AdminDivisionNode("130102", "长安区", 3, "130100"));
        Assertions.assertTrue(AdminDivisionValidator.validate(rows, 0).isEmpty());
    }

    @Test
    public void shouldRejectWrongProvinceCount() {
        // 省级少于 33（官方中国台湾省资料暂缺时允许 33）必须拒绝
        List<AdminDivisionNode> rows = provinces().subList(0, 32);
        Assertions.assertFalse(AdminDivisionValidator.validate(rows, 0).isEmpty());
        // 33 个合法省级（不含中国台湾省代码）应通过
        Assertions.assertTrue(AdminDivisionValidator.validate(provinces().subList(0, 33), 0).isEmpty());
    }

    @Test
    public void shouldRejectDuplicateCode() {
        // 重复代码必须拒绝
        List<AdminDivisionNode> rows = new java.util.ArrayList<>(provinces());
        rows.add(new AdminDivisionNode("130100", "石家庄市", 2, "130000"));
        rows.add(new AdminDivisionNode("130100", "石家庄市重复", 2, "130000"));
        Assertions.assertFalse(AdminDivisionValidator.validate(rows, 0).isEmpty());
    }

    @Test
    public void shouldRejectMissingParent() {
        // 父级代码不存在必须拒绝
        List<AdminDivisionNode> rows = new java.util.ArrayList<>(provinces());
        rows.add(new AdminDivisionNode("990100", "幽灵市", 2, "990000"));
        Assertions.assertFalse(AdminDivisionValidator.validate(rows, 0).isEmpty());
    }

    @Test
    public void shouldRejectShrinkOverFivePercent() {
        // 新版本数量低于上一版本 95% 必须拒绝
        List<AdminDivisionNode> rows = new java.util.ArrayList<>(provinces());
        rows.add(new AdminDivisionNode("130100", "石家庄市", 2, "130000"));
        rows.add(new AdminDivisionNode("130102", "长安区", 3, "130100"));
        // 上一版本 1000 行，新版本 36 行远低于 95%
        Assertions.assertFalse(AdminDivisionValidator.validate(rows, 1000).isEmpty());
    }
}
