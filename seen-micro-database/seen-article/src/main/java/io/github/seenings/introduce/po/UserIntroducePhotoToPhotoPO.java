package io.github.seenings.introduce.po;


import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 介绍照片ID关系
 */
@Data
@Accessors(chain = true)
public class UserIntroducePhotoToPhotoPO {
    private Integer userIntroducePhotoId;
    /**
     * 照片ID
     */
    private Integer photoId;
}
