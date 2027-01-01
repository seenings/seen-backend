# @author 池老师
import importlib.util
import unittest
from pathlib import Path

# 直接加载脚本，避免工具目录没有 __init__.py 时无法导入。
SCRIPT = Path(__file__).resolve().parents[1] / "mysql_split.py"
SPEC = importlib.util.spec_from_file_location("mysql_split", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class OwnershipTest(unittest.TestCase):
    # 验证 59 张表全部分配且不重复，并覆盖四个已知跨库直读阻塞项。
    def test_shouldCoverEveryTableExactlyOnce(self):
        manifest = MODULE.load_manifest()
        tables = [table for spec in manifest["services"].values() for table in spec["tables"]]
        self.assertEqual(59, len(tables))
        self.assertEqual(len(tables), len(set(tables)))

    # 新库名必须与 issue 约定一致，不能出现旧 seen 大库。
    def test_shouldUseDedicatedSchemaNames(self):
        schemas = [spec["schema"] for spec in MODULE.load_manifest()["services"].values()]
        self.assertIn("seen_user", schemas)
        self.assertIn("seen_service", schemas)
        self.assertNotIn("seen", schemas)

    # 阻塞项必须来自实际代码扫描，避免工具误报可以安全切库。
    def test_shouldKeepCrossSchemaReadBlockers(self):
        blockers = MODULE.load_manifest()["blocking_cross_schema_reads"]
        self.assertEqual({"user_info", "voice", "file", "tag_parent"}, {item["table"] for item in blockers})

    # 每个服务基线只能包含自己的表，且不能再硬编码旧 seen 库。
    def test_shouldGenerateIsolatedBaselines(self):
        manifest = MODULE.load_manifest()
        for service, spec in manifest["services"].items():
            module = "seen-service" if service == "seen-service" else "seen-micro-database/" + service
            path = MODULE.BASE.parents[1] / module / "src/main/resources/db/migration-split/V1__baseline.sql"
            content = path.read_text(encoding="utf-8")
            self.assertNotRegex(content, r"\bseen\.")
            for table in spec["tables"]:
                self.assertRegex(content.lower(), r"create\s+table(?:\s+if\s+not\s+exists)?\s+`?" + table + r"`?\s")
            # 短信验证码索引只能出现一次，防止手工基线重复执行 alter。
            if service == "seen-service":
                self.assertEqual(1, content.count("idx_sms_code_phone_update_time"))


if __name__ == "__main__":
    unittest.main()
