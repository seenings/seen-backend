package io.github.seenings.address.admindivision;

import io.github.seenings.common.model.AdminDivisionNode;
import io.github.seenings.common.model.AdminDivisionVersionInfo;
import io.github.seenings.common.model.CascaderString;

import java.util.List;

/**
 * 行政区划查询服务：MySQL 为权威、Redis 为版本化缓存。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public interface AdminDivisionService {

    /**
     * 当前生效版本信息；尚未导入时返回 null
     */
    AdminDivisionVersionInfo activeVersion();

    /**
     * 按父级代码查询子级（parentCode 为空返回省级列表）
     */
    List<AdminDivisionNode> children(String parentCode);

    /**
     * 解析单个法定代码
     */
    AdminDivisionNode resolve(String code);

    /**
     * 省/地/县三列级联树
     */
    List<CascaderString> cascaderTree();
}
