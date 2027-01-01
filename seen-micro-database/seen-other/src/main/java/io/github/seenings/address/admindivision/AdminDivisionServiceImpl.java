package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 行政区划查询服务实现：用户侧只读 Redis 缓存，缓存冷启动才触发低频直连；
 * 民政部站点异常、Redis 异常或校验失败时返回空，由前端自动降级旧版省市数据（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
@Slf4j
@Service
@AllArgsConstructor
public class AdminDivisionServiceImpl implements AdminDivisionService {

    /**
     * Redis 缓存
     */
    private AdminDivisionCache adminDivisionCache;

    /**
     * 直连刷新服务
     */
    private AdminDivisionRefreshService adminDivisionRefreshService;

    /**
     * 民政部直连客户端
     */
    private McaAdminDivisionClient mcaAdminDivisionClient;

    /**
     * 行政区划配置
     */
    private AdminDivisionProperties properties;

    @Override
    public AdminDivisionVersionInfo activeVersion() {
        // 总开关关闭时不提供新版数据，前端使用旧版省市
        if (!properties.isEnabled()) {
            return null;
        }
        // 缓存指针优先，用户请求不触发外联
        AdminDivisionVersionInfo cached = adminDivisionCache.getActiveVersion();
        if (cached != null) {
            return cached;
        }
        // 冷启动时尝试一次直连预热；失败返回 null，交由旧版兼容路径
        if (properties.isFetchEnabled() && !mcaAdminDivisionClient.isCoolingDown()) {
            adminDivisionRefreshService.refresh();
        }
        return adminDivisionCache.getActiveVersion();
    }

    @Override
    public List<AdminDivisionNode> children(String parentCode) {
        // 代码合法性先行：非法输入直接返回空列表，不触发缓存与回源
        String parent = parentCode == null || parentCode.isBlank() ? null : parentCode.strip();
        if (parent != null && !AdminDivisionCodeUtil.isValidCode(parent)) {
            return List.of();
        }
        AdminDivisionVersionInfo version = activeVersion();
        if (version == null) {
            return List.of();
        }
        // Redis 子节点缓存优先
        List<AdminDivisionNode> cached = adminDivisionCache.getChildren(version.versionCode(), parent);
        if (cached != null) {
            return cached;
        }
        // 从全量快照派生，避免逐层回源
        List<AdminDivisionNode> snapshot = adminDivisionCache.getSnapshot(version.versionCode());
        if (snapshot != null) {
            List<AdminDivisionNode> derived = snapshot.stream()
                    .filter(node -> parent == null ? node.level() == 1 : parent.equals(node.parentCode()))
                    .toList();
            adminDivisionCache.setChildren(version.versionCode(), parent, derived);
            return derived;
        }
        // 快照缺失且允许直连时，单次直连该父级并回填缓存；异常不影响主流程
        if (properties.isFetchEnabled() && !mcaAdminDivisionClient.isCoolingDown()) {
            try {
                List<AdminDivisionNode> remote = mcaAdminDivisionClient.fetchChildren(version.sourceTable(), parent);
                adminDivisionCache.setChildren(version.versionCode(), parent, remote);
                return remote;
            } catch (java.io.IOException | InterruptedException error) {
                if (error instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                log.warn("行政区划子节点直连失败，降级旧版数据：parent={}", parent, error);
            }
        }
        return List.of();
    }

    @Override
    public AdminDivisionNode resolve(String code) {
        // 非法代码直接返回 null
        if (code == null || !AdminDivisionCodeUtil.isValidCode(code.strip())) {
            return null;
        }
        String normalized = code.strip();
        AdminDivisionVersionInfo version = activeVersion();
        if (version == null) {
            return null;
        }
        // 解析低频操作，直接从 Redis 快照检索
        List<AdminDivisionNode> snapshot = adminDivisionCache.getSnapshot(version.versionCode());
        if (snapshot == null) {
            return null;
        }
        Map<String, AdminDivisionNode> index = snapshot.stream()
                .collect(Collectors.toMap(AdminDivisionNode::code, node -> node, (first, second) -> first));
        return index.get(normalized);
    }

    @Override
    public List<CascaderString> cascaderTree() {
        AdminDivisionVersionInfo version = activeVersion();
        if (version == null) {
            return List.of();
        }
        // 级联树缓存优先
        List<CascaderString> cached = adminDivisionCache.getCascader(version.versionCode());
        if (cached != null) {
            return cached;
        }
        // 快照存在时本地构建并回填缓存，零外联
        List<AdminDivisionNode> snapshot = adminDivisionCache.getSnapshot(version.versionCode());
        if (snapshot != null) {
            List<CascaderString> tree = AdminDivisionTreeBuilder.build(snapshot);
            adminDivisionCache.setCascader(version.versionCode(), tree);
            return tree;
        }
        // 快照与树均缺失时触发一次受限直连预热
        if (properties.isFetchEnabled() && adminDivisionRefreshService.refresh()) {
            version = adminDivisionCache.getActiveVersion();
            if (version != null) {
                List<CascaderString> refreshed = adminDivisionCache.getCascader(version.versionCode());
                if (refreshed != null) {
                    return refreshed;
                }
            }
        }
        return List.of();
    }
}
