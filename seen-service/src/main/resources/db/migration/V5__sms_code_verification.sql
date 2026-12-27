-- 短信验证码登录增强：支持过期时间、已使用状态与校验失败次数
-- 默认配置下短信验证码功能关闭（直接手机号登录），开启阿里云短信后按以下字段做有效期与防重放校验
-- 本文件由 Flyway 管理，禁止修改已发布的版本脚本；后续表结构变更请新增更高版本号的迁移脚本
-- @author 池老师
alter table `sms_code`
    add column `expire_time` datetime not null default CURRENT_TIMESTAMP comment '验证码过期时间（UTC）';

alter table `sms_code`
    add column `used` tinyint not null default 0 comment '是否已使用：0=未使用，1=已使用';

alter table `sms_code`
    add column `attempts` int not null default 0 comment '校验失败次数，达到上限后作废';

create index `idx_sms_code_phone_update_time` on `sms_code` (`phone`, `update_time`);
