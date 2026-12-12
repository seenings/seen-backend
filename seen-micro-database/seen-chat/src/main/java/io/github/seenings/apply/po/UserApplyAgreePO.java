package io.github.seenings.apply.po;

import java.time.LocalDateTime;


import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 用户申请同意
 *
 */
@Data
@Accessors(chain = true)
public class UserApplyAgreePO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 申请单ID
     */
    private Integer applyId;

    /**
     * 同意时间
     */
    private LocalDateTime agreeTime;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
