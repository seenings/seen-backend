package io.github.seenings.info.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 用户的出生年月日
 *
 * @author chixuehui
 * @since 2022-10-07
 */
@Data
@Accessors(chain = true)
public class UserBirthdayPO {
    /**
     * 自增ID
     */
    private Integer id;

    private Long userId;

    private Integer year;

    private Integer month;

    private Integer day;

    private LocalDateTime updateTime;
}
