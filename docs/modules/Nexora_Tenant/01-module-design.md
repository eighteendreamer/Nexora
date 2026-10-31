# Nexora_Tenant 模块设计

> 模块编号：M01　优先级：P0
> 依据：实施文档 §11（Tenant）、§4（模块化原则）、§36（数据库分区）、§56（数据隔离）
> 状态：设计稿，待评审后进入编码

---

## 1. 模块定位

Nexora 是多租户 SaaS。Tenant 模块是**租户身份的权威来源**，负责回答三个问题：

1. 系统里有哪些租户，各自处于什么状态
2. 每个租户的配置与功能开关是什么
3. 谁属于这个租户

实施文档 §11 明确「租户上下文由安全上下文统一获取」，因此本模块同时是**租户上下文的解析方**，
向其它模块提供「当前请求属于哪个租户」的唯一可信答案。

---

## 2. 职责边界

### 2.1 本模块负责

| 能力 | 说明 |
|---|---|
| 租户生命周期 | 创建、启用、禁用、归档 |
| 租户标识与编码 | 租户 code 的唯一性、格式约束 |
| 租户配置 | `tenant_setting`，按租户维度的键值配置 |
| 租户功能开关 | `tenant_feature`，租户级 Feature Flag |
| 租户成员关系 | `tenant_member`，用户与租户的归属关系 |
| 租户上下文 | 解析、校验、切换（会话级） |
| 租户数据范围 | 向其它模块提供数据隔离依据 |

### 2.2 本模块不负责（边界）

| 不负责的事 | 归属模块 | 原因 |
|---|---|---|
| 用户身份、凭证、登录登出 | M03 IAM | 用户是跨租户的主体，不属于单一租户 |
| 角色、权限判定 | M03 IAM | 权限模型由 IAM 统一，Tenant 只提供租户范围 |
| 组织、部门、团队、员工 | M02 Organization | 组织是租户内部的业务结构 |
| 菜单、模块注册、字典 | M04 System | 系统级元数据管理 |
| 审计落库 | M05 Audit | Tenant 只发事件，不落审计表 |
| 套餐、计费 | M21 Billing | 第一阶段不引入 |

### 2.3 关键设计取舍：租户成员 vs 用户

`tenant_member` **只存 `user_id` 标识，不建立到 IAM 用户表的外键约束**。

理由：实施文档 §4.2 禁止跨模块 Entity 引用与跨模块直接数据库操作。
Tenant 模块无法也不应感知 IAM 的表结构。用户是否存在、是否可用，由 IAM 通过
Public API 保证；Tenant 侧只维护「归属关系」这一事实。

跨模块校验通过 `Nexora_IAM` 暴露的 Facade 完成（M03 实现后再接入，本阶段先以
`UserExistenceChecker` 端口占位，默认实现为「不校验」并在日志中提示）。

---

## 3. 依赖关系

### 3.1 允许的依赖（符合 §4.2）

```
Nexora_Tenant
   ├── Nexora_Core            （平台基础能力，Type.OPEN 共享模块）
   ├── Nexora_IAM   :: Facade （校验用户存在性，M03 交付后接入）
   └── Nexora_System:: Facade （模块启停状态，M04 交付后接入）
```

### 3.2 明确禁止

- 直接引用 `Nexora_IAM` 的 Entity / Mapper
- 直接读写 `Nexora_Organization` 的任何表
- 被其它模块直接引用 Entity / Mapper（其它模块只能通过 Facade 或事件）

### 3.3 对外暴露（Public API）

```
com.nexora.tenant.api          ← 其它模块唯一可依赖的包
   TenantQueryFacade           （查询租户状态、配置、开关）
   TenantContextResolver       （解析当前租户）
```

`api` 包以外的所有包（`application` / `domain` / `adapter` / `infrastructure`）
均为模块内部实现，其它模块不得引用。

---

## 4. 模块内部分层（依据 §6）

```text
Nexora_Tenant/
├── api/                                   对外契约（Facade 接口 + DTO）
├── application/
│   ├── command/                           写用例：CreateTenant / DisableTenant ...
│   └── query/                             读用例：GetTenant / ListTenants ...
├── domain/
│   ├── model/                             聚合、实体、值对象
│   ├── repository/                        仓储接口（不含实现）
│   ├── service/                           领域服务（状态流转、编码唯一性）
│   └── event/                             领域事件
├── adapter/
│   ├── input/web/                         Controller + 请求/响应 DTO
│   └── output/persistence/                MyBatis-Flex Mapper + 持久化实现
├── infrastructure/                        配置、外部依赖适配
└── ModuleConfiguration.java               模块装配
```

---

## 5. 租户隔离策略

依据 §56：

- **隔离模型**：共享库 + 共享 Schema + `tenant_id` 行级隔离（第一阶段）
- **Schema 归属**：`core.tenant` / `core.tenant_member` / `core.tenant_setting` / `core.tenant_feature`（§36）
- **约束**：除 `tenant` 表自身外，本模块所有表必须带 `tenant_id`
- **强制手段**：仓储层统一从 `TenantContext` 取租户并拼入查询条件，禁止业务代码手写租户过滤

> 不采用 schema-per-tenant：§36 已说明「逻辑模块边界必须先建立，是否物理拆 Schema 由迁移成本决定」，
> 且第一阶段是多租户 SaaS 而非私有化部署，schema-per-tenant 会让迁移脚本数量随租户数线性增长。

---

## 6. 租户上下文与切换

### 6.1 上下文来源优先级

```
1. 显式请求头 X-Tenant-Id（仅平台管理员可用）
2. 会话中已绑定的租户（登录后选择的租户）
3. 用户唯一的租户归属（只有一个租户时自动绑定）
4. 无法确定 → 抛出 TENANT_REQUIRED
```

### 6.2 切换语义

「租户切换」不是切换数据库连接，而是**重绑会话中的租户标识**。
切换后必须：

1. 校验目标租户处于 `ACTIVE`
2. 校验当前用户属于该租户
3. 失效该会话下与租户相关的缓存
4. 记录审计事件

### 6.3 缓存

⚠️ **2026-10-31 更正（O-60 核查时发现）：`TenantContext` 的解析结果<u>没有</u>缓存。**
全仓不存在 `nexora:tenant:{tenantId}` 这个键，`TenantContext` 每次由已认证的令牌直接构造。
因此「禁用/归档必须失效缓存」这条**当前不适用**；若将来引入缓存，必须同时补上失效逻辑
（否则「已禁用租户」会一直以旧状态通过校验，且**不报错**）。

---

## 7. 模块启停

依据 §4.3，本模块支持 `enabled/disabled`：

- 通过 `nexora.modules.tenant.enabled` 控制
- 禁用后：`TenantContext` 仍可解析（避免已登录用户直接报错），
  但所有写操作返回 `MODULE_DISABLED`
- 禁用不删除数据

---

## 8. 与其它模块的协作时序

### 8.1 租户创建

```
平台管理员 → TenantController
    → CreateTenantCommandHandler
        → Tenant 聚合创建（状态 PENDING→ACTIVE）
        → 持久化 tenant
        → 写入默认 tenant_setting
        → 写入默认 tenant_feature
        → 发布 TenantCreatedEvent
    → 审计（AuditEventPublisher 端口）
```

`TenantCreatedEvent` 的订阅方（后续模块）：

| 订阅方 | 用途 |
|---|---|
| M04 System | 初始化该租户的菜单与模块可见性 |
| M05 Audit | 记录租户创建审计 |
| M21 Billing | 建立订阅（P3 阶段） |

### 8.2 租户禁用（⚠️ 语义已定稿：**不冻结存量数据**）

```
禁用 → 状态改为 DISABLED → 发布 TenantDisabledEvent
     → 订阅方停止该租户的定时任务 / 断开 Agent 连接（后续模块）
```

> ✅ **2026-10-31 拍板（O-60）：停用 = 不再允许<u>新开通</u>，<u>不冻结</u>存量数据。**
>
> 具体含义（这一条必须与代码一致，别再按「冻结」去理解）：
>
> | 动作 | 停用后 |
> |---|---|
> | 新建企业 / 新建项目 / 新建租户内资源 | **拒绝**（写入路径校验状态） |
> | 读取存量数据 | **允许**（已登录用户不会因为租户被停用而突然全站报错） |
> | 存量数据是否被标记为不可用 | **否** —— 不做任何状态翻转，重新启用后无需「恢复」 |
>
> ⚠️ **为什么不选「冻结」**：那要先定义「不可用」是哪一档（只加状态列 / 拒写允许读 /
> 读写都拒），是**三个不同的产品行为**；而且企业级与租户级必须同时做，
> 否则会出现「企业停用比租户停用更严」的怪状态。
> 现在两级统一为「不冻结」，把「要不要冻结」留成独立决策。
>
> ⚠️ **企业级同理**（M02）：`OrganizationDisabledEvent` 全仓 **0 个订阅方**，
> M06 也不订阅它（`Nexora_Project/06-event-contract.md` §4.2.4 已按此更正）。

---

## 9. 非功能要求

| 项 | 要求 |
|---|---|
| 幂等 | 创建租户以 `code` 保证幂等，重复创建返回既有租户而非报错 |
| 并发 | 状态流转使用乐观锁（`version` 字段） |
| 审计 | 所有写操作必须发审计事件，禁用/归档属高危操作需二次确认（§15、§58） |
| 日志 | 关键路径保留可检索日志，禁止记录 Secrets（§57） |
| 性能 | 租户列表分页；上下文解析走 Redis 缓存，单次解析不查库 |

---

## 10. 本阶段交付范围

| 交付物 | 本阶段 |
|---|---|
| 9 份设计文档 | ✅ 本次 |
| 领域模型与仓储 | 编码阶段 |
| 数据库迁移 | 编码阶段 |
| 后端 API + 权限 + 审计 | 编码阶段 |
| 单元 / 集成 / 架构测试 | 编码阶段 |
| 前端页面 | 随前端工程一并推进 |

---

## 11. 待评审确认的设计决策

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D1 | 租户主键类型 | `bigint` 自增 | UUID（分布式友好但索引更大） |
| D2 | 租户编码规则 | `^[a-z][a-z0-9-]{2,31}$`，全局唯一且不可改 | 允许修改 |
| D3 | 创建后初始状态 | 直接 `ACTIVE` | 先 `PENDING` 待激活 |
| D4 | 租户成员是否可属于多租户 | 允许（一个用户可属多租户） | 单租户绑定 |
| D5 | 隔离模型 | 共享库 + tenant_id 行级 | schema-per-tenant |
