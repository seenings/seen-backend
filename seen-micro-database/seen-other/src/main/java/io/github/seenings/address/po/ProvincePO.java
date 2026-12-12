package io.github.seenings.address.po;


import java.util.Date;
import lombok.Data;

/**
 * 省份
 *
 */
@Data
public class ProvincePO  {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 省份代码
     */
    private String code;

    /**
     * 省份名称
     */
    private String name;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 更新用户
     */
    private Long updateUser;
}
