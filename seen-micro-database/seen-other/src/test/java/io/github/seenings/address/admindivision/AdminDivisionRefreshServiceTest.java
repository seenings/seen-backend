package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 行政区划直连刷新稳定性单测：校验闸门失败保留旧缓存、成功时先写数据后切版本指针（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public class AdminDivisionRefreshServiceTest {

    @Test
    public void shouldKeepOldCacheWhenDirectFetchFails() throws Exception {
        // 准备：客户端直连抛异常
        AdminDivisionProperties properties = new AdminDivisionProperties();
        AdminDivisionCache cache = Mockito.mock(AdminDivisionCache.class);
        McaAdminDivisionClient client = Mockito.mock(McaAdminDivisionClient.class);
        Mockito.when(cache.tryLockRefresh()).thenReturn(true);
        Mockito.when(client.fetchLatestNationalLevels()).thenThrow(new IOException("源站不可用"));
        AdminDivisionRefreshService service = new AdminDivisionRefreshService(properties, client, cache);

        // 调用：刷新失败返回 false 且不修改版本指针
        Assertions.assertFalse(service.refresh());
        Mockito.verify(cache, Mockito.never()).setActiveVersion(Mockito.any());
        Mockito.verify(cache).unlockRefresh();
    }

    @Test
    public void shouldRejectIncompleteSnapshotAndKeepOldVersion() throws Exception {
        // 准备：仅一条省级数据，无法通过 34 省闸门
        AdminDivisionProperties properties = new AdminDivisionProperties();
        AdminDivisionCache cache = Mockito.mock(AdminDivisionCache.class);
        McaAdminDivisionClient client = Mockito.mock(McaAdminDivisionClient.class);
        Mockito.when(cache.tryLockRefresh()).thenReturn(true);
        Mockito.when(client.fetchLatestNationalLevels()).thenReturn(
                new McaAdminDivisionClient.McaSnapshot("Xzqh20251231",
                        List.of(new AdminDivisionNode("110000", "北京市", 1, null))));
        AdminDivisionRefreshService service = new AdminDivisionRefreshService(properties, client, cache);

        // 调用：校验失败不发布
        Assertions.assertFalse(service.refresh());
        Mockito.verify(cache, Mockito.never()).setActiveVersion(Mockito.any());
        Mockito.verify(cache, Mockito.never()).setSnapshot(Mockito.anyString(), Mockito.anyList());
    }

    @Test
    public void shouldPublishValidSnapshotAndSwitchPointerLast() throws Exception {
        // 准备：34 个合法省级节点，通过校验
        List<AdminDivisionNode> rows = new ArrayList<>();
        for (String code : new String[]{"11", "12", "13", "14", "15", "21", "22", "23", "31", "32",
                "33", "34", "35", "36", "37", "41", "42", "43", "44", "45",
                "46", "50", "51", "52", "53", "54", "61", "62", "63", "64",
                "65", "71", "81", "82"}) {
            rows.add(new AdminDivisionNode(code + "0000", code + "省", 1, null));
        }
        AdminDivisionProperties properties = new AdminDivisionProperties();
        AdminDivisionCache cache = Mockito.mock(AdminDivisionCache.class);
        McaAdminDivisionClient client = Mockito.mock(McaAdminDivisionClient.class);
        Mockito.when(cache.tryLockRefresh()).thenReturn(true);
        Mockito.when(client.fetchLatestNationalLevels()).thenReturn(
                new McaAdminDivisionClient.McaSnapshot("Xzqh20251231", rows));
        AdminDivisionRefreshService service = new AdminDivisionRefreshService(properties, client, cache);

        // 调用：刷新成功
        Assertions.assertTrue(service.refresh());
        // 断言：版本按表名推导为 2025-12-31，且指针最后切换
        ArgumentCaptor<AdminDivisionVersionInfo> captor = ArgumentCaptor.forClass(AdminDivisionVersionInfo.class);
        Mockito.verify(cache).setActiveVersion(captor.capture());
        Assertions.assertEquals("XZQH-2025-12-31", captor.getValue().versionCode());
        Assertions.assertEquals("Xzqh20251231", captor.getValue().sourceTable());
        Assertions.assertEquals(LocalDate.of(2025, 12, 31), captor.getValue().dataCutoff());
        Mockito.verify(cache).setSnapshot("XZQH-2025-12-31", rows);
        Mockito.verify(cache).setCascader(Mockito.eq("XZQH-2025-12-31"), Mockito.anyList());
        // InOrder 校验：先写快照与级联树，最后才切指针
        org.mockito.InOrder order = Mockito.inOrder(cache);
        order.verify(cache).setSnapshot("XZQH-2025-12-31", rows);
        order.verify(cache).setCascader(Mockito.eq("XZQH-2025-12-31"), Mockito.anyList());
        order.verify(cache).setActiveVersion(Mockito.any());
    }
}
