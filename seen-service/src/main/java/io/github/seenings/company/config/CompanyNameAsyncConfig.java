package io.github.seenings.company.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * 公司名称词库异步持久化与每周定时抓取配置。
 *
 * @author 池老师
 */
@Configuration
@EnableAsync
@EnableScheduling
public class CompanyNameAsyncConfig {

    /**
     * 用户录入公司名称异步落库线程池。
     *
     * @return 专用线程池执行器
     */
    // 标注 @Primary 作为默认执行器，避免容器内同时存在 taskScheduler 时无法推断默认异步执行器
    @Bean(name = "companyPersistExecutor")
    @Primary
    public Executor companyPersistExecutor() {
        // 创建线程池任务执行器
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // 常驻 1 个线程即可满足低频写库
        executor.setCorePoolSize(1);
        // 最大 2 个线程避免突发堆积
        executor.setMaxPoolSize(2);
        // 队列容量 500，超出时由调用线程兜底执行
        executor.setQueueCapacity(500);
        // 设置线程名前缀便于日志排查
        executor.setThreadNamePrefix("company-persist-");
        // 初始化线程池
        executor.initialize();
        // 返回执行器
        return executor;
    }
}
