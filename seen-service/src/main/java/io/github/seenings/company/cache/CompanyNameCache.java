package io.github.seenings.company.cache;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 公司名称缓存抽象：封装 Redis 中的热搜与用户录入词库，便于单元测试替换实现。
 *
 * @author 池老师
 */
public interface CompanyNameCache {

    /**
     * 判断缓存键是否存在（用于判断 Redis 是否过期/缺失）。
     *
     * @return 存在返回 true
     */
    boolean hasKey();

    /**
     * 按权重从高到低读取全部公司名称。
     *
     * @return 有序公司名称列表
     */
    List<String> reversedMembers();

    /**
     * 公司名称不存在时写入缓存；已存在时不改动。
     *
     * @param name  归一化后的公司名称
     * @param score 权重分数
     * @param ttl   缓存有效期
     * @return 新增成功返回 true，已存在返回 false
     */
    boolean addIfAbsent(String name, double score, Duration ttl);

    /**
     * 用完整数据重建缓存并设置过期时间。
     *
     * @param scores 公司名称到权重分数的映射
     * @param ttl    缓存有效期
     */
    void replaceAll(Map<String, Double> scores, Duration ttl);
}
