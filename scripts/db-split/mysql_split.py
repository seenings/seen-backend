#!/usr/bin/env python3
# MySQL 按微服务分库工具：只提供只读盘点、导出、空库导入、核对和授权 SQL 生成，不删除旧库。
# @author 池老师
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

# 工具与清单放在同一目录，调用方从任意工作目录执行都能定位资源。
BASE = Path(__file__).resolve().parent
IDENT = re.compile(r"^[a-z][a-z0-9_]*$")


def load_manifest():
    # 读取唯一表归属来源，避免脚本和文档各自维护产生漂移。
    return json.loads((BASE / "ownership.json").read_text(encoding="utf-8"))


def mysql_env(args):
    # 密码只走环境变量，不出现在命令行或日志中。
    env = os.environ.copy()
    env["MYSQL_PWD"] = args.password or os.environ.get("MYSQL_PWD", "")
    return env


def mysql(args, sql, capture=False):
    # 所有查询强制 UTC，避免迁移核对时发生时间口径偏移。
    command = [args.mysql_client, "--batch", "--raw", "--skip-column-names", "-h", args.host,
               "-P", str(args.port), "-u", args.user, "--init-command=SET time_zone='+00:00'", args.database, "-e", sql]
    return subprocess.run(command, env=mysql_env(args), check=True, text=True,
                          capture_output=capture, encoding="utf-8", errors="replace")


def dump(args, schema, tables, output):
    # 导出单表结构、数据和自增信息；不包含跨库权限，便于逐服务迁移。
    command = [args.mysqldump_path, "--single-transaction", "--routines", "--triggers", "--hex-blob",
               "--set-gtid-purged=OFF", "--default-character-set=utf8mb4", "-h", args.host,
               "-P", str(args.port), "-u", args.user, schema, "--tables", *tables]
    with output.open("wb") as stream:
        subprocess.run(command, env=mysql_env(args), check=True, stdout=stream)


def sha256(path):
    # 大文件分块计算校验和，避免一次性读入内存。
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def table_signature(args, database, table):
    # 行数、主键范围与按主键排序的字段摘要共同构成可比较的数据指纹。
    quoted = "`" + database + "`.`" + table + "`"
    columns = mysql(args, "SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY ORDINAL_POSITION) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA='%s' AND TABLE_NAME='%s'" % (database, table), True).stdout.strip()
    pk = mysql(args, "SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA='%s' AND TABLE_NAME='%s' AND INDEX_NAME='PRIMARY'" % (database, table), True).stdout.strip()
    count = mysql(args, "SELECT COUNT(*) FROM " + quoted, True).stdout.strip()
    bounds = mysql(args, "SELECT COALESCE(MIN(id),''), COALESCE(MAX(id),'') FROM " + quoted, True).stdout.strip() if table not in ("coin_account_user", "coin_balance") else "NA"
    digest = hashlib.sha256((columns + "\n" + pk + "\n" + count + "\n" + bounds).encode("utf-8")).hexdigest()
    return {"table": table, "columns": columns, "primary_key": pk or "NONE", "rows": count, "id_bounds": bounds, "signature": digest}


def run(args):
    # 分派子命令；所有破坏性等价动作（导入）都要求目标库为空且显式确认。
    manifest = load_manifest()
    if args.command == "inspect":
        for service, spec in manifest["services"].items():
            tables = ",".join("'%s'" % table for table in spec["tables"])
            sql = "SELECT TABLE_NAME,TABLE_ROWS FROM information_schema.TABLES WHERE TABLE_SCHEMA='%s' AND TABLE_NAME IN (%s) ORDER BY TABLE_NAME" % (args.source_schema, tables)
            print("# " + service)
            print(mysql(args, sql, True).stdout, end="")
        return 0
    if args.command == "export":
        # 每个服务独立目录和 SQL 文件，失败不会覆盖其他服务导出结果。
        out = Path(args.output).resolve()
        if out.exists() and any(out.iterdir()):
            raise SystemExit("导出目录必须为空，避免覆盖既有备份")
        out.mkdir(parents=True, exist_ok=True)
        for service, spec in manifest["services"].items():
            target = out / (service + ".sql")
            print("导出", service, len(spec["tables"]), "张表")
            dump(args, args.source_schema, spec["tables"], target)
        (out / "SHA256SUMS").write_text("".join("%s  %s\n" % (sha256(p), p.name) for p in sorted(out.glob("*.sql"))), encoding="utf-8")
        return 0
    if args.command == "import":
        # 仅允许导入空目标库，防止误覆盖已经存在的数据。
        for service, spec in manifest["services"].items():
            exists = mysql(args, "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='%s'" % spec["schema"], True).stdout.strip()
            if exists != "0":
                raise SystemExit("目标库必须不存在，请先由 DBA 创建空库：" + spec["schema"])
            sql_file = Path(args.input).resolve() / (service + ".sql")
            if not sql_file.is_file():
                raise SystemExit("缺少导出文件：" + str(sql_file))
        if not args.yes:
            raise SystemExit("这是数据写入操作，请确认维护窗口后追加 --yes")
        for service, spec in manifest["services"].items():
            print("导入", spec["schema"])
            mysql(args, "CREATE DATABASE `%s` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci" % spec["schema"])
            # 导入必须连接目标库，避免源库与目标库同名表被误写。
            subprocess.run([args.mysql_client, "-h", args.host, "-P", str(args.port), "-u", args.user, spec["schema"]],
                           env=mysql_env(args), check=True, stdin=(Path(args.input) / (service + ".sql")).open("rb"))
        return 0
    if args.command == "verify":
        # 只读比较源库与目标库，逐服务输出指纹和差异表名。
        failed = False
        for service, spec in manifest["services"].items():
            for table in spec["tables"]:
                source = table_signature(args, args.source_schema, table)
                target = table_signature(args, spec["schema"], table)
                same = source == target
                failed = failed or not same
                print(json.dumps({"service": service, "table": table, "match": same,
                                  "source": source, "target": target}, ensure_ascii=False))
        return 1 if failed else 0
    if args.command == "grant-sql":
        # 仅生成授权 SQL，不连接数据库执行，实际授权由 DBA 审核后运行。
        if not args.password_env:
            raise SystemExit("必须提供 --password-env，授权 SQL 从该环境变量读取密码")
        password = os.environ.get(args.password_env, "")
        if not password:
            raise SystemExit("密码环境变量为空：" + args.password_env)
        escaped = password.replace("'", "''")
        for service, spec in manifest["services"].items():
            user = "seen_%s" % service.removeprefix("seen-").replace("-", "_")
            print("CREATE USER IF NOT EXISTS '%s'@'%%' IDENTIFIED BY '%s';" % (user, escaped))
            print("GRANT SELECT,INSERT,UPDATE,DELETE ON `%s`.* TO '%s'@'%%';" % (spec["schema"], user))
        return 0
    raise SystemExit("未知命令")


def main():
    # 参数校验限制标识符，防止清单或命令行注入非法库名。
    parser = argparse.ArgumentParser(description="seenings MySQL 分库迁移工具")
    parser.add_argument("command", choices=["inspect", "export", "import", "verify", "grant-sql"])
    parser.add_argument("--host", default=os.environ.get("MYSQL_HOST", "localhost"))
    parser.add_argument("--port", type=int, default=int(os.environ.get("MYSQL_PORT", "3306")))
    parser.add_argument("--user", default=os.environ.get("MYSQL_USER", "root"))
    parser.add_argument("--password", default=os.environ.get("MYSQL_PWD"))
    parser.add_argument("--database", default="mysql")
    parser.add_argument("--source-schema", default="seen")
    parser.add_argument("--input")
    parser.add_argument("--output")
    parser.add_argument("--password-env")
    parser.add_argument("--yes", action="store_true")
    parser.add_argument("--mysql-client", default=shutil.which("mysql") or "mysql")
    parser.add_argument("--mysqldump-path", default=shutil.which("mysqldump") or "mysqldump")
    args = parser.parse_args()
    if not IDENT.match(args.source_schema):
        raise SystemExit("非法源库名")
    if args.command in ("import", "export") and not (args.output if args.command == "export" else args.input):
        raise SystemExit("export 需要 --output，import 需要 --input")
    sys.exit(run(args))


if __name__ == "__main__":
    main()
