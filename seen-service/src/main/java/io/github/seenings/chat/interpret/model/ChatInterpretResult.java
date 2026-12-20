package io.github.seenings.chat.interpret.model;

import java.util.List;

/**
 * 对话解读结果：整体解读 + 逐条古文引证。
 *
 * @param modelName        解读所用大模型展示名称
 * @param overall          最近对话的整体解读
 * @param items            逐条古文解读
 * @param interpretedCount 实际参与解读的最近对话条数
 * @author 池老师
 */
public record ChatInterpretResult(
        String modelName,
        String overall,
        List<ChatInterpretItem> items,
        int interpretedCount
) {
}
