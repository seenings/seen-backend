#!/usr/bin/env python3
# 生成各微服务 migration-split 的种子数据迁移：来源 seen-service sql/data，
# 统一去掉 seen. 库前缀并改为 INSERT IGNORE，保证迁移库（已有数据）与空库都可重复执行。
# @author 池老师
import re
from pathlib import Path

# 后端仓库根目录（scripts/db-split 的上上级）
ROOT = Path(__file__).resolve().parent.parent.parent
DATA = ROOT / "seen-service/src/main/resources/sql/data"

# 种子文件 → （目标模块，迁移文件名）
MAPPING = {
    "province.sql": ("seen-micro-database/seen-other", "V2__seed_province_city.sql"),
    "city.sql": ("seen-micro-database/seen-other", "V2__seed_province_city.sql"),
    "work_position.sql": ("seen-micro-database/seen-user", "V3__seed_work_position.sql"),
    "account.sql": ("seen-micro-database/seen-coin", "V2__seed_coin_account.sql"),
    "tag.sql": ("seen-micro-database/seen-article", "V2__seed_tag.sql"),
    "tag_parent.sql": ("seen-micro-database/seen-article", "V2__seed_tag.sql"),
    "school.sql": ("seen-micro-database/seen-school", "V2__seed_school.sql"),
}

# 各迁移文件的说明头
HEADER = {
    "V2__seed_province_city.sql": "-- 省/市种子数据（来源 sql/data，分库后归 seen_other 库）",
    "V3__seed_work_position.sql": "-- 职业种子数据（来源 sql/data，分库后归 seen_user 库）",
    "V2__seed_coin_account.sql": "-- 虚拟币系统账户种子数据（来源 sql/data，分库后归 seen_coin 库）",
    "V2__seed_tag.sql": "-- 用户标签种子数据（来源 sql/data，分库后归 seen_article 库）",
    "V2__seed_school.sql": "-- 学校种子数据（来源 sql/data，分库后归 seen_school 库）",
}


def transform(sql_text):
    # 去掉 seen. 库前缀；insert 改为 INSERT IGNORE 保证幂等
    sql_text = re.sub(r"(?i)\bINSERT\s+INTO\s+seen\.", "INSERT INTO ", sql_text)
    sql_text = re.sub(r"(?i)\bINSERT\s+INTO\b", "INSERT IGNORE INTO", sql_text)
    return sql_text.strip() + "\n"


def main():
    # 按目标文件聚合内容并写入对应模块的 migration-split 目录
    grouped = {}
    for data_file, (module, migration) in MAPPING.items():
        content = transform((DATA / data_file).read_text(encoding="utf-8"))
        grouped.setdefault((module, migration), []).append("-- 来源文件：" + data_file + "\n" + content)
    for (module, migration), blocks in sorted(grouped.items()):
        target = ROOT / module / "src/main/resources/db/migration-split" / migration
        target.write_text(
            HEADER[migration] + "；INSERT IGNORE 保证迁移库幂等。\n\n-- @author 池老师\n\n" + "\n\n".join(blocks),
            encoding="utf-8")
        print("生成", target.relative_to(ROOT))


if __name__ == "__main__":
    main()
