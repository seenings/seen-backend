package io.github.seenings.info.po;


import java.time.LocalDateTime;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户呢称
 *
 */
@Data
@Accessors(chain = true)
public class UserAliasNamePO  {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 用户呢称
     */
    private String aliasName;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

}
