-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。

-- @author 池老师

create table user
(
    id          bigint auto_increment comment '自增ID'
        primary key,
    phone       varchar(20)                        not null comment '手机号码',
    update_time datetime default CURRENT_TIMESTAMP not null,
    update_user int      default 8888              not null,
    constraint user_phone_uindex
        unique (phone)
)
    comment '用户主表';

ALTER TABLE `user` AUTO_INCREMENT=10000000;

ALTER TABLE `user` MODIFY COLUMN `phone` varchar(20) NULL COMMENT '手机号码（邮箱注册用户可为空）';

ALTER TABLE `user` ADD COLUMN `email` varchar(128) NULL COMMENT '邮箱（邮箱验证码注册/登录账号）';

ALTER TABLE `user` ADD COLUMN `time_zone` varchar(64) NULL COMMENT '用户时区（IANA 时区名）';

ALTER TABLE `user` ADD UNIQUE INDEX `user_email_uindex` (`email`);

create table if not exists user_info
(
    id               int auto_increment comment '自增ID'
        primary key,
    user_id          bigint                                not null comment '用户ID',
    name             varchar(30)                        not null comment '用户姓名',
    sex              tinyint                            not null comment '1男2女',
    profile_photo_id int                                not null comment '头像照片id',
    create_time      datetime default CURRENT_TIMESTAMP null comment '创建时间',
    update_time      datetime default CURRENT_TIMESTAMP not null,
    update_user      int      default 8888              not null,
    constraint user_info_user_id_uindex
        unique (user_id)
)
    comment '用户信息';

create table if not exists user_alias_name
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    alias_name  varchar(40)                        not null comment '用户呢称',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户呢称';

create table if not exists user_auth
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    auth_status int                                not null comment '用户认证状态',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户认证';

create table if not exists user_birth_place
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    province_id int                                not null comment '省ID',
    city_id     int                                not null comment '市ID',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '出生地';

create table if not exists user_birthday
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    year        int                                not null comment '出生年份',
    month       int                                null comment '出生月份',
    day         int                                null comment '出生日（所在月）',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户出生年月日';

create table if not exists user_current_residence
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    province_id int                                not null comment '省ID',
    city_id     int                                not null comment '市ID',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '现居地';

create table if not exists user_income
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    annual_income         tinyint                 not null comment '年度收入
    YEAR_MIN_TO_5_W(0, "小于5W"),
    YEAR_5_TO_15_W(1, "5-15W"),
    YEAR_15_TO_30_W(2, "15-30W"),
    YEAR_30_TO_50_W(3, "30-50W"),
    YEAR_50_TO_100_W(4, "50-100W"),
    YEAR_100_TO_500_W(5, "100-500W"),
    YEAR_500_TO_MAX_W(6, "大于500W"),',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '年度收入';

create table if not exists user_main_photo
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    photo_id    int                                not null comment '用户照片ID',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户头像主照片';

create table if not exists user_marital
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    marital_status         tinyint                 not null comment '婚姻状况，    ''0已婚'',
    ''1未婚'',
    ''2离异无孩'',
    ''3离异带孩'',
    ''4离异不带孩'',
    ''5丧偶'',',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '婚姻状况';

create table if not exists user_sex
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    sex         tinyint                            not null comment '性别1（男），2（女）',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户性别';

create table if not exists user_stature
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    stature_cm  int                                not null comment '身高（厘米）',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户身高';

create table if not exists user_weight
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    weight_kg   int                                not null comment '体重（千克）',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户的体重';

create table if not exists user_work_company
(
    id           int auto_increment comment '自增ID'
        primary key,
    user_id      bigint                                not null comment '用户ID',
    company_name varchar(100)                       not null comment '公司名',
    update_time  datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户的工作公司';

create table if not exists user_work_position
(
    id          int auto_increment comment '自增ID'
        primary key,
    user_id     bigint                                not null comment '用户ID',
    position    int                                not null comment '职位',
    update_time datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '用户的工作职位';

create table if not exists work_position
(
    id            int auto_increment comment '自增ID'
        primary key,
    position_name varchar(20)                        not null comment '职位名',
    update_time   datetime default CURRENT_TIMESTAMP not null comment '更新时间'
)
    comment '工作职位';

create table if not exists focus_user
(
    id              int auto_increment comment '自增ID'
        primary key,
    focused_user_id bigint                                not null comment '被关注者',
    focus_user_id   bigint                                not null comment '关注者',
    deleted     tinyint  default 0                 not null comment '是否删除0未删除',
    update_time     datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    constraint focus_user_focused_user_id_focus_user_id_uindex
        unique (focused_user_id, focus_user_id)
)
    comment '关注用户';

create table if not exists thumb_user
(
    id              int auto_increment comment '自增ID'
        primary key,
    thumbed_user_id bigint                                not null comment '被赞者',
    thumb_user_id   bigint                                not null comment '点赞者',
    deleted     tinyint  default 0                 not null comment '是否删除0未删除',
    update_time     datetime default CURRENT_TIMESTAMP not null comment '更新时间',
    constraint thumb_user_thumb_user_id_thumbed_user_id_uindex
        unique (thumbed_user_id, thumb_user_id)
)
    comment '点赞用户';
