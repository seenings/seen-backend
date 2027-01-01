-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。

-- @author 池老师

create table if not exists middle_user_recommend
(
    id                int auto_increment comment '自增ID'
        primary key,
    user_id           bigint                                not null comment '用户ID',
    date              varchar(8)                         not null comment '日期YYYYMMDD格式',
    recommend_user_id bigint                                not null comment '推荐的用户ID',
    update_time       datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户推荐列表';
