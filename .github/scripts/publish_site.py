#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""将 Maven 站点发布为多版本文档站点（gh-pages）。

用法：
    python3 publish_site.py --staging target/staging --site-root gh-pages --version 0.1.113

结构：
    gh-pages/
      index.html          # 版本索引页（列出所有历史版本）
      versions.json       # 版本清单（供页面内版本切换器动态读取）
      .nojekyll           # 关闭 GitHub Pages Jekyll 处理
      <version>/          # 指定版本的完整站点与 apidocs
"""

from __future__ import annotations

import argparse
import json
import re
import shutil
import sys
from datetime import datetime, timezone
from pathlib import Path

# 版本目录命名规则：数字段开头，允许 0.1.113 / 1.2.3-SNAPSHOT / 1.2.3-rc.1 等形式
VERSION_DIR_PATTERN = re.compile(r"^\d+(?:\.\d+)+(?:[-.][A-Za-z0-9]+)*$")
# 版本索引页标记：用于区分新旧布局（旧布局根目录直接是单个版本站点）
LANDING_MARKER = "seen-docs-versions"
# 页面内版本切换器标记：避免重复注入
SWITCHER_MARKER = "seen-version-switcher"
# 插入版本切换器时匹配 body 开始标签
BODY_TAG_PATTERN = re.compile(r"<body[^>]*>", re.IGNORECASE)


def parse_args() -> argparse.Namespace:
    """解析命令行参数。"""
    # 创建参数解析器
    parser = argparse.ArgumentParser(description="发布多版本 Maven 站点文档到 gh-pages 目录")
    # 本地 staging 站点目录（mvn site:stage 的产物）
    parser.add_argument("--staging", required=True, help="target/staging 目录")
    # 已检出的 gh-pages 分支目录
    parser.add_argument("--site-root", required=True, help="gh-pages 分支工作目录")
    # 当前要发布的版本号
    parser.add_argument("--version", required=True, help="当前项目版本号")
    # 返回解析结果
    return parser.parse_args()


def is_version_dir(path: Path) -> bool:
    """判断目录名是否为合法版本目录。"""
    # 仅目录且名称匹配版本格式
    return path.is_dir() and bool(VERSION_DIR_PATTERN.match(path.name))


def version_sort_key(version: str) -> tuple:
    """生成版本排序键：数字段逐位比较，正式版排在预发布版之前。"""
    # 拆分预发布后缀
    main_part, *suffix = version.split("-", 1)
    # 数字段转整数便于正确比较 0.1.10 > 0.1.9
    nums = [int(part) for part in main_part.split(".") if part.isdigit()]
    # 补齐长度避免元组比较长度不一致导致顺序异常
    nums = (nums + [0] * 4)[:4]
    # 正式版标记为 1，预发布版标记为 0
    is_release = 1 if not suffix else 0
    # 返回排序元组，末位用版本字符串兜底保证稳定
    return (tuple(nums), is_release, version)


def migrate_legacy_root(site_root: Path, version: str) -> None:
    """旧布局（根目录即单个版本站点）迁移到 <version>/ 目录。"""
    # 排除 .git 后的根目录条目
    entries = [p for p in site_root.iterdir() if p.name != ".git"]
    # 判断是否已存在版本目录
    has_version_dir = any(is_version_dir(p) for p in entries)
    # 读取根 index.html 判断是否已是新版索引页
    index_file = site_root / "index.html"
    # 根 index.html 文本
    index_text = index_file.read_text(encoding="utf-8", errors="ignore") if index_file.is_file() else ""
    # 已是新版索引页或已有版本目录时无需迁移
    if has_version_dir or LANDING_MARKER in index_text:
        return
    # 旧布局特征：根有 apidocs 或 index.html
    if not (site_root / "apidocs").is_dir() and not index_file.is_file():
        return
    # 迁移目标目录
    legacy_dir = site_root / version
    # 创建目标目录
    legacy_dir.mkdir(parents=True, exist_ok=True)
    # 逐个移动旧根目录内容到版本目录
    for entry in entries:
        # 跳过迁移目标自身
        if entry.resolve() == legacy_dir.resolve():
            continue
        # 移动到版本目录下
        shutil.move(str(entry), str(legacy_dir / entry.name))
    # 输出迁移日志
    print(f"[publish_site] 已将旧根目录站点迁移到 {version}/")


def copy_current_version(staging: Path, version_dir: Path) -> None:
    """用最新构建的 staging 覆盖当前版本目录。"""
    # 已存在则先清空避免残留旧文件
    if version_dir.exists():
        shutil.rmtree(version_dir)
    # 复制整个站点内容到版本目录
    shutil.copytree(staging, version_dir, symlinks=False)
    # 输出复制日志
    print(f"[publish_site] 已写入版本目录 {version_dir.name}/")


def list_versions(site_root: Path) -> list[str]:
    """列出所有版本目录并按版本号从新到旧排序。"""
    # 收集版本目录名
    versions = [p.name for p in site_root.iterdir() if is_version_dir(p)]
    # 按版本号倒序排列
    versions.sort(key=version_sort_key, reverse=True)
    # 返回排序后的版本列表
    return versions


def build_switcher_snippet(prefix: str, current_version: str) -> str:
    """生成页面内版本切换器脚本片段。"""
    # 计算 versions.json 相对当前页面的地址
    versions_url = prefix + "../versions.json"
    # 用 JSON 编码字符串确保可以安全嵌入 JS
    prefix_js = json.dumps(prefix)
    # 当前版本字符串 JS 字面量
    current_js = json.dumps(current_version)
    # 版本清单地址 JS 字面量
    url_js = json.dumps(versions_url)
    # 拼接自包含的加载脚本，动态读取版本清单并渲染下拉
    return (
        f"<!-- {SWITCHER_MARKER} -->"
        f"<script>(function(){{"
        f"var p={prefix_js},cur={current_js},u={url_js};"
        f"fetch(u).then(function(r){{return r.ok?r.json():null;}}).then(function(d){{"
        f"if(!d||!d.versions||!d.versions.length)return;"
        f"var box=document.createElement('div');"
        f"box.id='{SWITCHER_MARKER}';"
        f"box.style.cssText='position:fixed;top:10px;right:12px;z-index:2147483647;"
        f"background:rgba(255,255,255,.96);border:1px solid #d0d7de;border-radius:6px;"
        f"padding:4px 8px;font:12px/1.5 -apple-system,BlinkMacSystemFont,\"Segoe UI\",sans-serif;"
        f"color:#24292f;box-shadow:0 2px 8px rgba(0,0,0,.12);';"
        f"var label=document.createElement('span');label.textContent='文档版本 ';"
        f"label.style.marginRight='4px';"
        f"var sel=document.createElement('select');"
        f"sel.style.cssText='font:inherit;padding:1px 2px;border:1px solid #d0d7de;"
        f"border-radius:4px;background:#fff;color:#24292f;';"
        f"d.versions.forEach(function(v){{var o=document.createElement('option');"
        f"o.value=v;o.textContent=v+(v===d.latest?' (latest)':'');"
        f"if(v===cur)o.selected=true;sel.appendChild(o);}});"
        f"sel.onchange=function(){{if(sel.value&&sel.value!==cur){{"
        f"location.href=p+'../'+sel.value+'/index.html';}}}};"
        f"box.appendChild(label);box.appendChild(sel);document.body.appendChild(box);"
        f"}}).catch(function(){{}});"
        f"}})();</script>"
    )


def inject_version_switcher(version_dir: Path) -> int:
    """向指定版本目录下的所有 HTML 注入版本切换器。"""
    # 统计注入文件数
    injected = 0
    # 遍历版本目录内所有 HTML 文件
    for html_file in sorted(version_dir.rglob("*.html")):
        try:
            # 读取页面内容（javadoc 个别文件编码异常时容错）
            text = html_file.read_text(encoding="utf-8", errors="ignore")
        except OSError:
            # 读取失败跳过该文件
            continue
        # 已注入过则跳过
        if SWITCHER_MARKER in text:
            continue
        # 查找 body 开始标签
        match = BODY_TAG_PATTERN.search(text)
        # 无 body 标签（非完整页面）跳过
        if not match:
            continue
        # 计算当前文件相对版本根目录的层级深度
        depth = len(html_file.relative_to(version_dir).parts) - 1
        # 生成回到版本根目录的相对前缀
        prefix = "../" * depth
        # 构造注入片段
        snippet = build_switcher_snippet(prefix, version_dir.name)
        # 在 body 标签后插入切换器
        new_text = text[: match.end()] + snippet + text[match.end() :]
        # 写回页面
        html_file.write_text(new_text, encoding="utf-8")
        # 计数加一
        injected += 1
    # 返回注入数量
    return injected


def render_landing_html(versions: list[str], latest: str) -> str:
    """生成根目录版本索引页 HTML。"""
    # 生成每个版本的卡片列表项
    rows = []
    # 按版本顺序渲染
    for version in versions:
        # 是否最新版本
        is_latest = version == latest
        # 最新版本角标
        badge = '<span class="badge">latest</span>' if is_latest else ""
        # 卡片样式类
        row_class = "row latest" if is_latest else "row"
        # 追加版本条目
        rows.append(
            f'<div class="{row_class}">'
            f'<div class="ver"><a href="{version}/index.html">{version}</a>{badge}</div>'
            f'<div class="links">'
            f'<a href="{version}/index.html">站点首页</a>'
            f'<a href="{version}/apidocs/index.html">API 文档</a>'
            f'<a href="{version}/project-reports.html">项目报告</a>'
            f'<a href="{version}/surefire.html">测试报告</a>'
            f"</div></div>"
        )
    # 拼接所有条目
    rows_html = "\n".join(rows) if rows else '<p class="empty">暂无版本文档</p>'
    # 生成更新时间
    updated = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    # 返回完整 HTML（带标记供迁移识别）
    return f"""<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="{LANDING_MARKER}" content="v1">
<title>seen-backend 文档</title>
<style>
body{{margin:0;padding:32px 16px;background:#f6f8fa;color:#1f2328;font:15px/1.6 -apple-system,BlinkMacSystemFont,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif;}}
.wrap{{max-width:860px;margin:0 auto;}}h1{{margin:0 0 4px;font-size:26px;}}p.sub{{margin:0 0 24px;color:#59636e;font-size:14px;}}
.row{{display:flex;flex-wrap:wrap;gap:12px;align-items:center;justify-content:space-between;padding:14px 18px;margin-bottom:10px;background:#fff;border:1px solid #d0d7de;border-radius:10px;}}
.row.latest{{border-color:#1f883d;box-shadow:0 0 0 1px #1f883d33;}}
.ver{{font-size:17px;font-weight:600;}}.ver a{{color:#0969da;text-decoration:none;}}.ver a:hover{{text-decoration:underline;}}
.badge{{margin-left:8px;padding:1px 8px;border-radius:999px;background:#1f883d;color:#fff;font-size:12px;font-weight:500;}}
.links{{display:flex;gap:14px;flex-wrap:wrap;}}.links a{{color:#0969da;text-decoration:none;font-size:14px;}}.links a:hover{{text-decoration:underline;}}
.foot{{margin-top:24px;color:#59636e;font-size:13px;}}.empty{{color:#59636e;}}
</style>
</head>
<body>
<div class="wrap">
<h1>seen-backend 文档</h1>
<p class="sub">多版本文档站点 · 选择版本查看对应的站点首页、API 文档与测试报告</p>
{rows_html}
<p class="foot">最近更新：{updated} · 最新版本：{latest}</p>
</div>
</body>
</html>
"""


def write_root_files(site_root: Path, versions: list[str]) -> None:
    """写入根目录版本索引页、版本清单与 .nojekyll。"""
    # 当前最新版本
    latest = versions[0] if versions else ""
    # 写版本索引页
    (site_root / "index.html").write_text(render_landing_html(versions, latest), encoding="utf-8")
    # 写版本清单供页面内切换器读取
    payload = {
        "latest": latest,
        "versions": versions,
        "updatedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    }
    (site_root / "versions.json").write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    # 写 .nojekyll 跳过 Jekyll 处理，避免以下划线开头的资源被忽略
    (site_root / ".nojekyll").write_text("", encoding="utf-8")


def main() -> int:
    """脚本主流程。"""
    # 解析参数
    args = parse_args()
    # staging 目录路径
    staging = Path(args.staging).resolve()
    # gh-pages 工作目录
    site_root = Path(args.site_root).resolve()
    # 当前版本号
    version = args.version.strip()
    # 校验 staging 存在
    if not staging.is_dir():
        print(f"[publish_site] staging 目录不存在：{staging}", file=sys.stderr)
        return 1
    # 校验版本号格式
    if not VERSION_DIR_PATTERN.match(version):
        print(f"[publish_site] 非法版本号：{version}", file=sys.stderr)
        return 1
    # 校验站点根目录存在
    if not site_root.is_dir():
        print(f"[publish_site] site-root 目录不存在：{site_root}", file=sys.stderr)
        return 1
    # 旧布局迁移
    migrate_legacy_root(site_root, version)
    # 写入当前版本目录
    copy_current_version(staging, site_root / version)
    # 获取排序后的版本列表
    versions = list_versions(site_root)
    # 为所有版本注入切换器（历史版本已注入会跳过）
    total_injected = 0
    for item in versions:
        total_injected += inject_version_switcher(site_root / item)
    # 写入根目录索引与清单
    write_root_files(site_root, versions)
    # 输出完成日志
    print(f"[publish_site] 发布完成：当前版本 {version}，共 {len(versions)} 个版本 {versions}，注入切换器 {total_injected} 个页面")
    # 返回成功
    return 0


if __name__ == "__main__":
    # 执行主流程并按结果返回退出码
    sys.exit(main())
