package io.github.seenings.info.controller;

import java.util.Set;

/**
 * 用户ID集合校验工具：拦截 null 与非正数ID，避免非法请求触发下游 500。
 *
 * @author 池老师
 */
public final class UserIds {

    /**
     * 工具类不允许实例化。
     */
    private UserIds() {
    }

    /**
     * 判断用户ID集合中是否包含 null 或非正数ID（如前端 NaN 序列化后的 null）。
     *
     * @param userIds 待校验的用户ID集合
     * @return 包含非法ID时返回 true
     */
    public static boolean hasInvalid(Set<Long> userIds) {
        // 空集合本身合法，仅检测集合内是否存在 null 或小于等于 0 的元素
        return userIds != null && userIds.stream().anyMatch(id -> id == null || id <= 0);
    }
}
