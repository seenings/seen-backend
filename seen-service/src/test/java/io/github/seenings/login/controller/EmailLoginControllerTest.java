package io.github.seenings.login.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.seenings.busi.controller.BusiController;
import io.github.seenings.busi.controller.BusiRegisterController;
import io.github.seenings.common.model.R;
import io.github.seenings.common.model.StatusCode;
import io.github.seenings.coin.api.CoinAccountApi;
import io.github.seenings.info.http.UserController;
import io.github.seenings.login.entity.EmailCode;
import io.github.seenings.login.service.EmailCodeService;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.task.api.DoTaskApi;

/**
 * 邮箱验证码注册/登录控制器单元测试：覆盖发送、校验失败、首次注册与已存在用户登录。
 *
 * @author 池老师
 */
public class EmailLoginControllerTest {

    /** 邮箱验证码服务桩 */
    private EmailCodeService emailCodeService;

    /** 用户远程接口桩 */
    private UserController userController;

    /** 玫瑰币账户接口桩 */
    private CoinAccountApi coinAccountApi;

    /** 业务接口桩 */
    private BusiController busiController;

    /** 注册记录接口桩 */
    private BusiRegisterController busiRegisterController;

    /** 任务接口桩 */
    private DoTaskApi doTaskApi;

    /** 待测控制器 */
    private EmailLoginController controller;

    @BeforeEach
    public void setUp() {
        // 创建各依赖桩并注入控制器
        emailCodeService = mock(EmailCodeService.class);
        userController = mock(UserController.class);
        coinAccountApi = mock(CoinAccountApi.class);
        busiController = mock(BusiController.class);
        busiRegisterController = mock(BusiRegisterController.class);
        doTaskApi = mock(DoTaskApi.class);
        controller = new EmailLoginController(emailCodeService, userController, coinAccountApi,
                busiController, busiRegisterController, doTaskApi);
    }

    /**
     * 发送验证码：成功返回验证码 ID，业务异常转为失败提示。
     */
    @Test
    public void sendCodeShouldReturnCodeIdOrBusinessError() {
        when(emailCodeService.generateCode("user@example.com")).thenReturn(654321);
        R<Integer> ok = controller.sendCode("user@example.com");
        assertEquals(StatusCode.SUCCESS.getCode(), ok.getCode());
        assertEquals(654321, ok.getData());

        when(emailCodeService.generateCode("bad"))
                .thenThrow(new IllegalStateException("请输入正确的邮箱"));
        R<Integer> error = controller.sendCode("bad");
        assertEquals(StatusCode.ERROR.getCode(), error.getCode());
        assertEquals("请输入正确的邮箱", error.getMsg());
    }

    /**
     * 邮箱格式非法或验证码缺失时直接拒绝，不查询用户。
     */
    @Test
    public void loginShouldRejectInvalidRequest() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        EmailCode badEmail = new EmailCode();
        badEmail.setEmail("not-an-email");
        badEmail.setCodeId(123456);
        badEmail.setCode(123456);
        R<Long> emailError = controller.login(badEmail, response);
        assertEquals(StatusCode.ERROR.getCode(), emailError.getCode());
        assertEquals("请输入正确的邮箱", emailError.getMsg());

        EmailCode missingCode = new EmailCode();
        missingCode.setEmail("user@example.com");
        R<Long> codeError = controller.login(missingCode, response);
        assertEquals(StatusCode.ERROR.getCode(), codeError.getCode());
        assertEquals("验证码校验失败", codeError.getMsg());
        verify(userController, never()).emailToUserId(any());
    }

    /**
     * 验证码校验失败时返回失败提示且不登录。
     */
    @Test
    public void loginShouldRejectWhenCodeInvalid() {
        EmailCode request = new EmailCode();
        request.setEmail("user@example.com");
        request.setCodeId(123456);
        request.setCode(654321);
        when(emailCodeService.validate("user@example.com", 123456, 654321)).thenReturn(false);

        R<Long> result = controller.login(request, new MockHttpServletResponse());
        assertEquals(StatusCode.ERROR.getCode(), result.getCode());
        assertEquals("验证码校验失败", result.getMsg());
        verify(userController, never()).emailToUserId(any());
    }

    /**
     * 首次邮箱登录：自动注册用户并初始化账户、记录注册业务、完成注册赠币任务，返回令牌。
     */
    @Test
    public void loginShouldRegisterNewEmailUser() {
        EmailCode request = new EmailCode();
        request.setEmail("NewUser@Example.com");
        request.setCodeId(123456);
        request.setCode(654321);
        when(emailCodeService.validate("NewUser@Example.com", 123456, 654321)).thenReturn(true);
        // 归一化小写邮箱未查询到用户，进入注册流程
        when(userController.emailToUserId(Set.of("newuser@example.com"))).thenReturn(Map.of());
        when(userController.setByEmail("newuser@example.com")).thenReturn(10000011L);
        when(coinAccountApi.initAccount(10000011L)).thenReturn(1L);
        when(busiController.insert(any())).thenReturn(888L);
        when(busiRegisterController.insert(any())).thenReturn(1L);
        MockHttpServletResponse response = new MockHttpServletResponse();

        R<Long> result = controller.login(request, response);
        assertEquals(StatusCode.SUCCESS.getCode(), result.getCode());
        assertEquals(10000011L, result.getData());
        // 已写入登录令牌
        String token = response.getHeader(PublicConstant.TOKEN_NAME);
        assertNotNull(token);
        assertTrue(token.length() > 10);
        // 注册副作用均执行一次
        verify(userController).setByEmail("newuser@example.com");
        verify(coinAccountApi).initAccount(10000011L);
        verify(busiController).insert(any());
        verify(busiRegisterController).insert(any());
        verify(doTaskApi).doTaskGetCoin(eq(10000011L), eq(888L), anyLong());
    }

    /**
     * 已存在邮箱用户：直接登录，不重复注册与赠币。
     */
    @Test
    public void loginShouldSkipRegistrationForExistingEmail() {
        EmailCode request = new EmailCode();
        request.setEmail("user@example.com");
        request.setCodeId(123456);
        request.setCode(654321);
        when(emailCodeService.validate("user@example.com", 123456, 654321)).thenReturn(true);
        when(userController.emailToUserId(Set.of("user@example.com"))).thenReturn(Map.of("user@example.com", 10000012L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        R<Long> result = controller.login(request, response);
        assertEquals(StatusCode.SUCCESS.getCode(), result.getCode());
        assertEquals(10000012L, result.getData());
        assertNotNull(response.getHeader(PublicConstant.TOKEN_NAME));
        // 已存在用户不重复注册
        verify(userController, never()).setByEmail(any());
        verify(coinAccountApi, never()).initAccount(anyLong());
    }
}
