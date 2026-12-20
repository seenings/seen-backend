-- 用户协议同意记录（时态表）：每次同意/变更都保留历史区间 [valid_from, valid_to)，valid_to 为 NULL 表示当前生效
-- 本文件由 Flyway 管理，禁止修改已发布的版本脚本；后续表结构变更请新增更高版本号的迁移脚本
-- @author 池老师
create table if not exists user_agreement_consent
(
    id                bigint auto_increment comment '自增ID'
        primary key,
    user_id           bigint                              not null comment '用户ID',
    agreement_code    varchar(64)                         not null comment '协议编码，如 chat-interpret-privacy',
    agreement_version varchar(32)                         not null comment '协议版本号，如 1.0',
    agreed            tinyint(1) default 1                not null comment '是否同意：1=同意，0=撤回/不同意',
    valid_from        datetime                            not null comment '生效时间（时态区间起点）',
    valid_to          datetime                            null comment '失效时间（时态区间终点，NULL 表示当前生效）',
    create_time       datetime  default CURRENT_TIMESTAMP not null comment '创建时间',
    update_time       datetime  default CURRENT_TIMESTAMP not null comment '更新时间',
    index idx_user_agreement_consent_user_code_valid (user_id, agreement_code, valid_to)
)
    comment '用户协议同意记录（时态存储，支持时间回溯）';
