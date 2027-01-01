-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。

-- @author 池老师

create table if not exists chat_history
(
    id              int auto_increment comment 'ID'
        primary key,
    from_user_id    bigint                                  not null comment '发送者-聊天用户',
    to_user_id      bigint                                  not null comment '接收者-聊天用户',
    content_type_id int                                  not null comment '内容类型：1文本，2图片，3语音，4视频',
    content_id      int                                  not null comment '聊天内容ID，根据content_type_id决定是何种内容',
    sent            tinyint(1) default 1                 not null comment '已发送，默认是发送true',
    send_time       datetime   default CURRENT_TIMESTAMP not null comment '发送时间',
    update_time     datetime   default CURRENT_TIMESTAMP not null comment '更新时间'
);

create table if not exists chat_user
(
    id             int auto_increment comment '自增ID'
        primary key,
    user_id        bigint                                not null comment '本方用户',
    friend_user_id bigint                                not null comment '朋友方用户',
    update_time    datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '可以聊天的用户列表';

create table if not exists user_apply
(
    id              int auto_increment comment '自增ID，申请单ID'
        primary key,
    user_id         bigint                                not null comment '用户ID',
    text_id         int                                not null comment '申请消息，对应text表',
    applied_user_id bigint                                not null comment '被申请方用户ID',
    apply_time      datetime default CURRENT_TIMESTAMP not null comment '申请时间',
    create_time     datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户申请';

create table if not exists user_apply_agree
(
    id          int auto_increment comment '自增ID'
        primary key,
    apply_id    int                                not null comment '申请单ID',
    agree_time  datetime default CURRENT_TIMESTAMP not null comment '同意时间',
    create_time datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户申请同意';

create table if not exists user_apply_look
(
    id          int auto_increment comment '自增ID'
        primary key,
    apply_id    int                                not null comment '申请单ID',
    look_time   datetime default CURRENT_TIMESTAMP not null comment '查看时间',
    create_time datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户申请查看过';

create table if not exists user_apply_refuse
(
    id          int auto_increment comment '自增ID'
        primary key,
    apply_id    int                                not null comment '申请单ID',
    text_id     int                                not null comment '拒绝消息，对应text表',
    create_time datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户申请拒绝';

create table if not exists user_apply_trade
(
    id              int auto_increment comment '自增ID，申请单ID'
        primary key,
    apply_id    int                                not null comment '申请单ID',
    trade_id    int                                not null comment '交易ID',
    create_time     datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户申请与交易';
