package io.github.seenings.login.controller;

import io.github.seenings.busi.controller.BusiController;
import io.github.seenings.busi.controller.BusiRegisterController;
import io.github.seenings.busi.model.Busi;
import io.github.seenings.busi.model.BusiRegister;
import io.github.seenings.coin.api.CoinAccountApi;
import io.github.seenings.coin.constant.CoinConstant;
import io.github.seenings.coin.enumeration.BusiType;
import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.extra.util.JwtUtil;
import io.github.seenings.info.http.UserController;
import io.github.seenings.login.entity.SmsCode;
import io.github.seenings.login.service.ISmsCodeService;
import io.github.seenings.login.service.SendSmsService;
import io.github.seenings.sys.config.SeenConfig;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.task.api.DoTaskApi;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Set;

@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.PUBLIC + "login")
public class PhoneController {
    ISmsCodeService iSmsCodeService;

    SendSmsService sendSmsService;

    /**
     * 全局配置：读取短信验证码功能开关
     */
    SeenConfig seenConfig;

    /**
     * 用户信息
     *
     */
    private UserController userController;

    /**
     * 玫瑰币账户设置
     */
    private CoinAccountApi coinAccountApi;
    /**
     * 业务
     */
    private BusiController busiController;
    /**
     * 用户注册
     */
    private BusiRegisterController busiRegisterController;
    /**
     * 做任务
     */
    private DoTaskApi doTaskApi;

    @PostMapping("logout")
    public R<String> logout(@SessionAttribute(required = false) Long userId, HttpSession session) {
        session.invalidate();
        return ResUtils.ok("注销登录成功。");
    }


    @PostMapping("phone")
    public R<Long> phone(@RequestBody SmsCode smsCode, HttpServletResponse response) {
        boolean validate = iSmsCodeService.validate(smsCode.getPhone(), smsCode.getSmsId(), smsCode.getSmsCode());
        if (!validate) {
            return ResUtils.error("验证码校验失败");
        }
        Long userId = userController.phoneNumberToUserId(Set.of(smsCode.getPhone())).get(smsCode.getPhone());
        if (userId == null) { // 如果是第一次登录，则写入用户表
            log.debug("如果是第一次登录，则写入用户表");
            userId = userController.set(smsCode.getPhone());
            log.debug("用户ID：{}", userId);
            // 注册时，初始化虚拟币，并赠送玫瑰花个数50  TODO
            coinAccountApi.initAccount(userId);
            LocalDateTime now = LocalDateTime.now();
            long busiId = busiController.insert(new Busi().setBusiTime(now).setBusiTypeId(BusiType.SIGN_UP.getIndex()));
            busiRegisterController.insert(new BusiRegister().setBusiId(busiId)
                    .setUserId(userId).setRegisterTime(now));
            doTaskApi.doTaskGetCoin(userId, busiId, (long) CoinConstant.SIGN_UP_COIN_AMOUNT);
        }
        String token = JwtUtil.createToken(String.valueOf(userId), JwtUtil.EFFECTIVE_TIME);
        response.setHeader(PublicConstant.TOKEN_NAME, token);
        return ResUtils.ok(userId, "登录成功");
    }

    /**
     * 发送短信验证码：默认关闭短信验证码功能时直接返回错误提示。
     *
     * @param phone 接收手机号
     * @return 验证码 ID
     */
    @PostMapping("send-code")
    public R<Integer> sendCode(@RequestParam String phone) {
        // 功能默认关闭：前端不展示验证码入口，接口也明确拒绝，保证手机号直接登录
        if (!seenConfig.getSmsConfig().isEnabled()) {
            return ResUtils.error("短信验证码登录未开启");
        }
        try {
            // 生成验证码并调用短信服务商下发，返回验证码 ID 供登录校验
            int smsId = sendSmsService.generateCode(phone);
            return ResUtils.ok(smsId, "发送验证码成功");
        } catch (IllegalStateException e) {
            // 参数、频率、额度或发送失败：将业务提示原样返回前端
            return ResUtils.error(e.getMessage());
        }
    }
}
