package io.github.seenings.address.admindivision;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 行政区划 Redis 缓存：版本指针、全国快照、子节点与级联树全部落在 Redis，
 * 用户选择只消费缓存，不依赖民政部站点可用性。只缓存官方公开代码，不缓存用户个人地址。
 * Redis 异常时安全降级返回 null，由调用方回退旧版省市数据（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
@Slf4j
@Component
public class AdminDivisionCache {

    /**
     * 当前生效版本指针：versionCode|sourceTable|dataCutoff|cachedAt
     */
    public static final String ACTIVE_VERSION_KEY = "seen:admin:active-version";

    /**
     * 刷新分布式锁：防止并发用户同时直连民政部
     */
    public static final String REFRESH_LOCK_KEY = "seen:admin:refresh-lock";

    /**
     * 快照与指针保留天数下限，避免配置异常导致缓存瞬间清空
     */
    private static final long MIN_TTL_DAYS = 7;

    /**
     * 指针时间格式
     */
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /**
     * Redis 操作模板
     */
    private final StringRedisTemplate stringRedisTemplate;

    /**
     * Jackson 2 解析器：自行创建并注册时间模块，避免与容器 Jackson 3 冲突
     */
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    /**
     * 配置
     */
    private final AdminDivisionProperties properties;

    /**
     * 显式构造函数：自行创建 Jackson 2 解析器，不依赖容器 Jackson 3 Bean（池老师出品）
     */
    public AdminDivisionCache(StringRedisTemplate stringRedisTemplate, AdminDivisionProperties properties) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.properties = properties;
    }

    /**
     * 读取当前生效版本指针
     */
    public AdminDivisionVersionInfo getActiveVersion() {
        // 指针格式：versionCode|sourceTable|dataCutoff|cachedAt
        String value = safeGet(ACTIVE_VERSION_KEY);
        if (value == null) {
            return null;
        }
        String[] parts = value.split("\\|");
        if (parts.length < 3) {
            return null;
        }
        try {
            return new AdminDivisionVersionInfo(parts[0], parts[1], LocalDate.parse(parts[2]));
        } catch (RuntimeException error) {
            log.warn("行政区划版本指针解析失败：{}", value);
            return null;
        }
    }

    /**
     * 原子写入生效版本指针：仅在数据校验通过后调用，旧版本自动失效但旧快照保留至 TTL
     */
    public void setActiveVersion(AdminDivisionVersionInfo version) {
        // 缓存指针带 TTL，长期不用时自动回收，避免永久停留在过期版本
        String value = version.versionCode() + "|" + version.sourceTable() + "|" + version.dataCutoff()
                + "|" + LocalDateTime.now().withNano(0).format(TIME_FORMAT);
        safeSet(ACTIVE_VERSION_KEY, value, snapshotTtl());
    }

    /**
     * 读取全国快照（省/地/县全部节点）
     */
    public List<AdminDivisionNode> getSnapshot(String versionCode) {
        return deserializeNodes(safeGet(snapshotKey(versionCode)));
    }

    /**
     * 写入全国快照
     */
    public void setSnapshot(String versionCode, List<AdminDivisionNode> nodes) {
        safeSet(snapshotKey(versionCode), serializeNodes(nodes), snapshotTtl());
    }

    /**
     * 读取某父级下的子节点缓存
     */
    public List<AdminDivisionNode> getChildren(String versionCode, String parentCode) {
        return deserializeNodes(safeGet(childrenKey(versionCode, parentCode)));
    }

    /**
     * 写入子节点缓存；空列表也缓存，避免反复回源
     */
    public void setChildren(String versionCode, String parentCode, List<AdminDivisionNode> children) {
        safeSet(childrenKey(versionCode, parentCode), serializeNodes(children), childrenTtl());
    }

    /**
     * 读取级联树缓存
     */
    public List<CascaderString> getCascader(String versionCode) {
        return deserializeCascader(safeGet(cascaderKey(versionCode)));
    }

    /**
     * 写入级联树缓存
     */
    public void setCascader(String versionCode, List<CascaderString> tree) {
        safeSet(cascaderKey(versionCode), serializeCascader(tree), childrenTtl());
    }

    /**
     * 尝试获取刷新锁：单飞控制，避免并发直连源站
     */
    public boolean tryLockRefresh() {
        // NX + EX 保证多实例部署时同一时刻只有一个实例直连民政部
        try {
            return Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(
                    REFRESH_LOCK_KEY, "1", Duration.ofSeconds(Math.max(10, properties.getRefreshLockSeconds()))));
        } catch (RuntimeException error) {
            log.warn("行政区划刷新锁获取失败，跳过本轮刷新", error);
            return false;
        }
    }

    /**
     * 释放刷新锁
     */
    public void unlockRefresh() {
        try {
            stringRedisTemplate.delete(REFRESH_LOCK_KEY);
        } catch (RuntimeException error) {
            log.warn("行政区划刷新锁释放失败", error);
        }
    }

    private String snapshotKey(String versionCode) {
        return "seen:admin:snapshot:" + versionCode;
    }

    private String childrenKey(String versionCode, String parentCode) {
        return "seen:admin:children:" + versionCode + ":" + (parentCode == null ? "ROOT" : parentCode);
    }

    private String cascaderKey(String versionCode) {
        return "seen:admin:cascader:" + versionCode;
    }

    private Duration snapshotTtl() {
        return Duration.ofDays(Math.max(MIN_TTL_DAYS, properties.getSnapshotTtlDays()));
    }

    private Duration childrenTtl() {
        return Duration.ofDays(Math.max(1, properties.getChildrenTtlDays()));
    }

    private String safeGet(String key) {
        try {
            return stringRedisTemplate.opsForValue().get(key);
        } catch (RuntimeException error) {
            log.warn("行政区划 Redis 读取失败，降级旧版省市：{}", key, error);
            return null;
        }
    }

    private void safeSet(String key, String value, Duration ttl) {
        // 序列化失败或空值不写缓存，避免污染快照
        if (value == null) {
            return;
        }
        try {
            stringRedisTemplate.opsForValue().set(key, value, ttl);
        } catch (RuntimeException error) {
            log.warn("行政区划 Redis 写入失败：{}", key, error);
        }
    }

    private String serializeNodes(List<AdminDivisionNode> nodes) {
        try {
            return objectMapper.writeValueAsString(nodes);
        } catch (Exception error) {
            log.warn("行政区划节点序列化失败", error);
            return null;
        }
    }

    private List<AdminDivisionNode> deserializeNodes(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, AdminDivisionNode.class));
        } catch (Exception error) {
            log.warn("行政区划节点反序列化失败", error);
            return null;
        }
    }

    private String serializeCascader(List<CascaderString> tree) {
        try {
            return objectMapper.writeValueAsString(tree);
        } catch (Exception error) {
            log.warn("行政区划级联树序列化失败", error);
            return null;
        }
    }

    private List<CascaderString> deserializeCascader(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, CascaderString.class));
        } catch (Exception error) {
            log.warn("行政区划级联树反序列化失败", error);
            return null;
        }
    }
}
