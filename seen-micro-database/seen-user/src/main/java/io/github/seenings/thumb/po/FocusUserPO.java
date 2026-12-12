package io.github.seenings.thumb.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 *
 *
 */
@Data
@Accessors(chain = true)
public class FocusUserPO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 被关注者
     */
    private Long focusedUserId;

    /**
     * 关注者
     */
    private Long focusUserId;

    /**
     * 是否删除0未删除
     */
    private Integer deleted;
    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
