package io.github.seenings.chat.interpret.service;

import java.time.LocalDateTime;

/**
 * 对话古文解读隐私保护协议同意记录服务。
 * 记录采用时态存储：每次同意变更关闭旧区间并新增记录，保留全量历史，支持按时间点回溯。
 *
 * @author 池老师
 */
public interface InterpretAgreementService {

    /**
     * 解读隐私保护协议编码。
     */
    String AGREEMENT_CODE = "chat-interpret-privacy";

    /**
     * 当前有效的协议版本号（需与前端 INTERPRET_AGREEMENT_VERSION 保持一致）。
     */
    String CURRENT_AGREEMENT_VERSION = "1.0";

    /**
     * 记录用户同意当前版本协议。
     * 若当前已存在同版本的有效同意记录则幂等返回 true，不重复写入；
     * 否则关闭旧的有效区间并新增一条新的时态记录。
     *
     * @param userId           用户ID
     * @param agreementVersion 协议版本号
     * @return true 表示同意记录已生效
     */
    boolean agree(Long userId, String agreementVersion);

    /**
     * 查询用户在指定时间点是否已同意指定版本的协议。
     *
     * @param userId           用户ID
     * @param agreementVersion 协议版本号
     * @param at               查询时间点
     * @return true 表示该时间点存在有效的同意记录
     */
    boolean hasAgreedAt(Long userId, String agreementVersion, LocalDateTime at);

    /**
     * 查询用户当前是否已同意指定版本的协议。
     *
     * @param userId           用户ID
     * @param agreementVersion 协议版本号
     * @return true 表示当前存在有效的同意记录
     */
    default boolean hasAgreed(Long userId, String agreementVersion) {
        // 以当前时间点查询时态记录
        return hasAgreedAt(userId, agreementVersion, LocalDateTime.now());
    }
}
