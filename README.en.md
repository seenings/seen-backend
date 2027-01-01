# seen-backend Project Overview

> **Produced by 池老师** — Backend service cluster of the "转觅" (SEEN) social app: Java 25 + Spring Boot 4.2.1, a multi-module Maven project covering the gateway, business services, domain-specific database layer, and distributed middleware.

[简体中文](README.md) | English

> **Document convention**: This file and [README.md](README.md) are bilingual counterparts. Section numbers, paragraphs, table rows, and links correspond one-to-one; whenever either file is changed, the other must be updated in sync. This file is the project introduction only — for environment setup, build, deployment, and release commands see [HELP.md](HELP.md).

## 1 Project Overview

| Attribute | Content |
|---|---|
| Product | Backend of the "转觅" (SEEN) social app |
| Coordinates | `io.github.seenings:seen-backend` |
| Current version | `0.1.108` (shared with the frontend `seen-font-end`, controlled by the `SEEN_VERSION` environment variable) |
| Tech baseline | Java 25 + Spring Boot 4.2.1 + Spring Cloud 2026.0.1 + Spring AI 2.1.0 |
| Project form | Multi-module Maven (shared capabilities / microservice capabilities / domain databases / business services / gateway) |
| Companion projects | Frontend [seen-font-end](../seen-font-end/README.en.md), local middleware orchestration [local-config](../local-config/README.en.md) |
| Author | 池老师 |

## 2 Module Structure

| Module | Path | Responsibility |
|---|---|---|
| seen-service | `seen-service/` | Business service bootstrap module, aggregating controllers and services of every domain |
| seen-common | `seen-common/` | Shared capabilities: `seen-api` interface definitions, `seen-core` core models and utilities, `seen-extra` extension capabilities, `seen-spring-config` shared Spring configuration |
| seen-micro | `seen-micro/` | Microservice capabilities: `seen-calc` calculation service, `seen-socket` long-lived connections (SSE push for chat messages and typing drafts) |
| seen-micro-database | `seen-micro-database/` | Domain-specific database access layer: `seen-article` articles, `seen-busi` business, `seen-chat` chat, `seen-coin` rose coins, `seen-file` files, `seen-middle` middleware layer, `seen-other` others, `seen-school` schools, `seen-user` users |
| seen-gateway | `seen-gateway/` | Routing gateway: Spring Cloud Gateway (WebFlux) + ZooKeeper service discovery, single entry point and route forwarding |

## 3 Business Rules

1. Randomly draw the data of 10 users;
2. Re-draw users randomly on the next day;
3. Chat dialogue interpretation: only the latest 12 text messages are sent to the local/server-side Ollama model, which cites classical Chinese quotations with chapter/passage sources to explain the meaning behind the conversation; for English conversations it cites classical English literature instead, with sources precise to act/scene, chapter, verse or paragraph; the itemised interpretation must cover the latest message, and if the model misses it the backend retries once with an explicit correction reminder;
4. Interpretation privacy agreement consent: once the user accepts the Dialogue Interpretation Privacy Agreement, the consent is stored in the `user_agreement_consent` temporal table (`valid_from / valid_to` periods, append-only history for time-travel queries); when the agreement version changes the old period is closed and a new record is appended; the table is managed by a Flyway migration script (`seen-service/src/main/resources/db/migration/V1__create_user_agreement_consent.sql`), and future schema changes must add a higher-version script instead of editing a released one.
5. Time and time zones: the database, business logic and APIs all work with UTC instants, and JSON time fields are serialised as ISO-8601 with `Z` (requests accept offset, offset-less and date-only values); each user's time-zone preference is stored in `user.time_zone` (IANA name, added by the `V3__add_user_time_zone.sql` migration) and business day boundaries are converted using the user's time zone; see [TIMEZONE.md](TIMEZONE.md).
6. Real-time chat typing draft sync: `POST /seen/sse-v1/chat/two-chat/typing` (body `{toUserId, text}`, login token required) is handled by `seen-socket`, which trims the text and truncates it to 500 characters without persistence, queues it per recipient in memory and pushes `{fromUserId, text}` over the existing SSE connection as a named `typing` event; when a recipient's queue reaches 16 pending drafts it is cleared and only the latest is kept; message ID pushes keep using the default event so old clients are unaffected; the receiving frontend renders the peer's live draft above the input bar.
7. Company-name dictionary and suggestions: every week (cron `seen.company-config.hot-refresh-cron`, default Monday 03:00) the service fetches the enterprise hot-search list from the National Enterprise Credit Information Publicity System, parses company names, stores them in the `company_name` table (created by `V7__company_name_dictionary.sql`; `source` is `HOT` or `USER` and `company_name` is unique) and rebuilds the Redis sorted set `seen:company:names` (default TTL 8 days); `GET /seen/rest-v1/user/company-name/suggest?keyword=` returns an empty list without touching the cache when the keyword is empty, otherwise matches prefix-first then substring and returns a limited number of names; a missing/expired cache key is refilled from MySQL, and Redis failures fall back to MySQL queries; a company name confirmed by a user is recorded via `POST /seen/rest-v1/user/company-name/record?companyName=`, which writes it to Redis and persists it asynchronously and idempotently to MySQL when absent; `POST /seen/rest-v1/user/company-name/hot-list/refresh` triggers a manual refresh; fetch failures or empty parse results keep the old dictionary and cache and return a clear error.

## 4 Tech Stack and Distributed Middleware

| Middleware | Purpose | Local orchestration |
|---|---|---|
| MinIO | Distributed file storage | Orchestrated (`local-config/docker-compose.yaml`) |
| MySQL | Relational persistent database | Orchestrated |
| Redis | Distributed cache | Orchestrated |
| ZooKeeper | Distributed registry (gateway service discovery) | Orchestrated |
| Kafka | Distributed message queue | Reserved, not yet in local orchestration |
| LLM: Ollama (dev and production, `qwen3.5:0.8b`) | Dialogue interpretation with classical quotations (OpenAI-compatible `/chat/completions`); development is pinned to local `http://localhost:11434/v1` through `local-config/common-chixuehui.yml`, while production reaches the Ollama container at `http://ollama:11434/v1` on the `shared` network via `ARK_AI_*` environment variables, with no API key | Locally installed and run on the host; in production orchestrated by `home-deploy/ai` as `ollama/ollama:0.40.26` with `11434:11434`, outside the seen-page compose |

## 5 Architecture and Storage Conventions

### 5.1 Architecture Change Plan

Unless a feature cannot be implemented before launch, the existing technical architecture will not be changed after commercial launch.

### 5.2 New Ideas for Database Storage Design

1. Blockchain-style storage: retain the full history at a fine granularity;
2. Temporal data storage: support data time travel (point-in-time query).

The direct-connect Ministry of Civil Affairs administrative-division (National Place Name Information Bank publish page) + Redis cache design and residence/birthplace compatibility plan is documented in `docs/administrative-division-master-data-plan.md`; user requests read Redis only and degrade to legacy province/city data when the official site is unavailable.

### 5.3 Image Processing Rules

1. WebP images are not compressed a second time;
2. The current image compression has many defects and needs to be reworked.

### 5.4 File Storage Rules

1. Photo ID and file ID stay in one-to-one correspondence; voice uploads follow the same storage pattern as photos, linking to the `file` table via `voice.file_id`, where the `file` table records storage type (MinIO), object path and file name (`V4__voice_file_minio.sql` adds `file_id`);
2. Photos and voice recordings are both stored in MinIO (photo bucket `seen-photo`, voice bucket `seen-voice`) and read through streaming resource endpoints with token authentication — `/seen/rest-v1/file/file-content/photo-id-to-resources` and `/seen/rest-v1/file/file-content/voice-id-to-resources`; the local-directory-to-URL static mapping mode has been removed (no `/seen/photo-v1/` or `/seen/voice-v1/` mappings);
3. Photo upload supports chunked upload: `spring.servlet.multipart` is no longer configured explicitly, so the Spring Boot defaults apply (1MB per file); `/seen/rest-v1/photo/photo/upload` remains for whole-file direct upload (only for small files up to 1MB and older clients), while the frontend uploads files larger than 1MB through `/seen/rest-v1/photo/photo/chunk/init` → `chunk/upload` → `chunk/merge`; the chunk size is clamped to 256KB~1MB (512KB by default, so every single chunk request stays within the default multipart limit); chunks are temporarily stored in `.photo-chunk/` next to the photo directory, merged with a size check before uploading to MinIO and writing the photo record, then cleaned up on success, and unfinished sessions older than 24 hours are removed on the next initialisation; whole-file requests exceeding the default limit are answered with "文件过大，请使用分片上传" by the global exception handler.
4. Legacy local voice fallback migration: on startup `seen-service` scans historical records with `voice.file_id IS NULL` and `deleted = 0`; when the file still exists under local `voice-path`, it is uploaded to MinIO (object name keeps the legacy path), a `file` row is written and `voice.file_id` is backfilled — idempotent and safe to rerun. Records whose local files are already gone cannot be recovered and stay untouched; the frontend degrades them to a "录音加载失败" state, and startup is never blocked.

### 5.5 Distributed Middleware Deployment Rules

When deploying middleware on an intranet, access control is enforced through custom announced domain names + ports.

### 5.6 SMS Verification Login Rules

1. SMS verification is disabled by default: `seen.sms-config.enabled` defaults to `false`, login validation passes directly (phone-only login) and the send-code endpoint returns "短信验证码登录未开启"; enable verification-code login for launch by setting `SEEN_SMS_ENABLED=true` and the Aliyun SMS parameters in the deployment environment, with no code changes;
2. Aliyun SMS implementation: the `SmsSender` interface plus `AliyunSmsSender` (calls `SendSms` 2017-05-25 with HMAC-SHA1 RPC signing and form POST); settings `seen.sms-config.access-key-id / access-key-secret / sign-name / template-code / endpoint / region-id` map to environment variables `ALIYUN_SMS_ACCESS_KEY_ID / ALIYUN_SMS_ACCESS_KEY_SECRET / ALIYUN_SMS_SIGN_NAME / ALIYUN_SMS_TEMPLATE_CODE / ALIYUN_SMS_ENDPOINT / ALIYUN_SMS_REGION_ID`, and the template variable is fixed to `code`; secrets stay in backend configuration only and are never exposed to the frontend or written to logs;
3. When enabled, a 6-digit code is generated with `SecureRandom`, valid for 5 minutes (`expire-seconds`), sendable at most once per 60 seconds per phone (`send-interval-seconds`), capped at 10 sends per phone per day (`daily-limit`), and generating a new code immediately invalidates the previous one; validation checks phone + `smsId` + code + not expired + unused, marks the code used on success to prevent replay, and invalidates it after 5 consecutive failures (`max-attempts`); if the provider fails to send, the newly created record is invalidated immediately and the API returns "验证码发送失败，请稍后重试";
4. Flyway `V5__sms_code_verification.sql` adds `expire_time` (expiry), `used` (used flag), `attempts` (failure count) and the `(phone, update_time)` index to the `sms_code` table; phone numbers are limited to 11-digit mainland China mobile numbers.

### 5.7 Email Verification-Code Registration/Login Rules

1. The backend supports email verification-code registration/login: `POST /seen/public-v1/login/email/send-code?email=...` sends a code and returns `codeId`, and `POST /seen/public-v1/login/email` accepts `{email, codeId, code}`; emails are trimmed and lowercased, the first login automatically creates an email-only user (initializing the rose-coin account, recording the sign-up business entry and running the sign-up coin task), and an existing email logs in directly with the `seen-token` response header;
2. Delivery channel: the `EmailSender` interface plus `SmtpEmailSender` (Spring `JavaMailSender`, with the sender taken from `spring.mail.username` so it matches the SMTP authorised account); SMTP settings live under `spring.mail.*`, defaulting to `smtp.163.com:465`, account `qazcxh@163.com`, with the password read only from environment variable `QAZCXH_163_COM_MAIL_PASSWORD` (overridable via `MAIL_HOST / MAIL_PORT / MAIL_USERNAME`); `seen.mail-config.enabled` defaults to `true` and `seen.mail-config.mock-enabled` (environment variable `SEEN_MAIL_MOCK_ENABLED`) defaults to `false`; when set to `true` the code is only written to logs instead of sending real mail, for local development and tests;
3. Code rules: `SecureRandom` generates a 6-digit code and `codeId`, valid for 5 minutes by default (`expire-seconds`), sendable at most once per 60 seconds per email (`send-interval-seconds`), capped at 10 sends per email per day (`daily-limit`), and generating a new code invalidates the previous one; validation checks email + `codeId` + code + not expired + unused, atomically marks the code used on success to prevent replay, and invalidates it after 5 consecutive failures (`max-attempts`); a delivery failure immediately invalidates the newly created record and returns "验证码发送失败，请稍后重试"; email format and length (≤128) are validated consistently on both frontend and backend, and logs only contain masked emails;
4. Flyway `V6__email_code_and_user_email.sql` adds the `email` column and its unique index to the `user` table and relaxes the `phone` NOT NULL constraint; it also creates the `email_code` table (`email / code_id / code / expire_time / used / attempts / update_time` plus the `(email, update_time)` index);
5. A fallback `JavaMailSender` is provided by `MailSenderConfig` (`@ConditionalOnMissingBean`, defaulting `spring.mail.*` to `smtp.163.com:465`, UTF-8, `mail.smtp.auth=true`, `mail.smtp.ssl.enable=true`) so the service still starts and sends mail when auto-configuration is absent.

### 5.8 Company-Name Dictionary and Suggestions

1. Storage: `company_name` (`id / company_name / source / score / update_time`, unique `company_name`) is created by `V7__company_name_dictionary.sql`; `source` is `HOT` or `USER` (user-entered, `score=0`); the score is derived from the hot-search rank.
2. Fetching: `CompanyHotListFetcher` first calls the hot-search page (default `seen.company-config.hot-list-url`) with JDK `HttpClient`, a browser UA, gzip decoding, charset detection from headers/META and retries; challenge pages (accelerator/environment checks; real pages that already contain `week_div`/`day_div`/`class="co1"` are not misclassified because of their built-in anti-bot script) are treated as failures so no dirty data is stored; when `render-url` is configured, a direct failure falls back to the headless-browser rendering sidecar (deployment repo `render-sidecar/`, where Chromium completes the WAF challenge and returns the final HTML; the request carries the encoded `url` parameter, is called once, and uses its own render timeout), and only when both fail is an error raised while keeping the old dictionary; `CompanyHotListParser` first parses the weekly hot-search `div.co1` entries and falls back to `div.ellipsis` entries validated by company-suffix keywords, applying HTML entity, Unicode escape and whitespace normalisation while blacklisting UI labels (hot-search list, home, etc.).
3. Cache: `RedisCompanyNameCache` keeps the whole dictionary in the sorted set `seen:company:names` (score = rank weight) and always ensures a TTL (`cache-ttl-seconds`, default 691200 s); readers check key existence first, refill from MySQL under a lock when the key is missing/expired, and fall back to MySQL directly when Redis fails.
4. User entry: `recordUserCompany` normalises and validates the name (≤100 chars, no angle brackets) and calls `ZADD` (no-op when present); when newly added or when Redis fails it persists asynchronously through `@Async("companyPersistExecutor")` using the idempotent `insertUserIfAbsent`, swallowing exceptions with logging so the API response is never affected.
5. Configuration (`seen.company-config`, with matching environment variables): `hot-refresh-enabled` (`SEEN_COMPANY_HOT_REFRESH_ENABLED`), `hot-list-url` (`SEEN_COMPANY_HOT_LIST_URL`, can point to a reachable mirror), `hot-refresh-cron` (`SEEN_COMPANY_HOT_REFRESH_CRON`), `cache-ttl-seconds` (`SEEN_COMPANY_CACHE_TTL_SECONDS`), `suggest-limit` (`SEEN_COMPANY_SUGGEST_LIMIT`, default 10), `fetch-timeout-seconds` (`SEEN_COMPANY_FETCH_TIMEOUT_SECONDS`), `fetch-retry-times` (`SEEN_COMPANY_FETCH_RETRY_TIMES`), `fetch-retry-interval-millis` (`SEEN_COMPANY_FETCH_RETRY_INTERVAL_MILLIS`), `render-url` (`SEEN_COMPANY_RENDER_URL`, disabled when empty, supports the `{url}` placeholder), `render-timeout-seconds` (`SEEN_COMPANY_RENDER_TIMEOUT_SECONDS`, default 60).

### 5.9 MySQL Database Splitting (Gradual Rollout)

1. `scripts/db-split/ownership.json` is the single ownership manifest: 59 tables and 10 service schemas. `seen-service` owns only login, agreement and company-dictionary tables; `user_info` belongs to `seen-user`, `voice`/`file` to `seen-file`, and `tag_parent` to `seen-article`.
2. Each microservice has `db/migration-split/V1__baseline.sql`. Flyway is disabled by default for legacy `seen` compatibility. After importing historical data, set `SEEN_FLYWAY_BASELINE_VERSION=1`; use 0 for an empty database. For `seen-service`, set `SEEN_FLYWAY_LOCATIONS=classpath:db/migration-split` and `SEEN_SQL_INIT_MODE=never` to disable legacy full-schema initialisation.
3. `scripts/db-split/mysql_split.py` provides read-only inspection, per-service export, empty-schema import, per-table fingerprint verification and grant-SQL generation. It never deletes the old schema and does not perform a production cutover by default.
4. Current blockers: `seen-service` still reads `user_info`, `voice`, `file` and `tag_parent` directly. These must become service calls or explicitly authorised read-only access before strict one-service/one-database mode is enabled. A full scan found no native SQL JOIN or cross-table `@Transactional`.

池老师出品

## 6 Native Image (GraalVM Native) Support

The project supports three native build capabilities:

1. Cloud Native Buildpacks lightweight container image;
2. Native Build Tools standalone native executable;
3. Native image unit tests (`nativeTest`).

See Section 5 of [HELP.md](HELP.md) for the commands.

## 7 Maven Parent POM Inheritance

Maven automatically inherits parent POM configuration (license, developers, etc.). The current sub-project POMs override it with empty nodes to block inheritance. If the parent project is replaced and parent configuration should be inherited, delete the empty override nodes in the sub-project POMs.

## 8 Business Issue Log

| No. | Business item | Resolution |
|---|---|---|
| 1 | Database auto-increment ID becomes invalid | Clean the database storage medium |
| 2 | Business transactions lack a type; one transaction is linked to multiple currencies | To be improved |
| 3 | Whether to grant rose coins when approving a friend request | To be improved |
| 4 | Generate a QR code link from a URL | To be improved |
| 5 | SSE streaming long connection: disconnect on logout; validate the session when opening a chat window | To be improved |

## 9 Project Basics

### Package Name

The original package name `io.github.seenings.demo-home` was illegal and was automatically replaced with `io.github.seenings.demo_home`.

### References

1. [Apache Maven official documentation](https://maven.apache.org/guides/index.html)
2. [Spring Boot Maven Plugin documentation](https://docs.spring.io/spring-boot/3.4.1/maven-plugin)
3. [Building OCI container images](https://docs.spring.io/spring-boot/3.4.1/maven-plugin/build-image.html)
4. [GraalVM Native Image development guide](https://docs.spring.io/spring-boot/3.4.1/reference/packaging/native-image/introducing-graalvm-native-images.html)
5. [Reactive web development](https://docs.spring.io/spring-boot/3.4.1/reference/web/reactive.html)

### Tutorials

[Building a reactive REST service](https://spring.io/guides/gs/reactive-rest-service/)

### Extended Configuration References

[AOT compilation plugin configuration](https://docs.spring.io/spring-boot/3.4.1/how-to/aot.html)

## 10 Documentation Navigation

| Document | Purpose |
|---|---|
| [README.md](README.md) | 项目介绍（简体中文） |
| [README.en.md](README.en.md) | Project introduction (English, this file) |
| [HELP.md](HELP.md) | Operations manual: environment setup and version management (one-click), Git release, site documentation publishing, GPG signing, native image build commands |
| [TIMEZONE.md](TIMEZONE.md) | Time zone and globalisation scheme: current-state diagnosis, data modelling, layer rules, phased migration roadmap |

---

池老师出品
