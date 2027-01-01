-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。

-- @author 池老师

create table if not exists text
(
    id          int auto_increment comment '自增ID'
        primary key,
    text        varchar(2000)                       not null comment '文本内容',
    deleted     tinyint  default 0                 not null comment '是否删除：0=不删除',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    update_user int      default 8888              not null comment '更新用户'
)
    comment '文本';

create table if not exists tag
(
    id            int auto_increment comment '自增ID'
        primary key,
    parent_tag_id int          not null comment '父级标签ID',
    tag_name      varchar(100) not null comment '标签名'
)
    comment '标签';

create table if not exists tag_need
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint not null comment '用户ID',
    need_tag_id int not null comment '用户需求的ID'
)
    comment '用户需求的标签类型';

create table if not exists tag_parent
(
    id       int auto_increment comment '自增ID'
        primary key,
    tag_name varchar(100) not null comment '标签名'
)
    comment '父级标签';

create table if not exists tag_user
(
    id      int auto_increment comment '自增ID'
        primary key,
    user_id bigint not null comment '用户ID',
    tag_id  int not null comment '用户的标签ID'
)
    comment '用户的标签';

create table if not exists user_introduce
(
    id             int auto_increment comment '自增ID'
        primary key,
    user_id        bigint                                not null comment '用户ID',
    introduce_type int                                not null comment '介绍类型，IntroduceTypeEnum',
    text_id        int                                not null comment '文本ID，对应text',
    update_time    datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    create_time    datetime default CURRENT_TIMESTAMP not null comment '创建时间'
)
    comment '用户介绍';

create table if not exists user_introduce_photo
(
    id             int auto_increment comment '自增ID'
        primary key,
    user_id        bigint                                not null comment '用户ID',
    introduce_type int                                not null comment '介绍类型，IntroduceTypeEnum',
    order_num      int                                not null comment '顺序',
    update_time    datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户介绍';

-- 照片
create table if not exists user_introduce_photo_to_photo
(
    user_introduce_photo_id int not null,
    photo_id                int not null,
    constraint user_introduce_photo_to_photo_pk
        primary key (user_introduce_photo_id)
)
comment '介绍的图片对应关系';
