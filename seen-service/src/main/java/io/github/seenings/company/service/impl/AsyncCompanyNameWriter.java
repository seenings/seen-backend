package io.github.seenings.company.service.impl;

import io.github.seenings.company.repository.CompanyNameRepository;
import io.github.seenings.company.service.CompanyNameWriter;
import io.github.seenings.time.util.SeenTimeUtils;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 用户录入公司名称异步落库实现：使用独立线程池执行，失败只记录日志不阻塞用户请求。
 *
 * @author 池老师
 */
@Slf4j
@Component
@AllArgsConstructor
public class AsyncCompanyNameWriter implements CompanyNameWriter {

    /**
     * 公司名称持久层
     */
    private final CompanyNameRepository companyNameRepository;

    /**
     * 异步持久化用户录入公司名称。
     *
     * @param companyName 归一化后的公司名称
     */
    @Async("companyPersistExecutor")
    @Override
    public void persistUserCompany(String companyName) {
        try {
            // 不存在时插入 USER 来源记录，幂等处理重复录入
            boolean inserted = companyNameRepository.insertUserIfAbsent(companyName, SeenTimeUtils.nowUtc());
            // 仅记录是否新增与名称长度，避免日志泄露完整公司名称
            log.info("用户录入公司名称异步落库完成：新增={}，名称长度={}", inserted, companyName.length());
        } catch (RuntimeException e) {
            // 异步任务异常仅记录日志，等待下次 Redis 过期后可从词库重新补齐
            log.error("用户录入公司名称异步落库失败，名称长度={}", companyName.length(), e);
        }
    }
}
