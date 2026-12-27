package io.github.seenings.info.po;

import java.time.LocalDateTime;


import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户标
 *
 */
@Data
@Accessors(chain = true)
public class UserPO {
    /**
     * 自增ID，用户ID
     */
    private Long id;

    /**
     * 手机号
     */
    private String phone;

    /**
     * 邮箱（邮箱验证码注册/登录账号）
     */
    private String email;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
