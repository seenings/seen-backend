package io.github.seenings.thumb.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 关注用户
 *
 */
@Data
@Accessors(chain = true)
public class ThumbUserPO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 被赞者
     */
    private Long thumbedUserId;

    /**
     * 点赞者
     */
    private Long thumbUserId;

    /**
     * 是否删除0未删除
     */
    private Integer deleted;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
