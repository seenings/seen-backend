package io.github.seenings.core.util;

/**
 * 分页参数工具
 * <p>jOOQ 的 {@code limit(offset, rows)} 会原样拼进 SQL，若 offset 为负数，
 * MySQL 会抛 "You have an error in your SQL syntax ... near '-10'"。
 * 这里统一做非法页码容错与整型溢出保护。</p>
 *
 * @author chixuehui
 * @since 2026-12-12
 */
public final class PageUtil {

    private PageUtil() {
    }

    /**
     * 计算分页偏移量
     * <p>沿用 MyBatis-Plus {@code Page#offset()} 的容错语义：页码小于等于 1 时按第一页处理，
     * 因此 0 基页码（current=0）与负数页码都不会生成非法的负数 OFFSET。
     * 乘法使用 long 计算并向上截断，避免大页码 int 溢出后变成负数。</p>
     *
     * @param current 当前页，约定从 1 开始
     * @param size    每页条数
     * @return 非负偏移量
     */
    public static int offset(int current, int size) {
        if (current <= 1 || size <= 0) {
            return 0;
        }
        long offset = (long) (current - 1) * size;
        return offset > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) offset;
    }

    /**
     * 规范化每页条数，保证 jOOQ 的 limit 参数非负
     *
     * @param size 每页条数
     * @return 非负条数
     */
    public static int limit(int size) {
        return Math.max(size, 0);
    }
}
