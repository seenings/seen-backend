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
import io.github.seenings.login.entity.EmailCode;
import io.github.seenings.login.mail.EmailUtil;
import io.github.seenings.login.service.EmailCodeService;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.task.api.DoTaskApi;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 邮箱验证码注册/登录控制器。
 * <p>
 * 首次使用邮箱验证码登录时自动创建用户（注册），已存在邮箱则直接登录；登录成功写入令牌响应头。
 *
 * @author 池老师
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.PUBLIC + "login/email")
public class EmailLoginController {

    /** 邮箱验证码服务 */
    private EmailCodeService emailCodeService;

    /** 用户信息（远程接口） */
    private UserController userController;

    /** 玫瑰币账户设置 */
    private CoinAccountApi coinAccountApi;

    /** 业务 */
    private BusiController busiController;

    /** 用户注册 */
    private BusiRegisterController busiRegisterController;

    /** 做任务 */
    private DoTaskApi doTaskApi;

    /**
     * 发送邮箱验证码。
     *
     * @param email 接收邮箱
     * @return 验证码 ID
     */
    @PostMapping("send-code")
    public R<Integer> sendCode(@RequestParam String email) {
        try {
            // 生成验证码并发送邮件，返回验证码 ID 供登录校验
            int codeId = emailCodeService.generateCode(email);
            return ResUtils.ok(codeId, "发送验证码成功");
        } catch (IllegalStateException e) {
            // 参数、频率、额度或发送失败：将业务提示原样返回前端
            return ResUtils.error(e.getMessage());
        }
    }

    /**
     * 邮箱验证码注册/登录：验证码校验通过后按邮箱查找用户，不存在则自动注册。
     *
     * @param request  邮箱、验证码 ID 与验证码
     * @param response HTTP 响应（写入登录令牌）
     * @return 用户 ID
     */
    @PostMapping
    public R<Long> login(@RequestBody EmailCode request, HttpServletResponse response) {
        // 校验邮箱格式，避免非法邮箱进入账号体系
        if (request == null || !EmailUtil.isValid(request.getEmail())) {
            return ResUtils.error("请输入正确的邮箱");
        }
        // 检查必填项是否齐全，避免空验证码触发无效查询
        if (request.getCodeId() == null || request.getCode() == null) {
            return ResUtils.error("验证码校验失败");
        }
        // 校验邮箱验证码（成功后立即作废，防重放）
        boolean validate = emailCodeService.validate(request.getEmail(), request.getCodeId(), request.getCode());
        if (!validate) {
            return ResUtils.error("验证码校验失败");
        }
        // 统一小写去空白，保证注册与登录命中同一邮箱
        String email = EmailUtil.normalize(request.getEmail());
        // 按邮箱查询用户 ID
        Long userId = userController.emailToUserId(Set.of(email)).get(email);
        if (userId == null) {
            // 首次登录：自动注册邮箱用户
            log.info("邮箱首次登录自动注册：userId 创建中");
            userId = userController.setByEmail(email);
            // 注册时初始化虚拟币账户、记录注册业务并完成任务赠币
            coinAccountApi.initAccount(userId);
            LocalDateTime now = LocalDateTime.now();
            long busiId = busiController.insert(new Busi().setBusiTime(now).setBusiTypeId(BusiType.SIGN_UP.getIndex()));
            busiRegisterController.insert(new BusiRegister().setBusiId(busiId)
                    .setUserId(userId).setRegisterTime(now));
            doTaskApi.doTaskGetCoin(userId, busiId, (long) CoinConstant.SIGN_UP_COIN_AMOUNT);
        }
        // 生成登录令牌并写入响应头
        String token = JwtUtil.createToken(String.valueOf(userId), JwtUtil.EFFECTIVE_TIME);
        response.setHeader(PublicConstant.TOKEN_NAME, token);
        return ResUtils.ok(userId, "登录成功");
    }
}
