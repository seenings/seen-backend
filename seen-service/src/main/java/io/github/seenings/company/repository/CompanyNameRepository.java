package io.github.seenings.company.repository;

import io.github.seenings.company.util.CompanyNameUtil;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 公司名称持久层：负责 company_name 表的查询、热搜词替换与用户录入名称幂等写入。
 *
 * @author 池老师
 */
@Slf4j
@Repository
@AllArgsConstructor
public class CompanyNameRepository {

    /**
     * 来源：每周热搜榜
     */
    public static final String SOURCE_HOT = "HOT";

    /**
     * 来源：用户输入录入
     */
    public static final String SOURCE_USER = "USER";

    /**
     * company_name 表元数据。
     */
    public static class Meta {
        /** 表名 */
        public static final Table<Record> TABLE_NAME = DSL.table("company_name");
        /** 自增主键 */
        public static final Field<Long> ID = DSL.field("id", SQLDataType.BIGINT.generatedByDefaultAsIdentity());
        /** 公司名称（归一化后唯一） */
        public static final Field<String> COMPANY_NAME = DSL.field("company_name", String.class);
        /** 来源：HOT / USER */
        public static final Field<String> SOURCE = DSL.field("source", String.class);
        /** 热搜权重分数 */
        public static final Field<Integer> SCORE = DSL.field("score", Integer.class);
        /** 更新时间（UTC） */
        public static final Field<LocalDateTime> UPDATE_TIME = DSL.field("update_time", LocalDateTime.class);
    }

    /**
     * jOOQ 上下文
     */
    private final DSLContext dslContext;

    /**
     * 查询全量公司名称及其权重，按权重降序、更新时间降序排列。
     *
     * @return 保持顺序的名称到分数映射
     */
    public Map<String, Double> findAllScores() {
        // 查询名称与分数并按热度排序
        return dslContext.select(Meta.COMPANY_NAME, Meta.SCORE)
                .from(Meta.TABLE_NAME)
                .orderBy(Meta.SCORE.desc(), Meta.UPDATE_TIME.desc(), Meta.ID.asc())
                .fetch()
                .stream()
                // 过滤异常空值并转换为有序映射
                .filter(record -> record.get(Meta.COMPANY_NAME) != null)
                .collect(Collectors.toMap(
                        record -> record.get(Meta.COMPANY_NAME),
                        record -> Optional.ofNullable(record.get(Meta.SCORE))
                                .map(Integer::doubleValue).orElse(0D),
                        (first, second) -> first,
                        LinkedHashMap::new));
    }

    /**
     * 查询全量公司名称列表（按权重排序），用于 Redis 不可用时的数据库兜底。
     *
     * @return 公司名称列表
     */
    public List<String> findAllNames() {
        // 直接复用有序映射的键集合
        return findAllScores().keySet().stream().toList();
    }

    /**
     * 判断公司名称是否已存在。
     *
     * @param name 归一化后的公司名称
     * @return 存在返回 true
     */
    public boolean exists(String name) {
        // 按名称计数判断是否存在
        return dslContext.fetchCount(Meta.TABLE_NAME, Meta.COMPANY_NAME.eq(name)) > 0;
    }

    /**
     * 用最新热搜榜替换 HOT 来源数据：清理已下榜热搜，并按榜单顺序更新/插入热搜名称；
     * 用户录入的 USER 来源记录不会被删除。
     *
     * @param hotNames 最新热搜名称列表（已按热度排序）
     * @param now      当前 UTC 时间
     */
    public void replaceHotList(List<String> hotNames, LocalDateTime now) {
        // 过滤为合法且去重的名称列表
        List<String> names = hotNames.stream()
                .map(CompanyNameUtil::normalize)
                .filter(CompanyNameUtil::isValid)
                .distinct()
                .toList();
        // 空列表不执行替换，避免误清空词库
        if (names.isEmpty()) {
            return;
        }
        // 在事务中完成清理与写入
        dslContext.transaction(configuration -> {
            // 使用同一事务上下文
            DSLContext ctx = DSL.using(configuration);
            // 删除已不在最新榜单中的 HOT 记录，保留 USER 记录
            ctx.deleteFrom(Meta.TABLE_NAME)
                    .where(Meta.SOURCE.eq(SOURCE_HOT)
                            .and(Meta.COMPANY_NAME.notIn(names)))
                    .execute();
            // 遍历榜单写入分数与更新时间，越靠前分数越高
            for (int index = 0; index < names.size(); index++) {
                // 取当前名称
                String name = names.get(index);
                // 分数随排名递减，保证 Redis ZSet 顺序与榜单一致
                int score = names.size() - index;
                // 先尝试更新已有记录（保留原来源 USER，避免覆盖用户录入标记）
                int updated = ctx.update(Meta.TABLE_NAME)
                        .set(Meta.SCORE, score)
                        .set(Meta.UPDATE_TIME, now)
                        .where(Meta.COMPANY_NAME.eq(name))
                        .execute();
                // 不存在时插入新的 HOT 记录
                if (updated == 0) {
                    try {
                        ctx.insertInto(Meta.TABLE_NAME)
                                .set(Meta.COMPANY_NAME, name)
                                .set(Meta.SOURCE, SOURCE_HOT)
                                .set(Meta.SCORE, score)
                                .set(Meta.UPDATE_TIME, now)
                                .execute();
                    } catch (DataAccessException e) {
                        // 并发插入撞唯一索引时回退为更新分值
                        log.debug("公司名称并发写入冲突，回退更新：{}", e.getMessage());
                        ctx.update(Meta.TABLE_NAME)
                                .set(Meta.SCORE, score)
                                .set(Meta.UPDATE_TIME, now)
                                .where(Meta.COMPANY_NAME.eq(name))
                                .execute();
                    }
                }
            }
        });
    }

    /**
     * 用户录入公司名称不存在时插入 USER 来源记录。
     *
     * @param name 归一化后的公司名称
     * @param now  当前 UTC 时间
     * @return 插入成功返回 true，已存在或并发冲突返回 false
     */
    public boolean insertUserIfAbsent(String name, LocalDateTime now) {
        // 已存在时幂等返回
        if (exists(name)) {
            return false;
        }
        try {
            // 插入用户来源记录，分数为 0 排在热搜之后
            dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.COMPANY_NAME, name)
                    .set(Meta.SOURCE, SOURCE_USER)
                    .set(Meta.SCORE, 0)
                    .set(Meta.UPDATE_TIME, now)
                    .execute();
            // 插入成功
            return true;
        } catch (DataAccessException e) {
            // 并发写入撞唯一索引时视为已存在，避免重复报错
            if (exists(name)) {
                return false;
            }
            // 其他数据库异常继续抛出
            throw e;
        }
    }
}
