package io.github.seenings.address.http;

import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;
import io.github.seenings.sys.constant.SeenConstant;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;

/**
 * 行政区划主数据（民政部国家地名信息库口径，分库后由 seen-other 提供）
 *
 * @author 池老师
 * @since 2027-01-01
 */
@HttpExchange(SeenConstant.FEIGN_VERSION + "admin-division")
public interface HttpAdminDivisionService {

    /**
     * 当前生效版本与数据截止日期
     *
     * @return 版本信息；尚未导入主数据时返回 null
     */
    @GetExchange("active-version")
    AdminDivisionVersionInfo activeVersion();

    /**
     * 按父级代码懒加载子级（parentCode 为空返回省级列表）
     *
     * @param parentCode 父级归一化代码（6 位或 9 位），空表示省级
     * @return 当前版本下 ACTIVE 的子节点列表
     */
    @GetExchange("children")
    List<AdminDivisionNode> children(@RequestParam("parentCode") String parentCode);

    /**
     * 解析单个代码（6/9 位）为行政区划节点
     *
     * @param code 归一化法定代码
     * @return 节点信息；不存在时返回 null
     */
    @GetExchange("resolve")
    AdminDivisionNode resolve(@RequestParam("code") String code);

    /**
     * 省/地/县三列级联树（v 为归一化代码），供前端选择器一次性加载
     *
     * @return 级联树
     */
    @GetExchange("cascader-tree")
    List<CascaderString> cascaderTree();

    /**
     * 运维触发导入新版本（先写 STAGING，校验通过后原子激活）
     *
     * @param sourceTable 民政部发布表名，如 Xzqh20251231
     * @param dataCutoff  数据截止日期，格式 yyyy-MM-dd
     * @return 导入并激活成功返回 true
     */
    @PostExchange("import-version")
    boolean importVersion(@RequestParam("sourceTable") String sourceTable, @RequestParam("dataCutoff") String dataCutoff);
}
