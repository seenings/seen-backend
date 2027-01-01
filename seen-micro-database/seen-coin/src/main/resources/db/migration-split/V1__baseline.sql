-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。

-- @author 池老师

create table if not exists coin_account
(
    id           bigint auto_increment comment '自增ID，账户ID'
        primary key,
    account_type int                                not null comment '账户类型',
    create_time  datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '币账户';

ALTER TABLE `coin_account` AUTO_INCREMENT=100000;

create table if not exists coin_account_balance
(
    id          int auto_increment comment '自增ID'
        primary key,
    account_id  bigint                                not null comment '账户ID',
    coin_amount int                                not null comment '账户余额',
    change_time datetime default CURRENT_TIMESTAMP not null comment '余额变动时间',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    create_time datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '币账户余额';

create table if not exists coin_account_user
(
    account_id  bigint                                not null comment '账户ID',
    user_id     bigint                                not null comment '用户ID',
    create_time datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户的账户';

-- 玫瑰币余额
create table if not exists coin_balance
(
    debit_or_credit_id         bigint not null comment '借方/贷方ID'
       primary key,
    balance           bigint not null comment '余额',
    transaction_time  datetime not null comment '成交时间'
)
    comment '玫瑰币余额';

-- 玫瑰币记账
create table if not exists coin_book
(
    trade_id         bigint auto_increment comment '交易ID'
        primary key,
    amount           bigint not null comment '数量',
    debit_id         bigint not null comment '借方',
    credit_id        bigint not null comment '贷方',
    transaction_time  datetime not null comment '成交时间'
)
    comment '玫瑰币记账';

create table if not exists coin_sys_account_balance
(
    id          int auto_increment comment '自增ID'
        primary key,
    account_id  bigint                                not null comment '账户ID',
    coin_amount int                                not null comment '账户余额',
    change_time datetime default CURRENT_TIMESTAMP not null comment '余额变动时间',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    create_time datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '系统币账户余额';

create table if not exists coin_trade
(
    id             int auto_increment comment '自增ID，币流水ID'
        primary key,
    in_account_id  bigint                                not null comment '进入账户ID，增加',
    out_account_id bigint                                not null comment '出去账户ID，减少',
    coin_amount    int                                not null comment '币个数',
    description    varchar(100)                       not null comment '交易描述，非结构化字段',
    trade_time     datetime default CURRENT_TIMESTAMP not null comment '交易时间',
    create_time    datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '币交易流水';

create table if not exists coin_transfer
(
    id              int auto_increment comment '自增ID，充值单ID'
        primary key,
    channel_type    int                                not null comment '渠道类型',
    channel_account varchar(100)                       not null comment '渠道账号',
    user_id         bigint                                not null comment '用户ID',
    money           int                                not null comment '充值金额',
    trade_time      datetime default CURRENT_TIMESTAMP not null comment '充值时间',
    trade_id        int                                null comment '交易ID',
    create_time     datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户充值';

-- 交易与业务关系
create table trade_and_busi
(
    trade_id    bigint not null comment '交易ID'
        primary key,
    busi_id     bigint not null comment '业务ID',
    trade_time  datetime not null comment '交易时间'
)
    comment '交易与业务关系';
