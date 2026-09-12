# Nexora_Organization 权限矩阵

> 依据：实施文档 §13（IAM 权限模型与命名）、§15（高危操作）、§56（数据隔离）
> 状态：设计稿

---

## 1. 与 IAM 模块的分工

权限的存储、判定与继承全部属于 `Nexora_IAM`（M03）。
本模块只声明自己需要哪些权限点，并在接口上通过 `@RequiresPermission` 标注。

---

## 2. 权限点定义

延续 M01 的受控三级扩展（`资源:子资源:动作`），本模块存在明确的子资源：

| 权限点 | 说明 | 风险等级 |
|---|---|---|
| `organization:view` | 查看企业列表与详情 | 低 |
| `organization:create` | 创建企业 | 中 |
| `organization:update` | 修改企业信息 | 中 |
| `organization:disable` | 停用 / 启用企业 | **高** |
| `organization:department:view` | 查看部门树与部门详情 | 低 |
| `organization:department:manage` | 创建/修改/移动/停用部门 | **高** |
| `organization:team:view` | 查看团队 | 低 |
| `organization:team:manage` | 创建/修改/停用团队 | 中 |
| `organization:position:view` | 查看岗位 | 低 |
| `organization:position:manage` | 创建/修改/停用岗位 | 中 |
| `organization:employee:view` | 查看员工档案 | 低 |
| `organization:employee:manage` | 创建/修改员工、调整部门与团队归属 | 中 |
| `organization:employee:offboard` | 办理离职 | **高** |
| `organization:invitation:manage` | 发出与撤销邀请 | 中 |

**高危权限说明**

- `organization:department:manage` 列为高危，因为**移动部门会重建整棵子树的路径**，
  一次误操作可能让几十个部门的层级关系错乱；停用部门则会影响挂在其下的员工归属。
- `organization:employee:offboard` 列为高危：离职会触发账号停用、项目成员回收等连锁动作。

---

## 3. 角色定义

| 角色 | 作用域 | 说明 |
|---|---|---|
| `PLATFORM_ADMIN` | 跨租户 | 平台运营方 |
| `ORG_OWNER` | 单企业 | 企业所有者 |
| `ORG_ADMIN` | 单企业 | 企业管理员（HR / 行政） |
| `ORG_MEMBER` | 单企业 | 普通成员 |

**本模块引入企业级角色**，与 M01 的租户级角色是不同作用域：

```
平台级  ── PLATFORM_ADMIN
租户级  ── TENANT_OWNER / TENANT_ADMIN / TENANT_MEMBER     （M01）
企业级  ── ORG_OWNER / ORG_ADMIN / ORG_MEMBER              （本模块）
```

三者可叠加：同一用户可以是某租户的 TENANT_ADMIN，同时只是该租户下
A 企业的 ORG_MEMBER、B 企业的 ORG_ADMIN。

> 角色解析必须携带完整上下文（租户 + 企业），否则会串权限。

---

## 4. 权限矩阵

| 权限点 | PLATFORM_ADMIN | ORG_OWNER | ORG_ADMIN | ORG_MEMBER |
|---|:---:|:---:|:---:|:---:|
| `organization:view` | ✅ | ✅ | ✅ | ✅ |
| `organization:create` | ✅ | ❌ | ❌ | ❌ |
| `organization:update` | ✅ | ✅ | ✅ | ❌ |
| `organization:disable` | ✅ | ❌ | ❌ | ❌ |
| `organization:department:view` | ✅ | ✅ | ✅ | ✅ |
| `organization:department:manage` | ✅ | ✅ | ✅ | ❌ |
| `organization:team:view` | ✅ | ✅ | ✅ | ✅ |
| `organization:team:manage` | ✅ | ✅ | ✅ | ❌ |
| `organization:position:view` | ✅ | ✅ | ✅ | ✅ |
| `organization:position:manage` | ✅ | ✅ | ✅ | ❌ |
| `organization:employee:view` | ✅ | ✅ | ✅ | ✅（仅本部门） |
| `organization:employee:manage` | ✅ | ✅ | ✅ | ❌ |
| `organization:employee:offboard` | ✅ | ✅ | ❌ | ❌ |
| `organization:invitation:manage` | ✅ | ✅ | ✅ | ❌ |

**设计取舍**

- 企业生命周期（创建/停用）只有平台管理员能做——与企业是否能自助注销同理，
  涉及合同与计费约束。
- `employee:offboard` 不下放给 `ORG_ADMIN`：离职是**不可逆**操作，
  且会连锁停用账号、回收项目成员，应由企业所有者或平台方承担。
- `ORG_MEMBER` 只能查看本部门员工——这需要**数据范围**支持，见第 5 节。

---

## 5. 数据范围（Data Scope）

本模块的权限判定需要**两级数据范围**，比 M01 复杂：

| 层级 | 范围 |
|---|---|
| 租户级 | 只能看到 `TenantContext` 中的租户 |
| 企业级 | 只能看到被授权企业（`organization_id`）下的数据 |
| 部门级 | `ORG_MEMBER` 只能看到本部门（含子树）的成员 |

**强制手段**

1. 仓储层统一从上下文取 `tenantId` 与 `organizationId` 拼入查询条件，
   禁止业务代码手写过滤
2. 企业级授权列表由 M03 IAM 提供，本模块通过 `PermissionChecker` 端口获取
3. 部门级数据范围通过 `path` 前缀匹配实现——这正是物化路径的收益之一

> **禁止提供「只按 tenantId 查询部门/员工」的仓储方法。**
> 接口一旦存在，就一定会有调用方图省事使用它，而这类越权是静默的。

---

## 6. 高危操作管控

| 操作 | 二次确认 | 审计内容 |
|---|---|---|
| 停用 / 启用企业 | 是 | 操作人、企业、原因、前后状态 |
| 移动部门 | 是 | 操作人、部门、原父节点、新父节点、原因 |
| 停用部门 | 是 | 操作人、部门、原因 |
| 办理离职 | 是 | 操作人、员工、离职日期、原因 |
| 撤销邀请 | 否 | 操作人、邀请、邮箱 |

---

## 7. 权限拒绝的审计

由 M03 IAM 统一埋点，本模块不重复实现（避免同一规则两套实现）。

---

## 8. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D29 | 是否引入企业级角色 | 引入 ORG_* 三级角色 | 复用租户级角色 + 企业数据范围 |
| D30 | 离职权限是否下放 ORG_ADMIN | 不下放，仅 ORG_OWNER | 下放 |
| D31 | ORG_MEMBER 能否看全员 | 不能，仅本部门子树 | 可看全员基础信息 |
| D32 | 企业创建权限 | 仅平台管理员 | 允许租户管理员自建 |
