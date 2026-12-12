package io.github.seenings.info.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 婚姻状况
 *
 * @author chixuehui
 * @since 2023-02-11
 */
@Data
@Accessors(chain = true)
public class UserMaritalPO {
    /**
     * 自增ID
     */
    private Integer id;

    private Long userId;

    private Integer maritalStatus;

    private LocalDateTime updateTime;
}
