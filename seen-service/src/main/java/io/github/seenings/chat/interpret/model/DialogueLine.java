package io.github.seenings.chat.interpret.model;

/**
 * 单条对话内容：谁说的、说了什么。
 *
 * @param speaker 发言人，取值「我」或「对方」
 * @param content 发言文字
 * @author 池老师
 */
public record DialogueLine(String speaker, String content) {
}
