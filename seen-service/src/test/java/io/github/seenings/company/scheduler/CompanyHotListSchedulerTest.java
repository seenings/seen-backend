package io.github.seenings.company.scheduler;

import io.github.seenings.company.service.CompanyNameService;
import io.github.seenings.sys.config.SeenConfig;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 企业热搜榜每周定时任务单元测试：验证开关、成功刷新与异常吞掉逻辑。
 *
 * @author 池老师
 */
public class CompanyHotListSchedulerTest {

    /**
     * 开启时应调用服务刷新热搜榜。
     */
    @Test
    public void shouldRefreshWhenEnabled() {
        // Mock 服务与配置
        CompanyNameService service = Mockito.mock(CompanyNameService.class);
        SeenConfig config = new SeenConfig();
        when(service.refreshHotList()).thenReturn(5);
        // 构造并执行定时任务
        new CompanyHotListScheduler(service, config).refreshWeeklyHotList();
        // 应调用一次刷新
        verify(service).refreshHotList();
    }

    /**
     * 关闭开关时应跳过执行。
     */
    @Test
    public void shouldSkipWhenDisabled() {
        // Mock 服务并关闭开关
        CompanyNameService service = Mockito.mock(CompanyNameService.class);
        SeenConfig config = new SeenConfig();
        config.getCompanyConfig().setHotRefreshEnabled(false);
        // 执行定时任务
        new CompanyHotListScheduler(service, config).refreshWeeklyHotList();
        // 不应调用服务
        verify(service, never()).refreshHotList();
    }

    /**
     * 刷新失败应捕获异常，避免定时任务线程中断。
     */
    @Test
    public void shouldCatchRefreshFailure() {
        // Mock 服务抛异常
        CompanyNameService service = Mockito.mock(CompanyNameService.class);
        when(service.refreshHotList()).thenThrow(new IllegalStateException("fetch failed"));
        // 执行定时任务不应抛出异常
        new CompanyHotListScheduler(service, new SeenConfig()).refreshWeeklyHotList();
        // 已尝试调用服务
        verify(service).refreshHotList();
    }
}
