package io.github.seenings.apply.po;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * UserApplyTradePO
 *
 * @author chixuehui
 * @since 2023-03-05
 */
@Data
@Accessors(chain = true)
public class UserApplyTradePO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 申请单ID
     */
    private Integer applyId;

    /**
     * 交易ID
     */
    private Long tradeId;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
