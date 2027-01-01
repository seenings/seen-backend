# seen-backend 后端项目说明

> **池老师出品** — 「转觅」（SEEN）社交应用的后端服务集群：Java 25 + Spring Boot 4.2.1，Maven 多模块工程，覆盖网关、业务服务、分域数据库层与分布式中间件。

简体中文 | [English](README.en.md)

> **文档约定**：本文件与 [README.en.md](README.en.md) 为双语对照文档，章节编号、段落、表格行与链接一一对应；修改其中一份时必须同步修改另一份。本文件只做项目介绍，环境配置、构建、部署、发布命令见 [HELP.md](HELP.md)。

## 1 项目定位

| 项目属性 | 内容 |
|---|---|
| 所属产品 | 转觅（SEEN）社交应用后端 |
| 工程坐标 | `io.github.seenings:seen-backend` |
| 当前版本 | `0.1.108`（与前端 `seen-font-end` 共用版本号，统一由环境变量 `SEEN_VERSION` 控制） |
| 技术底座 | Java 25 + Spring Boot 4.2.1 + Spring Cloud 2026.0.1 + Spring AI 2.1.0 |
| 工程形态 | Maven 多模块（公共能力 / 微服务能力 / 分域数据库 / 业务服务 / 网关） |
| 配套工程 | 前端 [seen-font-end](../seen-font-end/README.md)、本地中间件编排 [local-config](../local-config/README.md) |
| 作者 | 池老师 |

## 2 模块结构

| 模块 | 路径 | 职责 |
|---|---|---|
| seen-service | `seen-service/` | 业务服务启动模块，聚合各领域 Controller / Service |
| seen-common | `seen-common/` | 公共能力：`seen-api` 接口定义、`seen-core` 核心模型与工具、`seen-extra` 扩展能力、`seen-spring-config` Spring 公共配置 |
| seen-micro | `seen-micro/` | 微服务能力：`seen-calc` 计算服务、`seen-socket` 长连接（聊天消息与输入草稿 SSE 推送） |
| seen-micro-database | `seen-micro-database/` | 分域数据库访问层：`seen-article` 文章、`seen-busi` 业务、`seen-chat` 聊天、`seen-coin` 玫瑰币、`seen-file` 文件、`seen-middle` 中间层、`seen-other` 其他、`seen-school` 学校、`seen-user` 用户 |
| seen-gateway | `seen-gateway/` | 路由网关：Spring Cloud Gateway（WebFlux）+ ZooKeeper 服务发现，统一入口与路由转发 |

## 3 业务规则

1. 随机抽取 10 人数据；
2. 次日重新随机抽取人员；
3. 聊天对话解读：只取最近 12 条文字消息，由本机/服务端 Ollama 大模型引用古文并标明篇段出处，解读对话背后的含义；对话为英文时改引英文古典名句，出处精确到幕/场、章、节、段；逐条解读必须覆盖最新一条消息，模型漏掉时自动附带纠正提示重试一次；
4. 解读隐私协议同意：用户同意《对话古文解读隐私保护协议》后写入 `user_agreement_consent` 时态表（`valid_from / valid_to` 区间，仅追加不覆盖历史，支持任意时间点回溯），版本升级时关闭旧区间并新增新版本记录；该表由 Flyway 迁移脚本管理（`seen-service/src/main/resources/db/migration/V1__create_user_agreement_consent.sql`），后续表结构变更只新增更高版本脚本，不修改已发布脚本。
5. 时间与时区：数据库、业务与接口统一按 UTC 绝对时刻处理，JSON 时间字段统一输出带 `Z` 的 ISO-8601（入参兼容带偏移、无偏移与纯日期）；用户时区偏好存 `user.time_zone`（IANA 时区名，由 `V3__add_user_time_zone.sql` 迁移新增），业务日界按用户时区换算，详见 [TIMEZONE.md](TIMEZONE.md)。
6. 聊天输入草稿实时同步：`POST /seen/sse-v1/chat/two-chat/typing`（请求体 `{toUserId, text}`，需登录令牌）由 `seen-socket` 校验后把输入文字去首尾空白并截断到 500 字符，不落库，加入接收方内存队列后经既有 SSE 长连接以命名事件 `typing` 推送 `{fromUserId, text}`；单接收方队列积压达到 16 条时清空旧草稿只保留最新一条；消息 ID 推送仍走默认事件，旧客户端不受影响；接收方前端据此在输入栏上方实时展示对方正在输入的文字。
7. 公司名称词库与输入联想：每周定时（`seen.company-config.hot-refresh-cron`，默认周一 03:00）抓取国家企业信用信息公示系统企业热搜榜并解析企业名称，写入 `company_name` 表（`V7__company_name_dictionary.sql` 新建，`source` 区分 `HOT`/`USER`，`company_name` 唯一）后重建 Redis 有序集合 `seen:company:names`（默认有效期 8 天）；联想接口 `GET /seen/rest-v1/user/company-name/suggest?keyword=` 关键字为空直接返回空列表不访问缓存，否则从前缀优先、包含其次匹配并限量返回；缓存键缺失/过期时从 MySQL 回填，Redis 异常时降级查 MySQL；用户确认的公司名称经 `POST /seen/rest-v1/user/company-name/record?companyName=` 收录，词库不存在时写入 Redis 并异步落库 MySQL（幂等，只保留用户录入词）；`POST /seen/rest-v1/user/company-name/hot-list/refresh` 可手动触发刷新；抓取失败或解析为空时保留旧词库与旧缓存并返回明确错误。

## 4 技术栈与分布式中间件

| 中间件 | 用途 | 本地编排 |
|---|---|---|
| MinIO | 分布式文件存储 | 已编排（`local-config/docker-compose.yaml`） |
| MySQL | 关系型持久化数据库 | 已编排 |
| Redis | 分布式缓存 | 已编排 |
| ZooKeeper | 分布式注册中心（网关服务发现） | 已编排 |
| Kafka | 分布式消息队列 | 技术储备，暂未纳入本地编排 |
| 大模型：Ollama（开发与线上，`qwen3.5:0.8b`） | 聊天对话古文解读（OpenAI 兼容 `/chat/completions`）；本地经 `local-config/common-chixuehui.yml` 固定走本机 `http://localhost:11434/v1`，线上经 `ARK_AI_*` 环境变量走 `shared` 网络内 Ollama 容器 `http://ollama:11434/v1`，无需密钥 | 本地需本机安装运行；线上由 `home-deploy/ai` 编排 `ollama/ollama:0.40.26`，映射 `11434:11434`，不纳入 seen-page 编排 |

## 5 架构与存储约定

### 5.1 架构变更计划

除非上线前存在功能无法实现，正式商业上线不修改现有技术架构。

### 5.2 数据库存储设计新思路

1. 区块链式存储：小粒度完整留存全量历史数据；
2. 时态数据存储方案：支持数据时间回溯。

民政部行政区划直连（国家地名信息库发布页）＋ Redis 缓存及居住地/出生地新旧兼容方案见 `docs/administrative-division-master-data-plan.md`；用户侧只读 Redis，源站异常自动降级旧版省市。

### 5.3 图片处理规范

1. WebP 格式图片不做二次压缩；
2. 当前图片压缩存在较多缺陷，需重新梳理优化方案。

### 5.4 文件存储规则

1. 照片 ID 与文件 ID 保持一一对应；录音上传采用与照片一致的存储模式，通过 `voice.file_id` 关联 `file` 表，`file` 表统一记录存储类型（MinIO）、对象路径与文件名（`V4__voice_file_minio.sql` 迁移新增 `file_id`）；
2. 图片与录音统一存入 MinIO（图片桶 `seen-photo`、语音桶 `seen-voice`），读取统一通过 `/seen/rest-v1/file/file-content/photo-id-to-resources` 与 `/seen/rest-v1/file/file-content/voice-id-to-resources` 资源接口按流输出并走令牌校验；不再提供本地目录映射为 URL 的静态访问模式（已移除 `/seen/photo-v1/`、`/seen/voice-v1/` 映射）；
3. 照片上传支持分片上传：不显式配置 `spring.servlet.multipart`，沿用 Spring Boot 默认上限（单文件 1MB）；`/seen/rest-v1/photo/photo/upload` 保留整文件直传（仅用于不超过 1MB 的小文件与旧版客户端），前端对超过 1MB 的文件调用 `/seen/rest-v1/photo/photo/chunk/init` → `chunk/upload` → `chunk/merge` 三步完成上传，分片大小收敛在 256KB~1MB（默认 512KB，单个分片请求始终不超过默认 multipart 上限）；分片暂存于照片目录同级 `.photo-chunk/`，合并校验大小一致后上传 MinIO 并写入照片记录，成功后清理分片，超过 24 小时未完成的会话在下次初始化时自动清理；超过默认上限的整文件请求由全局异常处理返回「文件过大，请使用分片上传」。
4. 历史本地录音兜底迁移：`seen-service` 启动时扫描 `voice.file_id IS NULL` 且 `deleted = 0` 的历史记录，本地 `voice-path` 下文件仍存在则自动上传到 MinIO（对象名沿用历史路径）、写入 `file` 表并回填 `voice.file_id`，幂等可重复执行；本地文件已丢失的记录无法恢复，保留原状并由前端按加载失败降级展示「录音加载失败」，不阻断服务启动。

### 5.5 分布式中间件部署规范

内网环境部署中间件时，通过自定义宣告域名 + 端口进行服务访问控制。

### 5.6 短信验证码登录规则

1. 默认关闭短信验证码功能：`seen.sms-config.enabled` 默认 `false`，登录校验直接放行（手机号直接登录），发送验证码接口返回「短信验证码登录未开启」；正式上线需要验证码登录时在部署环境配置 `SEEN_SMS_ENABLED=true` 及阿里云短信参数即可开启，无需改代码；
2. 阿里云短信实现：`SmsSender` 接口 + `AliyunSmsSender`（调用 `SendSms` 2017-05-25，HMAC-SHA1 RPC 签名，表单 POST），配置项 `seen.sms-config.access-key-id / access-key-secret / sign-name / template-code / endpoint / region-id` 支持环境变量 `ALIYUN_SMS_ACCESS_KEY_ID / ALIYUN_SMS_ACCESS_KEY_SECRET / ALIYUN_SMS_SIGN_NAME / ALIYUN_SMS_TEMPLATE_CODE / ALIYUN_SMS_ENDPOINT / ALIYUN_SMS_REGION_ID`，模板变量固定为 `code`；密钥只保留在后端配置，不下发前端、不写入日志；
3. 开启后验证码为 `SecureRandom` 生成 6 位数字，注册后 5 分钟有效（`expire-seconds`）、同手机号 60 秒内仅可发送一次（`send-interval-seconds`）、单手机号每日上限 10 条（`daily-limit`）、新验证码生成后旧码立即作废；校验时验证手机号+`smsId`+验证码+未过期+未使用，成功后立即标记已使用防重放，连续失败达到 5 次（`max-attempts`）自动作废；短信服务商发送失败时立即作废本次生成记录并返回「验证码发送失败，请稍后重试」；
4. `sms_code` 表由 Flyway `V5__sms_code_verification.sql` 新增 `expire_time`（过期时间）、`used`（是否已使用）、`attempts`（失败次数）列及 `(phone, update_time)` 索引；手机号格式限定中国大陆 11 位手机号。

### 5.7 邮箱验证码注册/登录规则

1. 登录页默认提供邮箱验证码注册/登录：`POST /seen/public-v1/login/email/send-code?email=...` 发送验证码并返回 `codeId`，`POST /seen/public-v1/login/email` 提交 `{email, codeId, code}`；邮箱统一去首尾空白并转小写，首次登录自动创建仅带邮箱的用户（同时初始化玫瑰币账户、记录注册业务与注册赠币任务），已存在邮箱直接登录并写入 `seen-token` 响应头；
2. 发送通道：`EmailSender` 接口 + `SmtpEmailSender`（Spring `JavaMailSender`，发件人取自 `spring.mail.username` 以匹配 SMTP 授权账号）；SMTP 配置位于 `spring.mail.*`，默认 `smtp.163.com:465`、账号 `qazcxh@163.com`、密码只从环境变量 `QAZCXH_163_COM_MAIL_PASSWORD` 读取（可用 `MAIL_HOST / MAIL_PORT / MAIL_USERNAME` 覆盖）；`seen.mail-config.enabled` 默认 `true`，`seen.mail-config.mock-enabled`（环境变量 `SEEN_MAIL_MOCK_ENABLED`）默认 `false`，置 `true` 时仅把验证码写入日志不真实发信，供本地/测试使用；
3. 验证码规则：`SecureRandom` 生成 6 位验证码与 `codeId`，默认 5 分钟有效（`expire-seconds`）、同邮箱 60 秒发送间隔（`send-interval-seconds`）、单邮箱每日 10 条（`daily-limit`）、新码生成后旧码作废；校验核对邮箱+`codeId`+验证码+未过期+未使用，成功后原子标记已使用防重放，连续失败 5 次（`max-attempts`）作废；发信失败立即作废本次记录并返回「验证码发送失败，请稍后重试」；邮箱格式与长度（≤128）前后端一致校验，日志只记录脱敏邮箱；
4. `user` 表由 Flyway `V6__email_code_and_user_email.sql` 新增 `email` 列与唯一索引并放开 `phone` 非空约束；同时新建 `email_code` 表（`email / code_id / code / expire_time / used / attempts / update_time` 及 `(email, update_time)` 索引）；
5. `JavaMailSender` 由 `MailSenderConfig` 兜底提供（`@ConditionalOnMissingBean`，默认 `spring.mail.*` 为 `smtp.163.com:465`、UTF-8、`mail.smtp.auth=true`、`mail.smtp.ssl.enable=true`），自动配置缺失时仍能启动发信。

### 5.8 公司名称词库与联想

1. 存储：`company_name`（`id / company_name / source / score / update_time`，`company_name` 唯一）由 `V7__company_name_dictionary.sql` 建立；`source` 取 `HOT`（热搜）或 `USER`（用户录入，`score=0`）；热量分值为排名换算，越靠前分值越高；
2. 抓取：`CompanyHotListFetcher` 优先使用 JDK `HttpClient` 请求热搜榜页面（默认 `seen.company-config.hot-list-url`），带浏览器 UA、gzip 解压、按响应头/META 识别字符集并重试；识别到加速乐/环境校验等挑战页（已含 `week_div`/`day_div`/`class="co1"` 的真实页面不因内置防爬脚本误判）时按失败处理，不写入脏数据；配置 `render-url` 后直连失败自动回退无头浏览器渲染侧车（部署仓库 `render-sidecar/`，Chromium 执行 WAF 挑战后返回最终 HTML，请求附带编码后的 `url` 参数，单次调用、渲染超时单独配置），两者均失败才报错并保留旧词库；`CompanyHotListParser` 优先解析周热搜区域 `div.co1`，兜底解析 `div.ellipsis` 并校验企业后缀关键字，统一做 HTML 实体、Unicode 转义与空白归一化，UI 文案（热搜榜、首页等）列入黑名单；
3. 缓存：`RedisCompanyNameCache` 以 ZSet `seen:company:names` 存全量词库（分数为热度），写入时保证键有 TTL（`cache-ttl-seconds`，默认 691200 秒）；读路径先判断键是否存在，缺失/过期时加锁从 MySQL 全量重建，Redis 异常时直接查询 MySQL；
4. 用户录入：`recordUserCompany` 归一化并校验长度（≤100，不含尖括号）后 `ZADD`（已存在则不新增），新写入或 Redis 异常时通过 `@Async("companyPersistExecutor")` 线程池异步调用 `insertUserIfAbsent` 幂等落库，异常只记日志不影响接口返回；
5. 配置项（`seen.company-config`，支持同名环境变量）：`hot-refresh-enabled`（`SEEN_COMPANY_HOT_REFRESH_ENABLED`）、`hot-list-url`（`SEEN_COMPANY_HOT_LIST_URL`，可指向可访问的镜像地址）、`hot-refresh-cron`（`SEEN_COMPANY_HOT_REFRESH_CRON`）、`cache-ttl-seconds`（`SEEN_COMPANY_CACHE_TTL_SECONDS`）、`suggest-limit`（`SEEN_COMPANY_SUGGEST_LIMIT`，默认 10）、`fetch-timeout-seconds`（`SEEN_COMPANY_FETCH_TIMEOUT_SECONDS`）、`fetch-retry-times`（`SEEN_COMPANY_FETCH_RETRY_TIMES`）、`fetch-retry-interval-millis`（`SEEN_COMPANY_FETCH_RETRY_INTERVAL_MILLIS`）、`render-url`（`SEEN_COMPANY_RENDER_URL`，为空不启用，支持 `{url}` 占位符）、`render-timeout-seconds`（`SEEN_COMPANY_RENDER_TIMEOUT_SECONDS`，默认 60）。

### 5.9 MySQL 分库管理（灰度能力）

1. 唯一表归属清单为 `scripts/db-split/ownership.json`，共 59 张表、10 个服务库；`seen-service` 仅拥有登录、协议和公司词库四张表，`user_info` 归 `seen-user`，`voice`/`file` 归 `seen-file`，`tag_parent` 归 `seen-article`。
2. 各微服务新增 `db/migration-split/V1__baseline.sql`，Flyway 开关默认关闭以兼容旧 `seen` 单库；历史数据导入后将 `SEEN_FLYWAY_BASELINE_VERSION` 设为 1，空库使用 0 创建基线。`seen-service` 通过 `SEEN_FLYWAY_LOCATIONS=classpath:db/migration-split` 和 `SEEN_SQL_INIT_MODE=never` 停止旧全库初始化。
3. `scripts/db-split/mysql_split.py` 提供只读盘点、按服务导出、空库导入、逐表指纹核对和授权 SQL 生成；不删除旧库，默认不执行生产切库。
4. 当前阻塞项：`seen-service` 仍直接读取 `user_info`、`voice`、`file`、`tag_parent`，必须改为服务间接口或明确只读数据权限后才能激活严格一服务一库；全量扫描未发现原生 SQL JOIN 或 `@Transactional` 跨表事务。

池老师出品

## 6 原生镜像（GraalVM Native）支持

本项目支持三种原生构建能力：

1. Cloud Native Buildpacks 轻量容器镜像；
2. Native Build Tools 独立原生可执行文件；
3. 原生镜像单元测试（`nativeTest`）。

具体命令见 [HELP.md](HELP.md) 第五节。

## 7 Maven 父 POM 继承说明

Maven 机制会自动继承父 POM 配置（license、developers 等），当前子项目 POM 做了空覆盖屏蔽继承。若更换父工程并需要继承父配置，删除子 POM 内空覆盖节点即可。

## 8 业务问题记录表

| 序号 | 业务项描述 | 解决方案 |
|---|---|---|
| 1 | 数据库自增 ID 失效 | 清理数据库存储介质 |
| 2 | 业务交易缺少类型，一笔业务关联多币种交易 | 待完善 |
| 3 | 同意好友申请是否发放玫瑰币 | 待完善 |
| 4 | 根据 URL 生成二维码链接 | 待完善 |
| 5 | SSE 绘画长连接：注销需断开连接；打开聊天窗口需校验会话 | 待完善 |

## 9 项目基础信息

### 包名说明

项目原始包名 `io.github.seenings.demo-home` 非法，自动替换为 `io.github.seenings.demo_home`。

### 参考文档

1. [Apache Maven 官方文档](https://maven.apache.org/guides/index.html)
2. [Spring Boot Maven 插件文档](https://docs.spring.io/spring-boot/3.4.1/maven-plugin)
3. [OCI 容器镜像构建](https://docs.spring.io/spring-boot/3.4.1/maven-plugin/build-image.html)
4. [GraalVM Native 镜像开发指南](https://docs.spring.io/spring-boot/3.4.1/reference/packaging/native-image/introducing-graalvm-native-images.html)
5. [响应式 Web 开发](https://docs.spring.io/spring-boot/3.4.1/reference/web/reactive.html)

### 开发示例教程

[构建响应式 REST 服务](https://spring.io/guides/gs/reactive-rest-service/)

### 扩展配置参考

[AOT 编译插件配置](https://docs.spring.io/spring-boot/3.4.1/how-to/aot.html)

## 10 文档导航

| 文档 | 用途 |
|---|---|
| [README.md](README.md) | 项目介绍（简体中文，本文件） |
| [README.en.md](README.en.md) | Project introduction (English) |
| [HELP.md](HELP.md) | 操作手册：环境准备与版本管理（一键执行）、Git 发布、站点文档发布、GPG 签名、原生镜像构建命令 |
| [TIMEZONE.md](TIMEZONE.md) | 时区与全球化处理方案：现状诊断、数据建模、各层规则、分阶段迁移路线 |

---

池老师出品
