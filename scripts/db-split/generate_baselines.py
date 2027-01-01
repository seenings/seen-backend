#!/usr/bin/env python3
# 从唯一旧库定义生成各微服务的分库 Flyway V1 基线；不修改任何已发布迁移文件。
# @author 池老师
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = json.loads((Path(__file__).resolve().parent / "ownership.json").read_text(encoding="utf-8"))
SOURCE = (ROOT / "seen-service/src/main/resources/sql/schema/init.sql").read_text(encoding="utf-8")

# 旧 init.sql 没有过程体，按分号切分即可保留完整 CREATE TABLE 语句。
BLOCKS = [block.strip() for block in SOURCE.split(";") if re.search(r"create\s+table", block, re.I)]
TABLES = {}
for block in BLOCKS:
    match = re.search(r"create\s+table\s+(?:if\s+not\s+exists\s+)?(?:seen\.)?`?([a-z_][a-z0-9_]*)`?", block, re.I)
    if match:
        # 清除旧库前缀，新库依靠数据源默认 schema，不再硬编码 seen。
        clean = re.sub(r"\bseen\.", "", block)
        TABLES[match.group(1).lower()] = clean + ";"

# 已发布的跨表 alter 在分库后必须归属表所在服务，基线直接包含最终结构。
FINAL_ALTERS = {
    "user": ["ALTER TABLE `user` AUTO_INCREMENT=10000000;",
             "ALTER TABLE `user` MODIFY COLUMN `phone` varchar(20) NULL COMMENT '手机号码（邮箱注册用户可为空）';",
             "ALTER TABLE `user` ADD COLUMN `email` varchar(128) NULL COMMENT '邮箱（邮箱验证码注册/登录账号）';",
             "ALTER TABLE `user` ADD COLUMN `time_zone` varchar(64) NULL COMMENT '用户时区（IANA 时区名）';",
             "ALTER TABLE `user` ADD UNIQUE INDEX `user_email_uindex` (`email`);"],
    "coin_account": ["ALTER TABLE `coin_account` AUTO_INCREMENT=100000;"],
    "voice": ["ALTER TABLE `voice` ADD COLUMN `file_id` int NULL COMMENT '文件ID（对应 file.id）';"],
    "sms_code": ["ALTER TABLE `sms_code` ADD COLUMN `expire_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '验证码过期时间（UTC）';",
                 "ALTER TABLE `sms_code` ADD COLUMN `used` tinyint NOT NULL DEFAULT 0 COMMENT '是否已使用';",
                 "ALTER TABLE `sms_code` ADD COLUMN `attempts` int NOT NULL DEFAULT 0 COMMENT '校验失败次数';",
                 "ALTER TABLE `sms_code` ADD INDEX `idx_sms_code_phone_update_time` (`phone`,`update_time`);"]
}

# 从旧迁移中提取只属于 seen-service 的完整语句，保持已发布文件不变。
service_parts = []
for name in ("V1__create_user_agreement_consent.sql", "V6__email_code_and_user_email.sql", "V7__company_name_dictionary.sql"):
    content = (ROOT / "seen-service/src/main/resources/db/migration" / name).read_text(encoding="utf-8")
    statements = [part.strip() + ";" for part in content.split(";") if re.search(r"create\s+table|create\s+(unique\s+)?index|alter\s+table\s+`user`", part, re.I)]
    # V6 中 user 的邮箱列已归入 seen-user，仅保留 email_code 建表。
    statements = [part for part in statements if not re.search(r"alter\s+table\s+`user`", part, re.I)]
    service_parts.extend(statements)

for service, spec in MANIFEST["services"].items():
    module = "seen-service" if service == "seen-service" else "seen-micro-database/" + service
    folder = ROOT / module / "src/main/resources/db/migration-split"
    folder.mkdir(parents=True, exist_ok=True)
    parts = ["-- 分库专用 V1 基线；导入历史数据的新库应由 Flyway baseline=1，空库才执行本脚本。", "-- @author 池老师"]
    if service == "seen-service":
        parts.extend([TABLES["sms_code"], *FINAL_ALTERS["sms_code"], *service_parts])
    else:
        for table in spec["tables"]:
            if table not in TABLES:
                raise SystemExit("旧 init.sql 缺少表：" + table)
            parts.append(TABLES[table])
            parts.extend(FINAL_ALTERS.get(table, []))
    (folder / "V1__baseline.sql").write_text("\n\n".join(parts) + "\n", encoding="utf-8")
    print(module, len(spec["tables"]))
