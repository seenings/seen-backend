package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.CascaderString;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 行政区划级联树构建器：把 Redis 快照中的省/地/县节点组装为级联结构。
 * 直辖市在官方数据中没有地级节点（区县直接挂省级），树深自然为 2，无需特判（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public final class AdminDivisionTreeBuilder {

    private AdminDivisionTreeBuilder() {
    }

    /**
     * 由官方节点快照构建省/地/县级联树（v 为归一化 6 位代码）
     *
     * @param rows 快照节点
     * @return 级联树
     */
    public static List<CascaderString> build(List<AdminDivisionNode> rows) {
        // 按父码分组，省级行的父码为 null
        Map<String, List<AdminDivisionNode>> byParent = rows.stream()
                .collect(Collectors.groupingBy(row -> row.parentCode() == null ? "" : row.parentCode()));
        // 从省级开始递归构建
        return buildLevel(byParent.getOrDefault("", List.of()), byParent);
    }

    /**
     * 递归构建某一层的节点
     */
    private static List<CascaderString> buildLevel(List<AdminDivisionNode> nodes, Map<String, List<AdminDivisionNode>> byParent) {
        // 按代码排序保证选择器顺序稳定
        return nodes.stream()
                .sorted(Comparator.comparing(AdminDivisionNode::code))
                .map(node -> {
                    // 子级为空说明到达叶子（直辖市下辖区县或普通县）
                    List<AdminDivisionNode> children = byParent.get(node.code());
                    List<CascaderString> childList = children == null || children.isEmpty()
                            ? null
                            : buildLevel(children, byParent);
                    // v = 归一化代码，t = 官方名称
                    return new CascaderString(node.code(), node.name(), childList);
                })
                .collect(Collectors.toList());
    }
}
