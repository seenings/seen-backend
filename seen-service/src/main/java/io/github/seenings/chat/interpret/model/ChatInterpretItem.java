package io.github.seenings.chat.interpret.model;

/**
 * 单条古文解读：一句古文对应最近对话中的一句话。
 *
 * @param speaker        对应的发言人（我 / 对方）
 * @param dialogue       对应的对话原句
 * @param quote          古文原句
 * @param source         古文出处，精确到篇与段/章，如《论语·学而》第一则
 * @param translation    古文白话释义
 * @param interpretation 这句古文如何照见该对话的潜台词与背后含义
 * @author 池老师
 */
public record ChatInterpretItem(
        String speaker,
        String dialogue,
        String quote,
        String source,
        String translation,
        String interpretation
) {
}
