package io.github.seenings.school.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 学生信息表
 */
@Data
@Accessors(chain = true)
public class StudentInfoPO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户id
     */
    private Long userId;

    /**
     * 学校id
     */
    private String schoolId;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     *
     */
    private LocalDateTime updateTime;

    /**
     *
     */
    private Long updateUser;
}
