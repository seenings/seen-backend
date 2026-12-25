# 时区与全球化处理方案（TIMEZONE）

> 适用工程：`seen-backend`（后端）、`seen-font-end`（前端）、`local-config` 与 `seen-page`（部署配置）。
> 目标：让时间在**全球任意时区的用户与任意时区的服务器**上语义一致、展示正确。
> 作者：池老师　最后更新：2026-12-25

## 目录

1. [现状诊断](#1-现状诊断)
2. [目标原则](#2-目标原则)
3. [数据建模](#3-数据建模)
4. [各层落地规则](#4-各层落地规则)
5. [方案对比](#5-方案对比)
6. [seenings 分阶段迁移路线（低风险顺序）](#6-seenings-分阶段迁移路线低风险顺序)
7. [常见坑清单](#7-常见坑清单)

---

## 1 现状诊断

### 1.1 实测结论

| 层面 | 改造前现状 | 后果 |
|---|---|---|
| 后端模型 | 业务时间几乎全是 `LocalDateTime`（`ChatMessage.sendTime`、`ChatUser.updateTime`、`Busi.busiTime`、`user_agreement_consent.valid_from/valid_to`、`Apply/Agree/Look/RefuseTime` 等），**不带时区偏移** | 接口序列化为 `"2026-12-23T22:00:00"`，语义上既不是 UTC 也不是北京时间 |
| 后端取当前时间 | `ChatUserController`、`InterpretAgreementServiceImpl`、`ApplyServiceImpl`、`BasicInfoController`、`FriendController` 等 87 处直接 `LocalDateTime.now()`，取的是 **JVM 默认时区** | 服务器时区一变，写入值就漂移；日界判断随部署环境而变 |
| 数据源 | `jdbc:mysql://host:3306/seen?createDatabaseIfNotExist=true`，**没有 `connectionTimeZone` / `forceConnectionTimeZoneToSession`** | 驱动、MySQL 会话、应用三方时区理解不一致 |
| 数据库 | DDL 使用 `datetime default CURRENT_TIMESTAMP`（无时区），值取决于 **MySQL 会话时区** | 应用 `LocalDateTime.now()`（JVM 时区）与 `CURRENT_TIMESTAMP`（会话时区）是**两个来源**，容器环境下可能差 8 小时 |
| 部署 | 编排文件里 MySQL、JRE 容器均未设 `TZ` / `-Duser.timezone`，容器默认 UTC；本地开发机为 `Asia/Shanghai` | 同一份代码，本地写北京时间、线上写 UTC；历史数据混着两种语义 |
| Jackson | 无 `spring.jackson.time-zone` / 日期格式配置，`LocalDateTime` 默认输出无偏移字符串 | 前端只能猜时区 |
| 前端解析 | `ChatWindow.vue` 用 `new Date(remoteChatMessage.sendTime)` 解析无偏移字符串，**JS 按浏览器本地时区解释** | 线上 UTC 值被中国用户当成本地时间，聊天时间整体早 8 小时 |
| 前端格式化 | `date-util.ts` 仅 `dayjs(date).format(...)`（本地时区），未启用 `utc`/`timezone` 插件，无用户时区概念 | 海外用户无法切到指定时区展示，也无用户时区偏好 |
| 纯日期混用 | `EditBasicInformation.vue` 使用 `new Date("1999-01-01")`、`new Date("1960-01-01")` 与字符串拼接构造生日 | **ISO date-only 字符串在 JS 中按 UTC 解析**，负偏移时区（美洲）会显示成前一天（生日错一天） |
| 时态表 | `valid_from/valid_to` 为 `datetime`，区间比较依赖本地时间含义 | 跨时区回溯、租户切换时区时边界易错 |
| 定时任务 | 未见显式 `zone` 参数 | 默认 JVM 时区，容器 UTC 与「北京时间某日任务」差 8 小时 |

### 1.2 典型故障场景

Docker 线上 15:00（UTC）用户发消息 → 后端 `LocalDateTime.now()` = `15:00` → JSON `"2026-12-23T15:00:00"` → 浏览器按北京时间解析为 15:00 → 实际是北京时间 23:00 却显示 15:00（慢 8 小时）。

若某天把容器改成 `Asia/Shanghai`，新写入数据变 `23:00`，旧数据与 `CURRENT_TIMESTAMP` 写入的数据仍是 UTC，**新旧数据差 8 小时**，排序、未读、报表全乱。

---

## 2 目标原则

1. **存储与传输只存绝对时刻**：数据库统一存 UTC 值；接口传输 ISO-8601 **带偏移**（如 `2026-12-23T14:00:00.000Z`），绝不传无偏移的「墙上时间」。
2. **展示按用户时区**：浏览器设备时区为默认，允许用户/租户指定展示时区；格式化只在最外层做。
3. **纯日期不带时间**：生日、入职日、纪念日、报表日期用 `LocalDate` / `DATE` / `"YYYY-MM-DD"`，**永不参与时区换算**；「今天/本月/日界」必须显式带用户或业务时区上下文，而不是 JVM 默认区。

> 服务器时区、容器时区、宿主机时区都只是部署细节，不能成为数据语义的一部分。

---

## 3 数据建模

| 语义类别 | 示例 | 后端 Java 类型 | 数据库列 | 接口传输 | 前端处理 |
|---|---|---|---|---|---|
| **绝对时刻**（绝大多数） | 消息发送时间、创建/更新时间、登录/同意时间、`valid_from/valid_to`、订单时间 | `Instant`（推荐；过渡期 `LocalDateTime` 约定为 UTC） | `datetime(3)` 存 UTC 值 | ISO-8601 带 `Z`，如 `"2026-12-23T14:00:00.000Z"` | `DateUtil.parseServerDateTime` 解析，`dayjs` 本地展示，固定时区用 `DateUtil.formatInZone` |
| **带时区的约定时间** | 预约、提醒、会议（需记住对方时区/DST） | `ZonedDateTime` 或 `(Instant, ZoneId)` 两列 | `datetime(3)` + `zone_id varchar(64)` | `{"at":"2026-03-08T06:30:00Z","zone":"America/New_York"}` | 按时区展示，保存偏移与 zone |
| **纯日期** | 生日、年龄计算基准、入职日、日历日期 | `LocalDate` | `date` | `"1999-01-01"` | `DateUtil.createLocalDate` / `formatDateOnly`，**不转 UTC** |
| **时长/时段** | 有效期、超时时长、协议生效期 | `Duration` / 秒数 | `bigint` | 毫秒或秒数字 | 客户端换算展示 |

**MySQL 列类型取舍**：推荐 `datetime(3)` 存 UTC。它不随会话时区自动转换（值只由应用写入）、无 2038 上限、与 JDBC 映射简单。若选 `timestamp(3)`，MySQL 会按会话时区自动读写转换，必须保证每条连接都强制 UTC，且范围受 2038 限制。

---

## 4 各层落地规则

### 4.1 数据库层

1. **连接串强制 UTC 会话**（Connector/J 8.x）：
   ```properties
   jdbc:mysql://host:3306/seen?createDatabaseIfNotExist=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true
   ```
   `connectionTimeZone=UTC` 只声明驱动客户端按 UTC 收发；`forceConnectionTimeZoneToSession=true` 才执行 `SET time_zone='+00:00'`，让 `CURRENT_TIMESTAMP`、`NOW()` 也输出 UTC。
2. **Hikari 双保险**（可选）：`spring.datasource.hikari.connection-init-sql: SET time_zone = '+00:00'`。
3. **MySQL 服务端**：容器启动参数 `--default-time-zone=+00:00`，避免其他客户端写入不一致。
4. **查询不要按函数裁剪时间列**：`WHERE DATE(created_at)=?` 既无法走索引，又按会话时区截断；应把「用户时区的某天」换算为 UTC 半开区间 `created_at >= ? AND created_at < ?`。
5. **时态表**：`valid_from/valid_to` 统一 UTC；过期哨兵值统一用常量（如 UTC 语义的 `9999-12-31 23:59:59.999`）或改可空。
6. **已有库清洗**：先备份（`mysqldump` 或停库冷备），再按「写入来源」逐表换算（见第 6 节 P2）。

### 4.2 后端层

1. **运行时区统一 UTC**：JVM 加 `-Duser.timezone=UTC`；应用侧再通过 `SeenTimeZoneConfigurer` 在启动时执行 `TimeZone.setDefault(UTC)` 兜底，覆盖遗留代码里的无参 `LocalDateTime.now()`。
2. **统一时间源**：注入 `Clock` Bean（`Clock.systemUTC()`，见 `SeenSpringAutoConfiguration#seenClock`）；新代码用 `SeenTimeUtils.nowUtc()` / `nowUtc(Clock)` / `todayUtc(Clock)` / `instant(Clock)`，测试注入 `Clock.fixed(...)`；`NowComponentImpl` 已改为从 `Clock` 取时间并按 UTC 输出。
3. **领域与 DTO 改绝对时刻**：新增/修改模型用 `Instant`；对外 JSON 配置带 `Z` 的 ISO 字符串：
   ```yaml
   spring:
     jackson:
       time-zone: UTC
       serialization:
         write-dates-as-timestamps: false
   ```
   > 注意：本项目为 Spring Boot 4.2.1（自动配置 Jackson 3），与项目内自建的 Jackson 2 `ObjectMapper`（`ArkAiConfig`、`ChatInterpretServiceImpl`、`PhotoChunkUploadServiceImpl`）互不影响；自建 `ObjectMapper` 若需序列化时间，要单独注册 `JavaTimeModule` 并关闭 timestamps。
4. **接口入参**：`@RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) LocalDateTime` 类入参应改为 `Instant` / `OffsetDateTime`，或明确「无偏移一律按 UTC 解释」；最稳是前端直接传 `toISOString()`。
5. **业务日界与统计**：用户资料增加 `time_zone`（IANA 名，注册/首次登录时上报 `Intl.DateTimeFormat().resolvedOptions().timeZone`）；服务端用 `clock.withZone(userZone)` 计算「今天/昨天/本月」再转 UTC 查询，不用服务器时区。
6. **定时任务**：`@Scheduled(cron = "...", zone = "UTC")` 或显式业务时区，cron 与 zone 一起评审。
7. **比较、过期、超时**：一律用 `Instant` 比较（`isBefore/isAfter`），不比较本地字符串。
8. **测试**：固定 `Clock.fixed(...)` 覆盖跨日边界、DST 切换（`America/New_York` 3 月第二个周日、11 月第一个周日）、极端偏移（`Pacific/Kiritimati +14`、`Pacific/Pago_Pago -11`）；断言序列化结果带 `Z`。

### 4.3 前端层

1. **解析**：统一用 `DateUtil.parseServerDateTime(value)` —— 带偏移（`Z` / `±HH:mm`）按绝对时刻解析；**无偏移字符串按 UTC 墙上时间解析**，不让浏览器按本地时区猜测。禁止直接 `new Date(服务端字符串)`。
2. **纯日期**：禁止 `new Date("YYYY-MM-DD")`（按 UTC 解析，负偏移时区少一天），改用 `DateUtil.createLocalDate(y, m, d)`；输出用 `DateUtil.formatDateOnly(date)`（取本地年月日字段）。
3. **指定时区格式化**：`dayjs` 已启用 `utc` + `timezone` 插件；`DateUtil.formatInZone(value, timeZone, pattern)` 可按 IANA 时区展示，非法时区回退本地。
4. **发送**：本地时间提交用 `DateUtil.toUtcIso(date)`（`toISOString()` 带 `Z`），不传本地格式化串。
5. **「今天/相对时间」**：`fromNowByMinute()` 基于绝对时刻天然正确；`isSame(day)` 类判断要带时区。
6. **用户时区**：登录/注册时上报 IANA 时区存到用户资料；设置中可提供「时区：跟随设备 / 指定时区」。
7. **测试**：Playwright 用 `newContext({ timezoneId: 'America/New_York' })` 模拟海外时区，断言生日不早一天、聊天时间不偏 8 小时。

### 4.4 部署与运维

- 容器统一 `TZ=UTC`，JVM 统一 `-Duser.timezone=UTC`；MySQL `--default-time-zone=+00:00`；不要在编排里只给个别容器设北京时间。
- 上线前后核对：
  ```sql
  SELECT NOW(), UTC_TIMESTAMP(), @@global.time_zone, @@session.time_zone, @@system_time_zone;
  ```
- 日志、监控、Nginx 时间统一 UTC 或带显式偏移，排障时不混用 UTC 日志与北京时间截图。

---

## 5 方案对比

| 方案 | 做法 | 优点 | 缺点 | 适用 |
|---|---|---|---|---|
| A. 加固现状：全链路固定 `Asia/Shanghai` | `LocalDateTime` 不变，容器/JVM/MySQL 全设上海 | 改动最小、无需迁数据 | 只服务中国用户；海外语义混乱；业务日界、DST 无解；`LocalDateTime` 永远丢时区 | 短期止血、单时区产品 |
| **B. 绝对时刻 UTC + 纯日期 LocalDate（推荐）** | `Instant` + `datetime(3)` UTC + ISO `Z` + dayjs 展示 | 全球通用；DST 由时区库处理；排序比较天然正确；报表日界可换算 | 需迁数据、改接口契约与前端解析 | 目标态 |
| C. 全量 `ZonedDateTime/OffsetDateTime` 存两列 | 每个时间存时刻 + `zone_id` | 约定时间语义最显式 | 普通事件不需要 zone，冗余、索引查询复杂 | 仅预约/日程类字段 |

**结论**：以 B 为主体模型，C 仅用于「日程/提醒」类字段；A 只作迁移期临时手段，不是终态。

---

## 6 seenings 分阶段迁移路线（低风险顺序）

> 状态标记：✅ 已完成　🟡 部分完成　⬜ 待执行。原则是**先止血、再迁数据、后改契约**，每一步都可独立上线与回滚。

### P0 盘点与口径冻结 ✅ 已完成（2026-12-25）

| 盘点项 | 结论 |
|---|---|
| 时间字段类型 | 业务表几乎全部 `LocalDateTime` / `datetime`，无 `timestamp` 与 `date` 混用 |
| 写入来源 | 应用写 `LocalDateTime.now()`（87 处，集中在 chat/info/login/zone）与 MySQL `CURRENT_TIMESTAMP`（DDL 默认值）**两类共存** |
| 部署时区 | `seen-page` 编排中 JVM 容器未设时区（跟随镜像，通常 UTC）；MySQL 容器未设 `default_time_zone`；本地开发机为 `Asia/Shanghai` |
| 换算方向 | 容器侧历史数据按 UTC 语义处理；本地开发库本地产生的数据为北京时间语义，P2 时单独评估（本地库可重灌，不走生产脚本） |

### P1 止血：统一 UTC 语义（不改表结构、不改接口契约） ✅ 已完成（2026-12-25）

| 项 | 落地内容 | 位置 |
|---|---|---|
| 时区常量 | `ZONE_UTC`（`ZoneOffset.UTC`）、`ZONE_UTC_ID`（`UTC`）、`MYSQL_UTC_TIME_ZONE`（`+00:00`） | `seen-common/seen-core/.../time/constant/SeenTimeConstant.java` |
| UTC 时间工具 | `nowUtc()` / `nowUtc(Clock)` / `todayUtc()` / `todayUtc(Clock)` / `instant(Clock)`，统一截断到秒 | `seen-common/seen-core/.../time/util/SeenTimeUtils.java` |
| 时间组件 | `NowComponentImpl` 改为注入 `Clock` 并固定按 UTC 输出日期与十七位时间，不再依赖 JVM 默认时区 | `seen-common/seen-core/.../time/component/impl/NowComponentImpl.java` |
| 旧工具修正 | `DateUtil.localDateTimeToDate` 由 `ZoneId.systemDefault()` 改为固定 UTC 解析 | `seen-common/seen-core/.../time/util/DateUtil.java` |
| Clock Bean | `SeenSpringAutoConfiguration#seenClock` 注册 `Clock.systemUTC()`（`@ConditionalOnMissingBean`），`nowComponent(Clock)` 注入 | `seen-common/seen-spring-config/.../sys/config/SeenSpringAutoConfiguration.java` |
| 默认时区兜底 | `SeenTimeZoneConfigurer` 启动即 `TimeZone.setDefault(UTC)`，兜住遗留 87 处 `LocalDateTime.now()` 与日志时间 | `seen-common/seen-spring-config/.../time/config/SeenTimeZoneConfigurer.java` |
| 数据源会话 UTC | 两份配置的 JDBC URL 追加 `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true` | `local-config/common-chixuehui.yml`、`seen-page/common-chixuehuidocker.yml` |
| MySQL 时区 | 两个编排的 MySQL 服务增加 `command: --default-time-zone=+00:00` | `local-config/docker-compose.yaml`、`seen-page/docker-compose.yaml` |
| JVM 时区 | `seen-page` 编排 13 个后端服务命令统一加 `-Duser.timezone=UTC` | `seen-page/docker-compose.yaml` |
| 前端解析 | `DateUtil.parseServerDateTime`（无偏移按 UTC 解析）、`formatInZone`（IANA 时区展示）、`createLocalDate` / `formatDateOnly`（纯日期）、`toUtcIso` | `seen-font-end/src/main/ts/util/date-util.ts` |
| 前端调用点 | `ChatWindow.vue` 服务端时间改走 `parseServerDateTime`；`EditBasicInformation.vue` 三处 `new Date("YYYY-MM-DD")` 改为 `createLocalDate` | `ChatWindow.vue`、`EditBasicInformation.vue` |
| 单元测试 | `NowComponentImplTest`(4)、`SeenTimeUtilsTest`(5)、`DateUtilTest` 增 UTC 断言、`SeenSpringAutoConfigurationTest`(3)、`date-util.spec.ts`(7) | 各模块 `src/test` |

**P1 完成后的数据语义**：数据库 `datetime` 的值 = UTC 墙上时间；接口仍输出无偏移 ISO 字符串，但前端已按 UTC 解析，因此**前后端需同批发布**（顺序建议：后端先上，前端后上；若前端先上而旧后端仍写本地时间，会多偏 8 小时）。

**回滚方式**：`SeenTimeZoneConfigurer` 与 `seenClock` 为独立 Bean，去掉即可回到旧行为；数据源参数与编排参数可单独回退，不影响表结构。

### P2 旧数据换算 ✅ 已完成（2026-12-25：本地开发库清库重灌 + 线上库逐表换算）

#### P2.1 本地开发库：清库重灌 ✅ 已完成（2026-12-25）

本地开发库历史数据混着「宿主机北京时间」与「容器 UTC」两种语义，无法可靠逐列反推来源，按低风险原则**清库重灌**（不跑换算脚本，旧数据靠备份留档）：

| 步骤 | 执行内容 | 结果 |
|---|---|---|
| 1 备份 | `mysqldump --single-transaction --routines --triggers --events --set-gtid-purged=OFF --databases seen` → `local-config/backup/seen_before_utc_20261225.sql` | 约 260 KB 留档，含清库前 61 表 / 13 用户全量数据 |
| 2 种子字面量换算 | `sql/data/` 中静态时间字面量统一 -8h：`province.sql`（34 处，`2021-05-23 09:51:04` → `01:51:04`）、`city.sql`（345 处）、`school.sql`（2335 处）、`work_position.sql`（10 处，`2023-01-22 11:42:57` → `03:42:57`）；`account.sql` 用 `CURRENT_TIMESTAMP` / `now()`，由 UTC 会话自动写 UTC，无需改 | 重灌后种子时间全部为 UTC 语义 |
| 3 清库重灌 | `drop database seen` → 导入 `sql/schema/init.sql`（56 张表）→ 依次导入 `province / city / school / tag / tag_parent / work_position / account`（`--default-character-set=utf8mb4` 防中文乱码） | 用户/测试数据清空，仅保留基础数据 |
| 4 Flyway 重建 | 按 `application.yml` 同参数执行：`baseline-on-migrate=true`、`baseline-version=0`、`validate-on-migrate=true` → `baseline 0` + `V1__create_user_agreement_consent.sql` | `flyway_schema_history` 2 条记录 `success=1`，库内共 58 表（56 + V1 表 + 历史表） |
| 5 校验 | `SELECT NOW(), UTC_TIMESTAMP()` 均为 `2026-12-25 04:45:24`；`coin_account.create_time = 2026-12-25 04:44:39`（即北京时间 12:44:39）；`school.update_time = 2021-05-23 01:43:54` | 通过 |

重灌后基础数据量：`province` 34、`city` 345、`school` 2335（旧库仅 1766，顺带补齐种子新增学校）、`tag` 15、`tag_parent` 5、`work_position` 10、`coin_account` 8、`coin_sys_account_balance` 4。可复制的完整命令见 `local-config/HELP.md` 第六节。

> 注：`local-config` 与 `seen-page` 两个 profile 的 `spring.sql.init.mode` 均为 `never`，重灌必须手工导入 `sql/schema` + `sql/data`，再由应用启动时的 Flyway 补齐 `db/migration`。

#### P2.2 线上 / 预发库：逐表换算 ✅ 已完成（2026-12-25 22:09，全量 71 列 -8h）

> **⚠️ 红线：线上 / 预发库严禁清库重灌。** 禁止执行 `DROP DATABASE`、`DROP SCHEMA`、重灌 `init.sql` / `sql/data/*.sql` 或任何等效的清库重建操作——库内含真实用户、聊天、照片、玫瑰币与协议时态数据，一旦清库不可逆。线上只允许按本节在**停写窗口内逐表、逐列换算**；P2.1 的清库重灌仅适用于无真实数据的本地开发库。

**执行前提**：P1 全链路（后端 + 前端同批发布、MySQL `--default-time-zone=+00:00`、JDBC UTC 参数、`-Duser.timezone=UTC`）已生效；换算脚本先在预发库或备份还原库演练并通过校验，再在线上停写窗口执行。

1. **先备份**：`mysqldump --single-transaction --routines --triggers --events --set-gtid-purged=OFF --databases seen > seen_before_utc_YYYYMMDD.sql`，并停库冷备一份 MySQL 数据目录（`D:\Users\CXH\data\...\mysql`）；同时记录停写前各表行数与时间戳极值。

2. **列清单 + 逐列确认换算方向**：先列出全部 `datetime` / `timestamp` 列：
   ```sql
   SELECT table_name, column_name, data_type, column_default
   FROM information_schema.columns
   WHERE table_schema = 'seen' AND data_type IN ('datetime', 'timestamp')
   ORDER BY table_name, ordinal_position;
   ```
   再对每列抽样对比 `SELECT col, NOW(), UTC_TIMESTAMP() FROM t ORDER BY id DESC LIMIT 5`，按写入来源判定：
   - 由应用 `LocalDateTime.now()` 写入且当时 JVM 为北京时间的列 → `UPDATE t SET col = DATE_SUB(col, INTERVAL 8 HOUR) WHERE ...`；
   - 由容器内 JVM（UTC）写入的列 → **不换算**；
   - 由 `CURRENT_TIMESTAMP` 写入的列 → 取决于当时的 MySQL 会话时区，先 `SELECT @@session.time_zone` 确认，再决定；
   - 同一张表内可能存在不同来源的时间列，**禁止整表一刀切**；P1 上线后新写入的数据已是 UTC，**必须按时间分界线只换算旧数据**（如 `WHERE col < 'P1 上线时刻 UTC'`），避免把新数据多减 8 小时。

3. **时态表**（`user_agreement_consent.valid_from/valid_to` 等）按同一规则换算，特别注意 `valid_to IS NULL` 的当前生效记录不要被误改；区间起止必须成对换算，防止 `[valid_from, valid_to)` 区间倒置或出现 8 小时空洞。

4. **校验与回滚**：对比换算前后条数、最大值/最小值、跨零点记录抽查；准备反向 SQL（`DATE_ADD(..., INTERVAL 8 HOUR)`）作为回滚脚本，与备份文件一同归档。线上可执行命令见 `seen-page/HELP.md` 第八节。

5. **严禁事项**：严禁清库重灌、严禁 `TRUNCATE` / `DELETE` 全表、严禁在无备份或无停写窗口时执行换算；任何不可逆操作必须先经人工确认。

**落地方式（已执行）**：换算固化为 Flyway 迁移脚本 `seen-service/src/main/resources/db/migration-p2/V2__p2_utc_legacy_data_convert.sql`，随 `seen-service` 启动自动执行一次，`flyway_schema_history` 保证幂等、重启不会重复扣减；`application.yml` 的 `flyway.locations` 已加入 `classpath:db/migration-p2`（独立目录避免 H2 单测误执行）。一键运维脚本见 `seen-page/scripts/p2-utc-convert.ps1`，操作说明见 `seen-page/HELP.md` 第八节。

**执行结果（2026-12-25 22:09）**：停写 13 个 Java 服务 → 逻辑备份 `seen-page/backup/seen_before_utc_20261225.sql`（约 210 KB）+ 冷备 `backup/mysql_cold_20261225/`（约 226 MB）→ 部署含 V2 的 jar 并启动 `seen-service` → Flyway 执行 71 个业务 `datetime` 列 `DATE_SUB(..., INTERVAL 8 HOUR)`（排除 `flyway_schema_history.installed_on`），`version=2, success=1` → 抽样校验 `chat_history.send_time` 最大值 `2026-12-25 03:45:59 → 2026-12-24 19:45:59`、`user_agreement_consent.valid_from` `15:19:03 → 07:19:03`、`city/school.update_time` `09:xx → 01:xx`，各表行数不变 → 恢复全部服务。回滚可用 `DATE_ADD(..., INTERVAL 8 HOUR)` 或还原备份。

> 说明：按池老师确认的口径，线上全部时间列统一强制 -8h（包括实测原已为 UTC 语义的业务列）；换算后时间语义以本次执行结果为准，后续 P1 代码与前端按 UTC 解释。

### P3 接口契约升级 ✅ 已完成（2026-12-25）

- **全局 JSON 时间契约**：`seen-spring-config` 新增 `SeenJacksonConfig` 并注册到 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`，通过 Jackson 3 `JsonMapperBuilderCustomizer` 全局生效：
  - 出参：`LocalDateTime`（UTC 墙上时间）统一输出 ISO-8601 带 `Z`，如 `2026-12-25T03:45:59Z` / `2026-12-25T03:45:59.123Z`；`LocalDate` 仍为 `YYYY-MM-DD` 纯日期不变；`null` 仍为 `null`。
  - 入参：兼容带 `Z`、带 `±HH:mm` 偏移、无偏移（按 UTC 解释）、空格分隔、纯日期（按当天 UTC 零点）、毫秒时间戳与空串；非法时间抛格式异常映射为 400。
  - 说明：项目内自建 Jackson 2 `ObjectMapper`（大模型客户端、分片上传等）仅处理内部报文，不对外输出时间字段，不受此配置影响。
- **业务时区语义**：`InterpretAgreementServiceImpl` 注入 `Clock`（全局 `Clock.systemUTC()`），时态表 `valid_from/valid_to` 统一按 UTC 写入与比较；`UserPOServiceImpl` 更新/插入时间改用 `SeenTimeUtils.nowUtc()`。
- **前端统一解析**：`seen-font-end` 的 `DateUtil` 统一 `parseServerDateTime`（带偏移按绝对时刻、无偏移按 UTC）、`formatInZone`、`toUtcIso`、`createLocalDate`、`formatDateOnly`，新增 `parseDateOnly` 与组件改造（生日纯日期不再经 `new Date("YYYY-MM-DD")` 跨时区错一天）。
- **测试与抓包**：
  - `SeenJacksonConfigTest` 4 例、`SeenHttpTimeContractTest` 2 例（MockMvc 走 Spring MVC 的 `JacksonJsonHttpMessageConverter` 抓取真实 HTTP 报文）：GET 响应 `sendTime/updateTime/expireTime` 全部带 `Z`、`birthDate` 保持 `1999-01-01`、`nullTime` 为 `null`；POST 入参 `+08:00` / `-05:00` / 无偏移 / 纯日期均正确换算为 UTC 并带 `Z` 回显。
  - `InterpretAgreementServiceImplTest` 使用固定 `Clock`（带上海时区）验证落库仍为 UTC；`date-util.spec.ts` 覆盖前端各解析/格式化分支（27→33 例全过）。
  - 本地启动实测（`chixuehui` profile）：登录后 `POST /seen/rest-v1/user/self-info/self-time-zone` 返回 `null`；`save-time-zone?timeZone=+08:00` 返回 `时区不合法`；保存 `Asia/Shanghai` 后 `GET /seen/rest-v1/user/info/self-user-info` 返回 `"timeZone":"Asia/Shanghai"`，库内 `user.time_zone` 同步；传空串恢复 `NULL`；纯日期接口 `birthDate` 为纯日期字段。

### P4 全球化能力 ✅ 已完成（当前代码范围，2026-12-25）

- **用户资料 `time_zone`**：新增 Flyway `V3__add_user_time_zone.sql`（不修改 V1/V2），为 `user` 表增加 `time_zone varchar(64) NULL`；`UserService/UserPOServiceImpl` 新增 `userIdToTimeZone`、`setTimeZone`，校验只接受 IANA 时区名（拒绝 `+08:00`、`CST` 等偏移/缩写，空白存 `NULL` 表示跟随设备）。
- **接口**：`UserController` HTTP 接口新增 `userId-to-time-zone`、`set-time-zone`；`SelfInfoController` 新增 `POST self-time-zone`、`POST save-time-zone`；`GET self-user-info` 返回 `UserInfo.timeZone`。
- **前端**：
  - 新增 `src/main/ts/util/time-zone-util.ts`：设备时区探测、IANA 校验、本地缓存（`seen-time-zone`）、`formatDateTime` 按用户生效时区调用 `DateUtil.formatInZone`，全部有单测（`time-zone-util.spec.ts` 6 例）。
  - 登录成功自动同步：服务端已有时区则缓存本地，未设置时上报设备时区（`LoginPage.vue`）。
  - 设置页新增「时区」项（`SettingPage.vue`）：跟随设备（显示设备探测值）/ 常用 IANA 时区 / 自定义输入，保存写入服务端并同步本地缓存；好友申请页时间展示改用 `TimeZoneUtil.formatDateTime`。
- **业务日界与定时任务**：
  - `SeenTimeUtils` 新增 `isValidTimeZone`、`isValidTimeZoneOrBlank`、`resolveZone`、`todayInZone`、`startOfDayUtc`、`endOfDayExclusiveUtc`：按用户时区的某天换算为 UTC 半开区间 `[start, end)`，跨日界与 DST（纽约 2026-03-08 为 23 小时日、2026-11-01 为 25 小时日）均由时区规则计算，查询侧使用 `col >= start AND col < end` 避免 `DATE(col)` 索引失效。
  - 单测 `SeenTimeUtilsTest` 新增 7 例（共 12 例）：`-11`（Pacific/Pago_Pago）与 `+14`（Pacific/Kiritimati）同一日历日 UTC 起点相差 25 小时、同一瞬间分属不同当地日、DST 切换日区间长度 23/25 小时。
  - **说明**：当前代码库中不存在业务统计接口、管理端报表与 `@Scheduled` 定时任务（全仓检索确认），因此无法实际跑「今天发消息→今天统计命中」接口与预约场景；已在工具层与单测层用 `-11/+14` 账号时区和 DST 切换日覆盖该算法，后续新增统计/预约/定时任务时直接复用 `SeenTimeUtils` 日界方法，并在定时任务上显式指定 `zone`。
- **实测**：本地 `chixuehui` profile 启动 `seen-service` 自动执行 V3（`flyway_schema_history` 版本 3 成功），`user` 表新增 `time_zone` 列；启动本地 `seen-user` 后完成上述时区接口端到端校验（保存/读取/非法拒绝/清空恢复），测试后已将本地测试账号时区恢复为 `NULL`。

---

## 7 常见坑清单

1. **`serverTimezone` 不等于会话时区**：只设 `connectionTimeZone=UTC` 不会让 MySQL `CURRENT_TIMESTAMP` 变 UTC，必须 `forceConnectionTimeZoneToSession=true` 或连接初始化 SQL。
2. **`datetime` 与 `timestamp` 语义不同**：前者不自动转换（值原样），后者按会话时区自动转换；混用最容易出现「同表两种时区」。
3. **Docker 默认 UTC + 开发机 CST**：最隐蔽的差异，测试通过不代表线上正确。
4. **JS `new Date("YYYY-MM-DD")`**：按 UTC 解析，纯日期必须用 `createLocalDate`。
5. **`LocalDateTime` 进 JSON**：丢偏移，接收端无法知道时区；对外必须 `Instant` / 带偏移。
6. **Jackson 2 与 3 并存**：Boot 4 自动配置 Jackson 3，自建 `ObjectMapper` 不受 Spring 配置影响，需单独注册 `JavaTimeModule`。
7. **定时任务 / JVM 默认区漂移**：容器换代后时区变了，历史 cron 行为跟着变。
8. **DST**：本地时间 02:30 在切换日可能不存在或出现两次；存 `Instant` 可规避，按本地日切报表必须用 `ZoneRules`。
9. **查询用 `DATE(col)` / `HOUR(col)`**：索引失效且按会话时区裁剪，跨时区统计必错。
10. **`TimeZone.setDefault(UTC)` 是全局副作用**：单测里若改默认时区，需保存原值并在 `finally` 恢复。

---

池老师出品
