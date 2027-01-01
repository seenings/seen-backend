package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 行政区划直连刷新服务：直连民政部发布页 → 抓取全国省/地/县 → 校验闸门 → 写 Redis 快照与级联树 → 原子切版本指针。
 * 全程单飞锁保护，任一环节失败均保留旧缓存，用户侧无感知（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
@Slf4j
@Service
@AllArgsConstructor
public class AdminDivisionRefreshService {

    /**
     * 发布表名日期格式，如 Xzqh20251231 → 2025-12-31
     */
    private static final DateTimeFormatter TABLE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    /**
     * 行政区划配置
     */
    private AdminDivisionProperties properties;

    /**
     * 民政部直连客户端
     */
    private McaAdminDivisionClient mcaAdminDivisionClient;

    /**
     * Redis 缓存
     */
    private AdminDivisionCache adminDivisionCache;

    /**
     * 自动识别发布版本并刷新缓存；失败返回 false，保留旧版本
     */
    public boolean refresh() {
        // 总开关或直连开关关闭时不外联
        if (!properties.isEnabled() || !properties.isFetchEnabled()) {
            return false;
        }
        // 熔断冷却期内跳过，保护源站与用户侧稳定
        if (mcaAdminDivisionClient.isCoolingDown()) {
            return false;
        }
        // 单飞锁：并发请求只有一个执行直连，其余直接读已有缓存
        if (!adminDivisionCache.tryLockRefresh()) {
            return false;
        }
        try {
            McaAdminDivisionClient.McaSnapshot snapshot = mcaAdminDivisionClient.fetchLatestNationalLevels();
            LocalDate cutoff = dataCutoff(snapshot.tableName(), properties.getDataCutoff());
            return publish(snapshot.tableName(), cutoff, snapshot.nodes());
        } catch (IOException error) {
            log.warn("行政区划直连失败，继续使用 Redis 旧缓存：{}", error.getMessage());
            return false;
        } catch (InterruptedException error) {
            // 恢复中断标记
            Thread.currentThread().interrupt();
            log.warn("行政区划直连被中断，继续使用 Redis 旧缓存");
            return false;
        } finally {
            // 无论成功失败都释放锁，避免缓存长期无法刷新
            adminDivisionCache.unlockRefresh();
        }
    }

    /**
     * 运维手工刷新指定发布版本（受总开关保护；失败抛异常告知调用方）
     *
     * @param sourceTable 民政部发布表名，如 Xzqh20251231
     * @param dataCutoff  数据截止日期 yyyy-MM-dd，可为空时由表名推导
     * @return 刷新成功返回 true
     */
    public boolean refreshVersion(String sourceTable, String dataCutoff) {
        if (!properties.isEnabled()) {
            throw new IllegalStateException("行政区划直连同步未启用（seen.admin-division.enabled=false）");
        }
        if (sourceTable == null || sourceTable.isBlank()) {
            throw new IllegalArgumentException("发布表名不能为空");
        }
        String table = sourceTable.strip();
        LocalDate cutoff;
        try {
            cutoff = dataCutoff != null && !dataCutoff.isBlank()
                    ? LocalDate.parse(dataCutoff.strip())
                    : dataCutoff(table, "");
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("数据截止日期格式必须为 yyyy-MM-dd：" + dataCutoff);
        }
        try {
            List<AdminDivisionNode> rows = mcaAdminDivisionClient.fetchNationalLevels(table);
            if (!publish(table, cutoff, rows)) {
                throw new IllegalStateException("行政区划数据校验未通过，保留旧缓存");
            }
            return true;
        } catch (IOException error) {
            throw new IllegalStateException("民政部行政区划数据抓取失败，保留旧缓存", error);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("民政部行政区划数据抓取被中断，保留旧缓存", error);
        }
    }

    /**
     * 校验并发布快照到 Redis；先写数据与树，最后才原子切指针，保证读路径永不看到半份数据
     */
    private boolean publish(String tableName, LocalDate cutoff, List<AdminDivisionNode> rows) {
        // 数量闸门基准：上一版本的快照行数
        long previousRowCount = previousSnapshotCount();
        List<String> errors = AdminDivisionValidator.validate(rows, previousRowCount);
        if (!errors.isEmpty()) {
            log.warn("行政区划数据校验未通过，保留旧缓存：{}", String.join("；", errors));
            return false;
        }
        // 版本标识按官方截止日期唯一，支持快速回滚指针
        String versionCode = "XZQH-" + cutoff;
        // 先写全量快照，再写派生的子节点与级联树
        adminDivisionCache.setSnapshot(versionCode, rows);
        Map<String, List<AdminDivisionNode>> byParent = rows.stream()
                .collect(Collectors.groupingBy(node -> node.parentCode() == null ? "" : node.parentCode()));
        byParent.forEach((parent, children) ->
                adminDivisionCache.setChildren(versionCode, parent.isEmpty() ? null : parent, children));
        // 空子节点也写入 ROOT 占位键，避免缓存穿透
        if (!byParent.containsKey("")) {
            adminDivisionCache.setChildren(versionCode, null, List.of());
        }
        List<CascaderString> tree = AdminDivisionTreeBuilder.build(rows);
        adminDivisionCache.setCascader(versionCode, tree);
        // 最后切换生效指针，旧版本快照保留至 TTL 过期，回滚只需把指针指回旧版本
        adminDivisionCache.setActiveVersion(new AdminDivisionVersionInfo(versionCode, tableName, cutoff));
        log.info("行政区划缓存已更新，版本={}，表名={}，节点数={}", versionCode, tableName, rows.size());
        return true;
    }

    /**
     * 取上一生效版本的快照行数，用于防止异常数据覆盖好版本
     */
    private long previousSnapshotCount() {
        // 读取旧指针前不触发直连，避免递归刷新
        AdminDivisionVersionInfo active = adminDivisionCache.getActiveVersion();
        if (active == null) {
            return 0L;
        }
        List<AdminDivisionNode> snapshot = adminDivisionCache.getSnapshot(active.versionCode());
        return snapshot == null ? 0L : snapshot.size();
    }

    /**
     * 由发布表名推导数据截止日期；手工指定优先
     */
    private LocalDate dataCutoff(String tableName, String override) {
        if (override != null && !override.isBlank()) {
            return LocalDate.parse(override.strip());
        }
        // Xzqh20251231 → 2025-12-31
        String digits = tableName.replaceAll("[^0-9]", "");
        if (digits.length() >= 8) {
            return LocalDate.parse(digits.substring(0, 8), TABLE_DATE);
        }
        throw new IllegalArgumentException("无法从发布表名推导数据截止日期：" + tableName);
    }
}
