package io.github.seenings.company.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 公司名称异步配置单元测试：校验默认执行器可被唯一解析。
 *
 * @author 池老师
 */
class CompanyNameAsyncConfigTest {

    /**
     * 模拟 @EnableScheduling 注册的 taskScheduler，制造多个 Executor 场景。
     */
    @Configuration
    static class SchedulingLikeConfig {

        // 注册一个与定时任务同类型的执行器，复现多 TaskExecutor 共存
        @Bean(name = "taskScheduler")
        public ThreadPoolTaskScheduler taskScheduler() {
            // 创建调度线程池
            ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
            // 初始化调度线程池
            scheduler.initialize();
            // 返回调度线程池
            return scheduler;
        }
    }

    @Test
    void shouldMarkCompanyPersistExecutorAsPrimary() throws NoSuchMethodException {
        // 读取工厂方法上的 @Primary 注解
        Primary primary = CompanyNameAsyncConfig.class
                .getMethod("companyPersistExecutor")
                .getAnnotation(Primary.class);
        // 必须标注 @Primary 以便 Spring 选出默认执行器
        assertNotNull(primary);
    }

    @Test
    void shouldResolveSingleDefaultExecutorWithSchedulerPresent() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            // 注册公司线程池配置与模拟调度器配置
            context.register(CompanyNameAsyncConfig.class, SchedulingLikeConfig.class);
            // 刷新容器
            context.refresh();
            // 按类型获取默认执行器不应因候选过多而抛异常
            Executor executor = context.getBean(Executor.class);
            // 默认执行器应为公司异步持久化线程池而非调度器
            assertEquals(context.getBean("companyPersistExecutor", Executor.class), executor);
        }
    }
}
