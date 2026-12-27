package io.github.seenings.login.mail;

/**
 * 邮箱验证码发送器抽象：便于替换 SMTP 服务商或在测试中使用桩实现。
 *
 * @author 池老师
 */
public interface EmailSender {

    /**
     * 向指定邮箱发送数字验证码。
     *
     * @param email 收件邮箱（已归一化为小写）
     * @param code  验证码
     */
    void sendCode(String email, int code);
}
