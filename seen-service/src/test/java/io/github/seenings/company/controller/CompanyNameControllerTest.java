package io.github.seenings.company.controller;

import io.github.seenings.common.model.R;
import io.github.seenings.company.service.CompanyNameService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 公司名称控制器单元测试：验证联想、录入与手动刷新接口的返回结构及异常处理。
 *
 * @author 池老师
 */
public class CompanyNameControllerTest {

    /**
     * 联想接口应透传关键字并返回匹配列表。
     */
    @Test
    public void suggestShouldReturnServiceResult() {
        // Mock 服务
        CompanyNameService service = Mockito.mock(CompanyNameService.class);
        when(service.suggest("北京")).thenReturn(List.of("北京示例有限公司"));
        // 调用控制器
        R<List<String>> result = new CompanyNameController(service).suggest("北京");
        // 业务码成功且返回数据一致
        assertEquals(1, result.getCode());
        assertEquals(List.of("北京示例有限公司"), result.getData());
        // 验证参数透传
        verify(service).suggest("北京");
    }

    /**
     * 录入接口应返回是否新增。
     */
    @Test
    public void recordShouldReturnAddedFlag() {
        // Mock 服务
        CompanyNameService service = Mockito.mock(CompanyNameService.class);
        when(service.recordUserCompany("新公司有限公司")).thenReturn(true);
        // 调用控制器
        R<Boolean> result = new CompanyNameController(service).record("新公司有限公司");
        // 返回成功且为新增
        assertEquals(1, result.getCode());
        assertTrue(result.getData());
    }

    /**
     * 手动刷新成功应返回条数。
     */
    @Test
    public void refreshShouldReturnCountOnSuccess() {
        // Mock 服务
        CompanyNameService service = Mockito.mock(CompanyNameService.class);
        when(service.refreshHotList()).thenReturn(12);
        // 调用控制器
        R<Integer> result = new CompanyNameController(service).refreshHotList();
        // 返回成功与条数
        assertEquals(1, result.getCode());
        assertEquals(12, result.getData());
    }

    /**
     * 手动刷新失败应返回错误提示而不是抛出 500。
     */
    @Test
    public void refreshShouldReturnErrorMessageOnFailure() {
        // Mock 服务抛异常
        CompanyNameService service = Mockito.mock(CompanyNameService.class);
        when(service.refreshHotList()).thenThrow(new IllegalStateException("获取企业热搜榜失败：HTTP 521"));
        // 调用控制器
        R<Integer> result = new CompanyNameController(service).refreshHotList();
        // 业务码为失败并携带提示
        assertEquals(0, result.getCode());
        assertEquals("获取企业热搜榜失败：HTTP 521", result.getMsg());
        // 数据为空
        assertEquals(null, result.getData());
    }
}
