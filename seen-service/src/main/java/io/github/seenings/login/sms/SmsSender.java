package io.github.seenings.login.sms;

/**
 * 短信发送器：负责向指定手机号发送验证码短信。
 * <p>
 * 业务层只依赖本接口，便于按服务商替换实现（当前提供阿里云短信实现）。
 *
 * @author 池老师
 */
public interface SmsSender {

    /**
     * 发送验证码短信。
     *
     * @param phone 接收手机号
     * @param code  6 位数字验证码
     */
    void sendCode(String phone, int code);
}
