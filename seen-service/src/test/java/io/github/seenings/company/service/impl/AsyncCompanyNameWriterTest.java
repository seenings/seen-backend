package io.github.seenings.company.service.impl;

import io.github.seenings.company.repository.CompanyNameRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * 用户录入公司名称异步落库器单元测试：验证写入调用与异常吞掉不向上抛。
 *
 * @author 池老师
 */
public class AsyncCompanyNameWriterTest {

    /**
     * 正常落库应调用持久层幂等插入方法。
     */
    @Test
    public void shouldDelegateToRepository() {
        // Mock 持久层
        CompanyNameRepository repository = Mockito.mock(CompanyNameRepository.class);
        // 构造写入器
        AsyncCompanyNameWriter writer = new AsyncCompanyNameWriter(repository);
        // 直接调用方法验证委派逻辑（异步代理在容器中生效）
        writer.persistUserCompany("测试公司有限公司");
        // 应调用插入方法
        Mockito.verify(repository).insertUserIfAbsent(Mockito.eq("测试公司有限公司"), ArgumentMatchers.any(LocalDateTime.class));
    }

    /**
     * 持久层抛异常时应记录日志并吞掉，避免影响用户请求。
     */
    @Test
    public void shouldSwallowRepositoryFailure() {
        // Mock 持久层并抛异常
        CompanyNameRepository repository = Mockito.mock(CompanyNameRepository.class);
        Mockito.when(repository.insertUserIfAbsent(ArgumentMatchers.anyString(), ArgumentMatchers.any(LocalDateTime.class)))
                .thenThrow(new IllegalStateException("db down"));
        // 构造写入器
        AsyncCompanyNameWriter writer = new AsyncCompanyNameWriter(repository);
        // 调用不应向外抛异常
        assertDoesNotThrow(() -> writer.persistUserCompany("测试公司有限公司"));
    }
}
