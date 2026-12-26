package io.github.seenings.voice.entity;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 语音
 * </p>
 *
 * @author chixh
 * @since 2021-07-25
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Schema(name = "Voice对象", description = "语音")
public class Voice implements Serializable {

    private Integer id;
    /**
     * 文件ID（对应 file.id）
     */
    private Integer fileId;
    private String path;
    private Integer deleted;
    private LocalDateTime updateTime;
    private Long updateUser;

}
