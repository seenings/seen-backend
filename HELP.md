# seen-backend 操作手册

本文档整理项目的环境配置、版本发布和站点文档发布流程。项目介绍见 [README.md](README.md)
（简体中文）/ [README.en.md](README.en.md)（English），本文件只保留可直接执行的配置、构建、部署与发布命令。

## 目录

- [一、环境准备与版本管理](#一环境准备与版本管理)
- [二、Git 版本发布](#二git-版本发布)
- [三、站点文档发布](#三站点文档发布)
- [四、GPG 签名配置](#四gpg-签名配置)
- [五、GraalVM 原生镜像构建](#五graalvm-原生镜像构建)
- [六、公司名称词库验证](#六公司名称词库验证)

## 一、环境准备与版本管理

执行发布或构建前，请先完成 JDK、项目版本号和环境变量配置。

### Windows 11 PowerShell

编辑本机私密环境变量文件：

```powershell
edit D:\Users\CXH\data\secret\.env.secret.txt
```

将以下脚本整段复制到 PowerShell 运行一次，即可依次完成：加载环境变量与 JDK 配置 → 校验配置 → 切换到项目目录 → 将所有 Maven
模块统一更新为环境变量中的版本号。

```powershell
$secretFile = "D:\Users\CXH\data\secret\.env.secret.txt";

Get-Content -Encoding UTF8 $secretFile | ForEach-Object {
    $line = $_.Trim()
    if ($line -and !$line.StartsWith("#")) {
        $index = $line.IndexOf("=")
        $key = $line.Substring(0, $index).Trim()
        $value = $line.Substring($index + 1).Trim()
        [Environment]::SetEnvironmentVariable($key, $value, "Process")
    }
};
$env:JAVA_HOME = "C:\Users\chixu\.jdks\openjdk-27.0.1.1";

# 校验配置
echo "已设置 JAVA_HOME：$env:JAVA_HOME";
& "$env:JAVA_HOME\bin\java.exe" -version;
echo "SEEN_VERSION=$env:SEEN_VERSION";
# 切换到项目目录
cd ~\IdeaProjects\seenings\seen-backend;

# 在项目根目录将所有 Maven 模块统一更新为环境变量中的版本号
./mvnw versions:set `
  --define "newVersion=$env:SEEN_VERSION" `
  -DgenerateBackupPoms=false
```

> 说明：测试框架统一使用 Spring Boot 官方 `spring-boot-starter-test`（JUnit Jupiter），测试依赖与 `maven-surefire-plugin`
> 版本由 `spring-boot-starter-parent` 管理；其余依赖与插件版本（poi、hutool、minio 等）统一定义在根 `pom.xml` 的
> `<properties>`
> 与 `dependencyManagement`，各子模块只引用属性，不单独写版本号。版本号更新执行后检查变更，确认无误再提交。

对话古文解读的大模型按运行环境切换：

- **本地开发（profile `chixuehui`）**：走本机 Ollama（`local-config/common-chixuehui.yml` 的 `seen.ark-ai` 固定为
  `http://localhost:11434/v1`、模型 `qwen3.5:0.8b`、`api-key` 留空，不发送 `Authorization`），需先启动本机 Ollama 并已拉取该模型（`
  ollama list` 确认）；本地无需配置下列 `ARK_AI_*` 环境变量。
- **线上 / 预发（profile `chixuehuidocker`）**：走 Docker `shared` 网络内已运行的 Ollama 容器（容器名 `ollama`，镜像
  `ollama/ollama:0.40.26`，端口 `11434`，由 `home-deploy/ai` 编排，需已拉取 `qwen3.5:0.8b`）；由容器 `env_file` 注入下列
  `ARK_AI_*` 环境变量（`ARK_AI_BASE_URL=http://ollama:11434/v1`、`ARK_AI_API_KEY_SEENING` 留空），修改后需重新创建对应容器生效。

| 变量                     | 说明                                                                                       |
|--------------------------|--------------------------------------------------------------------------------------------|
| `ARK_AI_API_KEY_SEENING` | 接口密钥（Ollama 无需密钥，线上留空且不发送 `Authorization`）                              |
| `ARK_AI_BASE_URL`        | OpenAI 兼容接口地址（线上 `http://ollama:11434/v1`，默认本机 `http://localhost:11434/v1`） |
| `ARK_AI_MODEL`           | 模型名（`qwen3.5:0.8b`）                                                                   |
| `ARK_AI_NAME`            | 前端展示的模型名（`Ollama · qwen3.5:0.8b`）                                                |

> 关闭思考参数按地址区分：本机回环或容器服务名 `ollama` 发 `reasoning_effort: none`（Ollama 会忽略 `thinking` 字段，qwen3.5
> 的思考过程会耗尽 `max_tokens` 导致正文为空）；其他远端兼容地址发 `thinking.type: disabled`。

## 二、Git 版本发布

### 1. 提交版本变更、打标签并推送

将以下脚本整段复制到 PowerShell 运行一次，即可依次完成：提交代码变更 → 拉取主线并变基 → 创建版本标签 → 推送分支和 Tag。

```powershell
git add .;
git commit -m "feat: 多版本站点文档 #114";
git pull origin main --rebase;
$tag = "v$env:SEEN_VERSION";
git tag -a $tag -m "发布版本 $env:SEEN_VERSION";
git push origin v$env:SEEN_VERSION;
git push origin dev_chixh;
```

### 2. CI 自动发布（Maven Central）

推送 `v*` Tag 后由 `.github/workflows/release.yml` 自动执行，核心发布命令：

```powershell
mvn clean source:jar-no-fork deploy -Dspring-boot.repackage.skip=true
```

> `source:jar-no-fork` 负责生成并挂载 `-sources.jar`（Maven Central 强制要求），必须在 `deploy` 之前、同一次 Maven 调用中执行。pom
> 中已不再绑定 `maven-source-plugin`，本地手动发布时同样需要带上该目标，否则发布会被 Central 拒绝。
>
> 工作流所需的仓库 Secrets：`GPG_PRIVATE_KEY`（`gpg --armor --export-secret-keys <KEY_ID>` 导出的 ASCII 私钥，支持明文
> armor 或 base64）、`GPG_PASSPHRASE`（私钥口令，无口令可留空）、`NEXUS_USERNAME`、`NEXUS_PASSWORD`。若 `GPG_PRIVATE_KEY`
> 为空会直接报错提示，避免出现 `gpg: no valid OpenPGP data found`。

## 三、站点文档发布（多版本）

推送 `main` / `dev_chixh` 分支或 `v*` Tag 后，由 `.github/workflows/site.yml` 独立执行站点生成并按版本发布到 `gh-pages`
（也可在 Actions 页面手动触发 `Publish Site Docs`）；该流程与 Maven Central 发布解耦，Central 配额不足或签名失败时不再影响文档更新。

`gh-pages` 分支结构：

| 路径             | 说明                                                                                     |
|------------------|------------------------------------------------------------------------------------------|
| `/index.html`    | 版本索引页，列出全部历史版本（最新版本高亮）及站点首页、API 文档、项目报告、测试报告入口 |
| `/versions.json` | 版本清单（`latest` 与按版本号倒序的 `versions`），供页面内版本切换器读取                 |
| `/<version>/`    | 指定版本的完整站点，包含 `apidocs/`、各模块报告与 `surefire.html`                        |

所有版本页面顶部右侧会自动注入「文档版本」下拉框，可在不同版本间切换；历史版本目录会保留，不会因新版本发布被删除。
首次从旧布局（根目录即单版本站点）升级时，`.github/scripts/publish_site.py` 会自动把根目录内容迁移到当前版本目录。

本地生成与发布：

```powershell
# 生成站点并组装 staging（需先 install 兄弟模块）
./mvnw -DskipTests -Dspring-boot.repackage.skip=true install;
./mvnw site:site;
./mvnw site:stage;

# 克隆 gh-pages 后执行多版本发布脚本（版本号从 pom 读取）
$version = (./mvnw -q -DforceStdout help:evaluate -Dexpression=project.version);
git clone --branch gh-pages https://github.com/seenings/seen-backend.git ../seen-backend-gh-pages;
python .github/scripts/publish_site.py --staging target/staging --site-root ../seen-backend-gh-pages --version $version;
```

> 单元测试报告：执行 `./mvnw test` 后，各模块会在 `target/site/surefire.html` 生成 Surefire HTML 测试报告（
> `maven-surefire-report-plugin` 的 `report-only` 已绑定到 `test` 阶段）。

发布完成后可清理构建产物：

```powershell
Remove-Item -Recurse -Force target;
```

## 四、GPG 签名配置

GPG 工具下载地址：[gpg4win](https://www.gpg4win.org/)

CI 流水线涉及的 GPG 密钥导入、公钥推送至密钥服务器，以及 Maven Central 签名校验，请参见项目 CI 配置中的相关注释。

## 五、GraalVM 原生镜像构建

### 1. Cloud Native Buildpacks 容器镜像

前置：本地安装 Docker。

```shell
./mvnw spring-boot:build-image -Pnative
```

运行容器：

```shell
docker run --rm demo-home:0.0.1-SNAPSHOT
```

### 2. Native Build Tools 独立可执行文件

前置：本地安装 GraalVM 22.3+，并将 `JAVA_HOME` 指向 GraalVM JDK（配置方式同一、环境准备）。

```powershell
# 编译原生程序
./mvnw native:compile -Pnative

# 运行程序
target/seen-backend
```

### 3. Native 镜像单元测试

```powershell
./mvnw test -PnativeTest
```

## 六、公司名称词库验证

运行公司名称词库与邮件配置相关单元测试（含 Flyway 迁移、解析、抓取、Redis 缓存、服务、异步落库、定时任务、控制器）：

```powershell
./mvnw -pl seen-service -am test -Dtest="CompanyNameUtilTest,CompanyHotListParserTest,CompanyHotListFetcherTest,RedisCompanyNameCacheTest,CompanyNameServiceImplTest,AsyncCompanyNameWriterTest,CompanyHotListSchedulerTest,CompanyNameControllerTest,MailSenderConfigTest,AgreementFlywayMigrationTest" -DfailIfNoTests=false
```

## 七、MySQL 分库工具验证

```powershell
# 工具单测，不连接数据库
python -m unittest discover -s scripts/db-split/tests -v

# 重新生成分库基线后，检查没有显式旧库前缀
python scripts/db-split/generate_baselines.py

# 只读盘点源表（密码使用 MYSQL_PWD 环境变量）
python scripts/db-split/mysql_split.py inspect

# 导出到新的空目录；该目录不得已有文件
python scripts/db-split/mysql_split.py export --output D:\backup\seen-split

# 导入仅允许尚不存在的目标空库，并需显式 --yes
python scripts/db-split/mysql_split.py import --input D:\backup\seen-split --yes

# 核对行数、主键范围与结构指纹；不一致时退出码为 1
python scripts/db-split/mysql_split.py verify

# 生成授权 SQL，不执行；由 DBA 审核后手动运行
python scripts/db-split/mysql_split.py grant-sql --password-env SEEN_DB_PASSWORD
```

回滚：保留旧 `seen` 库只读，将各进程的 `SEEN_DB_SCHEMA`、`SEEN_DB_URL`、`SEEN_DB_USERNAME`、`SEEN_DB_PASSWORD` 恢复为旧值并重启；导入新库后产生的增量数据必须另行回迁，不能仅切配置。未完成 `seen-service` 四个跨库直读表改造前，不得启用严格分库。

## 八、行政区划直连与 Redis 缓存验证

```powershell
# 行政区划直连与缓存稳定性单元测试（校验闸门、缓存优先、失败保留旧版本）
./mvnw -pl seen-micro-database/seen-other -am test -Dtest="AdminDivisionCodeUtilTest,AdminDivisionValidatorTest,AdminDivisionTreeBuilderTest,AdminDivisionRefreshServiceTest,AdminDivisionServiceImplTest" -DfailIfNoTests=false

# 前端新旧地址兼容工具单测
cd ../seen-font-end
npx vitest run src/test/ts/admin-division-util.spec.ts
```

运维开关（在 `seen-other` 进程环境变量设置）：`SEEN_ADMIN_DIVISION_ENABLED`、`SEEN_ADMIN_DIVISION_FETCH_ENABLED`、`SEEN_ADMIN_DIVISION_SOURCE_TABLE`（为空自动解析发布页）、`SEEN_ADMIN_DIVISION_TIMEOUT_SECONDS`、`SEEN_ADMIN_DIVISION_FAILURE_COOLDOWN_SECONDS`。置 `SEEN_ADMIN_DIVISION_ENABLED=false` 可整体验证旧版省市回退。

池老师出品
