package io.github.seenings.login.entity;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 短信验证码列表
 * </p>
 *
 * @author chixh
 * @since 2021-05-08
 */
@Data
@EqualsAndHashCode(callSuper = false)

@Schema(name = "SmsCode对象", description = "短信验证码列表")
public class SmsCode implements Serializable {

    @Schema(name = "ID")

    private Integer id;

    @Schema(name = "手机号码")

    private String phone;

    @Schema(name = "短信验证码id")

    private Integer smsId;
    @Schema(name = "短信验证码")

    private Integer smsCode;

    @Schema(name = "更新时间")

    private LocalDateTime updateTime;

}
