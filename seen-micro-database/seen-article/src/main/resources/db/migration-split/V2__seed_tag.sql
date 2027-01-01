-- 用户标签种子数据（来源 sql/data，分库后归 seen_article 库）；INSERT IGNORE 保证迁移库幂等。

-- @author 池老师

-- 来源文件：tag.sql
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (1, 1, '外冷内热');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (2, 1, '斯文内敛');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (3, 1, '爽快');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (4, 1, '稳重忠厚');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (5, 2, '旅游');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (6, 2, '美食');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (7, 2, 'K歌');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (8, 2, '唱歌');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (9, 2, '跳舞');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (10, 2, '吉他');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (11, 2, '画画');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (12, 2, '小提琴');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (13, 3, '网球');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (14, 3, '游泳');
INSERT IGNORE INTO tag (id, parent_tag_id, tag_name) values (15, 3, '足球');


-- 来源文件：tag_parent.sql
INSERT IGNORE INTO tag_parent (id, tag_name) values (1, '性格');
INSERT IGNORE INTO tag_parent (id, tag_name) values (2, '爱好');
INSERT IGNORE INTO tag_parent (id, tag_name) values (3, '运动');
INSERT IGNORE INTO tag_parent (id, tag_name) values (4, '足迹');
INSERT IGNORE INTO tag_parent (id, tag_name) values (5, '小众');
