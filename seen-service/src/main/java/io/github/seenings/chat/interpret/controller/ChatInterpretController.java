package io.github.seenings.chat.interpret.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import io.github.seenings.chat.interpret.model.ChatInterpretRequest;
import io.github.seenings.chat.interpret.model.ChatInterpretResult;
import io.github.seenings.chat.interpret.service.ChatInterpretService;
import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.sys.constant.PublicConstant;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 聊天对话古文解读接口。
 * 只接收前端传来的最近文字对话，由服务端调用大模型完成解读。
 *
 * @author 池老师
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "chat/interpret")
public class ChatInterpretController {

    /**
     * 对话解读服务。
     */
    private final ChatInterpretService chatInterpretService;

    /**
     * 解读最近一段对话。
     *
     * @param request 最近对话（仅文字消息）
     * @param userId  当前登录用户（确保只有登录用户可调用）
     * @return 古文解读结果
     */
    @PostMapping("last-dialogue")
    public R<ChatInterpretResult> interpretLastDialogue(@RequestBody ChatInterpretRequest request,
                                                        @SessionAttribute Long userId) {
        try {
            // 调用服务完成大模型解读
            return ResUtils.ok(chatInterpretService.interpret(request));
        } catch (IllegalArgumentException e) {
            // 输入不合法（例如没有文字对话），把原因直接返回前端提示
            return ResUtils.error(e.getMessage());
        } catch (Exception e) {
            // 大模型、网络等异常只记日志，前端得到统一友好提示
            log.warn("用户 {} 解读最近对话失败：{}", userId, e.getMessage());
            return ResUtils.error("对话解读暂时不可用，请稍后重试");
        }
    }
}
