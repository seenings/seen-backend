package io.github.seenings.info.po;


import java.time.LocalDateTime;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户的体重
 *
 */
@Data
@Accessors(chain = true)
public class UserWeightPO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 体重（千克）
     */
    private Integer weightKg;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
