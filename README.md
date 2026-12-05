# Nexora —— 企业研发与运维一体化 SaaS

> 模块对外名称统一为 `Nexora_<模块名称>`（见 `AGENTS.md` 命名规则）。
> 项目事实来源：`AGENTS.md` + `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md`。
> 进度与可信度的权威记录在 `docs/`，本文件只描述「系统长什么样、怎么跑起来、怎么验证」。

**一句话**：一个把「研发管理（项目/需求/任务/用例）」与「运维管理（服务器/资源/监控/通知/存储）」装进同一套多租户后台的一体化 SaaS。

**架构基线**：`Modular Monolith + DDD Modules + Plugin Architecture`。第一阶段不拆微服务，靠模块边界 + 架构测试保证将来能拆。

---

## 一、当前状态

| 阶段 | 范围 | 状态 |
|---|---|---|
| P0 | M00 基础工程 ～ M05 审计 | ✅ 已完成（前后端） |
| P1 | M06 项目 ～ M11 资源发现 | ✅ 已完成（前后端） |
| P2 | M12 监控 ～ M20 通知 | ✅ 已完成（前后端） |
| P3 | M21 计费 / M22 AI / M23 插件 | ✅ 已完成（前后端） |

- 已交付模块：**24 / 24**（M00 + M01～M23 全部具备 9–10 份设计文档、后端、前端与测试）。
- 后端 Maven 模块 **25 个**（+ 父 POM，reactor 共 26），已全部实现，不再存在空骨架模块。
- 前端模块目录 **23 个**，其中 **22 个**已登记进 `frontend/src/app/module-registry.ts`（`storage` 提供上传/下载 API、hooks 与组件供其他模块复用，无独立顶栏菜单）。
- **v1 明确未覆盖的能力边界**：M15 真机 SSH 成功路径（缺实机密钥）、M21 真实第三方支付渠道（v1 仅 `MANUAL`）、M23 运行时装载外部插件包（v1 仅插件登记与治理启停，未引入 PF4J）。

> 「已完成」的**验证深度不一致**，务必先看 `docs/PROGRESS.md` 与 `docs/HANDOFF.md` 第三节「可信度分级」再决定信任到什么程度。

---

## 二、技术栈（取自 `backend/pom.xml` 与 `frontend/package.json`，非计划稿）

### 后端

| 项 | 版本 | 用途 |
|---|---|---|
| JDK | 21 | `maven-compiler-plugin` 的 `release=21`（CI 必须显式指定，本机默认可能是 17） |
| Spring Boot | 4.0.8 | 父 POM |
| Spring Framework | 7.x | 随 Boot 4 |
| Spring Modulith | 2.0.8 | 模块边界校验、`verify()`、模块测试 |
| MyBatis-Flex | 1.11.8 | 持久化 + `*EntityTableDef` 注解处理器生成 |
| PostgreSQL | 本机 18.x / CI 镜像 `postgres:18` | 主库，8 个逻辑 Schema |
| Flyway | 随 Boot | 迁移，`out-of-order: true` |
| Redis | — | **只用于两处**：M10 终端票据（`RedisTerminalTicketStore`）、M04 系统缓存（`SysRedisCache`） |
| Sa-Token | 1.46.0 | 会话与权限拦截，`token-name: nexora-token` |
| Nacos | 3.x（默认启用） | 通过 `application.yml` 的 `spring.profiles.default=nacos` 默认激活 `application-nacos.yml`；`integration` 等显式 profile 不触发 |
| springdoc / OpenAPI | 3.0.3 | `/v3/api-docs`、`/swagger-ui.html` |
| Apache MINA SSHD | 2.18.0 | M10 服务器连接与在线终端 |
| AWS SDK v2 | 2.46.7 | M19 S3 兼容对象存储（规避 MinIO AGPL） |
| JSqlParser / MariaDB Driver | 5.4 / 3.5.10 | M17 只读 SQL 语义校验与 MySQL 协议驱动（规避 GPLv2） |
| Jackson 3 YAML | 3.1.5 | M14 CI/CD 流水线 YAML 解析 |
| ArchUnit | 1.5.0 | 分层与模块边界规则 |
| Checkstyle | 10.21.0 | 行数门禁（Controller ≤ 300 / Service ≤ 500）等 |
| Testcontainers | — | 集成测试起 `postgres:18` |

**PF4J 尚未引入**：`Nexora_Plugin_API`（M23）已交付插件登记、扩展点目录与治理启停，但全仓刻意不引入 `pf4j`（JDK 21 已废弃 `SecurityManager`，v1 不在同 JVM 装载外部代码）。

### 前端

React 19 + TypeScript 5.9 + Vite 8 + React Router 7 + TanStack Query 5 + Zustand 5 + Tailwind CSS 4 + Radix UI / shadcn + React Hook Form 7 + Zod 4 + ECharts 6 + Xterm 6 + Lucide；测试用 Vitest 5 + Testing Library，质量门禁 ESLint 9 + Prettier 3。

---

## 三、架构

### 3.1 模块三层

| 层 | 模块 | 说明 |
|---|---|---|
| Core Modules | `Nexora_Tenant` `Nexora_Organization` `Nexora_IAM` `Nexora_System` `Nexora_Audit` | 平台地基 |
| Business Modules | `Nexora_Project` `Nexora_Requirement` `Nexora_Task` `Nexora_TestCase` `Nexora_Server` `Nexora_Resource` `Nexora_Monitor` `Nexora_Log` `Nexora_CICD` `Nexora_Deployment` `Nexora_Artifact` `Nexora_Database` `Nexora_Report` `Nexora_Storage` `Nexora_Notification` `Nexora_Billing` `Nexora_AI` | 业务能力 |
| Plugin Modules | `Nexora_Plugin_API` | 扩展点 |
| 共享基础 | `Nexora_Core` | 跨模块基础设施，Spring Modulith 声明为 `sharedModules` |
| 启动聚合 | `Nexora_App` | `@Modulithic(systemName = "Nexora")` + 全部架构/集成测试 |

### 3.2 单模块内部结构（六边形）

```
com/nexora/<module>/
├── adapter/input/      # Web 控制器、WS、定时任务、事件监听（入站适配）
├── adapter/output/     # 实现领域端口：持久化仓储、外部渠道、跨模块门面（出站适配）
├── api/                # 对外 Public API / Facade —— 别的模块只能依赖这里
├── application/        # command / query 编排，不含业务规则
├── domain/             # model / repository / service / event —— 业务规则唯一可信实现
└── infrastructure/     # 技术细节：Mapper 实体、配置、外部客户端
```

### 3.3 跨模块通信：只允许三条通道

1. `Public API / Facade`（对方的 `api` 包）
2. `Domain Event`
3. `Infrastructure Adapter`

**禁止**：跨模块 Mapper 调用、Entity 引用、直接改对方表、Controller 调 Controller、Service 链式依赖。这些禁令由 `Nexora_App` 下的 `architecture/*ArchitectureTest.java`（9 个文件）+ Spring Modulith `NexoraModulithTest` 强制。

### 3.4 `Nexora_Core` 提供的能力

| 能力 | 类 |
|---|---|
| 统一响应体 | `Result` / `PageResult` / `Degradation`（严格四字段 `code/message/data/traceId`） |
| 统一异常 | `ErrorCode`（平台级）、`NexoraError`（模块级端口）、`NexoraException`、`GlobalExceptionHandler` |
| 链路追踪 | `TraceContext` + `TraceIdFilter`，响应头回传 `X-Trace-Id` |
| 租户上下文 | `TenantContext`（含 `require()` / `requireId()`）、`TenantSession` |
| 模块注册中心 | `ModuleRegistry` / `NexoraModule` / `ModuleGuardInterceptor`，支持按配置启停模块 |
| Feature Flag | `FeatureFlagService` + 默认实现，从第一天即支持租户维度 |
| 权限基础 | `PermissionChecker`、`@RequiresPermission`、`CurrentOperatorResolver`（实现在 M03） |
| 审计基础 | `AuditEvent` / `AuditEventPublisher` / `@Auditable`（实现在 M05） |
| 密钥加解密 | `SecretCipher` 端口 + `AesGcmSecretCipher`，密文头带密钥版本 |
| 出站地址策略 | `OutboundAddressPolicy` + `HostResolver`（SSRF 防护，M10 引入后上提 Core） |
| 通用件 | `MaterializedPaths`（物化路径）、`PageSlice`、PostgreSQL 数组 / JSONB 类型处理器、`CommandSupport` / `FacadeSupport` |

### 3.5 数据库分区与迁移编号

Flyway 建 8 个逻辑 Schema（`V1__init_schemas.sql`）：`core` / `project` / `devops` / `infra` / `observability` / `data` / `platform` / `audit`。

迁移版本号**按模块分段**，模块自持自己的迁移目录（`backend/modules/<X>/src/main/resources/db/migration/<模块>`）：

| 段 | 模块 | 段 | 模块 |
|---|---|---|---|
| V1xx | M01 租户 | V1200–V1201 | M12 监控 |
| V2xx | M02 组织 | V1300 | M13 日志 |
| V300–V303 | M03 IAM | V1400–V1401 | M14 CI/CD |
| V400–V404 | M04 系统 | V1500 | M15 部署 |
| V500–V511 | M05 审计 | V1600 | M16 制品 |
| V600–V602 | M06 项目 | V1700 | M17 数据库 |
| V700–V703 | M07 需求 | V1800 | M18 报表 |
| V800–V803 | M08 任务 | V1900–V1901 | M19 存储 |
| V900–V903 | M09 用例 | V2000–V2004 | M20 通知 |
| V1000–V1004 | M10 服务器 | V2100 | M21 计费 |
| V1100–V1102 | M11 资源 | V2200 / V2300 | M22 AI / M23 插件 |

因为分段，「某模块后补一条迁移」的版本号必然小于已应用的其它模块迁移，所以 **`spring.flyway.out-of-order: true` 是必需的**：关掉它会让已迁到 V4xx 的环境在下次启动时校验失败直接起不来（各模块迁移之间无先后依赖）。

### 3.6 前端模块自注册

`frontend/src/app/module-registry.ts` 是编译期的模块清单，每个模块贡献：

- `navItems` —— 侧栏入口；
- `projectTabs` / `projectRoutes` —— 往项目详情页挂 Tab 与对应子路由（Tab 与路由**同源贡献**，否则别的模块加 Tab 会 404）。

菜单数据源是后端 `GET /api/v1/platform/modules`：后端禁用某模块，前端菜单与 Tab 一并消失。请求失败时降级为「全部启用」，与后端「未注册即未启用」语义相反，是刻意的体验取舍。

---

## 四、模块清单与规模（按代码实测，统计于 2026-12-05）

> 统计口径：`git ls-files <模块>/src/main/java/*.java`、Controller 类数、`@(Get|Post|Put|Patch|Delete)Mapping` 命中数、`db/migration/*.sql` 版本号、`frontend/src/modules/<模块>/*` 文件数。

| 模块 | 编号 | Java 类 | Controller | HTTP 端点 | 迁移 | 前端目录 | 状态 |
|---|---|---|---|---|---|---|---|
| Nexora_Tenant | M01 | 81 | 3 | 21 | V100 | 10 文件 | 已交付 |
| Nexora_Organization | M02 | 178 | 7 | 40 | V200 | 32 | 已交付 |
| Nexora_IAM | M03 | 170 | 7 | 28 | V300–V303 | 21 | 已交付 |
| Nexora_System | M04 | 173 | 9 | 34 | V400–V404 | 24 | 已交付 |
| Nexora_Audit | M05 | 62 | 3 | 14 | V500–V511 | 28 | 已交付 |
| Nexora_Project | M06 | 166 | 9 | 39 | V600–V602 | 56 | 已交付 |
| Nexora_Requirement | M07 | 169 | 10 | 32 | V700–V703 | 64 | 已交付 |
| Nexora_Task | M08 | 208 | 10 | 35 | V800–V803 | 73 | 已交付 |
| Nexora_TestCase | M09 | 178 | 6 | 35 | V900–V903 | 38 | 已交付 |
| Nexora_Server | M10 | 175 | 6 | 32 | V1000–V1004 | 34 | 已交付 |
| Nexora_Resource | M11 | 95 | 5 | 17 | V1100–V1102 | 30 | 已交付 |
| Nexora_Monitor | M12 | 100 | 5 | 16 | V1200–V1201 | 29 | 已交付 |
| Nexora_Log | M13 | 89 | 3 | 9 | V1300 | 18 | 已交付 |
| Nexora_CICD | M14 | 134 | 7 | 25 | V1400–V1401 | 26 | 已交付 |
| Nexora_Deployment | M15 | 78 | 4 | 18 | V1500 | 20 | 已交付（v1 未跑真机 SSH 成功路径） |
| Nexora_Artifact | M16 | 52 | 3 | 12 | V1600 | 17 | 已交付 |
| Nexora_Database | M17 | 76 | 4 | 12 | V1700 | 16 | 已交付 |
| Nexora_Report | M18 | 48 | 4 | 20 | V1800 | 17 | 已交付 |
| Nexora_Storage | M19 | 45 | 1 | 10 | V1900–V1901 | 10（组件/API 复用） | 已交付 |
| Nexora_Notification | M20 | 99 | 5 | 16 | V2000–V2004 | 22 | 已交付 |
| Nexora_Billing | M21 | 79 | 6 | 23 | V2100 | 16 | 已交付（v1 仅 `MANUAL` 渠道） |
| Nexora_AI | M22 | 70 | 6 | 15 | V2200 | 19 | 已交付 |
| Nexora_Plugin_API | M23 | 30 | 2 | 9 | V2300 | 15 | 已交付（v1 仅登记/治理，不装载代码） |
| Nexora_Core | M00 | 51 | — | — | — | — | 已交付 |
| Nexora_App | M00 | 3 | 1 | 2 | V1 | — | 已交付 |

全部 23 个业务/核心/插件模块均具备完整设计文档（`docs/modules/Nexora_*/`，`00-scope` ～ `09-test-plan` 共 9～10 份）。

---

## 五、快速开始

### 5.1 依赖

- JDK **21**（不是 17，也不是 25）
- PostgreSQL 18，本机已运行；需要两个库：`nexora`（开发）与 `nexora_test`（集成测试本地模式）
- Redis 6379（M10 在线终端票据与 M04 系统缓存依赖它）
- Node 22（CI 用 22）
- Maven：仓库里有 `mvnw`（wrapper 取 Apache Maven 4.0.0-rc-5）

### 5.2 环境变量

| 变量 | 默认 | 必需 | 说明 |
|---|---|---|---|
| `NEXORA_SECRET_MASTER_KEY` | 无（空串） | **是** | AES-256 主密钥，32 字节 Base64：`openssl rand -base64 32`。**缺失则启动即失败**（fail-fast，不降级明文）。绝不写入仓库 |
| `NEXORA_SECRET_KEY_VERSION` | `v1` | 否 | 轮换时改 `v2`；密文头带版本 |
| `NEXORA_IAM_BOOTSTRAP_ADMIN_USERNAME` | `admin` | 否 | 首个平台管理员登录名 |
| `NEXORA_IAM_BOOTSTRAP_ADMIN_PASSWORD` | 空 | 否 | **留空 = 生成 24 位随机密码并一次性打印到 WARN 日志**。生产用环境变量注入，不要写进 `application.yml` |
| `NEXORA_SERVER_PORT` | `8086` | 否 | 8080/8081 已被本机容器占用 |
| `NEXORA_DB_HOST` / `PORT` / `NAME` / `USER` / `PASSWORD` | `127.0.0.1` / `5432` / `nexora` / `postgres` / `postgres` | 否 | 直连本机已有环境，项目**不另起 docker-compose** |
| `NEXORA_REDIS_HOST` / `PORT` | `127.0.0.1` / `6379` | 否 | |
| `NEXORA_NACOS_ADDR` | `127.0.0.1:8848` | 否 | 默认由 `spring.profiles.default=nacos` 启用；可配 `NEXORA_NACOS_USERNAME` / `NEXORA_NACOS_PASSWORD` |
| `NEXORA_SERVER_OUTBOUND_BLOCK_PRIVATE` | `true` | 否 | M10 SSH 出站默认拦截私网/回环/元数据段（SEC-01） |
| `NEXORA_SERVER_OUTBOUND_ALLOWED_CIDRS` | 空 | 否 | M10 显式放行的私网/本机 CIDR 白名单（逗号分隔，如 `10.0.0.0/8,127.0.0.1/32`） |
| `NEXORA_API_TARGET`（前端 dev） | `http://127.0.0.1:8086` | 否 | Vite 代理目标 |
| `VITE_PERMISSION_MODE`（前端） | `strict` | 否 | `permissive` 可临时放开前端权限判定 |
| `VITE_NOTIFICATION_POLL_MS`（前端） | 内置 | 否 | 收件箱轮询间隔 |

### 5.3 启动后端

```bash
cd backend
export JAVA_HOME="<你的 JDK 21 路径>"                      # 见第九节第 2 条
export NEXORA_SECRET_MASTER_KEY="$(openssl rand -base64 32)"   # 首次生成后固定下来，换了就解密不了旧密文
./mvnw -B -DskipTests install                          # 25 个模块装进本地仓库
./mvnw -B spring-boot:run -pl Nexora_App
```

> 本机命令行还要补一个 `-s "E:/apache-maven-4.0.0/apache-maven-4.0.0-rc-5/conf/settings.xml"`，原因见第九节第 3 条。

就绪后终端会打印字符画 Banner（端口、模块数、启动耗时）。冒烟验证：

```bash
curl http://127.0.0.1:8086/api/v1/platform/ping      # 白名单，免登录
open http://127.0.0.1:8086/swagger-ui.html           # API 文档
```

Flyway 在启动时自动建库结构。首次启动时去日志里找 `PlatformAdminBootstrapInitializer` 的 WARN，它一次性打印登录名、初始密码与「登录时用请求头 `X-Tenant-Id` 指定平台租户」的提示。

### 5.4 启动前端

```bash
cd frontend
npm install        # CI 用 npm ci
npm run dev        # http://127.0.0.1:5173
```

Vite 把 `/api` 与 `/ws` 代理到后端（`/ws` 是 M10 在线终端的 WebSocket，**必须单独代理且 `ws: true`**，漏掉的表现是「HTTP 都正常、只有终端一直连不上」）。

### 5.5 登录

`POST /api/v1/iam/auth/login` 是除 `ping` 外唯一的免登录端点，其余 `/api/v1/**` 一律先过「401 登录态 → 403 权限点」两层拦截。

**租户上下文的两个来源，按顺序**：登录之后由**会话**推导（O-1 的决定，客户端自报的 `X-Tenant-Id` 不再被采信）；而**登录请求本身没有会话**，所以只能靠 `X-Tenant-Id` 指定。平台管理员属于租户 0（平台保留租户），首次登录需带 `X-Tenant-Id: 0`；前端在 `api-client.ts` 里统一注入这个头。

---

## 六、构建与测试

### 6.1 后端

| 目的 | 命令 |
|---|---|
| Lint（Checkstyle，绑在 `validate`） | `./mvnw -B validate` |
| 编译 | `./mvnw -B -DskipTests compile` |
| 单元测试 | `./mvnw -B test -DexcludedGroups=integration` |
| 架构测试 | `./mvnw -B test -Dgroups=architecture` |
| 集成测试（Testcontainers，需 Docker） | `./mvnw -B test -Dgroups=integration` |
| 集成测试（本地库，免 Docker） | 追加 `-Dnexora.test.datasource=local`，连 `nexora_test` 库 |
| 全量构建 | `./mvnw -B clean install` |

测试用 JUnit `@Tag` 分组：`integration` / `architecture`；集成测试基类 `AbstractIntegrationTest` 统一带 `@SpringBootTest` + `@ActiveProfiles("integration")` + `@Import(TestcontainersConfiguration.class)`。

**规模基线**（2026-10-12 实测，数法见第九节第 8 条：Surefire `TEST-*.xml` 汇总）：后端单元 + 架构 **1565** 条（跳过 5）全绿，前端 Vitest **433** 条（46 个文件）全绿。集成测试需要 Docker 或本机 `nexora_test` 库，本轮未跑。

### 6.2 前端

| 目的 | 命令 |
|---|---|
| 单元测试 | `npm run test`（Vitest） |
| 类型检查 | `npm run typecheck` |
| Lint / 格式 | `npm run lint` / `npm run format` / `npm run format:check` |
| 构建 | `npm run build`（先 `tsc -b`） |

### 6.3 CI 门禁

`.github/workflows/ci.yml` 用 `needs` 严格串联，任一环节失败即阻断后续：

```
Lint → Compile → Unit Test → Architecture Test → Integration Test → Frontend Test → Build
```

`E2E Smoke` 目前是占位（仅 `workflow_dispatch` 手动触发，不参与链路）。

---

## 七、安全与默认值红线

- **Secrets 不进仓库**：SSH 凭据、DB 密码、API Token、AI Key 一律经 `SecretCipher`（AES-GCM）加密落库；主密钥只从环境变量读，缺失 fail-fast。
- **出站访问四道闸**：任何由用户指定地址发起的请求（Webhook、探测、服务器连接）过 `OutboundAddressPolicy`，拒绝内网/环回地址（SSRF 防护）。
- **高危能力默认关闭**：`server-terminal`、`server-command`、`ai-ops`、`ai-sql` 全为 `false`，需按租户逐级放开；`database-readonly: true`（第一阶段数据库查询默认只读）。
- **Feature Flag 默认关闭**：`nexora.features.default-enabled: false`，避免功能被意外放开。
- **配置按租户维度**：影响租户业务行为的配置必须支持 `tenant_id`；全局配置只用于平台级基础能力（启动参数、基础设施连接、密钥托管）。
- **不暴露 Entity 给前端**，控制器返回 DTO；错误信息必须说明操作、输入与上下文，禁止吞错和静默降级。
- **高危操作二次确认 + 留审计痕迹**（`@Auditable`），在线终端走一次性票据（Redis）而不是把令牌塞进 URL。

---

## 八、开发约定（摘自 `AGENTS.md`，冲突以 `AGENTS.md` 为准）

- **先设计后编码**：新模块先补齐 9 份设计文档（`01-module-design` ～ `09-test-plan`，M09 起加 `00-scope`），再动手写实现。
- **先读后写**：改任何文件前先看该文件及其上下文；不做无关重构、不顺手改格式、不污染 diff。
- **提交格式**：`【type(scope)】中文 summary`，type 取 `feat/fix/refactor/test/docs/chore/perf/build/ci`；一个 commit 只表达一个逻辑变更。功能测试通过后再 commit，不允许拿未验证的中间态当完成态。
- **交付即回写进度**：模块或功能完成后同步更新 `docs/PROGRESS.md`（已实现功能点、前后端是否联调、已完成的测试结果）。
- **单一可信实现**：同一规则、状态机、事件流、权限判定、配置读取逻辑只能有一套实现。
- **验证要有真凭据**：声称完成前必须实际运行编译/测试/lint；失败如实报告并附真实输出；数字要写明**统计方法**。

建议开发顺序（不要按功能清单随意开工）：基础工程 → Tenant → Organization → IAM → System → Audit → Project → Requirement → Task → TestCase → Server/Resource → Monitor/Log → CI/CD/Artifact/Deployment → Database/Report/Storage/Notification → AI/Plugin/Billing。

---

## 九、已知坑（都踩过，都在代码或文档里有对应注释）

1. **JDK 21 下注解处理默认不跑**：`maven-compiler-plugin` 必须显式 `<proc>full</proc>`，否则 MyBatis-Flex 的 `*EntityTableDef` 生成物永远不出现，表现为「干净克隆后整个后端构建失败」，而日常 `mvn install`（不带 `clean`）会沿用 `target/` 旧生成物、一直「成功」。已修复并记录在 `backend/pom.xml`。
2. **本机 JDK 版本与产物不匹配**：`JAVA_HOME` 若指向 17，Surefire 会报 `class file version 65.0 ... only recognizes up to 61.0`；若 IDE 用 25，语言级别与 `release=21` 也需要对齐。跑测试前固定 `JAVA_HOME` 到 JDK 21。
3. **Maven 本地仓库不在 `~/.m2`**：本机 IDE 用的是 `E:\apache-maven-4.0.0\apache-maven-4.0.0-rc-5\conf\settings.xml`（其 `localRepository` 指向同目录 `Repo`）。命令行不加 `-s <该 settings.xml>` 时会去解析 `spring-boot-starter-parent:4.0.8` 并因网络失败。
4. **端口不是 8080**：默认 `8086`，且前端 Vite 代理目标写死了同一个值，改一边要改两边（或用 `NEXORA_API_TARGET`）。
5. **主密钥缺失 = 启动失败**，这是设计而非缺陷；配错成空串同样失败。
6. **`out-of-order` 不能关**：见 3.5。
7. **Checkstyle 的 `IllegalCatch` 禁止捕获 `RuntimeException`**：新增异常处理要捕获具体异常类型。
8. **报测试数要用 Surefire 的 `TEST-*.xml` 汇总**，不要拿 `*.txt` 里的 `Tests run:` 行相加 —— 那种数法会漏掉全部 `@Nested` 用例（父类那行写的是 `Tests run: 0`）。

---

## 十、仓库结构

```
Nexora/
├── AGENTS.md                                   # 项目专属开发规则（约束级）
├── 企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md   # 项目事实来源
├── backend/                                    # Maven 多模块（父 POM + 25 模块）
│   ├── Nexora_Core/                            # 跨模块基础设施（响应体/异常/追踪/租户/密钥/SSRF）
│   ├── Nexora_App/                             # 启动聚合 + 架构测试 + 跨模块集成测试 + Flyway V1
│   ├── modules/Nexora_<模块>/                  # 每个模块自持 domain/application/adapter/api/infrastructure
│   ├── plugins/Nexora_Plugin_API/              # 插件扩展点（当前仅骨架）
│   └── config/checkstyle/                      # 行数与禁令规则集
├── frontend/                                   # React + Vite 管理端
│   └── src/{app,components,layouts,lib,modules/<模块>}/
├── docs/                                       # 进度、决策、自检、联调报告 + 各模块设计文档
├── scripts/gen-modules.sh                      # 生成后端模块 Maven 骨架
└── .github/workflows/ci.yml                    # 七段式质量门禁
```

---

## 十一、文档索引（`docs/`）

| 文件 | 回答什么问题 |
|---|---|
| `PROGRESS.md` | 做到哪了（进度事实来源，按模块章节） |
| `ROADMAP.md` | 后续怎么做才不偏离原始方案；已发生的偏离清单 |
| `HANDOFF.md` | 交接状态与**可信度分级**（哪些是真实环境验过的） |
| `CHECKLIST.md` | 待拍板 / 待确认清单 |
| `OPEN-DECISIONS.md` | 每个问题（O-1 ～ O-51…）的完整背景与验证依据 |
| `DECISIONS-NEEDED.md` | 需要项目方拍板事项的一页版 |
| `KNOWN-ISSUES-AUDIT.md` | 已知缺陷审计 |
| `INTEGRATION-CHECK-*.md` | 各模块前后端联调报告 |
| `modules/Nexora_*/01..09*.md` | 单模块设计：领域模型、库表、API 契约、权限矩阵、事件契约、UI 页面、参考项目、测试计划 |
