-- 邮箱验证码注册/登录：用户表新增邮箱列（唯一）并允许手机号为空，新增邮箱验证码表
-- 本文件由 Flyway 管理，禁止修改已发布的版本脚本；后续表结构变更请新增更高版本号的迁移脚本
-- @author 池老师
alter table `user`
    add column `email` varchar(128) null comment '邮箱（邮箱验证码注册/登录账号）';

-- 邮箱注册用户没有手机号，放开 phone 非空约束
alter table `user`
    modify column `phone` varchar(20) null comment '手机号码（邮箱注册用户可为空）';

-- 邮箱唯一：MySQL 唯一索引允许多个 NULL，不影响已有手机号用户
create unique index `user_email_uindex` on `user` (`email`);

-- 邮箱验证码表：结构与 sms_code 对齐，增加过期时间、已使用状态与失败次数
create table if not exists `email_code`
(
    `id`          int auto_increment comment '自增ID' primary key,
    `email`       varchar(128)                        not null comment '邮箱',
    `code_id`     int                                 not null comment '邮箱验证码id',
    `code`        int                                 not null comment '邮箱验证码',
    `expire_time` datetime                            not null comment '验证码过期时间（UTC）',
    `used`        tinyint  default 0                  not null comment '是否已使用：0=未使用，1=已使用',
    `attempts`    int      default 0                  not null comment '校验失败次数，达到上限后作废',
    `update_time` datetime default CURRENT_TIMESTAMP  not null comment '发送/更新时间',
    `update_user` int      default 8888               not null comment '更新用户',
    index `idx_email_code_email_update_time` (`email`, `update_time`)
)
    comment '邮箱验证码表';
