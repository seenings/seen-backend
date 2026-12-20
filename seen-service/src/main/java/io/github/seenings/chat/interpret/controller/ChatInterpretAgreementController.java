package io.github.seenings.chat.interpret.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import io.github.seenings.chat.interpret.model.InterpretAgreementRequest;
import io.github.seenings.chat.interpret.service.InterpretAgreementService;
import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.sys.constant.PublicConstant;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 对话古文解读隐私保护协议同意接口。
 * 把用户同意记录写入时态表，供后续按时间回溯与跨设备查询。
 *
 * @author 池老师
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "chat/interpret/agreement")
public class ChatInterpretAgreementController {

    /**
     * 协议同意记录服务。
     */
    private final InterpretAgreementService interpretAgreementService;

    /**
     * 记录当前登录用户同意指定版本的解读隐私保护协议。
     *
     * @param request 协议版本请求体
     * @param userId  当前登录用户
     * @return true 表示同意记录已生效
     */
    @PostMapping("agree")
    public R<Boolean> agree(@RequestBody InterpretAgreementRequest request, @SessionAttribute Long userId) {
        try {
            // 写入时态同意记录（同版本幂等）
            return ResUtils.ok(interpretAgreementService.agree(userId,
                    request == null ? null : request.agreementVersion()));
        } catch (IllegalArgumentException e) {
            // 参数或版本不合法：把原因直接返回前端提示
            return ResUtils.error(e.getMessage());
        } catch (Exception e) {
            // 数据库等异常只记日志，返回统一友好提示
            log.warn("用户 {} 记录解读协议同意失败：{}", userId, e.getMessage());
            return ResUtils.error("协议同意记录保存失败，请稍后重试");
        }
    }

    /**
     * 查询当前登录用户当前是否已同意指定版本的解读隐私保护协议。
     *
     * @param request 协议版本请求体
     * @param userId  当前登录用户
     * @return true 表示当前已同意
     */
    @PostMapping("agreed")
    public R<Boolean> agreed(@RequestBody InterpretAgreementRequest request, @SessionAttribute Long userId) {
        try {
            // 按当前时间点查询生效区间
            return ResUtils.ok(interpretAgreementService.hasAgreed(userId,
                    request == null ? null : request.agreementVersion()));
        } catch (Exception e) {
            // 查询异常只记日志
            log.warn("用户 {} 查询解读协议同意状态失败：{}", userId, e.getMessage());
            return ResUtils.error("查询协议同意状态失败，请稍后重试");
        }
    }
}
