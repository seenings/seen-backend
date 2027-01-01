-- 职业种子数据（来源 sql/data，分库后归 seen_user 库）；INSERT IGNORE 保证迁移库幂等。

-- @author 池老师

-- 来源文件：work_position.sql
INSERT IGNORE INTO work_position (id, position_name, update_time) values (1, '程序员', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (2, '教师', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (3, '医生', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (4, '律师', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (5, '护士', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (6, '工程师', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (7, '市场', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (8, '销售', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (9, '财务', '2023-01-22 03:42:57');
INSERT IGNORE INTO work_position (id, position_name, update_time) values (10, '演员', '2023-01-22 03:42:57');
