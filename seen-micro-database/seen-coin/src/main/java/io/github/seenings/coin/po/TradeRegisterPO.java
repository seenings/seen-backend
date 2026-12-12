package io.github.seenings.coin.po;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * TradeRegister
 *
 * @author chixuehui
 * @since 2023-02-19
 */
@Data
public class TradeRegisterPO {

    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 用户ID
     */
    private Long userId;
    /**
     * 注册时间
     */
    private LocalDateTime registerTime;
    /**
     * 业务ID
     */
    private Integer busiId;
    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
