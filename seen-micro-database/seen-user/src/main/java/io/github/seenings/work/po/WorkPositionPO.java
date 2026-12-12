package io.github.seenings.work.po;

import java.time.LocalDateTime;


import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 工作职位
 */
@Data
@Accessors(chain = true)
public class WorkPositionPO  {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 职位名
     */
    private String positionName;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
