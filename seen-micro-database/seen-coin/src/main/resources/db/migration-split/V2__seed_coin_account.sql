-- 虚拟币系统账户种子数据（来源 sql/data，分库后归 seen_coin 库）；INSERT IGNORE 保证迁移库幂等。

-- @author 池老师

-- 来源文件：account.sql
INSERT IGNORE INTO coin_account (id, account_type,  create_time)
values (1,1,CURRENT_TIMESTAMP);
INSERT IGNORE INTO coin_account (id, account_type,  create_time)
values (2,2,CURRENT_TIMESTAMP);
INSERT IGNORE INTO coin_account (id, account_type,  create_time)
values (3,3,CURRENT_TIMESTAMP);
INSERT IGNORE INTO coin_account (id, account_type,  create_time)
values (4,4,CURRENT_TIMESTAMP);

INSERT IGNORE INTO coin_account (id, account_type,  create_time)
values (301,301,CURRENT_TIMESTAMP);
INSERT IGNORE INTO coin_account (id, account_type,  create_time)
values (302,302,CURRENT_TIMESTAMP);
INSERT IGNORE INTO coin_account (id, account_type,  create_time)
values (303,303,CURRENT_TIMESTAMP);
INSERT IGNORE INTO coin_account (id, account_type,  create_time)
values (304,304,CURRENT_TIMESTAMP);


INSERT IGNORE INTO coin_sys_account_balance (id, account_id, coin_amount, change_time, update_time, create_time)
values (1,1,0,now(),now(),now());

INSERT IGNORE INTO coin_sys_account_balance (id, account_id, coin_amount, change_time, update_time, create_time)
values (2,2,0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP);

INSERT IGNORE INTO coin_sys_account_balance (id, account_id, coin_amount, change_time, update_time, create_time)
values (3,3,0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP);

INSERT IGNORE INTO coin_sys_account_balance (id, account_id, coin_amount, change_time, update_time, create_time)
values (4,4,0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP);
