package io.github.seenings.introduce.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * UserIntroducePO
 *
 * @author chixuehui
 * @since 2022-11-27
 */
@Data
@Accessors(chain = true)
public class UserIntroducePO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;
    /**
     * 介绍类型
     */
    private Integer introduceType;
    /**
     * 文本ID
     */
    private Integer textId;
    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
