# Nexora_Tenant 权限矩阵

> 依据：实施文档 §13（IAM 权限模型与命名）、§15（高危操作）、§56（数据隔离）
> 状态：设计稿

---

## 1. 与 IAM 模块的分工

**权限的存储、判定与继承全部属于 `Nexora_IAM`（M03）**。
本模块只做两件事：

1. 声明自己需要哪些权限点
2. 在接口上通过 `@RequiresPermission` 声明所需权限（M00 已提供注解）

本模块不实现权限判定逻辑，只依赖 `Nexora_Core` 的 `PermissionChecker` 端口。

---

## 2. 权限点定义

### 2.1 命名规范

实施文档 §13 给出的示例为**两级**（`资源:动作`），如 `project:view`、`server:terminal`。

Tenant 模块存在「租户下的子资源」这一层，因此扩展为**三级**：

```
tenant:setting:view      资源 tenant 的子资源 setting，动作 view
tenant:feature:update
tenant:member:invite
```

> 这是对 §13 的**受控扩展**，不改变两级形式在其它模块的适用性。
> 三级仅在存在明确子资源聚合时使用，禁止滥用为 `模块:资源:动作` 的通用三段式。

### 2.2 权限清单

| 权限点 | 说明 | 风险等级 |
|---|---|---|
| `tenant:view` | 查看租户列表与详情 | 低 |
| `tenant:platform:create` | 创建租户（**平台级**） | 中 |
| `tenant:update` | 修改租户名称与到期时间 | 中 |
| `tenant:platform:disable` | 禁用 / 启用租户（**平台级**） | **高** |
| `tenant:platform:archive` | 归档租户（不可逆，**平台级**） | **高** |
| `tenant:setting:view` | 查看租户配置 | 低 |
| `tenant:setting:update` | 修改租户配置 | 中 |
| `tenant:feature:view` | 查看租户功能开关 | 低 |
| `tenant:feature:update` | 修改租户功能开关 | **高** |
| `tenant:member:view` | 查看租户成员 | 低 |
| `tenant:member:invite` | 添加租户成员 | 中 |
| `tenant:member:manage` | 修改成员类型 / 移除成员 | **高** |

**高危权限说明**：`tenant:feature:update` 被列为高危，
因为开关直接决定该租户能否使用终端、命令执行、AI SQL 等敏感能力——
误开等于放开一条高危通道（§58）。

### 2.3 三个「租户生命周期」权限点为什么是平台级

`tenant:platform:create` / `tenant:platform:disable` / `tenant:platform:archive`
在 2026-11-01 从 `tenant:create` / `tenant:disable` / `tenant:archive` **改名**而来。

**判据：看宾语，不看「有没有 platform 段」。**

| 编码 | 宾语 | 归属 |
|---|---|---|
| `tenant:view` / `tenant:update` | 本租户自己 | 租户级 |
| `tenant:setting:*` / `tenant:feature:*` / `tenant:member:*` | 本租户的子资源 | 租户级 |
| `tenant:platform:create` | **一个租户整体**（新建一个） | **平台级** |
| `tenant:platform:disable` | **一个租户整体**（停用某个） | **平台级** |
| `tenant:platform:archive` | **一个租户整体**（归档某个，终态） | **平台级** |

租户自己不可能对自己做这三件事。「我自己停用我自己」是订阅取消（M21），
不是租户生命周期。

#### ⚠️⚠️ 改名前发生了什么（O-68 家族）

§4 的矩阵**一直写着**这三个点租户角色 ❌ —— 但实现没有遵守它：

`IamPermissionCatalog.TENANT_COMMON_CROSS` 的第一项是前缀 `"tenant:"`，
而前缀是**整模块语义**，它把 `tenant:create` / `tenant:disable` / `tenant:archive`
一并放进了 `TENANT_OWNER` 与 `TENANT_ADMIN` 的权限集。实测（2026-11-01）
持有 `tenant:create` 的租户所有者能真的建出新租户，而
`TenantController#create` **一次 `TenantScopeGuard` 都没调** ——
创建端点没有路径 `tenantId`，守卫无从比对，只能靠编码归属来挡。

> **教训**：矩阵文档写对了不等于实现对了。两侧各自都没有守卫去比对
> 「文档说 ❌」与「前缀放行了」——这类缺口只能靠**编码归属**的静态守卫发现，
> 不能靠运行期作用域检查（它需要有一个「目标租户」可比）。

守卫：`EndpointPermissionCoverageTest#租户生命周期动作必须是平台级`
（扫全部端点注解，`tenant:` 下凡不在「本租户自己」白名单里的，必须是平台级）。
旧编码的删除见迁移 `V303__iam_rename_tenant_lifecycle_permissions.sql`。

---

## 3. 角色定义

### 3.1 角色清单

| 角色 | 作用域 | 说明 |
|---|---|---|
| `PLATFORM_ADMIN` | **跨租户** | 平台运营方，可管理所有租户 |
| `TENANT_OWNER` | 单租户 | 租户所有者，创建时自动授予 |
| `TENANT_ADMIN` | 单租户 | 租户管理员，由 OWNER 授予 |
| `TENANT_MEMBER` | 单租户 | 普通成员 |

### 3.2 作用域差异

`PLATFORM_ADMIN` 与其余三个角色是**不同作用域**的：

- `PLATFORM_ADMIN` 存在于平台级，不受 `tenant_id` 约束
- `TENANT_*` 角色存在于 `(tenant_id, user_id)` 维度

因此同一用户可以是 A 租户的 OWNER、B 租户的 MEMBER，同时又是平台管理员。
角色解析时必须携带租户上下文，禁止跨租户串用。

---

## 4. 权限矩阵

| 权限点 | PLATFORM_ADMIN | TENANT_OWNER | TENANT_ADMIN | TENANT_MEMBER |
|---|:---:|:---:|:---:|:---:|
| `tenant:view` | ✅ | ✅（仅本租户） | ✅（仅本租户） | ✅（仅本租户） |
| `tenant:platform:create` | ✅ | ❌ | ❌ | ❌ |
| `tenant:update` | ✅ | ✅ | ✅ | ❌ |
| `tenant:platform:disable` | ✅ | ❌ | ❌ | ❌ |
| `tenant:platform:archive` | ✅ | ❌ | ❌ | ❌ |
| `tenant:setting:view` | ✅ | ✅ | ✅ | ✅ |
| `tenant:setting:update` | ✅ | ✅ | ✅ | ❌ |
| `tenant:feature:view` | ✅ | ✅ | ✅ | ❌ |
| `tenant:feature:update` | ✅ | ✅ | ❌ | ❌ |
| `tenant:member:view` | ✅ | ✅ | ✅ | ✅ |
| `tenant:member:invite` | ✅ | ✅ | ✅ | ❌ |
| `tenant:member:manage` | ✅ | ✅ | ✅（不能动 OWNER） | ❌ |

**设计取舍**

- 租户的**生命周期**（创建/禁用/归档）只有平台管理员能做——
  租户不能自己注销自己，否则会绕过合同与计费约束。
- 租户的**日常管理**（改名、配置、成员）下放给租户自己。
- `tenant:feature:update` 不下放给 `TENANT_ADMIN`：
  开关决定高危能力的开放，必须由 OWNER 或平台方承担。

---

## 5. 数据范围（Data Scope）

实施文档 §13 的权限模型以 `Data Scope` 结尾。本模块的数据范围规则：

| 角色 | 可见数据范围 |
|---|---|
| `PLATFORM_ADMIN` | 全部租户 |
| `TENANT_OWNER` / `TENANT_ADMIN` / `TENANT_MEMBER` | **仅 `TenantContext` 中的租户** |

强制手段：

1. 仓储层统一从 `TenantContext` 取 `tenantId` 拼入查询条件
2. **禁止业务代码手写租户过滤条件**——避免漏加导致越权
3. 平台管理员跨租户查询必须显式传参，走独立用例（`ListTenantsQuery`），
   不复用租户内的查询路径

> 为什么强调第 2 点：一旦允许「按需手写过滤」，就一定会有某个查询漏掉，
> 而这类越权是静默的、测试难以覆盖的。把租户过滤收敛到仓储层是唯一可靠做法。

---

## 6. 高危操作管控

依据 §15 与 §58，以下操作必须二次确认并留审计痕迹：

| 操作 | 二次确认 | 审计内容 |
|---|---|---|
| 禁用租户 | 是（`confirmed: true`） | 操作人、租户、原因、前后状态 |
| 归档租户 | 是 | 操作人、租户、原因 |
| 修改功能开关 | 是（涉及高危能力时） | 操作人、租户、开关、前后值 |

审计通过 `Nexora_Core` 的 `AuditEventPublisher` 端口发布，
由 M05 Audit 落库（本阶段为日志兜底实现）。

---

## 7. 权限拒绝的审计

§15 要求「权限拒绝」进入审计。本模块的接口在权限校验失败时，
由 `PermissionChecker.require()` 抛出 `FORBIDDEN`，并由统一异常处理器返回。
**权限拒绝事件的审计由 IAM 模块统一埋点**，不在本模块重复实现——
避免同一规则出现两套实现（AGENTS.md：同一规则只能有一个可信实现）。

---

## 8. 未登录与无租户上下文的处理

| 场景 | 返回 |
|---|---|
| 未登录 | `UNAUTHORIZED`（401） |
| 已登录但无租户上下文，且接口需要租户 | `TENANT_REQUIRED`（400） |
| 已登录，有租户上下文，但不属于该租户 | `TENANT_NOT_ACCESSIBLE`（403） |
| 租户已禁用 | `TENANT_NOT_ACCESSIBLE`（403） |
| 租户已过期 | `TENANT_EXPIRED`（403） |
| 租户已归档 | `TENANT_ARCHIVED`（409） |

> 禁用与过期都返回 403 而非 404：租户存在这一事实本身不是敏感信息，
> 且明确的状态有助于排障。若后续有「隐藏租户存在性」的需求再调整。

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D20 | 权限命名层级 | 扩展为三级 | 严格两级 |
| D21 | 租户生命周期归属 | 仅平台管理员 | 允许 OWNER 自助归档 |
| D22 | 开关修改下放层级 | 仅 OWNER | 下放给 ADMIN |
| D23 | 租户不存在时的返回 | 404 | 统一 403（防枚举） |
| D24 | 权限拒绝审计埋点位置 | IAM 统一埋点 | 各模块自行埋点 |
