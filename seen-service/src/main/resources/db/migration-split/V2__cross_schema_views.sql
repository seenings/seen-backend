-- 跨库直读兼容视图：seen-service 仍直接读取 user_info / voice / file / tag_parent，
-- 分库后这些表分属 seen_user / seen_file / seen_article，通过视图保持代码零改动。
-- 单表视图可正常读写；后续应改为服务间接口调用后删除本视图。
--
-- @author 池老师

create or replace view user_info as select * from seen_user.user_info;
create or replace view voice as select * from seen_file.voice;
create or replace view file as select * from seen_file.file;
create or replace view tag_parent as select * from seen_article.tag_parent;
