# Nexora 开发进度

> 本文件是项目的进度记录事实来源。
> 依据：AGENTS.md「模块开发交付物」——模块或功能完成后必须同步更新进度。
> 模块命名遵循 AGENTS.md：对外名称统一为 `Nexora_<模块名称>`。

**最后更新**：2026-09-18

> **需要项目方拍板的事项集中在 [`OPEN-DECISIONS.md`](OPEN-DECISIONS.md)**：
> 含阻塞性的租户解析契约、Flyway 乱序迁移，以及各模块的功能缺口。
> （权限拦截启用时机原为 O-3，已于 2026-09-18 决策并落地，见 D-5。）

> **待项目方拍板的事项：一页版 [`DECISIONS-NEEDED.md`](DECISIONS-NEEDED.md)**；
> 完整背景见 [`OPEN-DECISIONS.md`](OPEN-DECISIONS.md)。



---

## 一、总体进度

| 阶段 | 模块 | 状态 |
|---|---|---|
| 1 | M00 基础工程 | ✅ 已完成 |
| 2 | M01 Nexora_Tenant | ✅ 前后端完成，联通已实测 |
| 3 | M02 Nexora_Organization | ✅ 前后端完成（未联调实测） |
| 4 | M03 Nexora_IAM | ✅ 前后端完成（未联调实测） |
| 5 | M04 Nexora_System | ✅ 前后端完成，契约缺口已收口（未联调实测） |
| 6 | M05 Nexora_Audit | 📝 设计文档完成（9 份），待评审后编码 |
| 7 | M06 Nexora_Project | 📝 设计文档完成（9 份），待评审后编码 |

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

### 工程化基座（收口）

M00 原验收标准「CI 可执行 test/build」在编码阶段并未真正满足：仓库无 CI、
无任何代码规范工具、无 Testcontainers、前端基座缺 5 项。本轮统一收口：

| 项 | 内容 |
|---|---|
| EditorConfig | 统一 UTF-8 / LF；Java 4 空格、前端 2 空格 |
| 后端代码规范 | Checkstyle 10.21 + 最小规则集；Controller ≤ 300 行、Service ≤ 500 行门禁 |
| Testcontainers | 集成测试默认走容器（`postgres:18`）；`-Dnexora.test.datasource=local` 回退本地库 |
| 测试分组 | `@Tag` 分离 `integration` / `architecture`，支撑 §50 分段门禁 |
| CI 流水线 | `.github/workflows/ci.yml`，8 个 job 按 §50 顺序 `needs` 串联（E2E 留占位） |
| Maven Wrapper | 固定 4.0.0-rc-5，本地与 CI 使用同一构建工具 |
| 前端规范 | ESLint 9（flat config）+ Prettier 3；修正 `typecheck` 空操作 |
| 前端测试 | Vitest 5 + Testing Library；`api-client` / `data-state` 共 13 个用例 |
| 前端基座 | 权限路由、Module Registry、DataTable、统一 Form、统一 Dialog |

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
| 前端单元测试 | Vitest **13 个用例**（`api-client` 8 + `data-state` 5） |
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

**已实测联通**（2026-09-12）：

| 验证项 | 结果 |
|---|---|
| 前端页面可访问 | HTTP 200 |
| 经 Vite 代理调用后端接口 | 成功（`/api/v1/tenants/mine` 返回统一响应体） |
| 经代理创建租户 | 成功，返回 `id=1` |
| 经代理查询列表 | 成功，返回分页结构 |

> 注：`/tenants/mine` 返回空数组属预期——尚无登录流程（IAM 未实现），
> 操作人解析为 `anonymous`，匹配不到成员关系。

### 前端实现

工程基座：Vite 8 + React 19 + TypeScript 5.9 + Tailwind CSS 4，
路由 React Router 7、数据层 TanStack Query 5、状态 Zustand 5、表单 React Hook Form + Zod，
组件库按 §35 使用 shadcn/ui（15 个组件）。

| 文件 | 职责 |
|---|---|
| `src/lib/api-client.ts` | 统一 API 客户端，吸收 §45 响应体差异；`ApiError` 保留 code 与 traceId |
| `src/components/data-state.tsx` | 四态封装（loading/error/empty/success），落实 §52 |
| `src/components/data-table.tsx` | 统一数据表格，内部复用 data-state 四态 + 可选分页 |
| `src/components/form/form-dialog.tsx` | 统一表单对话框（useForm + zodResolver），关闭重置、成功关闭 |
| `src/components/dialog/confirm-dialog.tsx` | 统一确认对话框，支持破坏性样式与「必填原因」（§58） |
| `src/app/permissions/` | 权限上下文 + `usePermission` / `Can` / `RequirePermission`（默认 permissive） |
| `src/app/module-registry.ts` + `use-modules.ts` | 前端模块注册中心，侧栏菜单对接后端模块启停接口 |
| `src/modules/tenant/module.ts` | 租户模块自注册描述符 |
| `src/modules/tenant/types.ts` | 与后端 DTO 一一对应的类型 |
| `src/modules/tenant/api.ts` | 接口调用映射 |
| `src/modules/tenant/hooks/use-tenants.ts` | TanStack Query 封装，集中管理 queryKey |
| `src/modules/tenant/permissions.ts` | 12 个权限点常量，对齐 05-permission-matrix |
| `src/modules/tenant/pages/TenantListPage.tsx` | 列表页（筛选、分页、新建） |
| `src/modules/tenant/pages/TenantDetailPage.tsx` | 详情页（概览/配置/开关/成员 四 Tab） |
| `src/modules/tenant/components/TenantSwitcher.tsx` | 顶栏租户切换器 |
| `src/layouts/AppLayout.tsx` | 应用外壳（侧栏菜单来自模块注册中心 + 顶栏 + 内容区） |

**技术栈对齐说明**：shadcn CLI 当前默认已从 Radix UI 切换为 Base UI。
本项目显式使用 `--base radix`，以对齐 §2.2 记载的 Radix UI 技术栈。

---

## 四、M02 Nexora_Organization

### 设计文档

`docs/modules/Nexora_Organization/` 下 9 份，共 2203 行，标注 47 项待评审决策。

### 核心设计决策

**一租户多企业。** `tenant` 是 SaaS 的隔离与计费单位，`organization` 是租户内部的
组织实体。分离的理由：`tenant` 表不应被企业名称、行业、规模、Logo 这类业务属性塞满，
且两者的管理方（平台运营方 vs 客户自己）与变更频率完全不同。
为兼顾简单场景，创建租户时自动创建同名企业，使单实体客户在体验上仍是一对一。

**双层隔离。** 本模块所有表同时带 `tenant_id` 与 `organization_id`。
只做 `tenant_id` 隔离会让同一租户下 A 企业的部门出现在 B 企业的部门树里，
而这类越权不会报错，只会静默串数据。

**部门树用物化路径。** 邻接表（`parent_id`）+ 物化路径（`path`）冗余存储。
查子树是高频操作（人员选择器、权限数据范围），移动部门是低频操作，
把递归成本转移到写路径更划算。`path` 与 `parent_id` 的一致性由聚合不变式强制——
两者不一致会导致查子树静默少数据，极难发现。

**员工与用户账号分离。** `employee.user_id` 弱关联且可空：档案可先于账号存在
（邀请流程），且离职与停用的生命周期不同——档案要留档，账号要立即失效。

**补充了 `organization_invitation` 表。** §12 业务列表含「邀请加入企业」，
但核心表清单未列出。邀请有状态、有效期、防重放要求，无持久化无法实现。

### 后端实现（已完成）

| 分层 | 内容 |
|---|---|
| 领域模型 | 13 个值对象（构造即校验）+ 6 个状态枚举 + 8 个聚合（充血模型）+ 23 个领域事件 |
| 领域服务 | `DepartmentTreeService`（物化路径重建）、`DepartmentCyclePolicy`、`EmployeeNoUniquenessPolicy`、`PrimaryDepartmentPolicy`、`EmployeeStatusGuard` |
| 持久化 | 8 个 MyBatis-Flex 实体 + Mapper + 仓储实现；`V200__organization_core_tables.sql`（8 张表） |
| 应用层 | 命令/查询服务 + `OrganizationQueryFacade`（api 包只读快照） |
| API | 6 个 Controller；权限点见 05-permission-matrix |
| 隔离 | **双层隔离**：仓储层强制 `tenant_id` + `organization_id`（禁止只按 tenantId 查询企业内数据） |
| 事件订阅 | 订阅 M01 `TenantCreatedEvent`，租户创建后自动建同名企业（设计 §8.1 / D33） |
| 模块启停 | 守卫覆盖 `/api/v1/organizations/**` 与 `/api/v1/invitations/**` |

### 测试与验证结果

| 类型 | 结果 |
|---|---|
| 领域单测 | 145 个用例（聚合状态机、部门树算法含成环、值对象、领域服务） |
| 仓储集成测试 | 31 个用例（`path` 前缀查子树、主部门部分唯一索引、同租户跨企业隔离） |
| 接口集成测试 | 27 个用例（树组装、高危二次确认、必填校验、模块启停守卫） |
| 架构测试 | 7 条规则（api 边界、领域层纯净、依赖倒置、不依赖 M01 内部实现） |
| 订阅链路 | `TenantCreatedSubscriptionIntegrationTest` 端到端验证「建租户 → 自动建企业」 |
| 全量构建 | `mvn -B clean install` 全绿，**287 个测试通过** |

### 跨模块契约（本轮补充）

M01 通过 Spring Modulith 命名接口暴露对外契约，M02 才得以合法依赖：

- `com.nexora.tenant.api`（`@NamedInterface("api")`）：`TenantQueryFacade` 等
- `com.nexora.tenant.domain.event`（`@NamedInterface("events")`）：集成事件契约

父 pom 新增共享依赖 `spring-modulith-events-api`（BOM 托管），此前只引入
`starter-core`、不含事件模块，`@ApplicationModuleListener` 不可用。

### 前端实现（已完成）

| 文件 / 目录 | 职责 |
|---|---|
| `modules/organization/types.ts` | 与后端 DTO 一一对应的类型（含请求/响应布尔字段命名差异） |
| `modules/organization/api.ts` | 接口映射，路径与 method 对齐 6 个 Controller |
| `modules/organization/permissions.ts` | 14 个权限点，对齐 05-permission-matrix |
| `modules/organization/lib/tree.ts` | 部门树纯函数（组树、展平、后代集合、防成环候选父节点） |
| `modules/organization/hooks/*` | 6 个 TanStack Query 封装，queryKey 集中定义 |
| `modules/organization/components/*` | 状态徽标、部门树、部门/员工表单、移动对话框、归属面板、团队/岗位/邀请面板 |
| `modules/organization/pages/*` | 企业列表 / 企业详情（5 Tab）/ 部门树 / 员工列表 / 员工详情 / 接受邀请 |
| `app/module-registry.ts` + `App.tsx` | 注册组织模块与路由；`/invitations/:token` 置于 AppLayout 之外 |

复用 M00/M01 建立的基座：`DataState` 四态、`DataTable`、`FormDialog`、`ConfirmDialog`、
`Can` / `RequirePermission`（默认 permissive）。

### 前端测试与验证

| 项 | 结果 |
|---|---|
| 契约层测试 | 11 个用例（路径 / method / 请求体 / 无请求体端点） |
| 部门树纯函数测试 | 7 个用例（组树、排序、孤儿节点、展平、后代、防成环） |
| 前端全量测试 | `npm run test` **31 通过**（M01 基线 13 + M02 新增 18） |
| 静态检查 | `lint` 0 error（3 条既有 shadcn 警告）、`typecheck` 通过、`format:check` 通过、`build` 成功 |

### 前端与设计稿的偏差（后端契约暂缺）

| 设计期望 | 实际处理 | 原因 |
|---|---|---|
| 部门树节点显示员工数徽标 | 不显示 | `DepartmentTreeResponse` 无 `employeeCount` |
| 企业列表显示部门数 / 在职人数 | 不显示 | `OrganizationResponse` 无统计字段（仅详情接口有） |
| 接受邀请页展示企业名称 / 邀请人 / 过期时间 | 仅展示令牌并要求填写账号标识 | 后端无按 token 查询邀请详情的接口（决策 D27） |
| 企业详情 4 个 Tab | 增加「邀请」为第 5 个 Tab | 后端已有 invitations 子资源 |

### 未完成事项

**前后端未联调实测**：本轮只跑了前端单测与静态检查，未启动后端做端到端联调。

---

## 五、未完成事项

### M01 待补

| 项 | 说明 |
|---|---|
| 权限判定 | `PermissionChecker` 的实现归 M03 IAM，当前接口已声明但无判定逻辑；前端按钮显隐只是体验优化，不是安全边界 |
| 审计落库 | `AuditEventPublisher` 当前为日志兜底实现，落库归 M05 Audit |
| 用户存在性校验 | 添加成员时暂未校验用户是否存在于 IAM（M03 交付后接入 Facade） |
| 租户上下文缓存 | 设计文档规划的 Redis 缓存与失效策略尚未实现。**刻意推迟**：当前无调用方（M02/M03 未建），且该缓存会承载访问控制判定，在无真实调用方时引入会平添陈旧风险 |
| 登录与操作人 | 当前无登录流程，操作人统一解析为 `anonymous`，待 M03 IAM |
| 前端权限判定 | 权限路由默认 `permissive`（`can()` 恒为 true），待 M03 IAM 落地后注入真实权限并切 `strict` |

### 全局

- `deploy/` 目录为空：docker-compose 暂未产出（用户决策，本地已有环境）
- E2E 主流程未实现：§49 的 E2E 从「登录」开始，依赖 M03 IAM，CI 中留 `workflow_dispatch` 占位
- CI 流水线已在 `.github/workflows/ci.yml` 落地（§50 顺序），实际运行需推送至 GitHub 触发

---

## 六、环境事实（本地开发）

| 服务 | 地址 | 说明 |
|---|---|---|
| PostgreSQL | 127.0.0.1:5432 | `postgres/postgres`；开发库 `nexora`，测试库 `nexora_test` |
| Redis | 127.0.0.1:6379 | 无密码 |
| Nacos 3 | 127.0.0.1:8848 | 控制台在 18080；默认关闭，用 `--spring.profiles.active=nacos` 开启 |
| 应用端口 | 8086 | 8080/8081 已被本地容器占用 |

来源：本机 `bigdata-major` 容器统一提供，**不需要另起 docker-compose**。

### 常用命令

```bash
# 后端：构建与测试（须显式指定 JDK 21）
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B clean install

# 后端：代码规范门禁（Checkstyle）
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B validate

# 后端：按分组跑测试（集成测试默认走 Testcontainers；本地无 Docker 时回退本地库）
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B test -Dgroups=integration
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B test -Dgroups=architecture
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B test -Dgroups=integration -Dnexora.test.datasource=local

# 后端：启动（本机环境存在外来的 SERVER__PORT 变量会覆盖端口，需屏蔽）
env -u SERVER__PORT -u SERVER__HOST java -jar backend/Nexora_App/target/Nexora_App-0.0.1-SNAPSHOT.jar

# 前端：安装依赖、开发、构建
cd frontend && npm install
cd frontend && npm run dev      # http://localhost:5173，/api 自动代理到 8086
cd frontend && npm run build

# 前端：规范与测试
cd frontend && npm run lint && npm run format:check && npm run typecheck
cd frontend && npm run test
```

### 已知环境陷阱

1. **`SERVER__PORT` 环境变量会劫持后端端口**。本机 shell 中存在该变量（疑似 IDE 所设），
   Spring Boot 的宽松绑定会把它映射为 `server.port`，覆盖配置文件里的 8086。
   启动前需 `env -u SERVER__PORT`，或命令行加 `--server.port=8086`（参数优先级更高）。
2. **沙箱内存在 `http_proxy`**，本地端口会被代理拦截导致 502。
   本地联调时 curl 需加 `--noproxy '*'`。
3. **本地测试库 `nexora_test` 会跨运行保留状态**。容器模式（默认）每次都是全新的空库，
   本地模式（`-Dnexora.test.datasource=local`）不是。**一旦权限点目录发生变化
   （新增模块、新增 `@RequiresPermission`），旧库里的内置角色模板不会补上新权限点**，
   启用权限拦截后表现为集成测试大面积 403 `缺少权限 …`（见 O-13）。
   处理办法：清空 `nexora_test` 的 8 个逻辑 Schema（`public` / `core` / `audit` /
   `organization` 归属 `core`，完整清单见各模块迁移脚本的 `CREATE SCHEMA`）后重跑，
   下次启动会从零迁移并重新建立内置角色。

---

## 五、M03 Nexora_IAM

> 依据：实施文档 §13（M03 IAM）。设计文档：`docs/modules/Nexora_IAM/01-09`（2254 行）。

### 后端实现（已完成）

| 分层 | 内容 |
|---|---|
| 领域模型 | 7 个聚合（User / Role / Permission + 4 张关系表）、值对象、`IamErrorCode`（29 个错误码）、17 个领域事件。**菜单聚合已迁出**：菜单目录归 M04，本模块只保留 `MenuCode` 值对象作为关联键 |
| 领域服务 | `EffectivePermissionResolver`（有效权限展开，含继承）、`RoleInheritancePolicy`（防成环）、`PermissionGrantPolicy`（授权上限）、`DataScopeResolver`、`PasswordPolicy`、`LoginAttemptPolicy` |
| 持久化 | 7 实体 + Mapper + 仓储实现；`V300__iam_core_tables.sql`（原 8 张表）+ `V301__iam_role_menu_by_code.sql`（`iam_role_menu` 改按 `menu_code` 关联、删除 `iam_menu`） |
| 应用层 | 9 个命令/查询服务 + `IamQueryFacade` |
| API | 5 个 Controller（Auth / User / Role / Permission / UserRole）+ 21 个 DTO。菜单树接口已删除，改由 M04 的 `GET /api/v1/system/menus/tree` 提供 |
| 权限判定 | `PermissionCheckerImpl`（全平台唯一实现，拒绝时发 `PermissionDeniedEvent`）、`RequiresPermissionInterceptor` |
| 认证 | Sa-Token 1.46.0 会话 + Redis；BCrypt 密码散列 |
| 初始化 | `IamBootstrapInitializer`：扫描 `@RequiresPermission` + 本模块目录，幂等注册权限点；`BuiltInRoleProvisioner`：平台模板 + 新租户复制 |
| 事件订阅 | M01 `TenantCreatedEvent` → 建内置角色 + 分配 `TENANT_OWNER`；M02 `EmployeeResignedEvent` → 停用账号 |

### 关键设计决策

| 决策 | 选择 | 理由 |
|---|---|---|
| 是否引入 Casbin | 不引入 | 其 policy 模型表达不了「部门子树」数据范围；且会形成两套权限真相 |
| 权限点/菜单是否带 `tenant_id` | 不带 | 它们是代码契约的一部分，随发布更新；带租户会出现「同码不同义」 |
| 菜单目录归属（决策 D1） | 迁到 M04 System | 菜单是**平台元数据**而不是权限数据。原先 `iam_menu` 既存结构又存权限绑定，「图标/展示配置归 M04」这条边界无法落地——两处都存结构就是两个菜单真相 |
| 角色-菜单关联键 | `menu_code`（原 `menu_id`） | 菜单重建或换 id 不会打断已有角色配置。代价是失去外键保护，一致性改由写入时经 `MenuCatalogFacade` 校验编码存在来保证 |
| 数据范围挂在哪 | 挂在「角色分配」上 | 同一 `ORG_ADMIN`，A 企业只看本部门、B 企业能看全企业 |
| 数据范围是否由 IAM 生成 SQL | 否，只给快照 | 否则 IAM 要知道所有业务表结构，模块边界破裂 |
| 权限点如何注册 | 扫描 `@RequiresPermission` | 权限点定义权在业务模块，注解已是唯一声明位置 |

### 测试与验证

| 类型 | 数量 | 结果 |
|---|---|---|
| 领域单测（模块内） | 42 | 全绿 |
| 架构测试 | 10 条规则 | 全绿 |
| API 集成测试 | 11 | 全绿（含菜单编码替换 2 条） |
| 仓储集成测试 | 12 | 全绿 |
| 初始化器集成测试 | 7 | 全绿 |
| **全量** | **385** | **BUILD SUCCESS**（Core 17 / Tenant 19 / Organization 145 / IAM 42 / System 12 / App 150） |

覆盖重点：角色继承成环、有效权限展开（含企业隔离）、数据范围解析、授权上限、
登录失败锁定与到期自动解除、**响应不含密码散列**、权限拒绝发事件、跨租户隔离、
**角色菜单按编码全量替换（含不存在编码被拒）**。

### 编码阶段发现并修复的缺陷

1. **企业级权限过度授权**（由测试发现）：`UserRole.effectiveIn` 原把
   `organizationId == 0` 当通配，导致不带企业路径的接口把所有企业级权限算进来，
   `ORG_ADMIN` 能管理全租户用户。已收紧为「必须有企业上下文且匹配」。
2. **`TenantProvisioningService` 无人调用**：写好了却没有任何事件订阅者，
   租户创建后不会建立所有者分配。已由 `TenantCreatedListener` 接线。
3. **设计文档与 schema 冲突**：`06-event-contract.md` §3.1 原写「允许 userId 不存在时先建分配」，
   但 `iam_user_role.user_id` 的外键使其无法写入。已改为「查不到账号则跳过并记日志」。
4. **内置角色解析出的权限恒为空集**（启用权限拦截时才暴露）：`RoleRepositoryImpl`
   按 `tenant_id IN (tenantId, 0)` 让租户看得到平台内置角色，因此
   `BuiltInRoleProvisioner.ensureForTenant` 常被「已存在」短路，租户侧拿到的其实是
   **平台模板的角色 id**；而 `RolePermissionRepositoryImpl` 只按调用方 `tenant_id`
   查权限行（内置角色的权限行在 `tenant_id = 0`），于是任何内置角色都解析出空权限集。
   权限拦截关闭时完全不可见，一旦启用就表现为「所有用户全 403」。已改为
   「本租户已配置权限点的角色以本租户为准（保住 D16 裁剪语义），其余回退平台默认」。

### 权限拦截启用（2026-09-18）

原为待决事项 O-3，现已决策（见 `OPEN-DECISIONS.md` D-5）。按「先登录态、后权限点」两步落地：

| 步骤 | 改动 | 验证 |
|---|---|---|
| ① 登录态校验 | 新增 `AuthenticationInterceptor`（只认会话，不看请求头/请求体）；`IamWebConfiguration` 注册顺序为「模块守卫 → 企业上下文 → 登录态 → 权限点」；开关 `nexora.iam.authentication-required` 默认 `true`；白名单仅 `POST /api/v1/iam/auth/login` 与 `GET /api/v1/platform/ping` | 未登录访问任意 `/api/v1/**` 返回 401 `UNAUTHORIZED`；白名单接口可达（登录接口对不存在的账号返回 `IAM_INVALID_CREDENTIALS` 而非 `UNAUTHORIZED`） |
| ② 权限点校验 | `nexora.iam.permission-enforcement-enabled` 默认 `true`，`@RequiresPermission` 未通过返回 403 `FORBIDDEN` | 以 `TENANT_MEMBER`（无任何权限点）访问用户列表 → 403；以 `TENANT_ADMIN` 访问用户列表 → 200，但重置密码接口 → 403（粒度真实生效） |

配套改动：

- **测试夹具**：新增 `AuthenticatedApiIntegrationTest`（继承 `AbstractIntegrationTest`），
  经**真实登录接口**取会话令牌并自动附加到 `perform(...)`。授权走仓储直接落 `UserRole`，
  绕开 `RoleAssignmentCommandService` 的「先有权限才能授权」死循环。
- **补登录态的既有集成测试**：M01 `TenantApiIntegrationTest`（`PLATFORM_ADMIN`）、
  M02 `OrganizationApiIntegrationTest`（`TENANT_OWNER`）、M03 `IamApiIntegrationTest`
  （`TENANT_OWNER`，跨租户用例改为双会话）、M04 `SystemThemeApiIntegrationTest`
  （`TENANT_OWNER`）。角色按各模块的真实职责选取，**没有给测试用户配全权限**。
- **前端**：`resolvePermissionMode` 默认改为 `strict`；新增 `RequireAuth` 会话守卫，
  `idle/loading` 显示加载态、`anonymous` 跳登录页，避免会话恢复期误判为无权限而闪 403。
- **未改动**：租户来源仍由 `TenantContext` / `X-Tenant-Id` 承载（O-1 未决），
  本次只做「登录态存在性校验」；健康检查与 OpenAPI 文档不在 `/api/v1/**` 前缀下，不受影响。

启用过程中暴露的两个问题（都不是拦截本身的问题，但只有开启拦截才看得见）：

1. **Sa-Token 的 `SaManager` 是 JVM 级全局，与多上下文测试不兼容**。
   Spring 测试会在同一 JVM 里为不同配置（是否 `@AutoConfigureMockMvc`、是否
   `webEnvironment = NONE`）建立并先后停止多个 `ApplicationContext`；上下文停止后
   它的 `LettuceConnectionFactory` 进入 STOPPED 状态，而 `SaManager` 仍可能指向那个
   上下文的 `SaTokenDao`。表现是登录/鉴权抛
   `IllegalStateException: LettuceConnectionFactory has been STOPPED` → 接口 500，
   而不是断言失败，定位成本高。已在 `AuthenticatedApiIntegrationTest` 的
   `@BeforeEach` 里把会话存储重新绑定到当前上下文（生产只有一个上下文，不受影响；
   会话仍真实写入 Redis）。
2. **持久化的本地测试库（`nexora_test`）里内置角色模板的权限点是陈旧的**。
   平台模板在早期开发轮次建立，当时 `organization:*` / `system:config:*` 等跨模块
   权限点还不存在；`BuiltInRoleProvisioner` 刻意「已存在则跳过」，于是模板永久缺少
   这些权限点。拦截关闭时完全不可见，一启用就表现为 M01/M02/M04 的集成测试大面积
   403 `缺少权限 …`。**清空测试库重新迁移后 48 条相关用例全部通过**，确认是库状态
   而非代码问题。这也印证了 O-13：升级到含新权限点的版本后，已有内置角色不会自动获得
   新权限点。

### 未完成事项

| 项 | 说明 |
|---|---|
| 前后端联调 | 按用户要求暂不做 |
| M03 前端 | ✅ 已完成（登录 / 用户列表与详情 / 角色列表与详情 / 我的资料） |
| ~~权限拦截默认关闭~~ | ✅ **已启用**（2026-09-18，见 `OPEN-DECISIONS.md` D-5）。`nexora.iam.authentication-required` 与 `nexora.iam.permission-enforcement-enabled` 默认均为 `true`：未登录一律 401（白名单仅登录接口与存活探针），`@RequiresPermission` 未通过一律 403。M01/M02/M03/M04 的集成测试已补登录态（新增 `AuthenticatedApiIntegrationTest` 夹具）。**遗留**：租户来源仍由 `X-Tenant-Id` / `TenantContext` 承载，本次只做登录态存在性校验，待 O-1 拍板 |
| 部门移动/停用事件订阅 | 设计稿要求它们失效部门级数据范围缓存，但当前 `EffectivePermissionResolver` 每次直接查库、**尚未引入缓存**，订阅了也是空转。待引入缓存时一并补上 |
| `CurrentOperatorResolver` 三份副本 | D49 只完成了 Core 侧上提，M01/M02 模块内的旧副本尚未清理 |
| 登录期租户解析 | 设计稿的登录请求体只有 `username/password`，但登录名租户内唯一，故实现用 `X-Tenant-Id` 请求头承载租户——**需评审确认** |
| **角色配置页读菜单目录的权限** | 菜单树改从 M04 的 `GET /api/v1/system/menus/tree` 读取，该接口要 `system:menu:view`。目前只有 `PLATFORM_ADMIN` 与 `TENANT_OWNER` 持有它——而这两者正好是仅有的持有 `iam:role:manage`（能改菜单配置）的角色，因此**保存路径不受影响**；但只读角色（如 `TENANT_ADMIN` 持有 `iam:role:view`）打开该 Tab 会看到「菜单目录加载失败」。需要人工确认：是给只读角色补 `system:menu:view`，还是在该 Tab 上按 `iam:role:manage` 控制显隐 |
| 前后端联调 | 按用户要求暂不做 |

---

## 七、M04 Nexora_System

> 依据：实施文档 §14（M04 System）。设计文档：`docs/modules/Nexora_System/01-09`（2230 行）。
> 本轮是 M04 交付后的**契约收口**：修掉三处「契约与实现不一致」，并补齐主题的整条链路。

### 后端实现

| 分层 | 内容 |
|---|---|
| 领域模型 | 值对象 `MenuCode` / `ConfigKey` / `FlagCode` / `DictionaryCode` / `CustomFieldCode` / `ThemeCode` / `ThemeVariables`；聚合 `Menu` / `ModuleRegistration` / `SystemConfig` / `FeatureFlag` / `DictionaryType` / `DictionaryItem` / `CustomFieldDefinition` / `CustomFieldValue` / `CustomStatus` / `CustomTag` / `Theme` |
| 领域服务 | `ConfigResolver`：**全模块唯一的回落实现**，平台默认（`tenant_id = 0`）+ 租户覆盖 |
| 持久化 | 13 个实体 + Mapper + 仓储实现；迁移 `V400`–`V404`（V404 放宽配置键字符集以支持 kebab-case） |
| 应用层 | 12 个用例服务 + 本轮新增 `ThemeQueryService` / `ThemeCommandService` |
| API | 9 个 Controller（本轮新增 `ThemeController`）；权限点见 `05-permission-matrix.md` |
| 对外契约 | `SystemConfigFacade` / `FeatureFlagFacade` / `DictionaryFacade` / `CustomFieldFacade` / `MenuCatalogFacade` |
| 缓存 | 3 个 Cached 仓储装饰器 + `SysCacheInvalidationListener`（事件 → 缓存键的完整映射表） |
| 初始化 | `SystemBootstrapInitializer`：平台默认参数/开关、内置字典、默认主题、模块注册、菜单初始数据；幂等且**不覆盖已有值** |
| 模块启停 | `SystemModuleGuardInterceptor` 覆盖 `/api/v1/system/**`：停用后写操作 `MODULE_DISABLED`、读操作放行 |

### 本轮收口：三处契约与实现不一致

**1. 主题页没有后端 Controller —— 已补齐整条链路**

契约 §9 定义了 `GET /system/themes` 与 `PUT /system/themes/{themeCode}`，但后端此前只有
`ThemeEntity`、`core.sys_theme` 与启动时写入默认主题。本轮补齐：

| 层 | 新增 |
|---|---|
| 领域 | `ThemeCode`（编码值对象）、`ThemeVariables`（**白名单不变式**）、`Theme`（两级聚合）、`ThemeRepository`、`ThemeChangedEvent` |
| 应用 | `ThemeQueryService`（平台默认 ∪ 租户覆盖，同码租户优先）、`ThemeCommandService`（只覆盖已有主题，未知编码 `SYS_THEME_NOT_FOUND`） |
| API | `ThemeController` + `ThemeResponse` / `UpdateThemeRequest`；权限 `system:config:view` / `system:config:manage` |
| 持久化 | `ThemeRepositoryImpl` + `JsonbStringTypeHandler`（见下） |
| 初始化 | `ensureDefaultTheme()` 由裸 SQL 改回走仓储；菜单初始数据补 `system:themes` |

白名单是**主色 / 正文色 / 次要文字色 / 边框色 / 圆角**五个键，定义在
`ThemeVariables.ALLOWED_KEYS`，越界抛 `SYS_THEME_VARIABLE_NOT_ALLOWED`。
校验放在**值对象构造器**里而不是应用服务里：只要拿得到 `ThemeVariables` 就一定是白名单内的键，
不存在「某条写入路径忘了校验」的可能；读取侧同样过一遍，手工改库塞进去的越界键也不会被放行给前端
（那些值会被前端直接写进内联样式，放开等于任意 CSS 注入）。

**2. 契约文档与实现不一致（改文档）—— 已修正**

后端 `GET/DELETE /configs` 与 `PUT /feature-flags/{code}` 刻意不接受 `tenantId`
（防止跨租户越权），而契约 §4/§5 的示例仍带 `?tenantId=`。已修正为与实现一致，
并在 §1.2 写明原则、新增决策 D30：

> **租户一律取自服务端上下文（`TenantContext`），任何接口都不接受客户端指定 `tenantId`**
> ——查询参数、请求体、请求头都不行。

顺带修正的同类问题：

| 位置 | 问题 | 处理 |
|---|---|---|
| §4.1 / §4.3 / §5 | 示例带 `tenantId` 查询参数 / 请求体字段 | 去掉，并说明租户来源 |
| §1.2 | 交叉引用写成「见 §3.2」，实际内容在 §4.2 | 改为 §4.2 |
| §1.2 | 「写入显式指定 `tenantId`」与实现相反 | 改为「写入落到服务端上下文给出的租户」 |
| §5 | 响应示例缺 `description` | 补上并说明取值规则 |
| §6 | `PATCH/DELETE /dictionary-items/{itemId}` 未写必填的 `typeId` | 补上并说明理由 |
| §9 | 未标注 i18n / file-configs 接口尚未交付 | 明确标注「尚未交付」 |
| §9 | 主题一节只有一句白名单说明 | 重写为 §9.1：请求/响应形状、只覆盖不新建、白名单键表 |
| `07-ui-pages.md` §7 | 「恢复默认」按钮写成 `DELETE /configs/{key}?tenantId=x` | 去掉 `tenantId` |
| §12 | 新增 D30（租户来源）、D31（主题不支持任意 CSS） | — |

**3. `FeatureFlagResponse` 缺 `description` —— 已补齐**

领域模型 `FeatureFlag` 本来就有 `description`，但响应 DTO 没带出来，导致前端开关页
渲染不出设计稿（`07-ui-pages.md` §4.4）里的「说明」列。链路：`FlagResolution` 增加
`description` → `ConfigResolver` 填充 → `FeatureFlagResponse` 透出。
**取值规则与 `enabled` 同源**（租户级优先，未配置或说明为空时回落平台级）：
两者若各取一处，界面会出现「开关值来自租户、说明来自平台」这种自相矛盾的展示。

前端同步：`types.ts` 的 `FeatureFlag` 加 `description`；开关页恢复设计稿的列集合
（编码 / 说明 / 平台值 / 租户值 / 最终生效 / 操作），并**移除此前用来代替「说明」的「来源」列**
——它的信息已由「租户值」列的「未配置（继承平台）」与「最终生效」列表达。

### 顺手修掉的其它不一致

| 项 | 说明 |
|---|---|
| **自定义字段的 `jsonb` 写入实际是坏的** | `sys_custom_field_definition.options/validation` 是 `jsonb`，而 MyBatis 默认按 `varchar` 绑定 `String` 参数，PostgreSQL 拒绝隐式转换。**实测复现**：创建带选项的单选字段报 `column "options" is of type jsonb but expression is of type character varying`。已用同一个 `JsonbStringTypeHandler` 修复并补集成测试 |
| `ThemeChangedEvent` 有契约无实现 | `06-event-contract.md` §2 已定义，代码里没有。已补 |
| 前端导航有 `/system/themes`，后端菜单初始数据没有 | 已补 `system:themes` 菜单项（`system:config:view`） |
| `07-ui-pages.md` §4.4 的「说明」列渲染不出 | 见上（第 3 处） |

### 测试与验证结果

| 类型 | 数量 | 结果 |
|---|---|---|
| 领域单测（模块内） | 16 | 全绿（`ConfigResolverTest` 10 + `ThemeVariablesTest` 6） |
| 路由契约测试 | 2 | 全绿（期望路由表已含 §9 的两条） |
| 集成测试（新增） | 7 | 全绿（主题 HTTP 全链路 6 + 自定义字段 jsonb 往返 1） |
| 前端契约测试（新增） | 6 | 全绿（含「所有调用都不传 `tenantId`」） |
| **全量后端** | **398** | **BUILD SUCCESS**（Core 17 / Tenant 19 / Organization 145 / IAM 42 / **System 18** / **App 157**） |
| 前端全量 | **41** | `npm run test` 通过（原 35 + 新增 6） |
| 静态检查 | — | Checkstyle 0 error；lint 0 error（3 条既有 shadcn 警告）；typecheck / format:check / build 通过 |

主题的集成测试**必须跑真实数据库**：`sys_theme.variables` 是 `jsonb`，
`varchar` → `jsonb` 的绑定失败在单元测试与内存桩里永远看不见（M01 就是因此把同类列
从 `jsonb` 降成了 `text`）。因此新增 `JsonbStringTypeHandler`
（`setObject(..., Types.OTHER)`，不引用驱动私有类 `PGobject`）并写往返用例锁定。

### 未完成事项

| 项 | 说明 |
|---|---|
| 前后端联调 | 按用户要求暂不做；本轮只跑单测与静态检查 |
| 国际化 / 文件配置接口 | 契约 §9 已定义但**无 Controller**（契约中已标注「尚未交付」）。前端 `api.ts` 刻意不实现这两个调用 |
| 主题读缓存 | `06-event-contract.md` §5 给出映射 `ThemeChangedEvent → nexora:sys:theme:{tenantId}`，但主题读路径**尚未引入缓存**，因此 `SysCacheKeys` 与 `SysCacheInvalidationListener` 里刻意没加对应行（加了就是一行永不生效的死代码）。待主题读缓存落地时一并补 |
| `ThemeChangedEvent` 暂无订阅者 | 事件已按契约发布，但既无本模块缓存可失效、前端 SSE 推送也未实现（决策 D38 规划中） |
| 主题白名单未含「字号档位」 | `07-ui-pages.md` §4.7 提到「字号档位」，但设计基线（§7）只定了颜色与圆角，前端也没有对应渲染。开放一个没有渲染实现的变量，管理员改了看不到效果，比不提供更糟，故暂不开放 |
| 平台默认主题的 `created_by` | 默认主题改走仓储后不再写 `created_by`（原裸 SQL 写 `system`），与菜单/字典/参数等其它启动数据的处理一致（均为 `null`）。如需区分「系统写入」与「人工写入」，应统一在仓储层支持操作人，而不是只在主题一处特殊处理 |

---

## 八、M05 Nexora_Audit

> 依据：实施文档 §15（M05 Audit）、§4（模块化原则）、§36（数据库总体分区）、§38（ES 边界）、
> §57（Secrets）、§60（日志生命周期）。参考项目：1Panel / Harbor（§9 模块总表）。
> 本轮为**设计阶段**：产出 9 份设计文档，**未写任何 Java / TS 代码**，未改动已有文件（除本进度文档）。

### 设计文档

`docs/modules/Nexora_Audit/` 下 9 份，共 **3765 行**，标注 **116 项**待评审决策（D1–D116）：

| 文档 | 行数 | 重点内容 |
|---|---|---|
| `01-module-design.md` | 682 | 写入路径与可靠性、只增不改、租户与平台级隔离、敏感值二次防护、分区与索引特征 |
| `02-domain-model.md` | 464 | `AuditLog` / `AuditArchiveBatch` 两个聚合、脱敏与归一领域服务、只 append 的仓储 |
| `03-database-design.md` | 585 | `core.audit_log` 按月 RANGE 分区、3 个索引、敏感值库层 CHECK、归档批次表 |
| `04-api-contract.md` | 460 | 查询 / 详情 / 视角 / 统计 / 导出 / 归档接口；**明确声明不提供修改与删除接口** |
| `05-permission-matrix.md` | 249 | `audit:*` 四个权限点、平台级权限边界、M03 `IamPermissionCatalog` 必做改动 |
| `06-event-contract.md` | 344 | 端口 vs 领域事件的机制澄清、只订阅 `PermissionDeniedEvent`、防重复落库 |
| `07-ui-pages.md` | 331 | 6 个页面（审计/登录/高危/拒绝/平台级/归档）、详情抽屉、导出确认 |
| `08-reference-projects.md` | 215 | Harbor 领域模型 + 1Panel 信息架构（GPL-3.0，仅借鉴不复制）、一致性检查 |
| `09-test-plan.md` | 435 | 「不丢」的两条对立用例、分区裁剪 `EXPLAIN` 断言、不可变性的架构测试 |

### §15 业务范围（原文）

```text
登录日志 / 登录失败 / 操作日志 / 权限拒绝 / API 调用
高危操作 / SSH 命令 / 部署操作 / 文件操作 / 数据库查询
```

高危操作必须二次确认：删除服务器、重启服务器、删除容器、停止项目、回滚部署、删除制品、执行数据库查询。

### 与已有代码的对齐（设计基线来自实际代码，不是记忆）

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| 审计载体是 **Core 的端口**（同步方法调用），不是领域事件 | `Nexora_Core` `AuditEventPublisher` | 决定了写入路径的事务语义（D1） |
| 14 个命令服务已在调用 `CommandSupport.audit(...)` | M01–M04 | M05 **不改任何调用点**，只提供端口实现 |
| 端口用 `@ConditionalOnMissingBean` 注册兜底 | `NexoraCoreConfiguration` | M05 只需声明自己的 Bean，**Core 一行不用改** |
| `AuditEvent.tenantId` 是 `String` 且**可为 null** | `AuditEvent` | 需归一为 `bigint`（无法解析 → `0` 平台级） |
| `AuditEvent` **没有 IP / traceId / operatorId** | `AuditEvent` | M05 侧补全（不改 Core 契约，决策 D3） |
| `success` 在 `CommandSupport.audit` 里**硬编码为 true** | `CommandSupport` | 落库映射为三态 `result`，`DENIED` 只来自事件订阅 |
| 权限拒绝**只发事件、不调审计端口** | `PermissionCheckerImpl.publishDenied` | M05 必须订阅 `PermissionDeniedEvent`（唯一订阅） |
| 仓库无任何分区表先例 | 全部迁移脚本 | M05 是第一个使用 `PARTITION BY RANGE` 的模块 |

### 最关键的设计决策

**D1｜审计写入用独立事务（`REQUIRES_NEW`），不是与业务共事务。**

`AuditEventPublisher` 是同步端口，调用点在业务 `@Transactional` 内。
真实代码里 `AuthCommandService.login()` 在记录「登录失败」后**抛异常回滚**——
若审计与业务共事务，**登录失败审计会随回滚一起消失**，而它恰恰是 §15 的第一类需求。
因此偏差方向被定为「**宁可多记，不可漏记**」：业务回滚不影响审计，审计失败降级到
`NEXORA_AUDIT` 结构化日志 + 指标 + 进程内事件（不依赖 DB，因为 DB 可能正是故障源）。

**D2｜只增不改靠「没有方法 + 没有列 + 架构测试」三层，不靠约定。**

仓储只有 `append` 一个写方法；表**没有 `updated_at` / `updated_by`**
（与 M01–M04 的通用约定刻意不同）；架构测试断言「仓储不得有 update/delete 方法」。
归档是唯一的删除手段，且走**分区 `DETACH`**（不是行级 `DELETE`），
由状态机强制「先校验再删」，并**自身产生审计记录**。

**D3｜M05 只订阅 `PermissionDeniedEvent` 一个事件，其余一律不订阅。**

M03/M04 的事件契约写着「M05 订阅本模块全部事件」——这与代码事实不符：
登录、改密、角色变更**已经**走了端口。若再订阅 `UserLoggedInEvent`，
同一次登录会落**两条**审计（`iam.auth.login` + `USER_LOGGED_IN`），
且「审计条数」指标永久翻倍。权限拒绝是唯一例外，因为它发生在**拦截器**里，
那里没有命令服务、拿不到 `AuditEventPublisher`。
**需要同步修正 M03/M04 的事件契约文档**（详见 `06-event-contract.md` §6.2）。

### 其它关键决策（摘要）

| 决策 | 选择 |
|---|---|
| Schema | `core`（与 M01–M04 一致；`core` 的 schema 注释已含「审计（M01-M05）」） |
| 迁移号段 | **V500–V599**，目录 `db/migration/audit/`（与 M03=V3xx、M04=V4xx 的分段约定一致） |
| 错误码 | `AuditErrorCode` 定义在本模块 `com.nexora.audit.domain`，不堆进 Core |
| 分区 | 按月 RANGE，**建 DEFAULT 分区兜底 + 非空告警**（不丢 > 整齐） |
| 索引 | **只建 3 个**（写入是常态、查询是例外，每个索引都是写放大） |
| 查询纪律 | **必须带时间范围，上限 90 天**，用错误码把分区纪律变成契约 |
| 敏感值防护 | 四层：应用脱敏（锚定键值形态）+ 截断 + **库层 CHECK** + 架构测试 |
| 脱敏边界 | 裸关键词「密码」与 `vault://` 引用**不脱敏**（过度脱敏会让 detail 信息量归零） |
| 租户隔离 | 接口**一律不接受客户端传 `tenantId`**（沿用 M04 决策 D30）；平台级查询另开受控接口 |
| 平台级审计 | `tenant_id = 0`；租户管理员不可见；平台方跨租户查询**自身留痕且标 `highRisk`** |
| 保留期 | Hot 180 天 / Archive ≥ 3 年（**需查证**，实施文档未规定审计保留期）；走 M04 两级配置 |
| ES | 第一阶段**不引入**；PG 为唯一权威，ES 第二阶段做只读副本（§38） |
| 数据范围 | **不接入**（`audit_log` 无 `organization_id`，且历史记录的部门归属无法正确反推） |
| 缓存 | **刻意不缓存**（冷路径 + 强一致：「刚发生的事查不到」是审计最常见的用法） |

### 需要同步修改的其它模块（编码时必做）

| 模块 | 改动 | 原因 |
|---|---|---|
| M03 `IamPermissionCatalog` | `PLATFORM_ADMIN` 补 `audit:`；`TENANT_LEVEL_CROSS` 补 `audit:log:view`；`TENANT_OWNER` 单独补 `audit:log:export` | 否则「权限点注册了但没人有」——管理员进不去审计页且**不报错**（M04 已踩过） |
| M03 `06-event-contract.md` §4 | 「M05 订阅本模块全部事件」→ 仅 `PermissionDeniedEvent` | 避免同一次登录落两条审计 |
| M04 `06-event-contract.md` §4 | 「M05 订阅本模块全部事件」→ **不订阅** | 同上 |
| M00 Core | **无需改动** | `@ConditionalOnMissingBean` 已支持替换兜底实现 |

### 未完成事项

| 项 | 说明 |
|---|---|
| 编码 | 本轮为设计阶段，**未写任何代码**，`backend/modules/Nexora_Audit/` 仍只有 `pom.xml` 与 `package-info.java` |
| 设计评审 | 116 项决策待评审；其中 D1（事务边界）、D2（Schema 归属）、D3（补全 `AuditEvent` 缺口的方式）为**阻塞项** |
| 前后端联调 | 未开始（无实现） |
| `STREAM` 通道 | API 调用 / SSH / 部署 / 文件 / 数据库查询审计**只定接口不实现**（无真实量级数据，不凭空造批量参数） |
| ES 检索副本 | 第二阶段（§38） |
| 对象存储归档 | 依赖 M19 Storage（P2，未交付）；第一阶段导出到本地/挂载路径 |
| 自动归档调度 | 只提供幂等运维脚本，未引入调度器（定时任务选型**需查证**） |

### 需查证事项（未编造，已标注）

| # | 事项 |
|---|---|
| 1 | **审计保留期数字**：§59 给的是监控数据、§60 给的是日志，**均非审计**。本稿按 §60 的 180 天上取为 Hot、按行业惯例取 Archive 3 年 |
| 2 | **§36 的 `audit` schema** 是否意味着「审计必须物理隔离」（独立备份/权限）？本稿选了 `core`（决策 D2） |
| 3 | **「API 调用」审计的范围**：§15 列了但未说明是全量还是采样。本稿默认关闭，由 Feature Flag 控制 |
| 4 | **定时任务选型**：§46 是否规划 Quartz / Spring Scheduling？影响归档调度 |
| 5 | **实际审计量级**：影响分区粒度（月 vs 天）与是否上 ES |
| 6 | **导出上限 100,000 行** 是否合理 |
| 7 | **`AuditContextFilter` 的顺序**：必须在租户/登录态解析之后，否则操作人与租户兜底解析取不到值 |
| 8 | **DB 账号是否可授予「无 DELETE 权限」**（不可变性的库层防线之一） |
| 9 | **`ck_audit_log_time_order` 的 5 分钟** 是否足以吸收集群时钟偏差 |
| 10 | **M12/M13 是否能在不写库的前提下处理 `AuditWriteFailedEvent`**（该事件的订阅方不得写库） |
| 11 | **`AuditEvent` 是否应改由 Core 扩展**（加 IP/traceId/operatorId）：本稿选 M05 侧补全，代价是 14 个调用点不动、收益是 Core 保持纯领域契约 |
| 12 | **§15 高危操作未二次确认时是否发事件**：若不发，`DENIED` 的这条来源第一阶段会缺 |

**查证结论（2026-09-17）**：上述 12 项已逐项查实，结论与依据见 `docs/modules/Nexora_Audit/10-open-questions.md`（另含 M05 正文另外 4 项标注）；其中 1 项为项目已规定、12 项为项目未规定需建议、2 项为代码现状、2 项查不到，并发现 3 处设计基于错误前提（含 1 处跨模块动作清单遗漏 M01/M02）。M05 各文档的「需查证」标注已改为指向该文档。

---

## 九、M06 Nexora_Project

> 依据：实施文档 §16（M06 Project）、§4（模块化原则）、§13（权限命名）、§44（URL 约定）、
> §49/§50（测试与门禁）、§52（DoD）、§57（Secrets）、§36（数据库总体分区）。参考项目：Plane（§9 模块总表）。
> 本轮为**设计阶段**：产出 9 份设计文档，**未写任何 Java / TS 代码**，未改动已有文件（除本进度文档）。

### 设计文档

`docs/modules/Nexora_Project/` 下 9 份，共 **6769 行**，标注 **155 项**待评审决策（D1–D152，含 D80a/D80b、D105a/b/c 三处子编号）：

| 文档 | 行数 | 重点内容 |
|---|---|---|
| `01-module-design.md` | 859 | 项目与组织的关系（数据范围判定依据）、模块边界与降级矩阵、审计清单与高危判定、需同步修改的其它模块 |
| `02-domain-model.md` | 844 | 7 个聚合、`ProjectMembershipPolicy`（项目角色唯一实现）、`ProjectVisibilityResolver`、12 个发布事件 / 4 个订阅事件 |
| `03-database-design.md` | 815 | **Schema 归属冲突的显式标注（D42，阻塞项）**、7 张表 DDL、部门快照列与 `varchar_pattern_ops` 索引、三种数据范围的执行计划 |
| `04-api-contract.md` | 817 | 27 个接口、`ProjectErrorCode` 全量错误码、降级响应形状、**明确声明不提供的接口**、接口与权限对照 |
| `05-permission-matrix.md` | 1007 | 11 个 `project:*` 权限点、**企业级角色在项目接口上恒不生效的代码级论证**、`DataScopeSnapshot` → 查询条件逐值映射、**治理者规则**、M03 必做改动 |
| `06-event-contract.md` | 632 | **审计走端口不走事件**的逐动作论证、M02 四个事件的订阅细节、**订阅方审计租户归属缺陷路径**、防环 |
| `07-ui-pages.md` | 711 | 8 个路由（含 §16 未列的 milestones/views）、`projectTabs` 贡献机制、空态与错误态、权限路由 |
| `08-reference-projects.md` | 340 | Plane（AGPL-3.0）**仅借鉴概念不复制代码**、**Plane 结论未经源码核对的显式声明**、与 M01–M05 的五处刻意差异 |
| `09-test-plan.md` | 744 | 数据范围六取值端到端、**部门路径前缀越权回归**、**并发「最后一个负责人」**、注解完整性架构测试、需补的其它模块测试 |

### §16 业务范围（原文）

```text
创建项目 / 项目归档 / 项目成员 / 项目角色 / 项目状态 / 项目标签 / 项目视图
项目看板 / Sprint-Cycle / Milestone / 项目时间线 / 项目文档入口 / 项目统计
```

核心实体：`project` / `project_member` / `project_role` / `project_label` / `project_cycle` / `project_milestone` / `project_view`。
前端页面：`/projects`、`/projects/:id/{overview,board,issues,cycles,members,settings}`。参考 Plane。

### 与已有代码的对齐（设计基线来自实际代码，不是记忆）

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| **`OrganizationContextInterceptor` 只匹配 `^/api/v1/organizations/(\d+)(/|$)`** | M03 `infrastructure` | 项目接口上 `OrganizationContext.get()` **恒为 0** → 企业级角色（`ORG_*`）**不参与** `project:*` 判定（D2） |
| **`UserRole.effectiveIn` 对 `ORGANIZATION` 作用域要求 `organizationId > 0`** | M03 `domain.model` | 给 `ORG_*` 授予 `project:*` 是**无效授予且不报错**（D74） |
| **`DataScopeResolver` 对租户级分配的 `DEPARTMENT_AND_SUB` 不做子树展开** | M03 `domain.service` | M06 必须落 `department_path` 快照列并做前缀匹配（D11） |
| **`DataScopeResolver` 把 `CUSTOM` 折叠为 `ALL`** | M03 `domain.service` | **权限放大风险**；`04-api-contract.md` 的 `PROJECT_DATA_SCOPE_UNSUPPORTED` 实际不可达（已记为需反馈 M03） |
| **`DataScopeSnapshot.selfUserId` 是 `Long`，`EmployeeSnapshot.userId` 是 `String`** | M03 / M02 `api` | `SELF` 数据范围的三个分支需归一为字符串比较（**需查证 Q2**） |
| **`IamPermissionCatalog` 已含 `audit:`（M05 改动已落地），无 `project:`** | M03 `infrastructure` | M06 的必做改动是补 `"project:"`（三处，见 `05-permission-matrix.md` §8.2） |
| **`IamPermissionCatalogTest` 的第四个测试只断言 `system:`，不检查 `project:`** | M00 `Nexora_App` 测试 | 「企业级角色不持有 `project:*`」这条约束**没有测试保护**（需补，见 `09-test-plan.md` §8 #1） |
| **`CommandSupport.audit` 内部取 `TenantContext.get()`（ThreadLocal），不提供显式 `tenantId` 参数** | Core `application` | 事件订阅方若调命令服务，审计会落到 `tenant_id = 0`（平台级）→ M06 的订阅方**只操作仓储**（D89） |
| **`AuditTenant.normalize(null)` → `(0, resolved = false)`** | M05 `domain.model` | 上一条的后果不会报错，只会「租户在审计页看不到」 |
| **仓库中未找到 `@EnableAsync`，也未引入 `spring-modulith-starter-core`** | 全局 | `@ApplicationModuleListener` 的 `@Async` 是否生效**需查证**（Q5）；M06 的设计**不依赖**该结论 |
| **迁移脚本在各模块自己的 `resources/db/migration/<模块>/` 下** | M01–M05 | M06 的迁移放 `Nexora_Project/src/main/resources/db/migration/project/`（V600–V602） |
| **`V1__init_schemas.sql` 已建 `project` schema，注释为「项目、需求、任务、缺陷、测试用例（M06-M09）」** | `Nexora_App` | 与任务说明「schema 用 `core`」**冲突**，见下「最关键的设计决策」 |
| **`application.yml` 已注册 `nexora.modules.project`（artifact / display-name / order = 60）** | `Nexora_App` | 前端 `projectModule.order` 必须取 60（与后端一致） |
| **`frontend` 的 `REGISTERED_MODULES` 是编译期数组** | `frontend/src/app` | 项目内 Tab 用 `FrontendModule.projectTabs` 贡献（与 `navItems` 同构） |
| **`EmployeeResignedListener`（M03）订阅 `EmployeeResignedEvent` 并调用自己的命令服务** | M03 `infrastructure` | M06 **不沿用**这个模式（会带出审计租户归属问题），差异理由见 `06-event-contract.md` §7.2 |

### 最关键的设计决策

**D2/D1｜项目可见性由「两个维度各管一段」决定，且企业级隔离不靠企业级角色。**

M03 的企业上下文来自 URL 正则匹配，`/api/v1/projects/**` 不匹配 → `OrganizationContext` 恒为 0 →
`UserRole.effectiveIn(tenantId, 0)` 对 `ORGANIZATION` 作用域返回 `false`。
因此**给 `ORG_*` 授予 `project:*` 是无效授予，而且不报错**。
本稿的落地是：**企业级靠 `project.organization_id`（数据范围过滤），部门/个人级靠成员关系快照**；
想表达「某企业管理员管本企业项目」，正确做法是**租户级自定义角色 + `ORGANIZATION` 数据范围**。
代价是「企业级角色直管本企业项目」第一阶段不支持——**这条必须在评审时被看见**（备选方案 B/C 见 `01-module-design.md` §4.1.2）。

**D78｜`ALL` 数据范围等同项目 `OWNER`（「治理者」规则）——本模块唯一的权限例外。**

不加这条会有**两处死锁**：① 租户管理员能看见项目、有全部权限点，但不是成员 → 改不了，也加不进自己
（加成员要求 `≥ OWNER`）；② 唯一负责人离职后（外部事件不可拒绝）项目变成 0 个 `ACTIVE OWNER` → 永久冻结。
规则只有一处实现（`ProjectMembershipPolicy`），且**治理者身份必须写进审计**（`detail.asRole = "GOVERNOR"`）+ `WARN` 日志 + 指标。

**D42｜Schema 归属：本稿用 `project`，与任务说明的「用 `core`」冲突（阻塞项）。**

事实来源优先：`V1__init_schemas.sql` 明确为 M06–M09 预留了 `project` schema
（`core` 的注释止于 M05），§36 的 schema 建议示例也是 `project.project` / `project.task` / `project.issue`，
M05 也遵循了「按注释归属」的先例。**因此本稿选 `project`**，并在 `03-database-design.md` §0 给出 A/B 两方案与代价。
**若评审坚持 `core`，改动范围仅限 schema 前缀与 V600–V602 的建表语句**（表名/列/索引/约束全部不变）。

### 其它关键决策（摘要）

| 决策 | 选择 |
|---|---|
| Schema | **`project`**（依据 §36 + V1 注释；与任务说明冲突，见 D42 阻塞项） |
| 迁移号段 | **V600–V699**，目录 `Nexora_Project/src/main/resources/db/migration/project/` |
| 错误码 | `ProjectErrorCode` 定义在本模块 `com.nexora.project.domain`，不堆进 Core |
| 对外契约 | `com.nexora.project.api`（标 `@NamedInterface("api")`）+ `com.nexora.project.domain.event`（标 `@NamedInterface("events")`） |
| 权限点 | **11 个**（读写分离 + 子资源分离，含独立的 `project:member:view`）；**不定义 `project:delete`**（无物理删除） |
| 项目角色 | **固定枚举 `OWNER`/`MEMBER`/`VIEWER`，不建表**（对 §16 实体清单的**有意偏离**，D9） |
| 权限判定 | 两级 AND：权限点（拦截器，403 `FORBIDDEN`）→ 可见性（404）→ 归档（409）→ 项目角色（403 `PROJECT_ROLE_INSUFFICIENT`）→ 乐观锁（409） |
| 数据范围 | **接入**（第一个真正接入的业务模块）；`department_path` 前缀匹配**必须带尾斜杠**（`/5/` vs `/50/` 越权） |
| 物理删除 | **不提供**，只提供归档（可逆） |
| 乐观锁 | **仅 `project` 表引入 `version`**（M01–M05 无先例；成员变更**不影响**该版本号） |
| 自定义字段 | 读走 M04 的 `CustomFieldFacade`（只读），**写需 M04 新增写入 Facade**（D5）；`entityType = "project"` |
| 审计 | 全部走 `CommandSupport.audit`（**16 个调用点**），**不订阅任何事件来落审计**（D90） |
| 高危动作 | 归档、转移负责人、移除成员、变更成员角色（4 个）；**「权限点风险等级」与「动作风险等级」分开**（转移负责人复用 `project:update`） |
| 菜单 | 走 Core 新增的 `MenuCatalogContributor`（D10），不往 M04 的 `INITIAL_MENUS` 里加 |
| 缓存 | **只缓存企业快照**（key `nexora:project:org:{tenantId}:{orgId}`）；列表/详情/数据范围**不缓存** |
| 跨模块统计 | **不做**（M06 不得依赖 M07/M08）；第二阶段由下游反向推计数 |
| 项目看板 / 项目时间线 | **不做**（属 M08 展示层）；`/projects/:id/board` 与 `/issues` 由 M08 通过 `projectTabs` 贡献 |
| 项目文档 | 只存**外部链接**（`project_doc_link`），不做文档存储（D6，**需查证**） |
| 自定义项目状态 | **不做**（M04 的 `sys_custom_status` 无 Facade、无取值存储，D7） |
| 前端侧栏项 | **只 1 项**（`/projects`）；项目内二级导航用顶部 Tabs（与 M05 的 6 项形成对比，理由见 `08-reference-projects.md` §5.1 #5） |

### 需要同步修改的其它模块（编码时必做）

| 模块 | 改动 | 原因 |
|---|---|---|
| M03 `IamPermissionCatalog` | ① `PLATFORM_ADMIN` 补 `"project:"`；② `TENANT_COMMON_CROSS` 补 `"project:"`；③ `TENANT_MEMBER` 由 `List.of()` 改为 `List.of("project:view","project:member:view")`。**`ORG_*` 一律不补** | 否则「权限点注册了但没人有」——管理员进不去项目页且**不报错**（M04/M05 已连续踩过）。① 会被 `IamPermissionCatalogTest` 拦住，②③ 是静默的 |
| M03 `05-permission-matrix.md` §4/§5 | 补「项目接口上企业上下文为 0，企业级角色不参与 `project:*` 判定」+「企业级隔离请用『租户级角色 + `ORGANIZATION` 数据范围』」 | 否则使用者会反复踩「配了 `ORG_ADMIN` 却不生效」且无从排查 |
| M03 `IamPermissionCatalogTest` | 第四个测试扩展为「企业级角色不持有 `system:*` **与 `project:*`**」 | 现有断言只查 `system:`，§4.4 的约束**没有测试保护** |
| M03 `DataScopeResolver` | 修 `CUSTOM` 折叠为 `ALL` 的**权限放大**问题（实现取值语义或在授予时拒绝）+ 修正 `DataScopeSnapshot` 的 Javadoc（「已展开」与实现不符） | 已确认的两处「文档/实现不一致」，前者是**放大**（危险） |
| M00 `Nexora_Core` | ① 新增 `com.nexora.core.module.MenuCatalogContributor`；② 上提 `JsonbStringTypeHandler` 到 `com.nexora.core.persistence`；③ **建议**给 `CommandSupport.audit` 增加显式 `tenantId` 重载 | ① 菜单动态注册；② `project_view.filter_json` 需要 `jsonb` 绑定；③ 非 HTTP 线程的审计无法落到正确租户 |
| M04 `SystemBootstrapInitializer` | 注入 `List<MenuCatalogContributor>`，合并各模块贡献的菜单 | 避免 M04 成为全平台菜单清单的中心 |
| M04 `com.nexora.system.api` | 新增**自定义字段写入** Facade | M06 需要一条合规的取值写入路径（否则前端直连会绕过项目角色） |
| M04 `JsonbStringTypeHandler` | 迁移到 Core 后删除 M04 侧副本，改为引用 Core 版本 | 避免两份实现 |
| M04 / M03 / M02 的 `06-event-contract.md` §4（§3） | 「`Nexora_Audit` (M05) 订阅本模块全部事件」→ **不订阅** | 避免后续模块照抄「发事件就算审计」（M05 已提出，尚未落地） |
| M02 `06-event-contract.md` §2.2/§2.5 | `DepartmentMovedEvent` / `EmployeeDepartmentChangedEvent` 的订阅方**追加 M06 Project** | M02 的契约漏登记 M06（`DepartmentMovedEvent` 漏了会导致 `department_path` 前缀失效 → 可见性错位） |
| M02 `06-event-contract.md` §2.1 | `OrganizationDisabledEvent` 的 M06 用途由「该企业下项目标记不可用」改为「**失效企业名缓存**」 | M06 的实际处理**不改项目状态**（已有项目保持可读） |
| M02（改进项，非阻塞） | ① `DepartmentMovedEvent` 载荷增加 `oldPath`/`newPath`；② 新增批量员工查询接口；③ 明确 `EmployeeSnapshot` 是否含部门 id 与 `path` | ① 让 M06 不必用 `LIKE '%/<id>/%'`（无法走索引）；② 快照刷新与对账避免 N+1；③ **M06 编码阻塞项** |
| M05 | **无需改动** | M06 的审计走端口，M05 不需要认识项目 |
| M07 / M08 / M09 | 交付时通过 `com.nexora.project.api` 引用项目；前端通过 `FrontendModule.projectTabs` 贡献项目内 Tab | 依赖方向正确 |

### 未完成事项

| 项 | 说明 |
|---|---|
| 编码 | 本轮为设计阶段，**未写任何代码**，`backend/modules/Nexora_Project/` 仍只有 `pom.xml` 与 `package-info.java` |
| 设计评审 | **155 项**决策待评审；其中 **D42（Schema 归属）为阻塞项**，D2（企业级角色不可用）、D78（治理者规则）、D89（订阅方不调命令服务）为**需重点确认项** |
| 前后端联调 | 未开始（无实现） |
| 项目看板 / 项目时间线 | 属 M08 展示层，本阶段不做 |
| 跨模块项目统计 | 依赖方向禁止，本阶段不做（由 M07/M08 第二阶段反向推） |
| 项目文档存储 | 只存外部链接；实施文档是否规划文档/知识库模块**需查证** |
| 自定义项目状态 | 依赖 M04 补 Facade 与取值约定 |
| 模块禁用期间的快照对账 | **不做自动对账**（依赖 M02 的批量接口 + 自动修复会掩盖「事件投递失败」），改为启用时 `WARN` + 运维手册手工对账 |
| 自定义字段写入 | 依赖 M04 新增写入 Facade（`09-test-plan.md` 用例 176 会因它未实现而红——这是刻意的） |

### 需查证事项（未编造，已标注）

| # | 事项 | 影响 |
|---|---|---|
| Q1 | `CurrentOperatorResolver` 在 M06 接口上返回的是**数字字符串**还是登录名？ | `SELF` 数据范围用 `p.created_by = String.valueOf(userId)` 比较。若是登录名则**永不匹配**（创建者看不见自己刚建的项目） |
| Q2 | `EmployeeSnapshot.userId`（`String`）与 `DataScopeSnapshot.selfUserId`（`Long`）是否同一标识空间？ | 假设错误会让 `SELF` 数据范围**静默失效** |
| Q3 | M03 的权限点选择界面是否按作用域过滤（`ORGANIZATION` 作用域是否隐藏 `project:*`）？ | 决定「无效授予」是否有可见提示 |
| Q4 | `EmployeeSnapshot` 是否含部门 id 与 `department.path`？ | **M06 编码阻塞项**——部门快照刷新依赖它 |
| Q5 | `@ApplicationModuleListener` 的 `@Async` 是否生效（仓库无 `@EnableAsync`，也未引入 `spring-modulith-starter-core`）？ | 决定「订阅方审计落到平台级」这个缺陷是否存在；也影响 M03 的 `EmployeeResignedListener` |
| Q6 | M02 的 `EmployeeResignedEvent` / `DepartmentMovedEvent` 是否在**事务内**发布？ | `fallbackExecution = false` 时，事务外发布 → M06 的订阅**静默不生效** |
| Q7 | `OrganizationQueryFacade.findOrganization` 是否返回企业的**可用状态**？ | 「新建项目时校验企业未停用」依赖它 |
| Q8 | M02 是否已提供**员工列表 / 搜索**接口？ | 成员选择器无法实现 → 成员页不可用（当前 Facade 方法清单中**无**「按关键字搜员工」） |
| Q9 | M02 是否提供「当前用户可见的企业列表」接口？ | 列表页的企业筛选做不了（降级为「先不做」） |
| Q10 | `GET /projects/{id}` 的响应是否包含 `limits`（成员/视图/文档链接上限）？ | 前端的「上限」提示值来源（避免硬编码失真） |
| Q11 | 前端是否已有可复用的「表格 + 筛选栏 + 分页」组件？ | 若无，M06 需要先抽公共组件（会扩大工作量） |
| Q12 | M05 的 `SensitiveValueRedactor` 在哪个包？是否可跨模块复用？ | 决定 M06 的敏感值检测是复用还是自己实现（若在 `domain.service` 则架构测试会拦） |
| Q13 | 前端 E2E 的现有选型（Playwright / Cypress？） | 决定 `09-test-plan.md` §5 的 E2E 怎么写 |
| Q14 | 现有覆盖率门禁的具体数值与配置位置 | `09-test-plan.md` D143 |
| Q15 | `EmployeeDepartmentChangedEvent` 的 `SET_PRIMARY` 语义（一个员工能否属于多个部门？） | 决定「成员有多个部门时按哪个判定」 |
| Q16 | M02 是否提供批量员工查询接口？ | 决定快照刷新是逐行调还是批量；也决定禁用期对账能否实现 |
| P1–P6 | Plane 的 Module/Roadmap 职责划分、View 的 layout 取值与 filters 结构、Cycle 状态机、Label 是否跨项目、ProjectMember 角色枚举、项目内导航形态 | `08-reference-projects.md` §3.2 —— **本稿的 Plane 结论未经源码核对**（本地无 Plane 源码），编码阶段第一步必须克隆核对 |

**查证结论（2026-09-18）**：上述 Q1–Q16 ＋ P1–P6 ＋ M06 正文另外 9 处标注（共 **31 项**）已逐项查实，结论、依据（仓库路径+行号 / 官方文档 URL）与建议见 `docs/modules/Nexora_Project/10-open-questions.md`；其中 3 项为项目已规定、9 项为代码现状、7 项为项目未规定需建议、1 项查不到（P6，未核对 Plane 前端），并发现 **6 处设计基于错误前提**（**E1 最严重**：`05-permission-matrix.md` §14.2 的 F1 称 `CUSTOM` 折叠为 `ALL` 属权限放大，但 M03 已在核对当日 22:37 提交 `7091bbe` 改为 fail-closed 折叠为 `SELF`，该结论已失效；另有 E2 `spring-modulith-starter-core` 事实相反、E3 Plane 角色枚举来自二手资料且错误、E4 `EmployeeSnapshot` 无 `path`、E5 M03 无账号删除场景、E6 Plane 核对路径失效）。M06 各文档的「需查证」标注已改为指向该文档。

### 三处主动收缩（已明确标注，不是遗漏）

| # | 收缩项 | 理由 | 何时可恢复 |
|---|---|---|---|
| 1 | 自定义项目状态 | M04 的 `sys_custom_status` 只有定义、无 Facade、无取值存储 | M04 补 Facade 与取值约定后 |
| 2 | 项目文档存储 | 实施文档未规划文档/知识库模块（**需查证**） | 有文档模块规划后 |
| 3 | 跨模块项目统计 | M06 不得依赖 M07/M08（依赖方向） | M07/M08 交付后由它们反向推计数 |

> 第 4 处收缩见 `06-event-contract.md` §6.2：**模块禁用期间的数据一致性不做自动修复**
> （依赖未交付的 M02 批量接口，且自动修复会掩盖「事件投递失败」这个需要被看见的问题）。

---

## 十、M07 Nexora_Requirement

> 依据：实施文档 §17（M07 Requirement）、§9（模块总表：参考项目 Plane）、§4（模块化原则）、
> §13（权限命名）、§30/§36（数据库分区）、§44/§45（URL 与响应约定）、§49/§50（测试与门禁）、
> §52（DoD）、§53/§54（开源项目参考规则与参考项目）、§56/§57（数据隔离与 Secrets）。
> 本轮为**设计阶段**：产出 9 份设计文档，**未写任何 Java / TS 代码**，未改动已有文件（除本进度文档）。
> 开发顺序依据 AGENTS.md：**M06 之后是 M07**。

### 设计文档

`docs/modules/Nexora_Requirement/` 下 9 份，共 **9421 行**，标注 **140 项**待评审决策（D1–D140）：

| 文档 | 行数 | 重点内容 |
|---|---|---|
| `01-module-design.md` | 1291 | **需求可见性完全复用 M06 的代码级论证（D2）**、层级结构（3 层 + 物化路径）、状态机与「先校验后副作用」、**Schema 归属冲突（D43，阻塞项）**、19 个审计动作与 7 个高危判定 |
| `02-domain-model.md` | 1519 | 5 个聚合、**`RequirementPath`（尾斜杠环检测）**、**8 态状态机（16 条合法边 / 48 种非法组合）**、四眼原则、15 条不变式、7 个领域服务、12 个发布事件 / **0 个订阅** |
| `03-database-design.md` | 1134 | **§0 Schema 归属冲突的显式标注**、V700–V702、6 张表 DDL、**不建 `organization_id` 的论证**、`requirement_seq` 编码序列（`ON CONFLICT DO UPDATE ... RETURNING`）、**自检发现缺失的 `idx_requirement_tenant_status`** |
| `04-api-contract.md` | 1529 | **31 个接口**、41 条 `RequirementErrorCode`、**「一个动作一个端点」的 9 个流转接口**、降级响应形状（含 M06 自身不可用的降级方向）、`RequirementQueryFacade` + `RequirementSnapshot` |
| `05-permission-matrix.md` | 1142 | **15 个 `requirement:*` 权限点**、**§2 需求接口上企业上下文恒为 0 的代码级论证**、**五层判定（能力→可见性→状态→身份→内控）**、**§7 M07 不解析 `DataScopeSnapshot`（含架构测试约束）**、M03 三处必做改动 |
| `06-event-contract.md` | 661 | **审计走端口不走事件**的逐动作论证、**§3.3 诚实说明「当前几乎没有订阅方」**、12 个事件载荷的四条禁令、**订阅 0 个（逐个分析为什么不订阅）** |
| `07-ui-pages.md` | 912 | 6 个页面、`projectTabs` 贡献（**`order: 20` 是 M06 已预留的**）、**D103 阻塞项：项目内路由无法贡献**、四个二次确认、五个特有错误态 |
| `08-reference-projects.md` | 458 | **Plane 没有「需求」实体（§0.2）**、**不重复 M06 已完成的 Plane 源码核对**、**P7–P11（Issue 侧未核对）**、**§3.3 兑现并推翻 `01-module-design.md:301` 的一处引用** |
| `09-test-plan.md` | 775 | **状态机 64 种组合穷举（合法 16 / 非法 48）**、**§2.9「先校验后副作用」的顺序测试**、path 前缀与环检测最小完备集、编码序列并发、**索引元数据断言**、E2E 收缩为「登记在案」 |

### §17 业务范围（原文）

```text
新建需求 / 需求模板 / 需求提交 / 需求评审 / 需求驳回 / 需求确认 / 需求拆解
需求优先级 / 需求负责人 / 需求截止时间 / 需求关联项目 / 需求关联任务
需求关联测试用例 / 需求变更记录 / 需求评论 / 附件
```

原文开篇一句：**「这是『企业内部需求发布』模块。」**
核心实体（本稿）：`requirement` / `requirement_comment` / `requirement_attachment` / `requirement_change_log` / `requirement_template`（+ `requirement_seq` 编码序列）。
状态（§17 原文）：`DRAFT / SUBMITTED / REVIEWING / REJECTED / APPROVED / IN_PROGRESS / DONE / CANCELLED`。
核心关系（§17 原文）：`Requirement ├── Project / Task / Issue / TestCase`。参考 Plane。

### 与已有代码的对齐（设计基线来自实际代码，不是记忆）

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| **`V1__init_schemas.sql` 里根本没有 `requirement` schema**；其 `project` 注释明确写「项目、**需求**、任务、缺陷、测试用例（M06-M09）」，`core` 注释止于 M05；§36 的 schema 建议示例也无 `requirement` | `Nexora_App` | 与任务说明「schema 用 `requirement`」**冲突** → 本稿按事实写 `project`，记为**阻塞决策 D43**（与 M06 的 D42 同源） |
| **`application.yml` 已注册 `nexora.modules.requirement`（artifact / display-name / order = 70）** | `Nexora_App` | **无需改配置**；前端 `requirementModule.order` 必须取 70 |
| **`ProjectQueryFacade` 的 Javadoc 明确「本门面刻意不做可见性（数据范围）过滤」** | M06 `api` | M07 **无法自己实现可见性**（拿不到 `project_member` 表）→ 要求 M06 **新增 `ProjectVisibilityFacade`**（这是 M07 对 M06 的唯一硬依赖） |
| **`ProjectVisibilityResolver` 的注释指出「M06 的部门列是 `project_member.department_id`，而 M07 的会是别的列」** | M06 `domain.service` | M07 **不解析 `DataScopeSnapshot`**（D2）；架构测试断言 `com.nexora.requirement` 包下不引用它 |
| **`ProjectAccessGuard` 的五步顺序（权限点 403 → 可见性 404 → 归档 409 → 项目角色 403 → 乐观锁 409）不可调换** | M06 `application` | M07 **沿用同一骨架**，并在其中插入两层：**④ 需求状态**（409，在项目角色之前——M05 的教训）与 **⑥ 四眼原则**（403，在项目角色之后——内控是最后一层）。M07 的写操作因此是 **7 步**，且「④ 在 ⑤ 之前」「⑥ 在 ⑤ 之后」各有一条回归测试 |
| **`IamPermissionCatalog` 已含 `audit:`（M05）与 `project:`（M06），无 `requirement:`** | M03 `infrastructure` | M03 的必做改动是补 `"requirement:"`（**三处**，见 `05-permission-matrix.md` §8.2）；`ORG_*` 一律**不补** |
| **`CustomFieldWriteFacade.replaceValues(...)` 已交付（M06 当时争取的）** | M04 `api` | **M07 无需再要求 M04 改动**（与 M06 交付时不同）——这是「先做 M06 再做 M07」的收益 |
| **`project-tabs.ts` 的注释原文：「`order` 留了间隔（10/30/40/60/70/90），给 M07 的 `requirements`(20) 与 M08 的 `board`(5) / `issues`(25) 留位——它们交付时不需要改本文件。」** | 前端 M06 | M07 的 `order: 20` **不是本稿自选的**，而是 M06 已预留的（`07-ui-pages.md`） |
| **`frontend/src/modules/project/routes.tsx` 的 `projects/:id` 子路由硬编码 6 条** | 前端 M06 | **Tab 能贡献、路由不能贡献**的不对称 → **D103 阻塞项**（「点了会 404」） |
| **`ModuleConfiguration` 必须显式指定 bean 名（否则 `ConflictingBeanDefinitionException`）** | M06 | M07 用 `requirementModuleConfiguration`，`proxyBeanMethods = false` |
| **`ModuleGuardInterceptor("project", ...)` 注册在 `/api/v1/projects/**`** | M06 `adapter.input.web` | M07 的项目内需求接口**先经过 project 守卫**：停用 M06 时该路径的写方法返回「项目模块已禁用」而不是「需求模块已禁用」 |
| **`Result` / `Degradation` / `PageResult`（上线分页类型，字段名是 `records`）** | Core `common` | M07 的**接口响应**用 `PageResult`（`records` / `page` / `pageSize` / `total`），与实施文档 §45 一致。⚠️ **2026-09-26 更正**：原文写「`PageSlice` 的字段名是 `items` 而非 §45 的 `records`」，**判反了**——`PageSlice` 是应用层内部类型、不是线上形状；真实是**两种形状并存**（列表 `records` / 嵌套集合 `items`）。见 `Nexora_Requirement/04-api-contract.md` §1.1 与 §14 的 D60 |
| **`ModuleArchitectureTest` 的平台核心反向依赖清单已含 `com.nexora.requirement..`** | M00 测试 | M07 只需新增 `RequirementArchitectureTest`，不必改 M00 的测试 |
| **`.github/workflows/ci.yml` 的 `e2e-smoke` 是占位 job**（`if: workflow_dispatch`，**不在 `needs` 链上**） | CI | §50 的门禁链**当前缺最后一环** → M07 的 E2E 收缩为「登记在案」（`09-test-plan.md` §5.2） |
| **项目未配置任何覆盖率门禁**（`backend/pom.xml` 无 JaCoCo；`frontend/package.json` 无 coverage） | 全局 | `09-test-plan.md` 的 `domain ≥ 90%` 是**建议值**，不是 CI 断言；M07 **不引入** JaCoCo |
| **CI 用 `-Dgroups=architecture` / `-Dgroups=integration` / `-DexcludedGroups=integration` 分三档跑** | CI | M07 的测试类**必须打对标签**，否则会被 CI 静默跳过 |

### 最关键的设计决策

**D2｜需求可见性「完全复用 M06」，M07 只消费、不实现——这是本模块最重要的决策。**

M07 的技术前提是：**它拿不到 `project_member` 表**（跨模块），因此**技术上无法**自己实现可见性。
而 AGENTS.md 的「同一规则只能有一个可信实现」在这里是硬约束：
若 M07 自己写一份可见性解析，就会出现**两份实现**，而两份实现分歧时
用户会看到「项目列表里有这个项目，但它的需求列表是空的」——**且两份实现各自都是「正确」的，
没有任何测试能发现分歧**。
本稿的落地是：M06 **新增 `ProjectVisibilityFacade`**（`visibleProjects` / `isProjectVisible`
+ `VisibleProjects(unrestricted, projectIds, truncated)`），M07 只调它；
并加**架构测试**断言 `com.nexora.requirement` 包下不引用 `DataScopeSnapshot`、
不存在类名匹配 `.*Visibility.*Resolver` 的类型（**防止「绕过 289 却重复实现」**）。
**代价**：M06 必须为此改代码（这是 M07 对其它模块的唯一硬依赖）。

**D5/D8｜状态机「不允许跳步」，但「先校验状态再产生副作用」必须被测试锁住——M05 踩过的坑。**

M07 的 8 态状态机共 **64 种有序组合**，其中**合法 16 条、非法 48 条**。
「不允许跳步」的精确表述是「**不允许绕过 `APPROVED` 直接进入执行态**」——
`SUBMITTED → APPROVED` 是**合法**的（跳过的只是过程状态 `REVIEWING`，**没有绕过任何校验**）。
与 M05 的分界线是：**跳步后是否还有未执行的校验**。
更关键的是**顺序**：M05 的问题是「先执行副作用再过状态机」，导致「跳步也能生效」。
本稿的落地是**双重保险**：① 应用层命令服务的 8 步顺序固定（校验在副作用之前）；
② 领域层对象自校验；③ **测试断言「失败后聚合未变 + 无事件 + 无变更集 + 无审计」**——
**只有断言「失败后状态未变」才能真正防住它**（`09-test-plan.md` §2.9 单列一节）。

**D43｜Schema 归属：本稿用 `project`，与任务说明的「用 `requirement`」冲突（阻塞项）。**

事实来源优先：`V1__init_schemas.sql` **根本没有 `requirement` schema**，
且其 `project` 注释明确写「项目、**需求**、任务、缺陷、测试用例（**M06-M09**）」，
`core` 的注释止于 M05，§36 的 schema 建议示例也无 `requirement`，
M06 也遵循了「按注释归属」的先例。**因此本稿选 `project`**，
并在 `03-database-design.md` §0 给出 A/B 两方案与代价。
**若评审坚持 `requirement`，改动范围仅限 schema 前缀与 V700–V702 的建表语句**
（表名/列/索引/约束全部不变）。

### 其它关键决策（摘要）

| 决策 | 选择 |
|---|---|
| Schema | **`project`**（依据 §36 + V1 注释；与任务说明冲突，见 D43 阻塞项） |
| 迁移号段 | **V700–V799**（V700 主表 + 编码序列 / V701 评论+附件+变更记录 / V702 模板） |
| 表数量 | **6 张**（`requirement` / `requirement_seq` / `requirement_comment` / `requirement_attachment` / `requirement_change_log` / `requirement_template`） |
| 错误码 | `RequirementErrorCode` 定义在本模块 `com.nexora.requirement.domain`（41 条），不堆进 Core |
| 对外契约 | `com.nexora.requirement.api`（标 `@NamedInterface("api")`）+ `com.nexora.requirement.domain.event`（标 `@NamedInterface("events")`） |
| 权限点 | **15 个**（读写分离 + 子资源分离）；**不定义 `requirement:delete`**（无删除接口）、**不定义 `requirement:transfer-owner`**（复用 `requirement:update`）、**不定义 `requirement:statistics:view`**（无统计接口） |
| 层级结构 | **3 层**（`EPIC`/`STORY`/`SUBTASK`，`depth` 0–2）+ **物化路径**（`/12/45/`，首尾斜杠）+ **禁止跨项目父子**；移动时同事务批量前缀替换 |
| 环检测 | `RequirementPath.isAncestorOf`（**带尾斜杠**，`/12/45/` 不是 `/12/450/` 的祖先）。与 M06 的 `department_path` 是**同一个坑、失败方向相反**（M06 误判→越权；M07 误判→拒绝合法移动） |
| 状态机 | 8 态固定枚举，**不允许跳步**（但 `SUBMITTED → APPROVED/REJECTED` 合法）；**先校验状态再产生副作用**（应用层 + 领域层双重保险） |
| 四眼原则 | **创建者不能批准自己的需求**；**治理者不豁免**（M07 独有的第五层）；唯一例外是「创建者已离职 + 二次确认 + 高危审计」 |
| 权限判定 | **五层判定**（能力 → 可见性 → 需求状态 → 身份 → **内控**），写操作展开为 **7 步**：① 权限点 403 → ② 可见性 404 → ③ 项目归档 409 → ④ 需求状态 409 → ⑤ 项目角色 403 → ⑥ 四眼原则 403 → ⑦ 乐观锁 409；**顺序不可调换**（每条顺序都有具体理由） |
| 数据范围 | **只消费、不实现**（与 M06 相反）；M07 不解析 `DataScopeSnapshot`（含架构测试约束） |
| 物理删除 | **不提供**，只提供取消（`CANCELLED`）——避免 M08/M09 的孤儿数据 |
| 乐观锁 | `requirement` 表引入 `version`；**乐观锁保护整行**（改不同字段也会冲突，已在文档中说明） |
| 编码 | 后端生成 `REQ` + 6 位序号（`requirement_seq` 计数表 + `ON CONFLICT DO UPDATE ... RETURNING`）；**前端无法指定** |
| 自定义字段 | 读走 `CustomFieldFacade`，写走 **`CustomFieldWriteFacade.replaceValues`（整体替换语义，已交付）**；`entityType = "requirement"` |
| 审计 | 全部走 `CommandSupport.audit`（**19 个动作，其中 7 个高危、4 个需二次确认**），**不订阅任何事件来落审计**；`detail` 含 `asRole`，**驳回理由不进审计** |
| 事件 | **发布 12 个、订阅 0 个**（M07 不存任何跨模块快照，所有跨模块信息都是查询时实时取） |
| 缓存 | **不缓存**（读路径带用户维度，缓存键会退化成按用户） |
| 菜单 | 侧栏 **1 项**（`/requirements`，需求池）+ 项目内 **1 个 Tab**（`order: 20`，M06 已预留） |
| 需求池 vs 项目内列表 | **同一份数据的两个视角**（不是两份数据） |
| 附件 | **只存 `storage_key`，不存 URL**（URL 会过期、事实分散） |
| 变更记录 | **结构化 `ChangeSet`**（字段级 before/after），不是 HTML 活动流；**与审计是两件事，都要做** |
| 需求 → 任务 | **不做自动转换**（跨模块写入违反边界）；§17 只要求「关联任务」 |
| 自定义状态 / 类型 | **不做**（§17 给了 8 态与固定类型；M04 的 `sys_custom_status` 无 Facade，M06 已确立同一判断） |

### 需要同步修改的其它模块（编码时必做）

| 模块 | 改动 | 原因 |
|---|---|---|
| **M06 `com.nexora.project.api`** | **新增 `ProjectVisibilityFacade`**（`visibleProjects` / `isProjectVisible` + `VisibleProjects(unrestricted, projectIds, truncated)`）+ 对应实现与测试 | **M07 对 M06 的唯一硬依赖**。M07 拿不到 `project_member` 表，技术上无法自己实现可见性；且 `ProjectQueryFacade` 的 Javadoc 明确「刻意不做可见性过滤」。**未提供则 M07 的集成测试全红** |
| **M06 `frontend/src/modules/project/routes.tsx`** | 为 M07 的项目内需求页提供挂载点（**引入「路由贡献」机制**，或加占位路由） | **D103 阻塞项**：`projectTabs` 已预留但子路由硬编码 → 「Tab 能贡献，点了会 404」。两种方案都需评审（`07-ui-pages.md` D103） |
| M03 `IamPermissionCatalog` | ① `TENANT_COMMON_CROSS` 追加 `"requirement:"`；② `PLATFORM_ADMIN.crossModulePrefixes` 追加 `"requirement:"`；③ `TENANT_MEMBER.crossModulePrefixes` 追加 `"requirement:view"`。**`ORG_*` 一律不补** | 否则「权限点注册了但没人有」——管理员进不去需求页且**不报错**（M04/M05/M06 已连续踩过） |
| M03 `IamPermissionCatalogTest` | 新增三条断言：① `TENANT_MEMBER` 持有 `requirement:view`；② `TENANT_ADMIN` 持有全部 15 个；③ **企业级角色（`ORG_*`）不持有任何 `requirement:*`** | 现有测试只断言 `system:`，不检查 `requirement:` → `05-permission-matrix.md` §4.4 的约束**没有测试保护** |
| M03 `DataScopeResolver` / `DataScopeSnapshot` | **M07 不需要改**（M07 只消费 M06 的门面）；但 M06 的核对发现 `CUSTOM` 已改为 fail-closed 折叠为 `SELF`，**M07 的文档按 `SELF` 写** | 避免沿用 M06 文档里已失效的表述 |
| M03 `05-permission-matrix.md` | 补「需求接口上企业上下文恒为 0，企业级角色不参与 `requirement:*` 判定」+「企业级隔离请用『租户级角色 + `ORGANIZATION` 数据范围』」 | 与 M06 同一处补充（两处必须一致，否则会出现两套说法） |
| M04 | **无需改动**（`CustomFieldWriteFacade` 已交付） | M06 已争取到该 Facade |
| M04 `SystemBootstrapInitializer` | 收集 `MenuCatalogContributor`（M06 已提出） | M07 的侧栏项通过贡献机制注册；若收集逻辑未实现，菜单不出现且**不报错** |
| M02 `OrganizationQueryFacade` | 需返回**员工离职状态**（M07 的四眼原则例外通道依赖它） | 若拿不到离职状态，「创建者已离职 + 治理者代批」这条唯一例外通道**无法实现** |
| M05 | **无需改动** | M07 的审计走端口，M05 不需要认识需求 |
| M08 / M09 | 交付时通过 `com.nexora.requirement.api` 引用需求；**不得反向** | 依赖方向正确（M07 不依赖 M08/M09） |

### 未完成事项

| 项 | 说明 |
|---|---|
| 编码 | 本轮为设计阶段，**未写任何代码**，`backend/modules/Nexora_Requirement/` 仍只有 `pom.xml` 与 `package-info.java` |
| 设计评审 | **140 项**决策待评审；其中 **D43（Schema 归属）为阻塞项**，**D103（项目内路由无法贡献）为阻塞项**；D2（可见性委托）、D5/D8（状态机顺序）、D9（四眼原则不豁免治理者）为**需重点确认项** |
| M06 的前置改动 | **`ProjectVisibilityFacade` 未交付** → M07 无法编码（这是刻意的顺序依赖） |
| 前后端联调 | 未开始（无实现） |
| E2E | **本阶段不做**（项目无 E2E 框架，CI 的 `e2e-smoke` 是占位）；3 条用例已登记在案（`09-test-plan.md` §5.2） |
| 覆盖率门禁 | 项目未配置 JaCoCo；`domain ≥ 90%` 是建议值，需作为**平台级基建**统一引入 |
| 需求 → 任务 | 不做自动转换（依赖 M08 提供 Facade） |
| 需求视图 / 需求标签 / 需求关联（同表） | 均**不做**（§17 未要求；M06 的标签是项目内私有的，需求若要标签需重新设计唯一性与权限） |

### 需查证事项（未编造，已标注）

> **编号规则**：本表按**来源文档**分组（各文档自己的 Q 编号），不做全局重编号——
> 避免出现「同一件事在三个文档里三个编号」。
> 各文档的「需查证」小节是**唯一可信来源**，本表只是索引。

| 来源 | # | 事项 | 影响 |
|---|---|---|---|
| `03-database-design.md` §12 | Q1 | M06 的 `JsonbStringTypeHandler` **是否已上提到 Core**（`com.nexora.core.persistence`）？ | 模板表的 `default_custom_fields jsonb` 需要它；若未上提，M07 **不能**引用 M04/M06 的 `adapter` 包内版本 |
| `03-database-design.md` §12 | Q3 | 附件上传的实际流程（前端直传对象存储 vs 后端中转）是否已确定？ | 决定附件表的 `upload_status` 状态机形状 |
| `03-database-design.md` §12 | Q4 | `requirement.tree.max-depth` 是否有业务上界？ | 库层 CHECK 写死了 `depth BETWEEN 0 AND 2`；**本稿的 3 层是设计选择**，需评审确认（D3） |
| `03-database-design.md` §10 | — | 实施文档**未规定租户规模** | 容量估算的依据（本稿按「单租户 10 万需求」估算） |
| `04-api-contract.md` §15 | Q1 | Core 的 `Result.failure(NexoraError, String)` **是否支持携带 `data`**？ | `REQUIREMENT_CHILDREN_NOT_DONE` 希望返回「哪几个子需求没完成」 |
| `04-api-contract.md` §15 | Q2 | `ModuleGuardInterceptor` 对 `PUT` / `PATCH` 的「是否安全方法」判定 | 决定项目内需求接口的写方法是否被守卫拦住 |
| `04-api-contract.md` §15 | Q3 | 前端 `Can` 组件是否支持「项目角色」维度？ | 若只支持权限点，M07 需另建 `RequirementRoleGuard`（与 M06 的 `ProjectRoleGuard` 同构） |
| `04-api-contract.md` §15 | Q4 | **M06 是否接受新增 `ProjectVisibilityFacade`**？ | **M07 的整个可见性方案的硬前置**——不接受则方案要重做 |
| `04-api-contract.md` §15 | Q5 | 附件上传流程（同 `03` Q3） | 同 `03` Q3 |
| `09-test-plan.md` §10 | Q2 | M06 的测试用 `@MockitoBean`（Spring Boot 4）还是 `@MockBean`？ | M07 集成测试里 stub `ProjectVisibilityFacade` 的写法（**同一问题不能有两套写法**） |
| `09-test-plan.md` §10 | Q3 | M06 的 `RouteRegistrationTest` 怎么写的？ | M07 沿用同一形态（用例 246） |
| `09-test-plan.md` §10 | Q4 | M02 的 `OrganizationQueryFacade.findEmployee` 是否返回**离职状态**？ | 四眼原则的例外通道能否实现（用例 35/38） |
| `09-test-plan.md` §10 | Q5 | `ProjectVisibilityFacade` 的形状与 `truncated` 的确切语义 | M07 的 10 条可见性用例全部依赖它（**当前不存在**） |
| `09-test-plan.md` §10 | Q6 | 审计 `highRisk` 参数在 M06 的实际调用里为 `true` 的动作数量与名称 | M07 的 7 个高危动作断言的参照（用例 299） |
| `09-test-plan.md` §10 | Q7 | M06 的集成测试里 `TenantContext` / `CurrentOperator` 是怎么设置的？ | M07 集成测试的租户上下文做法（**同一问题不能有两套写法**） |
| `01-module-design.md` | — | 项目归档后能否给需求加评论 / 附件？ | **本稿未明确**（`06-event-contract.md` D89 记录该缺口） |
| `01-module-design.md` | — | `requirement_seq` 的序号超过 999999 时的行为（扩展位数 / 抛错） | **本稿未定义该边界**（`09-test-plan.md` 用例 81 允许「调查型测试」） |
| `08-reference-projects.md` §3.2 | **P7** | Plane 是否有**独立的 Epic 实体**，还是只有 `Issue.parent` 自引用 + 可配置 `IssueType`？ | **直接决定 `01-module-design.md:301` 那句「与 Plane 的 Epic/Issue 两级 + 子 Issue 一致」是否成立**——若不成立，必须把「3 层」的理由从「与 Plane 一致」改为「本项目的主动收缩」 |
| `08-reference-projects.md` §3.2 | **P8** | Plane 的 `Issue.parent` 是否有深度限制、是否做环检测？ | 决定 M07 的 3 层上限与 `path.isAncestorOf` 环检测是「跟随」还是「收缩」 |
| `08-reference-projects.md` §3.2 | **P9** | Plane 的 `State` 的 `group` 取值集合、是否允许跨 group 直接跳转？ | 决定「不允许跳步但允许 `SUBMITTED → APPROVED`」这一判断是否有先例 |
| `08-reference-projects.md` §3.2 | **P10** | Plane 的 `IssueComment` 是否支持多级嵌套？ | 决定 M07 的「一级回复」是收缩还是跟随 |
| `08-reference-projects.md` §3.2 | **P11** | Plane 的 `IssueAttachment` 是存文件还是存链接？ | 决定 M07「只存 `storage_key`」的表述方式 |

**查证状态（本轮）**：**P7–P11 全部为【未核对】**——
M06 已于 2026-09-18 用一手源码核对了 **Project 侧**（P1–P6，路径 `apps/api/plane/db/models/`，分支 `preview`），
**Issue 侧未核对**。本稿**不重复 M06 已完成的核对**（同一份源码核对两次会产生两份可能不一致的结论），
只登记 M07 需要的 **P7–P11**，并在 `08-reference-projects.md` §3.2 给出「边界声明」：
**本文档中出现、但 P7–P11 未覆盖的 Plane 陈述，必须能被删掉而不影响任何决策**。
另：`08-reference-projects.md` §3.3 **显式承认 `01-module-design.md:301` 的那处引用是在未核对的情况下写的**，
并给出两种结论下各自需要改什么——**这是本稿主动暴露的一处「理由可能写错」的风险**（与 M06 的 E3/E6 同类）。
`03` / `04` 的 Q2 / Q5 与 M06 的核对结论一致（`ProjectSnapshot` 含 `organizationId`；M04 的配置支持 `NUMBER`）。

### 三处主动收缩（已明确标注，不是遗漏）

> 原文见 `01-module-design.md` §15。**三处都不是「做不完」，而是「现在做会做歪」。**

| # | 收缩项 | §17 原文 | 收缩理由 | 何时可恢复 |
|---|---|---|---|---|
| 1 | **需求关联任务 / 测试用例** | 「需求关联任务」「需求关联测试用例」 | 数据所有权在 M08 / M09；M07 依赖它们会让交付被未交付模块阻塞（§1、§3） | M08 / M09 交付后，由它们反向写入 `requirement_id` |
| 2 | **附件的文件存储** | 「附件」 | M19 Storage 未交付；只存元数据 + 外部对象键（`storage_key`，§4.4.2） | M19 交付后接入上传 / 下载 |
| 3 | **需求模板的正文结构** | 「需求模板」 | 正文结构属知识库范畴，实施文档未规划文档模块（M06 已查证） | 有文档模块规划后 |

> **第 4 处收缩见 `09-test-plan.md` §5.2**：**E2E 本阶段不做**（项目无 E2E 框架，
> CI 的 `e2e-smoke` 是占位 job 且不在 `needs` 链上）——3 条用例已登记在案，待平台引入 Playwright 后实现。
>
> **第 5 处收缩见 `09-test-plan.md` §6**：**覆盖率门禁不引入**（项目未配置 JaCoCo；
> 若引入应作为平台级基建统一引入，否则 M07 一套、其它模块一套）。

### 待查证项查证完成（2026-09-21，产出 `10-open-questions.md`）

**M07 的 P7–P11 与各文档「需查证」标注已全部查实**（Plane 用**一手源码**核对：分支 `preview`，commit `02c19e1`，未用二手资料）；**发现 4 处设计文档基于错误前提**（E1 Plane 无独立 Epic 实体，`01-module-design.md:301` 的「与 Plane 的 Epic/Issue 两级一致」不成立、P8 证实 Plane 的 `parent` 无深度限制即无限层 → 决策不变但理由须改为「主动收缩」；E2 `EmployeeSnapshot` **无 `INACTIVE` 取值、无 `resigned` 字段**（枚举为 `PENDING/ACTIVE/RESIGNED/DISABLED`，判定应写 `status == "RESIGNED"` 或 `!active`）——**`status` 是 `String`，写错编译通过、例外通道静默永不触发**；E3 **M06 无「项目改归属」能力**、`ProjectUpdatedEvent.changedFields` 不含 `organizationId` → 方案 B 的快照刷新无触发源；E4 `Result.failure` **硬编码 `data = null`** → D68 的「错误响应带 `data`」无法实现，建议改独立读接口）；**两个当时的硬阻塞项已由 M06 修复**（`07d3404` 交付 `ProjectVisibilityFacade`，签名与 M07 假设**逐字一致**；`599ab1c` 实现路由贡献机制解 D103，**M07 只需在自己的 `module.ts` 加 `projectRoutes`，不改 M06 文件**）；**D43 的 `project` schema 判断成立**（`V1__init_schemas.sql:11-12` 的注释逐字覆盖 M06–M09，且无 `requirement` schema）；**另注**：本文件上文「`routes.tsx` 子路由硬编码 6 条」与「M06 文档未补 `ProjectVisibilityFacade` 契约」两条状态已变化（前者已修复，后者代码已交付而 M06 文档仍待补）。结论与逐条来源见 `docs/modules/Nexora_Requirement/10-open-questions.md`。


