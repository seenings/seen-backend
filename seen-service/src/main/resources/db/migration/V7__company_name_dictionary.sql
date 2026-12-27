-- 公司名称词库：保存每周热搜企业（HOT）与用户主动录入且词库缺失的公司名称（USER）
-- 作为 Redis 缓存过期后的回源数据源，保证已录入公司名称不丢失
-- 本文件由 Flyway 管理，禁止修改已发布的版本脚本；后续表结构变更请新增更高版本号的迁移脚本
-- @author 池老师
create table if not exists `company_name`
(
    `id`           bigint auto_increment comment '自增ID' primary key,
    `company_name` varchar(100)                       not null comment '公司名称（去首尾空白归一化）',
    `source`       varchar(16)  default 'USER'        not null comment '来源：HOT=每周热搜榜，USER=用户输入',
    `score`        int          default 0             not null comment '热搜权重分数，越大越靠前',
    `update_time`  datetime     default CURRENT_TIMESTAMP not null comment '更新时间（UTC）'
)
    comment '公司名称词库（热搜榜与用户输入）';

-- 公司名称唯一，保证热搜与用户录入不重复入库
create unique index `uk_company_name_company_name` on `company_name` (`company_name`);

-- 按来源统计与清理热搜词
create index `idx_company_name_source` on `company_name` (`source`);

-- 按热度排序回填 Redis
create index `idx_company_name_score` on `company_name` (`score`);
