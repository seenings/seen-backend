package io.github.seenings.auth.po;

import java.time.LocalDateTime;


import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户认证
 *
 */
@Data
@Accessors(chain = true)
public class UserAuthPO   {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 用户认证状态
     */
    private Integer authStatus;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
