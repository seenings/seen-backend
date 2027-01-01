package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDate;
import java.util.List;

/**
 * 行政区划查询稳定性单测：缓存命中零外联、Redis 异常安全降级、源站异常不阻断（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public class AdminDivisionServiceImplTest {

    private final AdminDivisionVersionInfo version = new AdminDivisionVersionInfo(
            "XZQH-2025-12-31", "Xzqh20251231", LocalDate.of(2025, 12, 31));

    @Test
    public void shouldServeCascaderFromRedisWithoutDirectFetch() throws Exception {
        // 准备：缓存已有级联树
        AdminDivisionCache cache = Mockito.mock(AdminDivisionCache.class);
        AdminDivisionRefreshService refresh = Mockito.mock(AdminDivisionRefreshService.class);
        McaAdminDivisionClient client = Mockito.mock(McaAdminDivisionClient.class);
        AdminDivisionProperties properties = new AdminDivisionProperties();
        List<CascaderString> tree = List.of(new CascaderString("110000", "北京市", null));
        Mockito.when(cache.getActiveVersion()).thenReturn(version);
        Mockito.when(cache.getCascader(version.versionCode())).thenReturn(tree);
        AdminDivisionServiceImpl service = new AdminDivisionServiceImpl(cache, refresh, client, properties);

        // 调用：读缓存
        Assertions.assertEquals(tree, service.cascaderTree());
        // 断言：完全不触发直连
        Mockito.verify(refresh, Mockito.never()).refresh();
        Mockito.verify(client, Mockito.never()).fetchPublishedTableName();
    }

    @Test
    public void shouldDeriveChildrenFromSnapshotWithoutDirectFetch() throws Exception {
        // 准备：缓存有版本与快照
        AdminDivisionCache cache = Mockito.mock(AdminDivisionCache.class);
        AdminDivisionRefreshService refresh = Mockito.mock(AdminDivisionRefreshService.class);
        McaAdminDivisionClient client = Mockito.mock(McaAdminDivisionClient.class);
        AdminDivisionProperties properties = new AdminDivisionProperties();
        AdminDivisionNode province = new AdminDivisionNode("110000", "北京市", 1, null);
        AdminDivisionNode district = new AdminDivisionNode("110101", "东城区", 3, "110000");
        Mockito.when(cache.getActiveVersion()).thenReturn(version);
        Mockito.when(cache.getChildren(version.versionCode(), "110000")).thenReturn(null);
        Mockito.when(cache.getSnapshot(version.versionCode())).thenReturn(List.of(province, district));
        AdminDivisionServiceImpl service = new AdminDivisionServiceImpl(cache, refresh, client, properties);

        // 调用：按父码派生子节点
        List<AdminDivisionNode> children = service.children("110000");
        Assertions.assertEquals(List.of(district), children);
        Mockito.verify(cache).setChildren(version.versionCode(), "110000", List.of(district));
        Mockito.verify(client, Mockito.never()).fetchChildren(Mockito.anyString(), Mockito.any());
    }

    @Test
    public void shouldDegradeToEmptyWhenCacheUnavailableAndFetchFails() throws Exception {
        // 准备：无缓存 + 源站异常
        AdminDivisionCache cache = Mockito.mock(AdminDivisionCache.class);
        AdminDivisionRefreshService refresh = Mockito.mock(AdminDivisionRefreshService.class);
        McaAdminDivisionClient client = Mockito.mock(McaAdminDivisionClient.class);
        AdminDivisionProperties properties = new AdminDivisionProperties();
        Mockito.when(cache.getActiveVersion()).thenReturn(null, version);
        Mockito.when(client.isCoolingDown()).thenReturn(false);
        Mockito.when(client.fetchChildren(version.sourceTable(), null)).thenThrow(new java.io.IOException("源站超时"));
        AdminDivisionServiceImpl service = new AdminDivisionServiceImpl(cache, refresh, client, properties);

        // 调用：返回空列表（前端降级旧版省市），不抛异常
        Assertions.assertTrue(service.children(null).isEmpty());
    }

    @Test
    public void shouldRejectInvalidParentCodeWithoutAnyLookup() {
        // 非法代码直接返回空，不查缓存也不直连
        AdminDivisionCache cache = Mockito.mock(AdminDivisionCache.class);
        AdminDivisionRefreshService refresh = Mockito.mock(AdminDivisionRefreshService.class);
        McaAdminDivisionClient client = Mockito.mock(McaAdminDivisionClient.class);
        AdminDivisionServiceImpl service = new AdminDivisionServiceImpl(cache, refresh, client, new AdminDivisionProperties());

        Assertions.assertTrue(service.children("not-a-code").isEmpty());
        Mockito.verifyNoInteractions(cache, refresh, client);
    }
}
