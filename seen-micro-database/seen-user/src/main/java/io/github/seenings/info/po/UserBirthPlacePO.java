package io.github.seenings.info.po;


import java.time.LocalDateTime;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 出生地
 *
 */
@Data
@Accessors(chain = true)
public class UserBirthPlacePO  {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 省ID
     */
    private Integer provinceId;

    /**
     * 市ID
     */
    private Integer cityId;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
