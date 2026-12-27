package io.github.seenings.login.service;

/**
 * 邮箱验证码服务：生成并发送验证码、校验登录/注册验证码。
 *
 * @author 池老师
 */
public interface EmailCodeService {

    /**
     * 生成并发送邮箱验证码。
     *
     * @param email 收件邮箱
     * @return 验证码 ID（登录时回传）
     */
    int generateCode(String email);

    /**
     * 校验邮箱验证码：需邮箱、验证码 ID、验证码全部匹配，未过期、未使用且失败次数未超限。
     *
     * @param email  邮箱
     * @param codeId 验证码 ID
     * @param code   验证码
     * @return 校验通过返回 true（成功后该验证码立即作废）
     */
    boolean validate(String email, Integer codeId, Integer code);
}
