package io.github.seenings.introduce.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * UserIntroducePO
 */
@Data
@Accessors(chain = true)
public class UserIntroducePhotoPO {
    private Integer id;

    private Long userId;
    private Integer introduceType;
    /**
     * 顺序
     */
    private Integer orderNum;
    private LocalDateTime updateTime;
}
