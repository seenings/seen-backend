package io.github.seenings.login.service;

/**
 * 短信验证码服务：生成并发送登录验证码。
 *
 * @author 池老师
 */
public interface SendSmsService {

    /**
     * 直接发送指定验证码短信。
     *
     * @param phone   接收手机号
     * @param smsCode 验证码
     */
    void sendSmsCode(String phone, int smsCode);

    /**
     * 生成 6 位随机验证码、落库并调用短信服务商下发。
     *
     * @param phone 接收手机号
     * @return 验证码 ID（smsId）
     */
    int generateCode(String phone);
}
