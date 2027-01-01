package io.github.seenings.info.po;


import java.time.LocalDateTime;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 现居地
 *
 */
@Data
@Accessors(chain = true)
public class UserCurrentResidencePO  {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 省ID
     */
    private Integer provinceId;

    /**
     * 市ID
     */
    private Integer cityId;

    /**
     * 现居住地省级6位代码（新版行政区划主数据）
     */
    private String provinceCode;

    /**
     * 现居住地地/县级6位代码（新版行政区划主数据）
     */
    private String cityCode;

    /**
     * 现居住地乡级9位代码（可选）
     */
    private String townshipCode;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
