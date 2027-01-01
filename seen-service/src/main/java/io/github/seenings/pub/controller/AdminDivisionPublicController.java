package io.github.seenings.pub.controller;

import io.github.seenings.address.http.HttpAdminDivisionService;
import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;
import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.sys.constant.PublicConstant;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * <p>
 * 行政区划主数据 前端控制器：新版省/地/县数据源（民政部国家地名信息库口径）。
 * 旧接口 to-province-and-city 保持原样兼容，新编辑页默认使用本控制器数据（池老师出品）。
 * </p>
 *
 * @author 池老师
 * @since 2027-01-01
 */
@RestController
@RequestMapping(PublicConstant.PUBLIC + "pub/admin-division")
public class AdminDivisionPublicController {

    /**
     * 行政区划 HTTP 接口（seen-other 提供）
     */
    @Resource
    private HttpAdminDivisionService httpAdminDivisionService;

    /**
     * 省/地/县三列级联树（v 为 6 位归一化代码）
     */
    @GetMapping("cascader-tree")
    public R<List<CascaderString>> cascaderTree() {
        return ResUtils.ok(httpAdminDivisionService.cascaderTree());
    }

    /**
     * 当前生效版本与数据截止日期
     */
    @GetMapping("active-version")
    public R<AdminDivisionVersionInfo> activeVersion() {
        return ResUtils.ok(httpAdminDivisionService.activeVersion());
    }

    /**
     * 按父级代码懒加载子级（预留四级乡级使用）
     */
    @GetMapping("children")
    public R<List<AdminDivisionNode>> children(@RequestParam("parentCode") String parentCode) {
        return ResUtils.ok(httpAdminDivisionService.children(parentCode));
    }

    /**
     * 运维触发导入新版本（受 seen.admin-division.enabled 开关保护）
     */
    @PostMapping("import-version")
    public R<Boolean> importVersion(@RequestParam("sourceTable") String sourceTable,
                                    @RequestParam("dataCutoff") String dataCutoff) {
        return ResUtils.ok(httpAdminDivisionService.importVersion(sourceTable, dataCutoff));
    }
}
