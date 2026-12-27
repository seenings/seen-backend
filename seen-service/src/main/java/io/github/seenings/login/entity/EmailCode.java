package io.github.seenings.login.entity;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * 邮箱验证码请求/实体：登录请求携带邮箱、验证码 ID 与验证码。
 *
 * @author 池老师
 */
@Data
@Schema(name = "EmailCode对象", description = "邮箱验证码")
public class EmailCode implements Serializable {

    /** 邮箱 */
    @Schema(name = "邮箱")
    private String email;

    /** 邮箱验证码 ID */
    @Schema(name = "邮箱验证码id")
    private Integer codeId;

    /** 邮箱验证码 */
    @Schema(name = "邮箱验证码")
    private Integer code;
}
