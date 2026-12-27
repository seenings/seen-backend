package io.github.seenings.company.service;

import java.util.List;

/**
 * 公司名称联想与词库维护服务。
 *
 * @author 池老师
 */
public interface CompanyNameService {

    /**
     * 按用户输入关键字联想公司名称；关键字为空时不匹配直接返回空列表。
     *
     * @param keyword 用户输入关键字
     * @return 匹配的公司名称列表
     */
    List<String> suggest(String keyword);

    /**
     * 记录用户输入的公司名称：默认词库中不存在时写入 Redis 并异步持久化 MySQL。
     *
     * @param companyName 用户输入的公司名称
     * @return 是否为新录入名称
     */
    boolean recordUserCompany(String companyName);

    /**
     * 抓取并解析最新企业热搜榜，替换热搜词并重建缓存。
     *
     * @return 本次解析到的企业名称条数
     */
    int refreshHotList();
}
