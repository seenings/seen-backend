# 行政区划直连＋Redis 缓存与居住地/出生地接入方案

> 状态：已实施（直连民政部发布页 + Redis 缓存，已兼容旧省市数据）
> 适用范围：`seen-backend`、`seen-font-end`、`home-deploy/chixuehuidocker/seen-page`
> @author 池老师｜池老师出品

## 1. 背景与权威口径

依据《行政区划代码管理办法》（民政部令第 79 号，2025-09-01 施行）：

- 第 5 条：省、地、县三级代码由国务院民政部门确定；乡级代码由省级民政部门确定。
- 第 7～10 条：省、地、县为 6 位数字码；乡级为 9 位数字码，前 6 位为所属县级代码。
- 第 16 条：国务院民政部门每年 1 月通过国家地名信息库发布截至上一年度末全国全量代码；省级民政部门每年 1 月、7 月发布本地区乡级代码。
- 官方发布页：<https://dmfw.mca.gov.cn/XzqhVersionPublish.html>。

2027 年 1 月发布的是截至 **2026-12-31** 的全国全量代码；页面当前锚点为 `Xzqh20251231`。本方案直连发布页自动识别当前 `tableName`，也支持 `SEEN_ADMIN_DIVISION_SOURCE_TABLE` 手工锁定版本。

## 2. 改造前现状

| 层 | 原实现 | 问题 |
|---|---|---|
| 数据库 | `seen.province(id, code, name)`、`seen.city(id, code, name, province_code)`，种子为 2021 年数据 | 仅省/地两级聚合项，缺县级；无版本口径 |
| 用户资料 | `user_birth_place(province_id, city_id)`、`user_current_residence(province_id, city_id)` | 存自增 ID，无法表达 6/9 位法定代码 |
| 后端 | `seen-other` 的 `HttpProvinceService` / `HttpCityService`；`seen-service` 的 `to-province-and-city` | 依赖旧字典表 |
| 前端 | `EditBasicInformation.vue` 的 `cascaderColumns.cities` 驱动两个 `van-picker` | 旧 ID 与旧树强绑定 |
| Redis | 复用已有 `StringRedisTemplate` | 可按版本隔离 key，禁止缓存用户个人地址 |

## 3. 官方页面实测事实

- 发布页 HTML 内含 `let tableName = 'Xzqh20251231'`，每年 1 月更新；`xzqh/getVersionList` 目前返回空数组，因此**优先解析发布页 `tableName`**，兜底版本列表接口与运维锁表配置。
- 分页接口：`POST https://dmfw.mca.gov.cn/xzqh/getCodeList`
  - 必带请求头：`User-Agent: Mozilla/5.0`、`Referer: https://dmfw.mca.gov.cn/XzqhVersionPublish.html`、`X-Requested-With: XMLHttpRequest`、`Content-Type: application/x-www-form-urlencoded; charset=UTF-8`，否则 403。
  - 表单：`tableName`、`type=2`（直属子级）、`parentCode`（右侧补零到 12 位）、`placeCode`、`title`、`pageNum`、`pageSize`。
  - 响应：`{"status":200,"total":N,"data":[{"name":"北京市","code":"110000000","year":0,"level":1,"parentCode":"000000000000"}]}`。
  - 省级共 34 条，其中中国台湾省代码为「资料暂缺」无数字码，因此可归一化省级代码为 33 个；接口返回省/地/县 9 位补零码，按 `level` 归一化为 6 位，乡级归一化为 9 位。
- 省级乡级增量由各省民政厅发布，格式不统一，本期只接全国年度全量省/地/县三层，不猜测各省接口。

## 4. 目标架构（直连 + Redis，无行政区划 MySQL 主表）

```text
民政部 XzqhVersionPublish.html
        │ 直连解析当前 tableName + POST xzqh/getCodeList（低频预热/冷启动）
        ▼
McaAdminDivisionClient（短超时 / 限速 / 失败熔断冷却）
        │ 抓取 → 校验闸门（33~34 省、代码格式、父子完整、行数不低于旧版 95%）
        ▼
AdminDivisionRefreshService（Redis 单飞锁，先写快照/树，最后原子切版本指针）
        │
        ▼
Redis：seen:admin:active-version / snapshot / children / cascader（30 天 / 7 天 TTL）
        │ 用户请求只读 Redis，不直连民政部
        ▼
seen-other.AdminDivisionController → seen-service → seen-font-end
        │ 源站异常且缓存为空时返回空 → 前端自动降级旧版 province/city 数据
```

设计原则：

1. **直连权威源**：表名随发布页自动更新；运维可通过 `SEEN_ADMIN_DIVISION_SOURCE_TABLE` 锁定版本。
2. **Redis 即服务层**：用户选择全部消费 Redis 缓存（快照、子节点、级联树），页面可用性不依赖民政部站点。
3. **稳定性优先**：短超时（10s）、限速（300ms/请求）、失败熔断冷却（300s）、单飞锁（60s）、校验闸门；任一失败保留旧缓存与旧指针，返回空由前端降级旧版省市。
4. **兼容旧数据**：保留 `province_id` / `city_id` 双写，新增 `province_code` / `city_code` / `township_code`；旧数据展示走旧字典，编辑页提示用户确认升级。

## 5. 用户地址表扩展（分库基线 `V2__user_address_codes.sql`）

```sql
alter table user_birth_place
    add column province_code varchar(6) null comment '出生地省级6位代码',
    add column city_code varchar(6) null comment '出生地地/县级6位代码',
    add column township_code varchar(9) null comment '出生地乡级9位代码（可选）';

alter table user_current_residence
    add column province_code varchar(6) null comment '现居住地省级6位代码',
    add column city_code varchar(6) null comment '现居住地地/县级6位代码',
    add column township_code varchar(9) null comment '现居住地乡级9位代码（可选）';
```

| 字段 | 含义 | 示例 |
|---|---|---|
| `province_code` | 省级 6 位码（后四位 0000） | `110000` |
| `city_code` | 用户实际选择的地/县级 6 位码；直辖市选区时直接为县级码 | `110101` |
| `township_code` | 可选乡级 9 位码，前六位必须等于 `city_code` | `110101001` |

新写入按新版代码**双写旧 ID 与 code 列**；读取时 code 优先、旧 ID 兜底。旧记录 `code` 为 NULL，前端据此提示升级。

## 6. Redis 缓存设计

复用 `StringRedisTemplate`，仅缓存官方公开代码与名称，禁止缓存用户个人地址：

| Key | 类型 | 内容 | TTL |
|---|---|---|---|
| `seen:admin:active-version` | String | `versionCode\|sourceTable\|dataCutoff\|cachedAt` | 30 天 |
| `seen:admin:snapshot:{versionCode}` | String(JSON) | 全国省/地/县全量节点 | 30 天 |
| `seen:admin:children:{versionCode}:{parentCode\|ROOT}` | String(JSON) | 直属子节点列表（空列表也缓存，防穿透） | 7 天 |
| `seen:admin:cascader:{versionCode}` | String(JSON) | 省/地/县级联树 | 7 天 |
| `seen:admin:refresh-lock` | String | `SET NX EX` 刷新锁 | 60 秒 |

缓存策略：

1. 读路径先 `active-version` 再对应版本 key；缓存命中时**零外联**。
2. 冷启动缓存为空且允许直连时，单飞刷新一次；失败保留旧缓存并进入熔断冷却。
3. 版本切换只原子更新 `active-version`，旧版本快照保留至 TTL 过期；回滚只需把指针指回旧版本。
4. Redis 异常时安全降级返回空，前端回退旧版省市，不阻断用户编辑与保存。

## 7. 配置与同步流程

`seen-other/src/main/resources/application.yml`（环境变量同名大写）：

| 配置 | 默认值 | 说明 |
|---|---|---|
| `seen.admin-division.enabled` | `true` | 新版行政区划总开关 |
| `seen.admin-division.fetch-enabled` | `true` | 是否允许缓存未命中时直连；关掉后只消费 Redis |
| `seen.admin-division.publish-page-url` | `https://dmfw.mca.gov.cn/XzqhVersionPublish.html` | 版本发布页 |
| `seen.admin-division.source-url` | `https://dmfw.mca.gov.cn/xzqh/getCodeList` | 分页查询接口 |
| `seen.admin-division.version-list-url` | `https://dmfw.mca.gov.cn/xzqh/getVersionList` | 版本列表兜底接口 |
| `seen.admin-division.source-table` | 空 | 手工锁定表名；空则自动解析发布页 |
| `seen.admin-division.refresh-cron` | `0 30 3 * * *` | 每日低频缓存预热 |
| `seen.admin-division.timeout-seconds` | `10` | 单次请求超时 |
| `seen.admin-division.failure-cooldown-seconds` | `300` | 失败熔断冷却 |
| `seen.admin-division.refresh-lock-seconds` | `60` | 单飞锁时长 |
| `seen.admin-division.snapshot-ttl-days` / `children-ttl-days` | `30` / `7` | 缓存保留周期 |

刷新流程：解析表名 → 逐级抓取省/地/县 → 校验闸门 → 写快照、子节点、级联树 → 最后切 `active-version`。失败仅记日志并保留旧缓存，不产生半份数据。

## 8. 接口与前端改造

### 8.1 后端接口

| 方法 | 路径 | 用途 |
|---|---|---|
| GET | `/seen/public-v1/pub/admin-division/cascader-tree` | 新版省/地/县级联树（Redis） |
| GET | `/seen/public-v1/pub/admin-division/active-version` | 当前版本与数据截止日期 |
| GET | `/seen/public-v1/pub/admin-division/children?parentCode=` | 按父码懒加载子级 |
| GET | `/seen/public-v1/pub/admin-division/resolve?code=` | 6/9 位码解析节点 |
| POST | `/seen/public-v1/pub/admin-division/import-version` | 运维手工刷新指定发布版本 |
| POST | `/seen/rest-v1/user/.../setByCode` | 保存新版代码并双写旧 ID |
| GET | `/seen/rest-v1/user/.../userIdToProvinceCode` 等 | 读取用户新版代码 |

旧接口 `/seen/public-v1/pub/province/to-province-and-city` 与 `BasicInformation.currentResidence` / `birthPlace` 字段保持不变。

### 8.2 前端交互（`EditBasicInformation.vue`）

- 进入编辑页优先加载新版级联树；为空或失败自动降级旧版 `to-province-and-city`。
- 用户现有地址若无新版 code，页面显示提醒条「您有旧版省市区数据，建议更新为民政部最新行政区划」并提供「去更新」入口；点击即打开新版选择器，确认后按新版代码保存。
- 新修改/新增的居住地与出生地默认使用新版代码保存；展示时新版代码优先、旧 ID 兜底。
- 纯逻辑封装在 `src/main/ts/util/consumer/admin-division-util.ts`，单测 `src/test/ts/admin-division-util.spec.ts`。

## 9. 合规与隐私

- 行政区划代码是国家主数据，直连公开页面并缓存于 Redis；用户出生地、现居住地属于个人信息，遵循隐私政策中的用途告知、同意与最小必要原则，不得二次转售。
- Redis 仅存官方主数据；用户地址仅存 MySQL 业务表，且仅保存用户主动选择的代码。
- 涉及中国香港、中国澳门、中国台湾的条目按官方名称与代码展示，对外文案统一使用「中国香港 / 中国澳门 / 中国台湾」。
- 遵守官方发布频率与限速；仅取公开行政区划代码，不抓取个人地名详情，不绕过验证机制。

## 10. 稳定性保障、灰度与回滚

| 风险 | 应对 |
|---|---|
| 民政部站点宕机/超时/403 | 缓存优先零外联；短超时 + 2 次重试 + 300s 熔断冷却；返回空由前端降级旧版省市 |
| 并发用户同时触发冷启动刷新 | Redis `SET NX EX` 单飞锁，仅一个实例直连 |
| 页面结构或接口返回异常 | 校验闸门（33~34 省、代码格式、父子引用、行数 ≥ 旧版 95%）拒绝覆盖旧缓存 |
| Redis 失效/异常 | 安全降级旧版省市；下次预热自动重建缓存 |
| 新版发布表名变化 | 自动解析发布页 `tableName`；必要时用 `SEEN_ADMIN_DIVISION_SOURCE_TABLE` 锁定 |
| 旧 ID 与新版代码不一致 | 双写兼容；用户可在编辑页主动确认升级 |

回滚：将 `seen:admin:active-version` 指回上一版本（或设 `SEEN_ADMIN_DIVISION_ENABLED=false` 完全回退旧版省市）；用户地址新旧列并存，无需回滚表结构。

池老师出品
