package io.github.seenings.company.cache;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Redis 公司名称缓存单元测试：校验 ZSet 读写、新增补设过期时间与全量重建。
 *
 * @author 池老师
 */
public class RedisCompanyNameCacheTest {

    /** Mock Redis 客户端 */
    @Mock
    private StringRedisTemplate redisTemplate;

    /** Mock ZSet 操作对象 */
    @Mock
    private ZSetOperations<String, String> zSetOperations;

    /** 被测缓存 */
    private RedisCompanyNameCache cache;

    /**
     * 初始化 Mock 并构造缓存实现。
     */
    @BeforeEach
    public void setUp() {
        // 初始化注解 Mock
        MockitoAnnotations.openMocks(this);
        // 桩：所有 ZSet 操作返回 Mock 对象
        when(redisTemplate.opsForZSet()).thenReturn(zSetOperations);
        // 构造被测缓存
        cache = new RedisCompanyNameCache(redisTemplate);
    }

    /**
     * hasKey 与 reversedMembers 应正确透传 Redis 返回值。
     */
    @Test
    public void shouldReadKeyAndMembers() {
        // 模拟键存在
        when(redisTemplate.hasKey(RedisCompanyNameCache.CACHE_KEY)).thenReturn(true);
        // 模拟按权重倒序的成员集合
        when(zSetOperations.reverseRange(RedisCompanyNameCache.CACHE_KEY, 0, -1))
                .thenReturn(new LinkedHashSet<>(List.of("热搜甲公司", "用户乙公司")));
        // 断言键存在
        assertTrue(cache.hasKey());
        // 断言成员顺序保持
        assertEquals(List.of("热搜甲公司", "用户乙公司"), cache.reversedMembers());
    }

    /**
     * 新增成员成功且缓存未设置过期时间时应补设 TTL。
     */
    @Test
    public void shouldExpireKeyWhenAddingNewMemberWithoutTtl() {
        // 模拟 ZADD 新增成功
        when(zSetOperations.add(RedisCompanyNameCache.CACHE_KEY, "新公司有限公司", 0D)).thenReturn(true);
        // 模拟当前键没有过期时间
        when(redisTemplate.getExpire(RedisCompanyNameCache.CACHE_KEY)).thenReturn(-1L);
        // 调用新增
        boolean added = cache.addIfAbsent("新公司有限公司", 0D, Duration.ofSeconds(60));
        // 返回新增成功
        assertTrue(added);
        // 应设置过期时间
        verify(redisTemplate).expire(RedisCompanyNameCache.CACHE_KEY, Duration.ofSeconds(60));
    }

    /**
     * 成员已存在时不应返回新增，也不应重置过期时间。
     */
    @Test
    public void shouldNotResetTtlWhenMemberExists() {
        // 模拟 ZADD 返回 false 表示已存在
        when(zSetOperations.add(RedisCompanyNameCache.CACHE_KEY, "已存在公司", 0D)).thenReturn(false);
        // 调用新增
        boolean added = cache.addIfAbsent("已存在公司", 0D, Duration.ofSeconds(60));
        // 返回未新增
        assertFalse(added);
        // 不应调用 expire
        verify(redisTemplate, never()).expire(eq(RedisCompanyNameCache.CACHE_KEY), org.mockito.ArgumentMatchers.any(Duration.class));
    }

    /**
     * 全量重建应先删除旧键，再写入全部成员并设置 TTL。
     */
    @Test
    public void shouldReplaceAllAndSetTtl() {
        // 构造有序词库
        Map<String, Double> scores = new LinkedHashMap<>();
        scores.put("热搜甲公司", 10D);
        scores.put("用户乙公司", 0D);
        // 调用重建
        cache.replaceAll(scores, Duration.ofSeconds(120));
        // 应先删除旧缓存
        verify(redisTemplate).delete(RedisCompanyNameCache.CACHE_KEY);
        // 应写入两个成员及其分数
        verify(zSetOperations).add(RedisCompanyNameCache.CACHE_KEY, "热搜甲公司", 10D);
        verify(zSetOperations).add(RedisCompanyNameCache.CACHE_KEY, "用户乙公司", 0D);
        // 应设置新的过期时间
        verify(redisTemplate).expire(RedisCompanyNameCache.CACHE_KEY, Duration.ofSeconds(120));
    }

    /**
     * 空词库重建只删除旧键，不创建空缓存键。
     */
    @Test
    public void shouldNotCreateEmptyKeyWhenScoresEmpty() {
        // 调用空数据重建
        cache.replaceAll(Map.of(), Duration.ofSeconds(120));
        // 应删除旧键
        verify(redisTemplate).delete(RedisCompanyNameCache.CACHE_KEY);
        // 不应写入任何成员
        verify(zSetOperations, never()).add(anyString(), anyString(), anyDouble());
        // 不应设置过期时间
        verify(redisTemplate, never()).expire(eq(RedisCompanyNameCache.CACHE_KEY), org.mockito.ArgumentMatchers.any(Duration.class));
    }
}
