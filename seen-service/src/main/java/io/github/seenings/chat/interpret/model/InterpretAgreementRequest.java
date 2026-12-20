package io.github.seenings.chat.interpret.model;

/**
 * 对话古文解读隐私保护协议请求：前端提交当前协议版本号。
 *
 * @param agreementVersion 协议版本号，如 1.0
 * @author 池老师
 */
public record InterpretAgreementRequest(String agreementVersion) {
}
