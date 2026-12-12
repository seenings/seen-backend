package io.github.seenings.school.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 学历
 */
@Data
@Accessors(chain = true)
public class EducationalPO {

    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 学历（0：其他，1：大专，2：本科，3：硕士，4：博士）
     */
    private Integer educational;
    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
