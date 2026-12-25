-- 用户时区偏好（全球化能力）：保存 IANA 时区名（如 Asia/Shanghai），用于业务日界统计与按用户时区展示
-- 本文件由 Flyway 管理，禁止修改已发布的版本脚本；后续表结构变更请新增更高版本号的迁移脚本
-- @author 池老师
alter table `user`
    add column `time_zone` varchar(64) null comment '用户时区（IANA 时区名，如 Asia/Shanghai；NULL 表示跟随设备时区）';
