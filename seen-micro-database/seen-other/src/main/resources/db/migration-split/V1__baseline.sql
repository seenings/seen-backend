-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。

-- @author 池老师

create table if not exists city
(
    id            int auto_increment comment '自增ID'
        primary key,
    code          varchar(6)                         not null comment '城市代码',
    name          varchar(20)                        not null comment '城市名',
    province_code varchar(6)                         not null comment '省份代码',
    update_time   datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    update_user   int      default 8888              not null comment '更新用户',
    constraint city_code_uindex
        unique (code)
)
    comment '城市';

create table if not exists province
(
    id          int auto_increment comment '自增ID'
        primary key,
    code        varchar(6)                         not null comment '省份代码',
    name        varchar(10)                        not null comment '省份名称',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    update_user int      default 8888              not null comment '更新用户',
    constraint province_code_uindex
        unique (code),
    constraint province_name_uindex
        unique (name)
)
    comment '省份';
