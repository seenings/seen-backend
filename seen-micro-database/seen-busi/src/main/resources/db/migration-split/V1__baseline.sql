-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。

-- @author 池老师

-- 业务
create table if not exists busi
(
    busi_id    bigint auto_increment comment '业务ID'
        primary key,
    busi_type_id int not null comment '业务类型ID',
    busi_time  datetime not null comment '业务时间'
)
    comment '业务';

create table if not exists busi_register
(
    id            bigint auto_increment comment '自增ID'
        primary key,
    user_id       bigint                                not null comment '用户ID',
    register_time datetime default CURRENT_TIMESTAMP                                not null comment '注册时间',
    busi_id      int                                not null comment '业务ID',
    create_time   datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户注册信息';
