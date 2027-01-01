package io.github.seenings.common.model;

/**
 * 行政区划主数据节点（来自民政部国家地名信息库，归一化后的法定代码）
 *
 * @author 池老师
 * @since 2027-01-01
 * @param code       归一化法定代码：省/地/县为 6 位数字码，乡级为 9 位数字码
 * @param name       官方行政区划名称
 * @param level      层级：1 省 2 地 3 县 4 乡
 * @param parentCode 父级归一化代码；省级为 null
 */
public record AdminDivisionNode(String code, String name, Integer level, String parentCode) {}
