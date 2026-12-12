package io.github.seenings.text.po;

import lombok.Data;

/**
 * 父级标签
 *
 * @author chixuehui
 * @since 2022-05-03
 */
@Data
public class TagParentPO {
    /**
     * 自增ID
     */
    private Integer id;

    /**
     * 标签名
     */
    private String tagName;
}
