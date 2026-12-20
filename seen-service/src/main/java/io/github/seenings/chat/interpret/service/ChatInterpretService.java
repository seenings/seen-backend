package io.github.seenings.chat.interpret.service;

import io.github.seenings.chat.interpret.model.ChatInterpretRequest;
import io.github.seenings.chat.interpret.model.ChatInterpretResult;

/**
 * 聊天对话古文解读服务。
 *
 * @author 池老师
 */
public interface ChatInterpretService {

    /**
     * 用古文解读最近一段双人对话背后的含义。
     *
     * @param request 最近对话（仅文字消息）
     * @return 解读结果
     */
    ChatInterpretResult interpret(ChatInterpretRequest request);
}
