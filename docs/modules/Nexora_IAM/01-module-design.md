# Nexora_IAM 模块设计

> 模块编号：M03　优先级：P0
> 依据：实施文档 §13（M03 IAM）、§4（模块化原则）、§15（高危操作）、§56（数据隔离）
> 参考：Keycloak 的 Realm/Client/Role/User 分层、Casbin 的 RBAC+ABAC 策略模型（见 `08-reference-projects.md`）
> 状态：设计稿，待评审后进入编码

---

## 1. 模块定位

Nexora_IAM 是**身份与访问控制的权威来源**，负责回答四个问题：

1. 当前请求是**谁**（认证：登录、登出、会话）
2. 这个人在**哪个租户、哪个企业**下（作用域上下文）
3. 这个人能做什么（授权：角色、权限点）
4. 这个人能操作**哪些数据**（数据范围）

实施文档 §13 给出的权限模型是一条完整链路：

```text
Tenant → Organization → Role → Permission → Resource → Action → Data Scope
```

本模块把这条链路落成可执行的数据结构与判定逻辑，并通过 `Nexora_Core` 的
`PermissionChecker` 端口对外提供**唯一可信的权限判定**。

---

## 2. 与其它模块的边界（关键决策）

### 2.1 概念归属

| 概念 | 归属 | 语义 |
|---|---|---|
| 租户（Tenant） | M01 | SaaS 的隔离与计费单位 |
| 企业（Organization） | M02 | 租户内部的组织实体 |
| 员工档案（Employee） | M02 | HR 概念：工号、岗位、入职离职 |
| **用户账号（User）** | **M03（本模块）** | 登录身份：凭证、会话、状态 |
| 角色 / 权限 / 数据范围 | M03 | 访问控制 |

### 2.2 账号与员工档案分离（承接 M02 决策 D2）

`employee.user_id` 弱关联账号，**账号本身归本模块**：

- 档案可先于账号存在（HR 先录入，邀请后建号）
- 账号可停用而档案需留档，两者生命周期不同
- 同一自然人可在不同租户下是不同账号

「邀请加入企业」的闭环因此跨两个模块：M02 建档案并发邀请 → 本模块建账号 →
回填 `employee.user_id`（由 M02 订阅 `UserCreatedEvent` 或 `InvitationAcceptedEvent` 完成）。

### 2.3 账号的作用域

**账号是租户级的，可跨企业。** 一个用户属于某个租户，通过「角色分配」获得
在若干企业下的权限。这与 M02「员工必须挂在某个企业下」不同：

- 集团客户的 IT 管理员可能同时管 A、B 两个企业
- 若把账号也绑死在单个企业，这类人只能开两个账号

---

## 3. 职责边界

### 3.1 本模块负责

| 能力 | 说明 |
|---|---|
| 认证 | 登录、登出、会话（Sa-Token + Redis） |
| 用户账号 | 账号、凭证（密码散列）、状态、与员工档案的关联 |
| 角色 | 三级作用域（平台 / 租户 / 企业）的角色定义与继承 |
| 权限点 | 权限点注册表（`资源:子资源:动作`） |
| 角色-权限 | 角色授予哪些权限点 |
| 用户-角色 | 用户在哪个作用域下拥有哪些角色 |
| 角色-菜单可见性 | 哪个角色能看见哪些菜单（按 `menu_code` 关联；菜单目录本身归 M04） |
| 数据范围 | 全部 / 本企业 / 本部门及子树 / 本部门 / 仅本人 / 自定义 |
| 权限判定 | 实现 `PermissionChecker`，并拦截 `@RequiresPermission` |
| 权限拒绝审计 | 权限判定失败时发审计事件（§15） |

### 3.2 本模块不负责

| 不负责的事 | 归属模块 | 原因 |
|---|---|---|
| 租户生命周期与配置 | M01 | 平台级关注点 |
| 企业、部门、团队、员工档案 | M02 | 组织结构权威来源 |
| 菜单目录（结构、编码、路由、图标、排序） | M04 System | 菜单是**平台元数据**而非权限数据（决策 D1）。本模块只保留「谁能看见」，经 `com.nexora.system.api.MenuCatalogFacade` 读取目录 |
| 审计落库 | M05 Audit | 本模块只发事件 |
| 业务权限点定义 | 各业务模块 | 每个模块声明自己需要的权限点（如 `tenant:create`） |

### 3.3 权限点的定义权与判定权分离

**权限点由业务模块定义，判定由本模块统一执行。**

- 业务模块在自己的 Controller 上写 `@RequiresPermission("project:create")`
- 权限点的**存在性**由本模块的权限点注册表校验（未注册的权限点拒绝授予）
- 判定逻辑只有一份，在 `PermissionCheckerImpl`

这样避免「每个模块各写一套权限判断」，符合 AGENTS.md「同一规则只能有一个可信实现」。

---

## 4. 依赖关系

### 4.1 允许的依赖

```
Nexora_IAM
   ├── Nexora_Core       （平台基础能力、PermissionChecker 端口）
   ├── Nexora_Tenant     :: api  （校验租户状态与可访问性）
   └── Nexora_Organization :: api （部门子树，用于部门级数据范围）
```

### 4.2 明确禁止

- 引用 `Nexora_Tenant` / `Nexora_Organization` 的 Entity 与 Mapper
- 被其它模块直接引用 Entity / Mapper（只能通过 Facade 或事件）
- 在业务模块内自行实现权限判定（必须走 `PermissionChecker`）

### 4.3 对外暴露

```
com.nexora.iam.api
   IamQueryFacade        查询用户、角色、权限、数据范围快照
   UserSnapshot          用户只读快照
   RoleSnapshot          角色只读快照
   DataScopeSnapshot     数据范围只读快照
```

---

## 5. 模块内部分层（依据 §6）

```text
Nexora_IAM/
├── api/                                   对外契约
├── application/
│   ├── command/                           写用例
│   └── query/                             读用例
├── domain/
│   ├── model/                             聚合、实体、值对象
│   ├── repository/                        仓储接口
│   ├── service/                           领域服务
│   └── event/                             领域事件
├── adapter/
│   ├── input/web/                         Controller + DTO
│   └── output/persistence/                MyBatis-Flex 实体、Mapper、仓储实现
├── infrastructure/                        配置与守卫（含 @RequiresPermission 拦截器）
└── ModuleConfiguration.java
```

---

## 6. 租户隔离

依据 §56，本模块所有表必须带 `tenant_id`，仓储层统一从 `TenantContext` 取租户拼入条件。

**例外（与 M01/M02 的差异）**：

| 表 | 是否带 `tenant_id` | 说明 |
|---|---|---|
| `iam_user` | 是 | 账号是租户级的 |
| `iam_role` | 是 | 角色在租户内定义 |
| `iam_permission` | **否** | 权限点是**平台级元数据**（`project:create` 对谁都一样） |
| `iam_role_menu` | 是 | 关系本身带租户，防止跨租户串联。按 `menu_code` 引用 M04 的菜单目录，**不再有 `iam_menu` 表** |
| 其余关联表 | 是 | 关系本身带租户，防止跨租户串联 |

> 平台级元数据（权限点、菜单目录）刻意不带 `tenant_id`：它们是**代码契约的一部分**，
> 由各模块声明并随发布更新，不应被租户各自改写。菜单目录自决策 D1 起归 M04 的
> `core.sys_menu`，本模块只持有编码引用。

---

## 7. 认证机制

| 项 | 选择 | 说明 |
|---|---|---|
| 框架 | Sa-Token 1.46.0 | `sa-token-spring-boot4-starter` 已在 `Nexora_Core` 引入 |
| 会话存储 | Redis（`sa-token-redis-jackson`） | 已在 Core 引入；支持多实例共享会话 |
| Token | `nexora-token` 请求头，UUID 风格，30 天有效期 | 见 `application.yml` 的 `sa-token` 段 |
| 密码 | 散列存储（加盐） | 禁止明文；散列算法与参数见 `02-domain-model.md` |
| 登录态解析 | `StpUtil.getLoginIdDefaultNull()` | M01/M02 的 `CurrentOperatorResolver` 已按此实现 |

**未登录时的行为**：现有 M01/M02 代码在无登录态时把操作人解析为 `anonymous`。
本模块交付后，业务接口默认要求登录；仅**平台级探针**与**接受邀请**等少数接口放行。

### 7.1 登录正常拒绝的事务边界（2026-10-27 修正）

`AuthCommandService.login` 保存错误登录次数后仍须返回401/423；普通运行时异常的默认回滚会
将该次数撤销。现仅为私有 `LoginRejectedException` 配置精确类型 `noRollbackFor`，
用于错误密码及锁定的正常拒绝，不包装仓储、事件处理或其他业务故障，不改变HTTP错误码。
普通 `NexoraException` 即使携带相同错误码，以及其他未预期运行时异常，仍保留默认回滚。

该事务仍采用REQUIRED，并非失败计数的独立提交事务：外层回滚、rollback-only、提交故障仍可能
阻止计数提交。本次验证的是顺序独立请求的持久化与保存后异常回滚，不承诺并发原子累加。
验证依据见 `09-test-plan.md` §3.5.1，未变更领域锁定规则、数据库结构或配置默认值。

---

## 8. 权限模型落地

### 8.1 三级作用域

```text
平台级  ── PLATFORM_ADMIN                       跨租户
租户级  ── TENANT_OWNER / TENANT_ADMIN / TENANT_MEMBER   （M01 口径）
企业级  ── ORG_OWNER / ORG_ADMIN / ORG_MEMBER            （M02 口径）
```

三者可叠加：同一用户可以是某租户的 `TENANT_ADMIN`，同时只是该租户下
A 企业的 `ORG_MEMBER`、B 企业的 `ORG_ADMIN`。

**角色分配必须携带完整上下文（租户 + 可选企业）**，否则会串权限。

### 8.2 角色继承

角色可继承父角色（如 `ORG_ADMIN` 继承 `ORG_MEMBER`），继承关系构成 DAG。
**禁止成环**，由领域服务在建立继承时校验。

### 8.3 数据范围

| 范围 | 含义 | 实现方式 |
|---|---|---|
| `ALL` | 本租户全部数据 | 不附加额外条件 |
| `ORGANIZATION` | 指定企业（可多个） | `organization_id IN (...)` |
| `DEPARTMENT_AND_SUB` | 指定部门及其子树 | `path` 前缀匹配（复用 M02 的物化路径） |
| `DEPARTMENT` | 仅指定部门 | `department_id IN (...)` |
| `SELF` | 仅本人 | `user_id = 当前用户` |
| `CUSTOM` | 自定义表达式 | 预留，第一阶段不实现解析 |

数据范围**不参与 `hasPermission` 判定**（那是功能权限），而是由业务模块在查询时
通过 `IamQueryFacade` 取到范围快照后自行拼条件——因为「哪些列是部门列」只有业务模块自己知道。

> 这是刻意的边界：让 IAM 生成 SQL 条件会迫使它了解所有业务表结构。

### 8.4 判定流程

```text
@RequiresPermission("project:create")
        ↓ 拦截器
PermissionChecker.require("project:create")
        ↓
PermissionCheckerImpl
  1. 取当前登录用户（Sa-Token）
  2. 取用户在当前租户 + 当前企业下的角色集合（含继承展开）
  3. 取角色的权限点集合（缓存）
  4. 命中则放行；未命中 → FORBIDDEN + 发权限拒绝审计事件
```

---

## 9. 与其它模块的协作时序

### 9.1 租户创建时建立租户管理员

M01 发布 `TenantCreatedEvent` → 本模块订阅，为该租户建立首个 `TENANT_OWNER`
角色分配（把事件里的 `ownerUserId` 绑上）。与 M02 自动建企业同理。

### 9.2 员工离职停用账号

M02 发布 `EmployeeResignedEvent` → 本模块订阅，停用对应账号
（通过 `employee.user_id` 找到账号；未绑定账号则跳过）。

### 9.3 部门移动重建数据范围

M02 发布 `DepartmentMovedEvent` → 本模块订阅，失效部门级数据范围缓存。

---

## 10. 非功能要求

| 项 | 要求 |
|---|---|
| 唯一性 | 登录名在租户内唯一；角色编码在租户内唯一；权限点编码全局唯一 |
| 并发 | 角色继承变更与角色分配使用乐观锁 |
| 缓存 | 用户权限集合缓存进 Redis，变更时主动失效（§8.4 第 3 步） |
| 审计 | 登录成功/失败、登出、权限拒绝、角色与权限变更均发审计事件 |
| 高危操作 | 授予 `PLATFORM_ADMIN`、删除角色、重置他人密码需二次确认 |
| 性能 | 权限判定是每个请求的热路径，必须走缓存，不允许每次查库 |
| 安全 | 密码散列、登录失败计数、会话可强制失效 |

---

## 11. 本阶段交付范围

| 交付物 | 本阶段 |
|---|---|
| 9 份设计文档 | ✅ 本次 |
| 领域模型与仓储 | 编码阶段 |
| 数据库迁移（V300–V399） | 编码阶段 |
| 后端 API + 权限拦截 + 审计 | 编码阶段 |
| 前端页面 | 编码阶段 |
| 单元 / 集成 / 架构测试 | 编码阶段 |

---

## 12. 待评审确认的设计决策

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D1 | 是否引入 Casbin | **不引入**，用自研 RBAC 表 + Sa-Token 会话 | 引入 Casbin 存策略 |
| D2 | 账号作用域 | 租户级，可跨企业 | 企业级 |
| D3 | 权限点与菜单是否带租户 | 不带，平台级元数据 | 带租户，允许租户自定义 |
| D4 | 数据范围是否由 IAM 生成查询条件 | 否，只给快照 | 是，IAM 拼 SQL |
| D5 | 角色继承深度 | 不限制，但禁止成环 | 限制层数 |
| D6 | 会话存储 | Redis | 内存 |
| D7 | 密码散列算法 | 见 02-domain-model（待定：BCrypt 或 PBKDF2） | — |
| D8 | 是否支持多因素认证 | 第一阶段不支持 | 支持 TOTP |
| D9 | 登录失败锁定 | 连续失败 N 次锁定（N 待定） | 不锁定，仅告警 |
| D10 | 菜单权限与 API 权限是否共用角色 | 共用 | 分开两套 |

### 12.1 已定的后续变更：菜单目录迁至 M04（M04 决策 D1）

菜单是**平台元数据**，不是权限数据。本模块原先的 `iam_menu` 既存结构又存权限绑定，
与「展示配置归 M04」的边界相互矛盾——两处都存结构就是两个菜单真相。

已执行（见 `Nexora_System/01-module-design.md` §2.1）：

| 变更 | 结果 |
|---|---|
| `iam_menu` 表 | 删除；权威来源是 M04 的 `core.sys_menu` |
| `iam_role_menu.menu_id` | 改为 `menu_code`（迁移脚本 `V301__iam_role_menu_by_code.sql`） |
| 本模块的菜单聚合 / 仓储 / 菜单树接口 | 删除；`/auth/me` 的可见菜单改以 `MenuCatalogFacade` 的菜单树为底裁剪 |
| `GET /iam/menus/tree` | 删除；角色配置界面改用 M04 的 `GET /api/v1/system/menus/tree` |

**收益**：菜单重建或换 id 不再打断已有角色配置。**代价**：失去外键保护，
一致性改由写入时经 `MenuCatalogFacade` 校验编码存在来保证。
