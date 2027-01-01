-- 用户出生地/现居住地扩展行政区划代码列：保留旧 province_id/city_id 兼容历史数据与新展示链路，
-- 新增 code 列由新版编辑页写入，读取时 code 优先、旧 ID 兜底。
--
-- @author 池老师

alter table user_birth_place
    add column province_code varchar(6) null comment '出生地省级6位代码',
    add column city_code varchar(6) null comment '出生地地/县级6位代码',
    add column township_code varchar(9) null comment '出生地乡级9位代码（可选）';

alter table user_current_residence
    add column province_code varchar(6) null comment '现居住地省级6位代码',
    add column city_code varchar(6) null comment '现居住地地/县级6位代码',
    add column township_code varchar(9) null comment '现居住地乡级9位代码（可选）';
