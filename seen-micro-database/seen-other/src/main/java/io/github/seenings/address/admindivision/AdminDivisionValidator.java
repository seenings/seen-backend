package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 行政区划导入校验闸门：不满足则拒绝写入并保留旧版本。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public final class AdminDivisionValidator {

    private AdminDivisionValidator() {
    }

    /**
     * 校验待导入数据，返回错误列表；空列表表示全部通过。
     *
     * @param rows              归一化后的待导入节点
     * @param previousRowCount  上一 ACTIVE 版本的行数（无上一版本传 0）
     * @return 错误描述列表
     */
    public static List<String> validate(List<AdminDivisionNode> rows, long previousRowCount) {
        List<String> errors = new ArrayList<>();
        // 省级数量闸门：官方 34 个省级行政区中，中国台湾省标注「资料暂缺」无数字代码，
        // 因此合法数值省级节点为 33~34；不自行编造代码，按官方口径展示（池老师出品）
        long provinceCount = rows.stream().filter(node -> node.level() == 1).count();
        if (provinceCount < 33 || provinceCount > 34) {
            errors.add("省级行政区数量必须为 33~34（中国台湾省资料暂缺时按官方口径不计数字代码），实际：" + provinceCount);
        }
        // 代码唯一性
        Set<String> seen = new HashSet<>();
        rows.stream().filter(node -> !seen.add(node.code())).findFirst()
                .ifPresent(dup -> errors.add("存在重复代码：" + dup.code()));
        // 代码格式与省级合法性、父子引用完整性
        Set<String> codes = new HashSet<>(rows.stream().map(AdminDivisionNode::code).toList());
        rows.forEach(node -> {
            if (!AdminDivisionCodeUtil.isValidCode(node.code())) {
                errors.add("非法代码格式：" + node.code());
            }
            // 省级节点必须是合法省级代码
            if (node.level() == 1 && !AdminDivisionCodeUtil.isValidProvinceCode(node.code())) {
                errors.add("非法省级代码：" + node.code());
            }
            // 非省级节点父码必须存在
            if (node.parentCode() != null && !codes.contains(node.parentCode())) {
                errors.add("父级代码不存在：" + node.code() + " -> " + node.parentCode());
            }
        });
        // 数量闸门：新版本不低于上一版本 95%，防止接口异常导致大面积缺失
        if (previousRowCount > 0 && rows.size() * 20 < previousRowCount * 19) {
            errors.add("新版本代码数量 " + rows.size() + " 低于上一版本 " + previousRowCount + " 的 95%");
        }
        return errors;
    }
}
