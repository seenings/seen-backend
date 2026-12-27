package io.github.seenings.chat.model;

/**
 * 推送输入草稿的请求体：发送方指定聊天对象与当前输入框文字。
 *
 * @param toUserId 接收方用户ID（当前聊天对象）
 * @param text     当前输入框文字（空串表示清空草稿）
 * @author 池老师
 */
public record ChatTypingRequest(Long toUserId, String text) {
}
