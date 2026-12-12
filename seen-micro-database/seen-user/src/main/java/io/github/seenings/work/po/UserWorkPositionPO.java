package io.github.seenings.work.po;

import java.time.LocalDateTime;


import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户的工作职位
 */
@Data
@Accessors(chain = true)
public class UserWorkPositionPO  {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 职位
     */
    private Integer position;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
