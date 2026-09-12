# Nexora 开发进度

> 本文件是项目的进度记录事实来源。
> 依据：AGENTS.md「模块开发交付物」——模块或功能完成后必须同步更新进度。
> 模块命名遵循 AGENTS.md：对外名称统一为 `Nexora_<模块名称>`。

**最后更新**：2026-09-12

---

## 一、总体进度

| 阶段 | 模块 | 状态 |
|---|---|---|
| 1 | M00 基础工程 | ✅ 已完成 |
| 2 | M01 Nexora_Tenant | 🟡 后端完成，前端未开始 |
| 3 | M02 Nexora_Organization | ⬜ 未开始 |
| 4 | M03 Nexora_IAM | ⬜ 未开始 |

后续顺序见 AGENTS.md「开发顺序」。**M01 完成后才进入 M02**，不按功能清单随意开工。

---

## 二、M00 基础工程

### 已实现的功能点

| 能力 | 说明 |
|---|---|
| 多模块工程 | 父 POM 聚合 27 个 Maven 模块，统一 JDK 21 与依赖版本管理 |
| 统一响应体 | `Result` / `PageResult`，严格四字段 `code/message/data/traceId`（§45） |
| 统一异常 | `ErrorCode`（平台级）、`NexoraError`（模块级端口）、`NexoraException`、`GlobalExceptionHandler` |
| 链路追踪 | `TraceContext` + `TraceIdFilter`，响应头回传 `X-Trace-Id`（§44） |
| 租户上下文 | `TenantContext`，含 `require()` / `requireId()` |
| 模块注册中心 | `ModuleRegistry`，支持按配置启停模块（§4.3） |
| Feature Flag | `FeatureFlagService` 端口 + 配置实现，从第一天即支持租户维度（§11） |
| 审计基础 | `AuditEvent` / `AuditEventPublisher` / `@Auditable`（实现归 M05） |
| 权限基础 | `PermissionChecker` / `@RequiresPermission`（实现归 M03） |
| 启动 Banner | 应用就绪后打印字符画与运行信息（端口、模块数、耗时） |
| 数据库迁移 | Flyway 接入，按 §36 建立 8 个逻辑 Schema |

### 测试与验证结果

- `mvn -B clean install`：**27 个模块 BUILD SUCCESS**
- 测试：17 个（统一响应、模块注册、Feature Flag、Banner）
- Spring Modulith `verify()` 通过
- ArchUnit 全仓库规则 5 条通过
- 实测启动成功，接口与 TraceId 透传正常
- Flyway 实测兼容 PostgreSQL 18.6

---

## 三、M01 Nexora_Tenant

### 设计文档

`docs/modules/Nexora_Tenant/` 下 9 份（AGENTS.md 要求的模块交付物）：

`01-module-design` / `02-domain-model` / `03-database-design` / `04-api-contract` /
`05-permission-matrix` / `06-event-contract` / `07-ui-pages` / `08-reference-projects` /
`09-test-plan`

### 已实现的功能点

| 分层 | 内容 |
|---|---|
| 领域模型 | 值对象 `TenantCode`/`TenantName`/`SettingKey`/`SettingValue`/`FeatureKey`；聚合 `Tenant`（状态机）、`TenantMember`、`TenantSetting`、`TenantFeature` |
| 领域服务 | `TenantCodeUniquenessPolicy`、`TenantOwnershipPolicy` |
| 领域事件 | 9 个（创建/启用/禁用/归档/改名/配置变更/开关变更/成员增删） |
| 持久化 | 4 个 MyBatis-Flex 实体 + Mapper + 仓储实现；注解处理器生成类型安全 TableDef |
| 数据库 | `V100__tenant_core_tables.sql`，`core` schema 下 4 张表 + 索引 + 检查约束 + 外键 |
| 应用层 | `TenantCommandService`（10 个写用例）、`TenantQueryService`（读用例）、`TenantDefaults` |
| API | 3 个 Controller，共 21 个接口；请求/响应 DTO 15 个 |
| 权限 | 12 个权限点声明在接口上（`tenant:*`），命名见 05-permission-matrix |
| 对外契约 | `TenantQueryFacade` + `TenantSnapshot`（其它模块唯一可依赖的入口） |
| 模块启停 | `TenantModuleGuardInterceptor`：模块禁用后写操作返回 `MODULE_DISABLED`，读操作放行（§4.3） |
| 审计 | 租户创建/状态变更/开关变更均发审计事件，高危操作标记 `highRisk` |

### 关键设计决策

- **隔离模型**：共享库 + `tenant_id` 行级，不采用 schema-per-tenant
- **状态机**：`ACTIVE ⇄ DISABLED → ARCHIVED`（终态）；`expiredAt` 与状态正交
- **跨模块引用**：`tenant_member` 只存 `user_id` 标识，不建到 IAM 的外键（§4.2）
- **错误码归属**：模块自定义 `TenantErrorCode`，不污染 `Nexora_Core.ErrorCode`
- **迁移号段**：每模块占 100 个版本号，Tenant 用 V100–V199
- **幂等**：创建租户以 `code` 保证幂等，重复创建返回既有租户

### 测试与验证结果

| 类型 | 结果 |
|---|---|
| 单元测试 | `TenantTest` 19 个用例，状态机 9 种组合穷举 + 归档终态 + 过期正交 + 改名 |
| 仓储集成测试 | `TenantRepositoryIntegrationTest` 11 个用例，跑在独立 `nexora_test` 库 |
| 接口集成测试 | `TenantApiIntegrationTest` 11 个用例，覆盖 HTTP 全链路与 §44/§45 契约 |
| 架构测试 | `TenantArchitectureTest` 5 条规则（api 边界、领域层纯净、依赖倒置、Controller 不触达持久化） |
| 全量构建 | `mvn -B clean install` 全绿，**76 个测试通过** |
| 数据库迁移 | 实测在 PostgreSQL 18.6 上执行成功，4 张表与约束正确建立 |

集成测试重点覆盖**多租户隔离**：不同租户可用同名配置键、开关互不影响、
成员软删除后仍可追溯、查询用户所属租户。

接口集成测试覆盖错误码映射（校验失败 / 租户不存在 / 需二次确认 / 最后所有者 / 已归档）
与模块启停守卫。

### 编码阶段修正的设计

`03-database-design.md` 第 6 节已同步更新：

**默认值不落库，改为读取时动态解析。** 原设计「创建租户时写入默认配置」与
本模块的 API 契约（`source` 区分 TENANT/PLATFORM/CODE）和 UI 设计
（标注「未覆盖」）自相矛盾，且会导致平台默认值变更无法传导到未覆盖的租户——
对 `database-readonly` 这类安全默认值不可接受。

现 `tenant_setting` / `tenant_feature` 只存租户显式覆盖，默认值由 `TenantDefaults`
在读取时合并。原计划的 `V101__tenant_default_settings.sql` 不再需要。

### 前后端联调

**未开始**。M01 前端页面（`07-ui-pages.md` 定义的 3 个页面/组件）尚未实现，
前端工程 `frontend/` 仍为空。

---

## 四、未完成事项

### M01 待补

| 项 | 说明 |
|---|---|
| 前端页面 | 租户列表、租户详情（4 个 Tab）、租户切换器 |
| 前后端联调 | 依赖前端页面就绪 |
| 权限实现 | `PermissionChecker` 的实现归 M03 IAM，当前接口已声明但无判定逻辑 |
| 审计落库 | `AuditEventPublisher` 当前为日志兜底实现，落库归 M05 Audit |
| 用户存在性校验 | `AddTenantMemberCommand` 暂未校验用户是否存在于 IAM（M03 交付后接入 Facade） |
| 租户上下文缓存 | 设计文档规划的 Redis 缓存与失效策略尚未实现 |

### 全局

- `deploy/` 目录为空：docker-compose 暂未产出（用户决策，本地已有环境）
- CI 流水线未配置（§50 定义的 Lint → Compile → Test → Architecture → Build 顺序）

---

## 五、环境事实（本地开发）

| 服务 | 地址 | 说明 |
|---|---|---|
| PostgreSQL | 127.0.0.1:5432 | `postgres/postgres`；开发库 `nexora`，测试库 `nexora_test` |
| Redis | 127.0.0.1:6379 | 无密码 |
| Nacos 3 | 127.0.0.1:8848 | 控制台在 18080；默认关闭，用 `--spring.profiles.active=nacos` 开启 |
| 应用端口 | 8086 | 8080/8081 已被本地容器占用 |

来源：本机 `bigdata-major` 容器统一提供，**不需要另起 docker-compose**。
