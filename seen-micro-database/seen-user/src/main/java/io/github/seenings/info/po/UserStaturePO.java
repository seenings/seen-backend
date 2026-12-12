package io.github.seenings.info.po;


import java.time.LocalDateTime;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户身高
 */
@Data
@Accessors(chain = true)
public class UserStaturePO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 身高（厘米）
     */
    private Integer statureCm;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
