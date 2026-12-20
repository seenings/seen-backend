package io.github.seenings.chat.interpret.model;

import java.util.List;

/**
 * 对话解读请求：前端只上传最近的文字对话。
 *
 * @param lines 最近若干条文字对话，按时间从早到晚
 * @author 池老师
 */
public record ChatInterpretRequest(List<DialogueLine> lines) {
}
