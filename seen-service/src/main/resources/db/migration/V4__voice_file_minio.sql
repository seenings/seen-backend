-- 语音文件改由 MinIO 对象存储管理：参考照片模式通过 file 表保存存储类型/对象路径/文件名
-- voice 表新增 file_id 关联 file 表；path 字段继续保存对象路径（历史记录为本地相对路径）
-- 本文件由 Flyway 管理，禁止修改已发布的版本脚本；后续表结构变更请新增更高版本号的迁移脚本
-- @author 池老师
alter table `voice`
    add column `file_id` int null comment '文件ID（对应 file.id）';
