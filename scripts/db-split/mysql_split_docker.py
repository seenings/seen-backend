#!/usr/bin/env python3
# MySQL 分库迁移 docker 后端驱动：本机无 mysql/mysqldump 客户端时，
# 通过 docker exec 在 MySQL 容器内执行导出/导入/核对，清单与 mysql_split.py 完全一致。
# 只提供只读盘点、导出、空库导入、核对，不删除旧库。
# @author 池老师
import argparse
import hashlib
import json
import os
import subprocess
import sys
from pathlib import Path

# 清单与 mysql_split.py 共用，保证表归属口径唯一。
BASE = Path(__file__).resolve().parent


def load_manifest():
    # 读取唯一表归属来源，避免脚本和文档各自维护产生漂移。
    return json.loads((BASE / "ownership.json").read_text(encoding="utf-8"))


def container_exec(args, command, stdin=None, stdout=None):
    # 在 MySQL 容器内执行命令；密码只经环境变量进入容器，不进命令行。
    return subprocess.run(
        ["docker", "exec", "-i", "-e", "MYSQL_PWD=%s" % args.password, args.container, *command],
        check=True, stdin=stdin, stdout=stdout)


def mysql_sql(args, sql, database=None, capture=True):
    # 执行一条 SQL 并按需返回标准输出，强制 UTC 避免核对时时间口径偏移。
    command = ["mysql", "--batch", "--raw", "--skip-column-names", "--init-command=SET time_zone='+00:00'",
               "-u", args.user]
    if database:
        command.append(database)
    command += ["-e", sql]
    if capture:
        result = container_exec(args, command, stdout=subprocess.PIPE)
        return result.stdout.decode("utf-8", errors="replace")
    container_exec(args, command)


def dump_tables(args, schema, tables, output):
    # 导出单表结构、数据和自增信息，不含跨库权限，便于逐服务迁移。
    command = ["mysqldump", "--single-transaction", "--routines", "--triggers", "--hex-blob",
               "--set-gtid-purged=OFF", "--default-character-set=utf8mb4", "-u", args.user, schema, "--tables", *tables]
    with output.open("wb") as stream:
        container_exec(args, command, stdout=stream)


def sha256(path):
    # 大文件分块计算校验和，避免一次性读入内存。
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def table_signature(args, database, table):
    # 行数、主键范围与字段摘要构成可比较的数据指纹。
    quoted = "`%s`.`%s`" % (database, table)
    columns = mysql_sql(args, "SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY ORDINAL_POSITION) FROM information_schema.COLUMNS "
                              "WHERE TABLE_SCHEMA='%s' AND TABLE_NAME='%s'" % (database, table)).strip()
    pk = mysql_sql(args, "SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX) FROM information_schema.STATISTICS "
                         "WHERE TABLE_SCHEMA='%s' AND TABLE_NAME='%s' AND INDEX_NAME='PRIMARY'" % (database, table)).strip()
    count = mysql_sql(args, "SELECT COUNT(*) FROM " + quoted).strip()
    # 主键为单列 id 时才比较 id 范围；无主键或复合主键一律记 NA，避免误报差异。
    bounds = "NA" if pk != "id" else mysql_sql(
        args, "SELECT CONCAT(COALESCE(MIN(id),''), ',', COALESCE(MAX(id),'')) FROM " + quoted).strip()
    digest = hashlib.sha256((columns + "\n" + pk + "\n" + count + "\n" + bounds).encode("utf-8")).hexdigest()
    return {"table": table, "columns": columns, "primary_key": pk or "NONE", "rows": count, "id_bounds": bounds,
            "signature": digest}


def run(args):
    # 分派子命令；导入目标库必须不存在且显式 --yes 确认。
    manifest = load_manifest()
    if args.command == "inspect":
        for service, spec in manifest["services"].items():
            tables = ",".join("'%s'" % table for table in spec["tables"])
            sql = ("SELECT TABLE_NAME,TABLE_ROWS FROM information_schema.TABLES WHERE TABLE_SCHEMA='%s' "
                   "AND TABLE_NAME IN (%s) ORDER BY TABLE_NAME" % (args.source_schema, tables))
            print("# " + service)
            print(mysql_sql(args, sql), end="")
        return 0
    if args.command == "export":
        # 每个服务独立目录和 SQL 文件，失败不会覆盖既有导出结果。
        out = Path(args.output).resolve()
        if out.exists() and any(out.iterdir()):
            raise SystemExit("导出目录必须为空，避免覆盖既有备份")
        out.mkdir(parents=True, exist_ok=True)
        for service, spec in manifest["services"].items():
            target = out / (service + ".sql")
            print("导出", service, len(spec["tables"]), "张表")
            dump_tables(args, args.source_schema, spec["tables"], target)
        (out / "SHA256SUMS").write_text("".join("%s  %s\n" % (sha256(p), p.name) for p in sorted(out.glob("*.sql"))),
                                        encoding="utf-8")
        return 0
    if args.command == "import":
        # 仅允许导入不存在的目标库，防止误覆盖；数据写入必须显式 --yes。
        for service, spec in manifest["services"].items():
            exists = mysql_sql(args, "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='%s'"
                               % spec["schema"]).strip()
            if exists != "0":
                raise SystemExit("目标库必须不存在，请先确认并删除残留库：" + spec["schema"])
            if not (Path(args.input).resolve() / (service + ".sql")).is_file():
                raise SystemExit("缺少导出文件：" + service)
        if not args.yes:
            raise SystemExit("这是数据写入操作，确认维护窗口后追加 --yes")
        for service, spec in manifest["services"].items():
            print("导入", spec["schema"])
            mysql_sql(args, "CREATE DATABASE `%s` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci" % spec["schema"])
            # 导入必须连接目标库，避免源库与目标库同名表被误写。
            sql_file = Path(args.input).resolve() / (service + ".sql")
            with sql_file.open("rb") as stream:
                container_exec(args, ["mysql", "-u", args.user, spec["schema"]], stdin=stream)
        return 0
    if args.command == "verify":
        # 只读比较源库与目标库，逐表输出指纹与差异；单表失败不中断整体核对。
        failed = False
        for service, spec in manifest["services"].items():
            for table in spec["tables"]:
                try:
                    source = table_signature(args, args.source_schema, table)
                    target = table_signature(args, spec["schema"], table)
                    same = source == target
                except subprocess.CalledProcessError as error:
                    # 任何一侧查询失败都按差异处理并记录原因，保证核对完整跑完。
                    failed = True
                    print(json.dumps({"service": service, "table": table, "match": False, "error": str(error)},
                                     ensure_ascii=False))
                    continue
                failed = failed or not same
                print(json.dumps({"service": service, "table": table, "match": same, "rows": source["rows"]},
                                 ensure_ascii=False))
        return 1 if failed else 0
    raise SystemExit("未知命令")


def main():
    # 参数解析；容器内统一连 127.0.0.1:3306，无需透传宿主机端口。
    parser = argparse.ArgumentParser(description="seenings MySQL 分库迁移 docker 驱动")
    parser.add_argument("command", choices=["inspect", "export", "import", "verify"])
    parser.add_argument("--container", default="seen-page-chixuehuidocker-mysql-1")
    parser.add_argument("--user", default="root")
    parser.add_argument("--password", default=os.environ.get("MYSQL_PWD", ""))
    parser.add_argument("--source-schema", default="seen")
    parser.add_argument("--input")
    parser.add_argument("--output")
    parser.add_argument("--yes", action="store_true")
    args = parser.parse_args()
    if args.command == "export" and not args.output:
        raise SystemExit("export 需要 --output")
    if args.command == "import" and not args.input:
        raise SystemExit("import 需要 --input")
    sys.exit(run(args))


if __name__ == "__main__":
    main()
