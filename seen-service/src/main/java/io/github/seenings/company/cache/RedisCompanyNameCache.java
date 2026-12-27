package io.github.seenings.company.cache;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基于 Redis ZSet 的公司名称缓存实现：分数表示热搜权重，分数相同按字典序排列。
 *
 * @author 池老师
 */
@Slf4j
@Component
@AllArgsConstructor
public class RedisCompanyNameCache implements CompanyNameCache {

    /**
     * Redis 缓存键：全部公司名称词库的 ZSet
     */
    public static final String CACHE_KEY = "seen:company:names";

    /**
     * Redis 客户端
     */
    private final StringRedisTemplate redisTemplate;

    @Override
    public boolean hasKey() {
        // 判断缓存键是否存在
        return Boolean.TRUE.equals(redisTemplate.hasKey(CACHE_KEY));
    }

    @Override
    public List<String> reversedMembers() {
        // 按分数从高到低读取全部成员
        Set<String> members = redisTemplate.opsForZSet().reverseRange(CACHE_KEY, 0, -1);
        // 空结果返回空列表，避免调用方判空
        return members == null ? List.of() : new ArrayList<>(members);
    }

    @Override
    public boolean addIfAbsent(String name, double score, Duration ttl) {
        // 获取 ZSet 操作对象
        ZSetOperations<String, String> zSetOperations = redisTemplate.opsForZSet();
        // ZADD 新增成员，返回 true 表示此前不存在
        Boolean added = zSetOperations.add(CACHE_KEY, name, score);
        // 仅当新增成功时才需要补齐缓存过期时间
        if (Boolean.TRUE.equals(added)) {
            // 读取当前键的剩余有效期（秒）
            Long expire = redisTemplate.getExpire(CACHE_KEY);
            // 未设置过期时间时补设，保证缓存能按策略过期回源
            if (expire == null || expire < 0) {
                redisTemplate.expire(CACHE_KEY, ttl);
            }
            // 返回新增成功
            return true;
        }
        // 已存在时不做改动
        return false;
    }

    @Override
    public void replaceAll(Map<String, Double> scores, Duration ttl) {
        // 先删除旧缓存，保证重建后不残留过期热搜
        redisTemplate.delete(CACHE_KEY);
        // 空数据不创建空键，下次访问仍会触发回源
        if (scores == null || scores.isEmpty()) {
            return;
        }
        // 获取 ZSet 操作对象
        ZSetOperations<String, String> zSetOperations = redisTemplate.opsForZSet();
        // 逐项写入名称与权重
        scores.forEach((name, score) -> {
            // 跳过空名称并写入分数
            if (name != null && !name.isBlank()) {
                zSetOperations.add(CACHE_KEY, name, score == null ? 0D : score);
            }
        });
        // 设置统一过期时间，到期后由持久层回填
        redisTemplate.expire(CACHE_KEY, ttl);
        // 记录缓存重建结果，仅记录数量不输出公司名称
        log.info("公司名称 Redis 缓存已重建，共 {} 条，有效期 {} 秒", scores.size(), ttl.getSeconds());
    }
}
