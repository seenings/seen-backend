package io.github.seenings.chat.model;

/**
 * 聊天输入草稿事件：服务端经 SSE 实时推送给接收方的正在输入文字（不落库）。
 *
 * @param fromUserId 输入者用户ID（用于接收方过滤当前聊天对象）
 * @param text       当前输入框文字（去除首尾空白并截断，空串表示已清空）
 * @author 池老师
 */
public record ChatTypingDraft(Long fromUserId, String text) {
}
