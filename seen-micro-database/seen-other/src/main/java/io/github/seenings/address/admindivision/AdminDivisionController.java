package io.github.seenings.address.admindivision;

import io.github.seenings.address.http.HttpAdminDivisionService;
import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 行政区划主数据控制器：实现 seen-api 的 HTTP Exchange 接口，供各服务经网关调用。
 * 数据来自民政部发布页直连后的 Redis 缓存（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
@RestController
@AllArgsConstructor
public class AdminDivisionController implements HttpAdminDivisionService {

    /**
     * 行政区划查询服务
     */
    private AdminDivisionService adminDivisionService;

    /**
     * 直连刷新服务
     */
    private AdminDivisionRefreshService adminDivisionRefreshService;

    @Override
    public AdminDivisionVersionInfo activeVersion() {
        return adminDivisionService.activeVersion();
    }

    @Override
    public List<AdminDivisionNode> children(String parentCode) {
        return adminDivisionService.children(parentCode);
    }

    @Override
    public AdminDivisionNode resolve(String code) {
        return adminDivisionService.resolve(code);
    }

    @Override
    public List<CascaderString> cascaderTree() {
        return adminDivisionService.cascaderTree();
    }

    @Override
    public boolean importVersion(String sourceTable, String dataCutoff) {
        // 运维触发刷新：受 seen.admin-division.enabled 开关保护
        return adminDivisionRefreshService.refreshVersion(sourceTable, dataCutoff);
    }
}
