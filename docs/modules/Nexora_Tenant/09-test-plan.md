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

### 2.5 枚举与库层 CHECK 的一致性守卫（`TenantEnumConsistencyTest`）

本模块的 CHECK 全在 `V100__tenant_core_tables.sql` 里，共 **8 条唯一命名约束**。守卫测试把
「Java 枚举 / 值对象正则」与「库层 `IN (...)` / `~ '正则'`」逐字对齐，共 **9 项**：

| # | 用例 | 钉住的约束 | 验证点 |
|---|---|---|---|
| 1 | `租户编码与库层一致` | `ck_tenant_code_format` | 正则**逐字**相等（`^[a-z][a-z0-9-]{2,31}$`）+ 11 个探针等价 + trim 归一 |
| 2 | `租户名与库层一致` | `ck_tenant_name_not_blank` | 库层只有 `btrim(name) <> ''`；64 上限是**领域层单侧** |
| 3 | `租户状态与库层一致` | `ck_tenant_status` | 三态 `ACTIVE/DISABLED/ARCHIVED` + 状态机方向（`activate` 只从 `DISABLED`，`ARCHIVED` 终态） |
| 4 | `到期时间与状态正交` | **无**（刻意不编假守卫） | 库层**没有任何** CHECK 引用 `expired_at`；过期只影响 `isAccessible()`，不改 `status` |
| 5 | `成员枚举与库层一致` | `ck_tenant_member_type` / `ck_tenant_member_status` | `OWNER/ADMIN/MEMBER` 与 `ACTIVE/REMOVED`（**不是** `DELETED`——移除是软删） |
| 6 | `两种键的形状互补` | `ck_tenant_setting_key_format` / `ck_tenant_feature_key_format` | 配置键**必须**带点、**不许**连字符；功能开关键**必须**带连字符、**不许**点 |
| 7 | `配置值类型与库层一致` | `ck_tenant_setting_value_type` | 四态 `STRING/NUMBER/BOOLEAN/JSON`；「值能否按类型解析」是**领域层单侧** |
| 8 | `功能开关与库层一致` | —（列定义） | `enabled` 默认 `false`；`config` 刻意是 `text` **不是** `jsonb` |
| 9 | `结构与迁移纪律` | —（结构） | 三张子表都 `ON DELETE CASCADE`、两个部分索引都带 `WHERE status = 'ACTIVE'`、唯一键带 `tenant_id`、`user_id` 不建跨模块外键 |

**三条必测判据**

1. **两种「键」的形状必须成对钉住，且方向相反**。`setting_key` 是命名空间（要 `.`、不许 `-`），
   `feature_key` 是一段短横线名（要 `-`、不许 `.`）。只测「合法值能过」等于没测——两个正则
   互换后合法值照样全过；必须同时断言「另一个键的合法值在这个键上**非法**」。
2. **`expired_at` 与 `status` 正交这件事，只能用「库层没有约束」来钉**。硬造一条
   `CHECK (expired_at IS NULL OR ...)` 的镜像，就变成了测试自己编的规则；正确做法是断言
   **所有 CHECK 体里都不出现 `expired_at`**，同时用领域用例证明「过期不改状态、但影响可访问性」。
3. **`REMOVED` 不是 `DELETED`**。成员移除是软删以保留归属历史，枚举名一旦被「顺手改成 DELETED」，
   库层 `IN ('ACTIVE','REMOVED')` 会立刻拒写——这类「名字看着更自然但语义不同」的取值必须双向断言。

**两处单侧登记（库层管不了，不编假守卫）**

| 判据 | 为什么是单侧 |
|---|---|
| 租户名 64 上限 | 库层 `varchar(64)` 只是列宽，超长是 PG 的 `22001` 而不是 CHECK；领域层 `MAX_LENGTH` 才是唯一把关点 |
| 配置值能否按 `value_type` 解析 | 库层只有 `value_type IN (...)`，`setting_value` 是裸 `text`，**没有** `~` 正则；`NUMBER` 传 `abc` 由领域层拒 |

另外两处「归一不是不对称」：`TenantCode` / `SettingKey` 都是先 `trim` 再校验，
所以**原始入参带空格时领域层接受、库层正则拒绝**——落库的是归一后的值，探针必须比归一后的值。

**变异验证：32 次 32 红**

| 组 | 变异 | 结果 |
|---|---|---|
| 库层 L01–L11 | 状态少 `ARCHIVED` / 多 `PENDING`、编码正则上界 `31→32`、去连字符、允许大写、去 `btrim`、`+`→`*`、允许点、`REMOVED`→`DELETED`、删 `ADMIN`、`JSON`→`OBJECT` | 11 红 |
| 库层 L12–L20 | feature 子表丢 `CASCADE`、两条部分索引各自退化成全量、`uk_tenant_code` 加列、`config`→`jsonb`、`enabled` 默认 `true`、**新增**引用 `expired_at` 的 CHECK、`user_id` 加外键、`uk_tenant_member` 丢 `tenant_id` | 9 红 |
| 领域层 D01–D07 | `TenantCode` 上界 / 不 `trim`、`TenantName` 不拒空白 / 上限 `65`、`SettingKey` `+`→`*`、`FeatureKey` 允许点、`SettingValue` 跳过 NUMBER 解析 | 7 红 |
| 领域层 D08–D12 | `activate` 条件取反、`isAccessible` 忽略过期、`archive` 不改状态、成员移除不改状态、`feature.change` 忽略入参 | 5 红 |

其中 **L17（新增一条引用 `expired_at` 的 CHECK）** 是第 4 项「正交」守卫的正向证明：
不编假守卫不等于不设防，一旦有人真的往库层加这条约束，测试立刻红。

**四个坑（本轮实测）**

1. **`COMMENT ON COLUMN ... IS` 会伪装成谓词**。迁移第 30 行是
   `COMMENT ON COLUMN core.tenant.expired_at IS '到期时间…与 status 正交…'`，
   对全文做 `doesNotContainPattern("expired_at\\s+(IS|<=|>=|<|>)")` 会命中这里的 `expired_at IS`
   ⇒ **假红**。这是「必须剥 `--` 行注释」的同族陷阱，只是这次伪装成 SQL 的 `COMMENT ON` 语句。
   正确做法是**只在 CHECK 体里找**（括号配对截取，不能正则 `CHECK\s*\(([^)]*)\)`——遇到嵌套括号会截断）。
2. **`[\s\S]*?` 的惰性匹配会跨语句借用邻居的干净片段**。断言
   `CREATE INDEX idx_tenant_member_user[\s\S]*?WHERE status = 'ACTIVE';` 在只改坏**第一条**索引时
   仍然通过——惰性通配一路吞到**第二条**索引的 `WHERE status = 'ACTIVE';` 才算命中 ⇒ **假绿**。
   改成 `[^;]*?`（不许出现分号）后，两条索引各自独立被钉住，并补了 L20 做反向对照。
   这与「`contains(片段)` 挡不住追加谓词」是同一族：**断言的搜索域太宽**。
3. **状态转换要发领域事件，事件带 `tenantId`**。`create` 出来的聚合 `id` 为 `null`，
   直接调 `disable/activate/archive` 会在 `requireId()` 抛 `IllegalStateException`
   ——报的是 **Error 而不是 Failure**，容易被误读成「断言写错了」。必须先 `assignId(1L)`。
   （`renew` 不发事件，不需要 id。）
4. **`isExpired()` 用的是 `Instant.now()`，不是测试常量**。写死
   `NOW = Instant.parse("2026-10-31T00:00:00Z")` 之后，`renew(NOW.plusSeconds(3600))` 会随着
   真实时间流逝变成「仍在过去」⇒ 某天之后突然**假红**，且红的原因与守卫无关。常量必须取 `Instant.now()`。

> 首跑还踩到一个纯 API 面的事实：`Tenant` / `TenantMember` 是**类**不是 record，取值是
> `getStatus()` 不是 `status()`；「可用」叫 `isAccessible()`（`ACTIVE && !isExpired()`）
> 不是 `isUsable()`。共 11 处编译错误，全部是这类符号名不符，改完即绿。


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
| `POST_switch_跨租户应返回TENANT_NOT_ACCESSIBLE` | 平台及业务账号跨租户均为 403，即使已是目标成员；原会话、`/auth/me`、原权限均保留 |
| `POST_switch_同租户可确认` | 同租户有生效成员关系时保持 200，不变更会话 |
| `GET_auth_me_返回真实租户` | 平台为 0、业务租户为正数，与请求头无关 |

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
 → 为 acme 创建并授权业务租户账号
 → 以 acme 账号登录，验证顶栏当前租户
 → 验证配置与开关生效
 → 平台管理员禁用租户
 → 验证该租户成员访问被拒绝
```

**关键断言**：顶栏与 `/auth/me.tenantId` 一致；跨租户请求被拒后会话、身份和权限均不变。
重新登录其他租户账号后不得展示前一身份的缓存数据。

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
