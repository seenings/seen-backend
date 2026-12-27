package io.github.seenings.company.service;

/**
 * 用户录入公司名称持久化写入器：由异步实现负责落库，便于服务层解耦与测试。
 *
 * @author 池老师
 */
public interface CompanyNameWriter {

    /**
     * 将用户录入的公司名称异步持久化到 MySQL（不存在时插入）。
     *
     * @param companyName 归一化后的公司名称
     */
    void persistUserCompany(String companyName);
}
