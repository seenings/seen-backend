-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。

-- @author 池老师

-- 文件
create table if not exists file
(
    id           int auto_increment comment '文件ID'
        primary key,
    storage_type int           not null comment '文件存储类型',
    path         varchar(2000) not null comment '路径',
    name         varchar(2000) not null comment '文件名称'
)
    comment '文件';

create table if not exists file_content
(
    id           int auto_increment comment '自增ID'
        primary key,
    file_name    varchar(100) not null comment '文件名',
    file_content longblob     not null comment '文件内容',
    create_time  datetime(3)  not null comment '创建时间'
)
    comment '文件内容';

-- 照片
create table if not exists photo
(
    id      int auto_increment comment '照片ID'
        primary key,
    file_id int null comment '文件ID'
)
    comment '照片';

create table if not exists voice
(
    id          int auto_increment comment '自增ID'
        primary key,
    path        varchar(400)                       not null comment '语音',
    deleted     tinyint  default 0                 not null comment '是否删除0未删除',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    update_user int      default 8888              not null comment '更新用户',
    constraint voice_path_uindex
        unique (path)
)
    comment '语音';

ALTER TABLE `voice` ADD COLUMN `file_id` int NULL COMMENT '文件ID（对应 file.id）';
