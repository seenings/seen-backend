package io.github.seenings.info.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 用户性别
 *
 * @author chixuehui
 * @since 2022-10-06
 */
@Data
@Accessors(chain = true)
public class UserSexPO {
    /**
     * 自增ID
     */
    private Integer id;

    private Long userId;

    private Integer sex;

    private LocalDateTime updateTime;
}
