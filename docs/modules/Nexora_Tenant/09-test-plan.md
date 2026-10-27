# Nexora_Tenant 测试计划

> 依据：实施文档 §49（测试策略）、§50（CI 质量门禁）、§52（Definition of Done）
> 状态：设计稿

---

## 1. 测试分层

| 层 | 目标 | 依赖 | 运行时机 |
|---|---|---|---|
| Unit | 领域规则、状态机、值对象、策略 | 无 | 每次提交 |
| Integration | 仓储、缓存、API 层、事件发布 | 数据库 / Redis | 每次提交 |
| Architecture | 模块边界、依赖方向 | 无（静态分析） | 每次提交 |
| E2E | 核心业务闭环 | 完整应用 | 合并前 |

§49 对 Unit 层的测试对象定义为「Domain / Policy / State Machine / Permission / Parser / Resolver」，
本计划严格对应。

---

## 2. 单元测试

### 2.1 领域模型

| 用例 | 验证点 |
|---|---|
| `Tenant_创建时状态应为ACTIVE` | 初始状态正确 |
| `Tenant_禁用后再启用应回到ACTIVE` | `ACTIVE → DISABLED → ACTIVE` |
| `Tenant_归档后不可再变更` | 所有变更方法抛 `TENANT_ARCHIVED` |
| `Tenant_重复禁用应被拒绝` | 非法流转抛异常，错误信息含当前状态 |
| `Tenant_未过期时isAccessible为true` | 状态与过期的正交性 |
| `Tenant_已过期时isAccessible为false` | 过期不改变 status |
| `Tenant_改名后编码保持不变` | 编码不可变 |

### 2.2 值对象

| 用例 | 验证点 |
|---|---|
| `TenantCode_合法编码应构造成功` | `acme`、`acme-2026`、`a1b` |
| `TenantCode_非法编码应拒绝` | 大写、下划线、以数字开头、长度越界、含空格 |
| `TenantName_空白应拒绝` | `""`、`"   "` |
| `TenantName_超长应拒绝` | 65 字符 |
| `SettingKey_单段键应拒绝` | `timeout` 不合法，`tenant.timeout` 合法 |
| `SettingValue_类型不匹配应拒绝` | `NUMBER` 类型传 `abc` |

### 2.3 领域服务与策略

| 用例 | 验证点 |
|---|---|
| `TenantCodeUniquenessPolicy_编码已存在应拒绝` | 依赖仓储桩 |
| `TenantOwnershipPolicy_移除最后一个OWNER应拒绝` | 返回 `TENANT_LAST_OWNER` |
| `TenantOwnershipPolicy_租户有多个OWNER时可移除` | 正常通过 |
| `TenantStatusTransitionPolicy_合法流转表` | 参数化测试覆盖状态机全部合法/非法组合 |

2026-10-27 实现对照：`TenantOwnershipPolicyTest` 验证最后所有者拒绝、多个所有者允许、
不减少所有者时不查询仓储及租户标识传递；`TenantCodeUniquenessPolicyTest` 验证编码占用与未占用、
逐次查询参数及仓储异常不静默放行。两者属于领域单元测试，不代替数据库并发、唯一索引或租户隔离集成验证。

> **参数化测试是重点**：状态机有 3 个状态 × 3 个操作 = 9 种组合，
> 必须穷举，不能只测「顺手的那几条」。

### 2.4 应用层用例（Command Handler）

| 用例 | 验证点 |
|---|---|
| `CreateTenantCommandHandler_应写入默认配置与开关` | 副作用完整 |
| `CreateTenantCommandHandler_重复编码应返回既有租户` | 幂等语义（D16） |
| `CreateTenantCommandHandler_应发布TenantCreatedEvent` | 事件载荷正确 |
| `DisableTenantCommandHandler_未二次确认应拒绝` | `CONFIRMATION_REQUIRED` |
| `RemoveMemberCommandHandler_应发布TenantMemberRemovedEvent` | 事件发布 |

应用层测试使用**仓储桩**（in-memory 实现），不启动 Spring 容器。

---

## 3. 集成测试

### 3.1 数据库策略（需决策）

| 方案 | 说明 | 取舍 |
|---|---|---|
| A. 本地 PostgreSQL 测试库 | 使用本机已运行的 PostgreSQL 18.6，建独立库 `nexora_test` | 无需拉镜像，启动快；但依赖开发者本机环境 |
| B. Testcontainers | 每次测试拉起独立 PostgreSQL 容器 | 完全隔离，CI 友好；**需要拉取镜像** |

**本稿倾向 A + B 组合**：

- 日常开发用 A（`nexora_test` 库，Flyway 在测试启动时迁移）
- CI 用 B（环境干净，不依赖预置服务）

理由：用户本机已有 PostgreSQL 18.6 且明确不希望为已有环境重复拉镜像；
但 CI 环境不能假设存在数据库，Testcontainers 是必要兜底。

> §2.5 已把 Testcontainers 列入技术栈，方案 B 不违背方案。

### 3.2 仓储测试

| 用例 | 验证点 |
|---|---|
| `TenantRepository_保存后可按键与编码查询` | 基本 CRUD |
| `TenantRepository_编码唯一约束生效` | 违反唯一约束时抛出明确异常 |
| `TenantRepository_乐观锁版本递增` | 并发更新时版本冲突被检测 |
| `TenantRepository_分页与筛选` | status / keyword 筛选正确 |
| `TenantMemberRepository_查询用户所属租户` | 走 `idx_tenant_member_user` |
| `TenantSettingRepository_唯一约束按租户生效` | 不同租户可有同名键 |
| `TenantFeatureRepository_按租户隔离` | 租户 A 的开关不影响租户 B |

> **最后一条是租户隔离的关键回归测试**。每个仓储测试都应包含一条
> 「跨租户不串数据」的断言，这是多租户系统最容易出、也最难发现的问题。

### 3.3 缓存测试（Redis）

| 用例 | 验证点 |
|---|---|
| `TenantContextResolver_首次解析查库并写缓存` | 缓存穿透防护 |
| `DisableTenant_应主动失效缓存` | 禁用后立即读到新状态 |
| `TenantFeatureChanged_应失效开关缓存` | 开关变更即时生效 |
| `Redis不可用时降级查库` | 不因缓存故障导致业务中断 |

### 3.4 API 层测试

使用 `@SpringBootTest` + `MockMvc`：

| 用例 | 验证点 |
|---|---|
| `POST_tenants_应返回统一响应体` | §45 四字段结构 |
| `POST_tenants_响应头含X-Trace-Id` | §44 TraceId |
| `POST_tenants_参数非法应返回VALIDATION_ERROR` | 校验链路 |
| `GET_tenants_无权限应返回FORBIDDEN` | 权限链路 |
| `POST_disable_无confirmed应返回CONFIRMATION_REQUIRED` | 高危操作管控 |
| `GET_tenants_id_不存在应返回TENANT_NOT_FOUND` | 错误码 |
| `POST_switch_不属于该租户应返回TENANT_NOT_ACCESSIBLE` | 越权防护 |

### 3.5 事件测试

使用 Spring Modulith 的 `@ApplicationModuleTest` + `Scenario`：

| 用例 | 验证点 |
|---|---|
| `创建租户应发布TenantCreatedEvent` | 事件被发布且载荷完整 |
| `禁用租户应发布TenantDisabledEvent` | 含 reason |
| `事件在事务提交后才发布` | 事务回滚时事件不发出 |

> 最后一条尤其重要：若事件在事务提交前发出，订阅方可能在业务数据
> 尚未落库时就处理事件，造成数据不一致。

---

## 4. 架构测试

在 M00 已有的 `ModuleArchitectureTest` 基础上，为 Tenant 模块增加：

| 规则 | 验证点 |
|---|---|
| `Tenant模块不得依赖IAM的Entity或Mapper` | §4.2 跨模块 Entity 禁令 |
| `其它模块不得依赖Tenant的domain包` | 只能依赖 `api` 包 |
| `Tenant的Controller不得直接依赖Mapper` | M00 已有全局规则，此处覆盖新代码 |
| `Tenant的domain包不得依赖Spring与MyBatis` | 领域层纯净性 |
| `Tenant的api包不得依赖domain实体` | Facade 只返回 DTO/快照 |

> **`domain` 包不得依赖框架**是 DDD 落地的关键约束。
> 一旦领域层出现 `@Service`、`@Table` 之类的框架注解，
> 领域模型就无法脱离 Spring 做单元测试，充血模型也会逐步退化为贫血模型。

---

## 5. E2E 测试

工具：Playwright（§2.5）。覆盖 §49 定义的核心流程在租户维度的片段：

```text
平台管理员登录
 → 创建租户 acme（指定所有者）
 → 进入租户详情，确认默认配置已初始化
 → 修改配置 tenant.profile.timezone
 → 开启开关 server-terminal
 → 添加成员
 → 以该成员身份登录
 → 通过租户切换器切到 acme
 → 验证配置与开关生效
 → 平台管理员禁用租户
 → 验证该租户成员访问被拒绝
```

**关键断言**：切换租户后，页面数据必须完全切换（不残留上一租户数据）。
这是多租户前端最典型的 bug。

---

## 6. 测试数据管理

| 项 | 规则 |
|---|---|
| 隔离 | 每个测试用例使用独立租户（随机 code），测试结束清理 |
| 清理 | 通过 `@Sql` 或在 `@AfterEach` 中按 `tenant_id` 删除 |
| 不依赖顺序 | 测试之间不得有执行顺序依赖 |
| 不共用固定 ID | 禁止硬编码 `id = 1` 这类断言 |
| 测试库 | `nexora_test`，与开发库 `nexora` 物理隔离 |

---

## 7. 覆盖率与质量门禁（§50）

CI 流水线顺序（§50）：

```text
Lint → Compile → Unit Test → Architecture Test → Integration Test
     → Frontend Test → E2E Smoke → Build
```

任一失败禁止合并。

| 层 | 覆盖率目标 | 说明 |
|---|---|---|
| Domain（`domain/model`、`domain/service`） | ≥ 90% | 业务规则核心，必须高覆盖 |
| Application | ≥ 75% | 编排逻辑 |
| Adapter | ≥ 60% | 以集成测试为主 |
| 整体 | ≥ 70% | — |

> 覆盖率是**下限而非目标**。`domain` 层必须接近全覆盖，
> 因为这里承载的是「同一规则只能有一个可信实现」的那些规则。

---

## 8. 明确不测试的内容

| 项 | 原因 |
|---|---|
| 第三方库自身行为 | 不是我们的代码 |
| 框架自动配置 | 由 Spring Boot 保证 |
| 前端视觉细节 | 由 UI 走查覆盖，不做像素级断言 |
| 数据库约束的语法正确性 | 由 Flyway 迁移执行本身验证 |

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D37 | 集成测试数据库 | 本地 `nexora_test` + CI 用 Testcontainers | 全部用 Testcontainers |
| D38 | 覆盖率门禁 | 整体 70%，domain 90% | 不设门禁 |
| D39 | E2E 是否纳入本阶段 | 纳入核心闭环 | 延后到前端工程就绪 |
| D40 | 是否引入 JaCoCo | 引入 | 不引入 |
| D41 | 状态机测试方式 | 参数化穷举 9 种组合 | 只测关键路径 |
