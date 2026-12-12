package io.github.seenings.zone.entity;

import lombok.Data;

import java.io.Serializable;

/**
 * 用户需求的标签类型
 */

@Data
public class TagNeed implements Serializable {
    /**
     * 自增ID
     */

    private Integer id;

    /**
     * 用户ID
     */

    private Long userId;

    /**
     * 用户需求的ID
     */

    private Integer needTagId;

}
