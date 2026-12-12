package io.github.seenings.apply.po;

import java.time.LocalDateTime;


import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户申请查看过
 *
 */
@Data
@Accessors(chain = true)
public class UserApplyLookPO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 申请单ID
     */
    private Integer applyId;

    /**
     * 查看时间
     */
    private LocalDateTime lookTime;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
