# Nexora_IAM 参考项目

> 依据：实施文档 §2（技术栈）、§13（M03 参考：Sa-Token / Casbin）
> 状态：设计稿

---

## 1. 参考项目清单

| 参考 | 借鉴什么 | 明确不照搬什么 |
|---|---|---|
| **Sa-Token** | 会话模型、令牌与登录态 API、多端登录/踢人 | 不用它的注解式权限（`@SaCheckPermission`）替代本项目的 `@RequiresPermission` |
| **Casbin** | RBAC + 域（domain）模型的表达方式、策略与请求分离的思想 | **不引入依赖**：见 §3 |
| **Keycloak** | Realm / Client / Role / User 的分层、角色作用域与继承 | 不做完整 IdP（无 OIDC/SAML、无社会化登录） |
| **Casbin 的域模型（RBAC with domains）** | 用「域」隔离租户与企业的思路 | 不用其策略存储 |

---

## 1.1 License 登记（§52 `License Review` / §53「开发前必须记录」）

> ⚠️ **本节为 2026-10-25 补** —— 本文件此前**列了 4 个参考项目但没有任何 License 记录**，
> 而 §52 的 DoD 明列 `License Review`、§53 的模板第一项就是 `License：`。
> ⚠️ 与 `Nexora_System/08` 同型（那次扫描里**只有这两个模块**缺）。
>
> **核验手法**：一手 `raw.githubusercontent.com` 的 `LICENSE` **正文**（不是从别处转抄）。
> ⚠️ 当时 GitHub License API 被限流 —— **限流不是「查不到」，换一手正文即可**。

| 参考项目 | GitHub | License（一手核验） |
|---|---|---|
| **Sa-Token** | https://github.com/dromara/sa-token | **Apache-2.0** |
| **Casbin** | https://github.com/casbin/casbin | **Apache-2.0**（`master` 分支 `LICENSE` 正文：`Apache License / Version 2.0, January 2004`） |
| **Keycloak** | https://github.com/keycloak/keycloak | **Apache-2.0** |

**M03 的用法与「禁止无授权复制代码」（§53）**：

| 参考项目 | 本模块用到哪一层 | 是否复制代码 |
|---|---|---|
| Sa-Token | **真实依赖**（`Nexora_Core` 已引入，做会话/令牌），Apache-2.0 允许 | 用依赖，不复制其源码 |
| Casbin | **只参考思想**（策略与请求分离、域隔离），**不引入依赖**（见 §3） | ❌ 零代码参考 |
| Keycloak | **只参考分层概念**（Realm/Role/Composite Role → Tenant/角色作用域/角色继承） | ❌ 零代码参考；不做 IdP |

> ⚠️ **注意 Sa-Token 与另两者的区别**：它是**唯一被真正引入的依赖** ——
> 「参考项目」与「运行时依赖」不是一回事，License 的**义务也不同**
> （依赖要被分发、要保留其许可与版权声明；纯思想参考不产生该义务）。
> ⚠️ Sa-Token 的 `Apache-2.0` 与 §53 的「禁止无授权复制代码」**互不冲突**：
> 前者是**许可**，后者是**本项目的自律**（宽松许可也不等于可以照抄）。

---

## 2. Sa-Token：用在哪、用多少

### 2.1 采纳

| 能力 | 说明 |
|---|---|
| 会话与令牌 | `StpUtil.login/logout`，令牌走 `nexora-token` 请求头 |
| 会话存储 | `sa-token-redis-jackson`，多实例共享，已由 `Nexora_Core` 引入 |
| 登录态解析 | `StpUtil.getLoginIdDefaultNull()`（M01/M02 的 `CurrentOperatorResolver` 已按此实现） |
| 强制下线 | 改密后踢掉该用户其它会话 |
| 会话配置 | `application.yml` 的 `sa-token` 段（token 名、30 天超时、uuid 风格） |

### 2.2 不采纳

**不用 Sa-Token 的注解式权限校验。**

理由：Sa-Token 的 `@SaCheckPermission` 需要把权限集合塞进会话，且判定逻辑在框架内部，
本项目要求：

1. 权限判定走 `Nexora_Core.PermissionChecker` 端口（`01-module-design.md` §4.3），
   让核心模块不感知权限存储细节；
2. 判定失败必须发 `PermissionDeniedEvent` 审计（`05-permission-matrix.md` §7），
   框架内部的判定难以插入这个埋点；
3. 数据范围（企业级 / 部门级）是 Sa-Token 不覆盖的语义。

因此本项目**自建** `@RequiresPermission` 拦截器 + `PermissionCheckerImpl`，
Sa-Token 只负责「你是谁」，不负责「你能做什么」。

---

## 3. Casbin：为什么只参考、不引入

实施文档 §13 的「参考」列写了 `Sa-Token/Casbin`。**参考 ≠ 依赖**——
M01 的参考是「Keycloak/Casbin 思路」，同样没有引入 Keycloak 或 Casbin。

### 3.1 Casbin 的核心价值

- 把「策略（policy）」与「请求（request）」分离，判定是一个通用函数 `enforce(sub, obj, act)`
- RBAC with domains：用域隔离多租户

### 3.2 不引入的理由

| 理由 | 说明 |
|---|---|
| **数据范围不匹配** | 本项目的 `DEPARTMENT_AND_SUB` 依赖 M02 的物化路径前缀匹配，Casbin 的策略模型表达不了「部门子树」这种层级数据语义 |
| **授权上限约束** | 「不能授出自己没有的权限点」（`05-permission-matrix.md` §4）是分配时的业务规则，不是策略匹配，放进 Casbin 反而绕远 |
| **多一套存储** | Casbin 有自己的 policy 表结构与加载机制，与 `iam_role_permission` 会形成**两套权限真相**——违反 AGENTS.md「同一规则只能有一个可信实现」 |
| **审计埋点** | 判定失败要发事件，自研实现只有一处埋点；包一层 Casbin 会让埋点分散 |

### 3.3 保留的启发

即使不引入，Casbin 的两个思想被采纳：

1. **判定是纯函数**：`EffectivePermissionResolver` 输入（用户、租户、企业）→ 输出权限集合，
   与「这个请求要不要放行」解耦，便于单测
2. **域隔离**：`scope_type` + `scope_id` 就是本项目版的 RBAC domain

---

## 4. Keycloak：借鉴分层，不做 IdP

| Keycloak 概念 | 本项目对应 |
|---|---|
| Realm | Tenant |
| Client | 无（单体，无 OAuth 客户端概念） |
| Role（realm role / client role） | `Role` 的 `scope`（PLATFORM / TENANT / ORGANIZATION） |
| Composite Role | `RoleInheritance` |
| User | `User` + M02 的 `Employee` 档案 |
| Role Mapping | `UserRole` |

**明确不做**：OIDC / SAML / 社交登录 / 用户联邦 / 多因素认证（第一阶段）。
本模块只解决「内部账号 + 角色 + 权限 + 数据范围」。

---

## 5. 与 M01 / M02 的一致性检查

| 项 | M01 Tenant | M02 Organization | M03 IAM（本模块） |
|---|---|---|---|
| 租户隔离 | 表自带 `tenant_id` | `tenant_id` + `organization_id` | `tenant_id`（元数据表除外） |
| 错误码 | `TenantErrorCode` 实现 `NexoraError` | `OrganizationErrorCode` | `IamErrorCode` |
| 事件 | `domain.event` + `@NamedInterface` | 同 | 同 |
| 权限 | 声明 `tenant:*` 权限点 | 声明 `organization:*` | **声明 `iam:*` 并承载全局注册** |
| 模块守卫 | 读写分离 | 同 | 同 |
| 操作人解析 | `CurrentOperatorResolver` | 同 | **本模块交付后收敛为统一登录态** |

> 最后一行是本模块的一个重要交付：M01/M02 目前各自持有一个
> `CurrentOperatorResolver`（无登录态时返回 `anonymous`）。M03 交付后，
> 登录态真实存在，该解析器的语义变为「取当前登录用户」——
> 三个模块各有一份是**已知重复**，本模块编码时应把它上提到 `Nexora_Core`，
> 消除「同一规则两套实现」。

---

## 6. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D47 | 是否引入 Casbin | 不引入（见 §3） | 引入 |
| D48 | 是否用 `@SaCheckPermission` | 不用，自建 `@RequiresPermission` 拦截 | 用 |
| D49 | 是否把 `CurrentOperatorResolver` 上提到 Core | 是（本模块编码时一并做） | 各模块各留一份 |
| D50 | 是否支持 OIDC / 社交登录 | 第一阶段不支持 | 支持 |
