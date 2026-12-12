package io.github.seenings.info.po;


import java.time.LocalDateTime;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 现居地
 *
 */
@Data
@Accessors(chain = true)
public class UserCurrentResidencePO  {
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
