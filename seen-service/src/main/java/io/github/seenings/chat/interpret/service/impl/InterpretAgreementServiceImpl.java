package io.github.seenings.chat.interpret.service.impl;

import java.time.Clock;
import java.time.LocalDateTime;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import io.github.seenings.chat.interpret.service.InterpretAgreementService;
import io.github.seenings.time.util.SeenTimeUtils;

/**
 * 对话古文解读隐私保护协议同意记录服务实现（jOOQ + 时态表）。
 * 表结构使用 valid_from / valid_to 表达生效区间：变更时只关闭旧记录区间并追加新记录，
 * 不覆盖、不删除历史记录，因此可按任意时间点回溯用户当时的同意状态。
 *
 * @author 池老师
 */
@Service
public class InterpretAgreementServiceImpl implements InterpretAgreementService {

    /**
     * 协议同意记录表元数据。
     */
    public static class Meta {
        /**
         * 表名。
         */
        public static final Table<Record> TABLE_NAME = DSL.table("user_agreement_consent");
        /**
         * 自增主键（声明 identity 以便 jOOQ 取回自增 ID）。
         */
        public static final Field<Long> ID = DSL.field("id", SQLDataType.BIGINT.generatedByDefaultAsIdentity());
        /**
         * 用户ID。
         */
        public static final Field<Long> USER_ID = DSL.field("user_id", Long.class);
        /**
         * 协议编码。
         */
        public static final Field<String> AGREEMENT_CODE = DSL.field("agreement_code", String.class);
        /**
         * 协议版本号。
         */
        public static final Field<String> AGREEMENT_VERSION = DSL.field("agreement_version", String.class);
        /**
         * 是否同意：1=同意，0=撤回。
         */
        public static final Field<Integer> AGREED = DSL.field("agreed", Integer.class);
        /**
         * 时态区间起点（生效时间）。
         */
        public static final Field<LocalDateTime> VALID_FROM = DSL.field("valid_from", LocalDateTime.class);
        /**
         * 时态区间终点（失效时间，NULL 表示当前生效）。
         */
        public static final Field<LocalDateTime> VALID_TO = DSL.field("valid_to", LocalDateTime.class);
        /**
         * 创建时间。
         */
        public static final Field<LocalDateTime> CREATE_TIME = DSL.field("create_time", LocalDateTime.class);
        /**
         * 更新时间。
         */
        public static final Field<LocalDateTime> UPDATE_TIME = DSL.field("update_time", LocalDateTime.class);
    }

    /**
     * jOOQ 上下文。
     */
    private final DSLContext dslContext;

    /**
     * 全局时钟（UTC 语义，测试可注入固定时钟）。
     */
    private final Clock clock;

    /**
     * 构造协议同意服务。
     *
     * @param dslContext jOOQ 上下文
     * @param clock      全局时钟（容器注入 UTC 时钟；测试注入固定时钟）
     */
    public InterpretAgreementServiceImpl(DSLContext dslContext, Clock clock) {
        // 注入 jOOQ 上下文
        this.dslContext = dslContext;
        // 注入统一时钟，避免直接使用 JVM 默认时区
        this.clock = clock;
    }

    @Override
    public boolean agree(Long userId, String agreementVersion) {
        // 校验用户ID合法
        if (userId == null) {
            throw new IllegalArgumentException("用户未登录，无法记录协议同意");
        }
        // 校验协议版本合法且为当前版本
        String version = agreementVersion == null ? "" : agreementVersion.trim();
        // 空版本或非当前版本直接拒绝
        if (!StringUtils.hasText(version)) {
            throw new IllegalArgumentException("协议版本不能为空");
        }
        // 只允许同意当前生效版本，避免客户端伪造未来版本
        if (!CURRENT_AGREEMENT_VERSION.equals(version)) {
            throw new IllegalArgumentException("协议版本已更新，请刷新页面后重试");
        }
        // 当前 UTC 时间作为新时态区间起点（截断到秒，避免 datetime 舍入后区间起点晚于当前时间导致查不到刚写入的同意记录）
        LocalDateTime now = SeenTimeUtils.nowUtc(clock);
        // 已有同版本有效同意记录时幂等返回，避免重复写入历史
        if (hasAgreedAt(userId, version, now)) {
            return true;
        }
        // 在事务中关闭旧有效区间并追加新记录，保证时态区间连续不重叠
        dslContext.transaction(configuration -> {
            // 使用同一事务配置的上下文执行
            DSLContext ctx = DSL.using(configuration);
            // 关闭该用户该协议尚未结束的旧记录：把 valid_to 设为当前时间
            ctx.update(Meta.TABLE_NAME)
                    .set(Meta.VALID_TO, now)
                    .set(Meta.UPDATE_TIME, now)
                    .where(Meta.USER_ID.eq(userId))
                    .and(Meta.AGREEMENT_CODE.eq(AGREEMENT_CODE_VALUE))
                    .and(Meta.VALID_TO.isNull())
                    .execute();
            // 追加新的同意记录：valid_from=now，valid_to=NULL 表示当前生效
            ctx.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.AGREEMENT_CODE, AGREEMENT_CODE_VALUE)
                    .set(Meta.AGREEMENT_VERSION, version)
                    .set(Meta.AGREED, 1)
                    .set(Meta.VALID_FROM, now)
                    .set(Meta.UPDATE_TIME, now)
                    .execute();
        });
        // 记录成功
        return true;
    }

    @Override
    public boolean hasAgreed(Long userId, String agreementVersion) {
        // 覆盖接口默认实现，使用注入时钟的 UTC 时间点查询，支持单测固定时间
        return hasAgreedAt(userId, agreementVersion, SeenTimeUtils.nowUtc(clock));
    }

    @Override
    public boolean hasAgreedAt(Long userId, String agreementVersion, LocalDateTime at) {
        // 入参不完整时视为未同意
        if (userId == null || !StringUtils.hasText(agreementVersion) || at == null) {
            return false;
        }
        // 统计在查询时间点处于生效区间内的同意记录数：valid_from <= at < valid_to（valid_to 为空表示至今有效）
        int count = dslContext.fetchCount(Meta.TABLE_NAME,
                Meta.USER_ID.eq(userId),
                Meta.AGREEMENT_CODE.eq(AGREEMENT_CODE_VALUE),
                Meta.AGREEMENT_VERSION.eq(agreementVersion.trim()),
                Meta.AGREED.eq(1),
                Meta.VALID_FROM.le(at),
                Meta.VALID_TO.isNull().or(Meta.VALID_TO.gt(at)));
        // 存在即视为该时间点已同意
        return count > 0;
    }

    /**
     * 协议编码常量（避免内部类与接口常量同名冲突）。
     */
    private static final String AGREEMENT_CODE_VALUE = InterpretAgreementService.AGREEMENT_CODE;
}
