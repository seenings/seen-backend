package io.github.seenings.work.po;

import java.time.LocalDateTime;


import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户的工作公司
 */
@Data
@Accessors(chain = true)
public class UserWorkCompanyPO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 公司名
     */
    private String companyName;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
