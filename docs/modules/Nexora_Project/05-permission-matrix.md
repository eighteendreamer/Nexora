# Nexora_Project 权限矩阵

> 依据：实施文档 §13（权限模型与命名）、§15（高危操作）、§44（URL 约定）、§56（数据隔离）、§16（M06 业务范围）
> 上游：`Nexora_IAM/05-permission-matrix.md`（三级数据范围）、`Nexora_IAM/01-module-design.md` §3.3（权限点声明/注册/判定分工）
> 同层：`Nexora_Project/01-module-design.md` §4.1.2、§10、§12；`02-domain-model.md` §9.1；`04-api-contract.md` §12
> 状态：设计稿

---

## 1. 与 M03 的分工

### 1.1 三件事，三个归属

| 职责 | 归属 | M06 的具体动作 |
|---|---|---|
| **声明**需要哪些权限点 | 本模块（M06） | 在控制器方法上写 `@RequiresPermission("project:xxx")` |
| **注册**权限点（落 `core.iam_permission` + 校验存在性） | M03 | 启动时扫描 `@RequiresPermission` 自动收集，**M06 不写注册代码** |
| **判定**「有没有这个权限点」 | M03 | `PermissionCheckerImpl.require(...)`，M06 只依赖 Core 的 `PermissionChecker` 端口 |
| **判定**「在这个项目里是什么身份」 | 本模块（M06） | `ProjectMembershipPolicy`（`02-domain-model.md` §9.1） |
| **判定**「能看见哪些项目」 | 本模块（M06） | `ProjectVisibilityResolver`：取 M03 的 `DataScopeSnapshot`，**自行拼查询条件** |
| **拒绝的审计** | M03 | 埋点在 `PermissionCheckerImpl.require`，**M06 不得再写一套**（§10） |
| **角色的业务含义**（谁该有 `project:*`） | 本模块（M06） | 本文档 §4；但**改哪张表**是 M03 的事（§8） |

> 这条分工的净效果：**M06 的权限相关代码只有两类**——
> ① 控制器上的注解；② 把 `DataScopeSnapshot` 翻译成 MyBatis-Flex 查询条件。
> 其余全部由 M03 承担。任何「M06 里出现角色编码字符串比较」的代码都是设计走偏。

### 1.2 为什么数据范围不由 M03 拼 SQL 条件

M03 的 `DataScopeSnapshot` Javadoc 已经把理由写死：

> 业务模块取到本快照后**自行拼查询条件**——「哪些列是部门列」只有业务模块自己知道，
> 让 IAM 生成 SQL 会迫使它了解所有业务表结构。

M06 的「部门列」是 `core.project_member.department_id` / `department_path`（快照列）。
M07 的「部门列」会是 `requirement.owner_department_id`。**两者不是同一张表**，
M03 无法同时知道。因此本模块必须在 §7 把映射写清楚，**而不是在 M03 里加分支**。

---

## 2. 一个必须先承认的既有约束：项目接口上企业上下文恒为 0

这一节是本文档最重要的部分。**如果漏掉它，权限矩阵会在「配了却不生效」的方向上静默错误。**

### 2.1 事实（代码级，非推测）

M03 的企业上下文来自一个**按 URL 正则匹配**的拦截器：

```java
// backend/modules/Nexora_IAM/.../infrastructure/OrganizationContextInterceptor.java
private static final Pattern ORGANIZATION_PATH =
        Pattern.compile("^/api/v1/organizations/(\\d+)(/|$)");
```

`OrganizationContext.get()` 在**不匹配**时返回 `0`。判定链路的完整推演：

```text
请求 PATCH /api/v1/projects/12
  → OrganizationContextInterceptor 不匹配（路径不是 /organizations/{id}/...）
     → OrganizationContext.get() == 0
        → PermissionCheckerImpl.hasPermission("project:update")
           → effectivePermissionResolver.resolve(tenantId, userId, 0)
              → UserRole.effectiveIn(tenantId, 0)
                 → case ORGANIZATION -> organizationId > 0L && scopeId == organizationId
                    → 0 > 0 为 false → **企业级分配一律不生效**
        → IamQueryFacade.resolveDataScope(tenantId, userId, 0)
           → DataScopeResolver.resolve(...) 的 assignments 只含 PLATFORM / TENANT 作用域
```

`UserRole.effectiveIn` 的源码注释把设计意图写得很明确：

```java
// 刻意不用「organizationId == 0 视为通配」：那会让不带企业路径的接口
// （如 /api/v1/iam/users）把所有企业级权限都算进来，属静默越权。
// 宁可少放行，也不要在拿不到企业维度时误放行。
case ORGANIZATION -> organizationId > 0L && this.scopeId == organizationId;
```

**所以这不是缺陷，是既有实现的必然结果。** M06 无法通过改自己的代码绕开它。

### 2.2 三个直接后果

| 后果 | 说明 | M06 的动作 |
|---|---|---|
| `project:*` 只对 **PLATFORM / TENANT** 作用域的角色生效 | 给 `ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER` 授予 `project:*` 是**无效授予**——配了也进不去，**而且不报错** | §4.4：`ORG_*` 列全部写 ❌，并在 M03 文档里补说明（§8.5） |
| 数据范围的解析基准是**租户级分配** | 想表达「某企业的人只看本企业项目」，必须给他**租户级角色 + `ORGANIZATION` 数据范围** | §4.5 给出「推荐数据范围配置」表 |
| 企业级隔离**完全靠数据范围**，不靠企业级角色 | 项目表的 `organization_id` 是**过滤列**，不是**判定依据** | §7.2 的映射表 |

### 2.3 三条备选路径（与 `01-module-design.md` D2 同一决策）

| 方案 | 做法 | 代价 |
|---|---|---|
| **A（本稿）** | 遵循 §44 的 `/api/v1/{module}/...`，项目权限只给租户级/平台级角色；企业级隔离靠数据范围 | 「企业级角色直接管本企业项目」第一阶段不支持 |
| B | 扩展 `OrganizationContextInterceptor` 支持项目路径 | 项目 → 企业的映射**需要查库**（正则做不到）；且 M03 要知道「项目」概念，破坏模块边界 |
| C | 把项目 API 挂在 `/api/v1/organizations/{orgId}/projects/**` | 与 §44/§16 的 URL 约定冲突；「我的所有项目」没有自然的 URL |

> **本稿选 A**，理由：A 零跨模块改动即可落地，且 B/C 想表达的「企业级角色直管项目」
> 可以用「租户级角色 + `ORGANIZATION` 数据范围」**等价表达**（§4.5）。
> **A 的代价必须在评审时被看见**：若项目方坚持 `ORG_ADMIN` 能直接管理本企业项目，必须选 B 或 C。

---

## 3. 权限点定义

### 3.1 命名规范

延续 M03 的受控三级扩展 `资源:子资源:动作`（`Nexora_IAM/05-permission-matrix.md` §2）：

| 规则 | 说明 |
|---|---|
| 全小写，冒号分隔，段内用连字符 | `project:member:manage`、`project:custom-field:manage` |
| 资源段固定为 `project` | 与模块短名一致（`nexora.modules.project`），便于 `IamPermissionCatalog` 用前缀匹配 |
| 动作段用**能力动词**而非 HTTP 动词 | `manage` 而非 `post`；`view` 而非 `get`。否则改 HTTP 方法就会改权限点 |
| 长度 ≤ 96 字符 | `core.iam_permission.code` 是 `varchar(96)` |

> **不引入 `project:delete`**：本模块不提供物理删除（`01-module-design.md` D3）。
> §13 的示例里有 `project:delete`，但**没有对应接口**——定义它会让「有这个权限点」变成谎言。
> 详见 §3.3。

### 3.2 权限点清单（11 个）

| 权限点 | 说明 | 风险等级 | 对应动作（`01-module-design.md` §10） |
|---|---|---|---|
| `project:view` | 查看项目列表 / 详情 / 统计 / 自定义字段取值 / 文档链接 | 低 | —（读） |
| `project:create` | 创建项目 | 中 | `project.create` |
| `project:update` | 修改项目基本信息、维护文档链接、**转移负责人** | 中（**含高危动作**，见 §3.4） | `project.update` / `project.doc-link.*` / `project.transfer-lead` |
| `project:archive` | 归档 / 恢复归档 | **高** | `project.archive` / `project.unarchive` |
| `project:member:view` | 查看项目成员列表 | 低 | —（读） |
| `project:member:manage` | 添加 / 移除成员、变更成员项目角色 | **高** | `project.member.add` / `.remove` / `.role-change` |
| `project:cycle:manage` | 迭代的增删改与状态流转（激活 / 关闭） | 低 | `project.cycle.save` / `.close` |
| `project:milestone:manage` | 里程碑的增删改与完成 / 重开 | 低 | `project.milestone.*` |
| `project:label:manage` | 标签的增删改 | 低 | `project.label.*` |
| `project:view-config:manage` | 项目视图（筛选配置）的增删改 | 低 | `project.view.*` |
| `project:custom-field:manage` | 写项目级自定义字段取值 | 中 | `project.custom-field.update` |

**粒度取舍（决策 D75）**

| 选择 | 本稿：11 个（读写分离 + 子资源分离） |
|---|---|
| 理由 1 | **读写分离是必须的**：`TENANT_MEMBER` 要能看项目但不能改（§4.3），合并成一个 `project:manage` 就表达不了 |
| 理由 2 | **成员管理独立是必须的**：成员管理是**隐性权限变更**（移除成员会收窄他的数据范围），风险等级与「改项目名」差一个数量级，不能共用一个权限点 |
| 理由 3 | 迭代 / 里程碑 / 标签 / 视图 / 自定义字段的写权限**分开**，是为了让「只想让某类人维护里程碑」可表达。**代价**是权限点从 4 个涨到 11 个 |
| 备选 | 4 个粗粒度（`view` / `create` / `update` / `manage`）——**更省事但表达不了「只读成员列表不给看内容」与「能改标签不能改成员」** |

> **为什么不做「读 / 写」两分（6 个）**：`project:member:view` 与 `project:view` 必须分开，
> 因为**成员名单本身是敏感信息**（谁在做这个项目）。合并后无法实现
> 「能看项目内容但不能看成员名单」——这是保密项目（如并购、审计）的常见需求。

### 3.3 刻意不定义的权限点

| 不定义 | 理由 |
|---|---|
| `project:delete` | 无物理删除接口（D3）。定义了就是**空头权限点**——管理员配了它，什么也发生不了，且会让人以为「删项目」存在 |
| `project:statistics:view` | 统计接口是 `GET /projects/{id}/statistics`，属读，用 `project:view`。单独立点会让「能看项目但不能看统计」变成可配置项，而统计只含 M06 自有数据（`04-api-contract.md` §9），没有敏感度差异 |
| `project:doc-link:manage` | 文档链接是项目的**附属元数据**（`01-module-design.md` D6），与「改项目描述」同级，复用 `project:update`。单独立点会让权限点数量与业务价值不成比例 |
| `project:transfer-lead` | **刻意不单独立点**：它复用 `project:update`。理由见 §3.4——**「权限点风险等级」与「动作风险等级」是两个概念**，后者靠二次确认 + 高危审计表达，不靠权限点 |
| `project:member:export` | §16 未要求成员导出；导出属数据外带，需独立评估（与 M05 的 `audit:log:export` 同级处理） |

### 3.4 「权限点风险等级」与「动作风险等级」的区别（**容易被混淆**）

```text
project:update        ← 权限点，风险等级「中」（包含改项目名、改描述这类日常操作）
  ├─ PATCH /projects/{id}            → 动作风险「低」→ 审计 highRisk = false
  ├─ POST  /projects/{id}/doc-links  → 动作风险「低」→ 审计 highRisk = false
  └─ POST  /projects/{id}/transfer-lead
                                     → 动作风险「高」→ 审计 highRisk = true + 二次确认 ✅
```

**为什么转移负责人不单独立权限点**：

| 若单独立 `project:transfer-lead` | 后果 |
|---|---|
| 权限点数量膨胀 | 每个高危动作一个点，11 个会变成 15+，而高危性已经由审计 + 二次确认表达了 |
| 「谁能转移负责人」不可组合 | 实际需求是「项目 OWNER 可以转移负责人」——这由**项目角色**管（§6），不是由权限点管 |
| 与 M03 的高危模型不一致 | M03 的 `PermissionPoint(code, description, highRisk)` 里 `highRisk` 的语义是「**授予与使用均需二次确认**」（见 `IamPermissionCatalog` 的 Javadoc）。若把 `project:update` 标成高危，会让「改项目名」也要二次确认 |

> **一句话**：权限点的 `highRisk` 是「**这个能力本身危险**」（如重置密码、授予平台管理员）；
> `project:update` 不危险，「转移负责人」危险——**危险的是动作**，所以用动作级二次确认 + `highRisk` 审计表达。
> **代价**：`PermissionPoint.highRisk` 无法覆盖全部高危动作，靠 `01-module-design.md` §10 的审计表兜住。

---

## 4. 角色 × 权限点矩阵

### 4.1 三级作用域回顾

```text
平台级  ── PLATFORM_ADMIN                          → 项目接口上**生效**（effectiveIn 恒 true）
租户级  ── TENANT_OWNER / TENANT_ADMIN / TENANT_MEMBER → 项目接口上**生效**
企业级  ── ORG_OWNER / ORG_ADMIN / ORG_MEMBER       → 项目接口上**不生效**（§2）
```

### 4.2 矩阵

| 权限点 | PLATFORM_ADMIN | TENANT_OWNER | TENANT_ADMIN | TENANT_MEMBER | ORG_OWNER | ORG_ADMIN | ORG_MEMBER |
|---|:---:|:---:|:---:|:---:|:---:|:---:|:---:|
| `project:view` | ✅ | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ |
| `project:create` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `project:update` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `project:archive` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `project:member:view` | ✅ | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ |
| `project:member:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `project:cycle:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `project:milestone:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `project:label:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `project:view-config:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `project:custom-field:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| **持有方式** | 前缀 `"project:"` | 前缀 `"project:"` | 前缀 `"project:"` | 完整编码 ×2 | — | — | — |

> **`PLATFORM_ADMIN` 必须持有全部**：`IamPermissionCatalogTest.平台管理员持有全部权限点` 会断言
> 「PLATFORM_ADMIN 的解析结果 == 全部已注册权限点」，漏一个就红。

### 4.3 设计取舍

**① `TENANT_MEMBER` 只给两个只读点（决策 D73）**

| 项 | 内容 |
|---|---|
| 本稿选择 | `TENANT_MEMBER` 的 `crossModulePrefixes` 由 `List.of()` 改为 `List.of("project:view", "project:member:view")` |
| 备选 | 给全部 `"project:"`（每个租户成员都能创建与管理项目） |
| 理由 | **默认值的方向必须指向更严**。放宽是租户可以自己做的（建自定义角色 / 给成员加角色）；收紧会让已用起来的租户**突然失去能力**。而 `OPEN-DECISIONS.md` O-13 已经确认「内置角色默认权限点不随升级刷新」——即**默认值一旦发出去就改不回来了**。所以在不确定时选更严的一侧 |
| 代价 | 新租户装好后，普通成员**创建不了项目**，必须由 `TENANT_OWNER` / `TENANT_ADMIN` 创建，或由管理员建自定义角色。**这是有意的摩擦** |
| 缓解 | `04-api-contract.md` §1.3 的错误码 `FORBIDDEN` 对前端不可读（M03 只回 `缺少权限 project:create`）。**建议 M03 的拒绝响应里带权限点编码**，让前端能提示「请联系管理员开通『创建项目』权限」——~~记为**需查证**~~ **已查证（2026-09-18）：编码确实透出**（`PermissionCheckerImpl.java:77` 的 message 含权限点编码 → `GlobalExceptionHandler.java:32-33` → `Result.java:56-59` 落到响应体 `message` 字段）。**M06 无需改 M03**；但请勿依赖 message 的**文本格式**，详见 `10-open-questions.md` Q23 |

> **这条决策的真实风险**：一个 20 人的小租户，管理员装好系统后发现「大家都建不了项目」，
> 会认为是 Bug。**因此 §12.2 的手工验证清单第一条就是「用 `TENANT_MEMBER` 登录，确认菜单可见但创建按钮不可用，且提示可读」**。

**② `TENANT_OWNER` 与 `TENANT_ADMIN` 在项目上**完全一致**

M03 的两者差异只有 `audit:log:export`（数据外带能力）。项目没有导出接口（§3.3），
因此**不引入差异**。这是刻意的：**不为了「看起来有区分度」而造一个没有场景的差异**。

**③ 企业级角色的项目权限一律由自定义角色表达**

`ORG_*` 三个内置角色一个 `project:*` 都不给（原因见 §4.4）。
需要「企业管理员管本企业项目」时，用 M03 的**自定义角色**（§4.5）。

### 4.4 `ORG_*` 列为什么是 ❌（**不是「不给」，是「给了也不生效」**）

这一格必须写清楚，否则会反复有人来问「为什么给 `ORG_ADMIN` 配了 `project:archive` 还是 403」。

| 说法 | 正确表述 |
|---|---|
| ❌ 「本稿决定不给企业级角色项目权限」 | ✅ 「**企业级角色在项目接口上不参与判定**（§2.1），授予是无效授予」 |
| 为什么无效 | `UserRole.effectiveIn(tenantId, 0)` 对 `scopeType == ORGANIZATION` 恒返回 `false`（`organizationId > 0` 不成立） |
| 最坏的情况 | **静默失败**：管理员在角色配置界面勾上 `project:archive`，保存成功、界面显示已勾选，但那个 `ORG_ADMIN` 用户永远是 403。**没有任何日志、没有任何提示** |

**因此 M06 的必做动作不是「不授予」，而是「让无效授予不可发生」**：

| 动作 | 归属 | 说明 |
|---|---|---|
| `IamPermissionCatalog` 的 `ORG_LEVEL_CROSS` 保持 `List.of("organization:")`，**不加 `"project:"`** | M03（§8.2） | 保证**内置**企业级角色不持有项目权限点 |
| **自定义角色配置界面需要提示**：当作用域为 `ORGANIZATION` 时，`project:*` 应灰显或带警告 | M03（**已查证：界面当前无法按作用域过滤 / 待排期**） | 本稿只能记录需求，不能要求 M03 立刻改。**已查证（2026-09-18）：`PermissionTree.tsx:32-40` 只按 `resource` 分组，`Permission` 类型（`types.ts:62-68`）**不含作用域字段** → 该提示**确实做不到**。见 `10-open-questions.md` Q3 |
| M03 文档补一条说明 | M03（§8.5） | 至少让「文档里写了」——排障时能找到 |

> **这条「静默失败」是本文档识别出的最危险的一处**：它不产生错误、不产生日志，
> 只产生「我明明配了权限却不行」。M06 能做的是**把需求登记给 M03**，
> 并在 §12.2 的手工验证里加一条「确认无效授予至少有一个可见提示」。

### 4.5 推荐数据范围配置（**这才是「企业级隔离」的正确做法**）

`data_scope_type` **没有默认值**——`AssignRoleRequest.dataScopeType` 是 `@NotBlank`，
授予角色时必须显式选择（`core.iam_user_role.data_scope_type NOT NULL` + `ck_iam_user_role_scope_value`）。

**所以「某个角色能看到哪些项目」不取决于角色，取决于授予时选的数据范围。** 必须给出推荐值：

| 想表达的业务含义 | 角色配置 | 数据范围 | M06 的实际效果 |
|---|---|---|---|
| 租户管理员看全部项目 | `TENANT_ADMIN` | `ALL` | 全部项目（并成为**治理者**，§6.5） |
| 普通员工只看自己参与的项目 | `TENANT_MEMBER` | `SELF` | 只看「我是成员」或「我是创建者」的项目 |
| **某企业的人只看本企业项目** | **自定义角色**（租户级作用域）+ `project:*` | `ORGANIZATION` + `data_scope_value = "[10]"` | 只看 `organization_id ∈ {10}` 的项目 |
| **某部门及下级只看本部门参与的项目** | **自定义角色**（租户级作用域） | `DEPARTMENT_AND_SUB` + `data_scope_value = "[5]"` | 只看「成员里有 5 号部门及子树员工」的项目 |
| 只看本部门参与的项目 | 同上 | `DEPARTMENT` + `data_scope_value = "[5]"` | 只看「成员里恰有 5 号部门员工」的项目 |

**这张表要放进 M03 的角色配置界面文档或运维手册**——否则租户管理员会去给 `ORG_ADMIN` 配 `project:*`，
然后来报 Bug。

**数据范围与权限点的独立性（必须理解）**：

```text
权限点（project:view）  = 「你能不能调用『查看项目』这个功能」
数据范围（ALL/ORG/DEPT） = 「调用之后，你能看见哪些项目」
项目角色（OWNER/MEMBER）= 「在这个具体项目里，你能做什么」（§6）

三者是 AND 关系，缺一不可：
  ❌ 有 project:view 但数据范围是 SELF 且不是任何项目成员 → 空列表（**不是 403**）
  ❌ 有 project:view 且数据范围 ALL，但项目已归档 → 能看，不能写（409）
  ❌ 有 project:update 且数据范围 ALL，但项目角色是 VIEWER → 403 PROJECT_ROLE_INSUFFICIENT（§6.5 例外）
```

---

## 5. 落地为 `@RequiresPermission`

### 5.1 注解机制（**M06 必须遵守的三条实现细节**）

来自 `RequiresPermissionInterceptor` 的真实实现：

| 细节 | 行为 | M06 的写法要求 |
|---|---|---|
| 解析顺序 | **方法级注解优先于类级注解**（`AnnotatedElementUtils.findMergedAnnotation`） | 一个控制器内权限不一致时，**必须写在方法上**；不要依赖类级注解 + 覆盖 |
| 多权限默认关系 | `logical = Logical.AND`（逐个 `require`） | 需要「任一即可」时显式写 `logical = Logical.OR` |
| OR 的拒绝路径 | 走 `permissionChecker.require("a \| b")`，审计里记整组 | **不要用 OR 表达「主备两条路径」**——审计里会留下拼接串，排障时无法区分是哪个分支 |
| 无注解 | 直接放行（`annotation == null \|\| value().length == 0`） | **漏写注解 = 无保护**。这是本模块最可能出的安全缺陷，§12.1 用测试兜住 |
| 运行位置 | 在 `AuthenticationInterceptor` 之后 | 到这里一定是已登录主体，**M06 不需要判「登录了吗」**（那是 401） |

> **`@RequiresPermission` 只做「有没有这个权限点」，不做数据范围判定。**
> 拦截器拿不到 `{id}` 对应的项目（那是 `@PathVariable`，在 `HandlerMethod` 里要额外解析），
> 因此**数据范围与项目角色的判定必须在应用服务层**（§6.2）。

### 5.2 全量对照表（接口 → 权限点 → 注解）

| # | 接口 | 权限点 | 类 / 方法 | 注解写法 |
|---|---|---|---|---|
| 1 | `GET /projects` | `project:view` | 方法 | `@RequiresPermission("project:view")` |
| 2 | `GET /projects/my` | `project:view` | 方法 | 同上 |
| 3 | `GET /projects/{id}` | `project:view` | 方法 | 同上 |
| 4 | `GET /projects/{id}/statistics` | `project:view` | 方法 | 同上 |
| 5 | `POST /projects` | `project:create` | 方法 | `@RequiresPermission("project:create")` |
| 6 | `PATCH /projects/{id}` | `project:update` | 方法 | `@RequiresPermission("project:update")` |
| 7 | `POST /projects/{id}/transfer-lead` | `project:update` | 方法 | 同上（高危靠动作级二次确认，§3.4） |
| 8 | `POST /projects/{id}/archive` | `project:archive` | 方法 | `@RequiresPermission("project:archive")` |
| 9 | `POST /projects/{id}/unarchive` | `project:archive` | 方法 | 同上 |
| 10 | `GET /projects/{id}/members` | `project:member:view` | 方法 | `@RequiresPermission("project:member:view")` |
| 11 | `POST /projects/{id}/members` | `project:member:manage` | 方法 | `@RequiresPermission("project:member:manage")` |
| 12 | `PATCH /projects/{id}/members/{mid}` | `project:member:manage` | 方法 | 同上 |
| 13 | `DELETE /projects/{id}/members/{mid}` | `project:member:manage` | 方法 | 同上 |
| 14 | `GET /projects/{id}/cycles` | `project:view` | 方法 | `@RequiresPermission("project:view")` |
| 15 | `POST/PATCH/DELETE /projects/{id}/cycles*` | `project:cycle:manage` | 方法 | `@RequiresPermission("project:cycle:manage")` |
| 16 | `POST /projects/{id}/cycles/{cid}/activate` / `close` | `project:cycle:manage` | 方法 | 同上 |
| 17 | `GET /projects/{id}/milestones` | `project:view` | 方法 | `@RequiresPermission("project:view")` |
| 18 | `POST/PATCH/DELETE /projects/{id}/milestones*` | `project:milestone:manage` | 方法 | `@RequiresPermission("project:milestone:manage")` |
| 19 | `POST /projects/{id}/milestones/{mid}/complete` / `reopen` | `project:milestone:manage` | 方法 | 同上 |
| 20 | `GET /projects/{id}/labels` | `project:view` | 方法 | `@RequiresPermission("project:view")` |
| 21 | `POST/PATCH/DELETE /projects/{id}/labels*` | `project:label:manage` | 方法 | `@RequiresPermission("project:label:manage")` |
| 22 | `GET /projects/{id}/views` | `project:view` | 方法 | `@RequiresPermission("project:view")` |
| 23 | `POST/PATCH/DELETE /projects/{id}/views*` | `project:view-config:manage` | 方法 | `@RequiresPermission("project:view-config:manage")` |
| 24 | `GET /projects/{id}/custom-fields` | `project:view` | 方法 | `@RequiresPermission("project:view")` |
| 25 | `PUT /projects/{id}/custom-fields` | `project:custom-field:manage` | 方法 | `@RequiresPermission("project:custom-field:manage")` |
| 26 | `GET /projects/{id}/doc-links` | `project:view` | 方法 | `@RequiresPermission("project:view")` |
| 27 | `POST/PATCH/DELETE /projects/{id}/doc-links*` | `project:update` | 方法 | `@RequiresPermission("project:update")` |

> **与 `04-api-contract.md` §12 完全一致**，本文档是它的**可执行版本**（多了注解写法一列）。
> 两份表若出现分歧，**以本文档为准**（因为这里是实现约束，04 是契约描述）。

### 5.3 类级 vs 方法级的写法约定

**结论：M06 一律写在方法上，不使用类级注解。**

| 方案 | 后果 |
|---|---|
| 类级 `@RequiresPermission("project:view")` + 写方法覆盖 | 依赖「方法级优先」这一条实现细节。一旦 M03 的拦截器实现变更（例如改成合并而不是覆盖），**写接口会静默降级为只读权限**——这是安全缺陷，且测试很难发现 |
| **方法级（本稿）** | 每个方法显式声明。**代价**是冗长（27 个方法写 27 次） |

**缓解冗长**：同一控制器内权限相同的接口可以**抽到一个子资源控制器**里，
用**类级注解**——但仅限「该类所有方法权限完全一致」的情况。M06 的实际情况：

| 控制器 | 权限是否一致 | 写法 |
|---|---|---|
| `ProjectCycleController` | 读 `project:view`，写 `project:cycle:manage` | **方法级**（不一致） |
| `ProjectMilestoneController` | 同上 | **方法级** |
| `ProjectLabelController` | 同上 | **方法级** |
| `ProjectViewController` | 同上 | **方法级** |
| `ProjectCustomFieldController` | 读 `project:view`，写 `project:custom-field:manage` | **方法级** |

> **结论：M06 没有任何一个控制器可以安全使用类级注解**（因为都有读 / 写两种权限）。
> 这是一个明确的实现约定，写进 `01-module-design.md` §7.2 的目录结构说明里。

### 5.4 三个容易写错的地方

| 易错点 | 后果 | 正确做法 |
|---|---|---|
| **漏写注解** | 接口无保护，任何登录用户可访问（**静默越权**） | §12.1 的架构测试：遍历 M06 所有 `@RestController` 方法，断言每个都有 `@RequiresPermission`（白名单显式列出「确实不需要」的方法，当前为空） |
| **用 `Logical.OR` 表达降级** | 审计里记 `"a \| b"`，排障分不清走了哪条；且 OR 的语义是「任一即可」，会让权限**放宽** | 降级走 `degradations` 响应字段（`04-api-contract.md` §1.6），**不用权限点表达** |
| **在控制器里写 `if (!permissionChecker.hasPermission(...))`** | 绕过了 `require` 的审计埋点（§10），拒绝事件不落库 | 只用注解；需要「拿到权限点编码做提示」时用 `hasPermission` **做只读判断**（不抛异常），拒绝仍由注解负责 |

---

## 6. 两级判定：权限点 AND 项目角色

### 6.1 两级各管什么

| 层级 | 问题 | 数据来源 | 实现位置 | 失败形状 |
|---|---|---|---|---|
| **能力** | 「你能不能用『修改项目』这个功能」 | M03 有效权限集合 | `@RequiresPermission` 拦截器 | 403 `FORBIDDEN` |
| **可见性** | 「这个项目你能看见吗」 | `DataScopeSnapshot` + 项目/成员表 | `ProjectVisibilityResolver` | 404 `PROJECT_NOT_FOUND` |
| **身份** | 「在这个项目里你是谁」 | `core.project_member.member_role` | `ProjectMembershipPolicy` | 403 `PROJECT_ROLE_INSUFFICIENT` |
| **状态** | 「项目现在能改吗」 | `project.status` / `version` | `ProjectLifecyclePolicy` | 409 `PROJECT_ARCHIVED` / `PROJECT_CONCURRENT_MODIFICATION` |

**为什么不能合成一级**：

| 若合并 | 后果 |
|---|---|
| 把项目角色变成权限点 | 权限点是**租户级全局**的，项目角色是**项目内**的。合成后「A 项目是 OWNER、B 项目是 VIEWER」无法表达（除非给每个项目造一批权限点，权限点数量 = 项目数 × 3） |
| 把权限点变成项目角色 | 「能不能创建项目」不是任何项目内的身份，没有归属项目 |

> 这正是 `01-module-design.md` D4「职责分离 + AND 判定」的落地。

### 6.2 执行顺序（**写操作的五步**）

```text
① 拦截器：@RequiresPermission("project:update")
     无权限 → 403 FORBIDDEN（M03 记审计）                           【能力】
② 应用服务：按 (tenantId, id) 加载项目 + 应用可见性过滤
     查不到 / 不在可见范围 → 404 PROJECT_NOT_FOUND                  【可见性】
③ 领域服务：ProjectLifecyclePolicy.requireWritable(project)
     已归档 → 409 PROJECT_ARCHIVED                                 【状态】
④ 领域服务：ProjectMembershipPolicy.requireAtLeast(role, OWNER, governor)
     不足 → 403 PROJECT_ROLE_INSUFFICIENT                           【身份】
⑤ 持久化：带 version 条件更新
     影响行数 0 → 409 PROJECT_CONCURRENT_MODIFICATION              【并发】
```

**顺序不可调换**，三个理由：

| 顺序 | 理由 |
|---|---|
| ① 必须在最前 | 拦截器在控制器之前，物理上就是最先执行；且「有没有这个功能」是最粗的筛子，先拒绝最省资源 |
| ② 必须在 ③④ 之前 | **不先确认可见性就返回 403 会泄露存在性**（`04-api-contract.md` D58）。若顺序是 ③④②，「不存在」与「存在但没权限」会返回不同的码，攻击者可枚举 |
| ③ 在 ④ 之前 | 归档项目的写操作应统一返回 `PROJECT_ARCHIVED`（**与调用者身份无关**）。若先判角色，一个 `VIEWER` 在归档项目上会收到「角色不足」而不是「项目已归档」——**同一个人在不同项目上收到不同的错误语义**，前端无法统一处理 |

> **② 的实现细节**：`ProjectRepository.findByIdVisible(tenantId, projectId, ProjectVisibility)`。
> **禁止**先 `findById` 再在 Java 里 `if (!visible) throw`——那会在两次调用之间产生
> 「项目被转走」的窗口，且容易漏写。**过滤条件必须进 SQL**（§7.4 规则 1）。

### 6.3 为什么不在拦截器里判项目角色

| 若放进拦截器 | 问题 |
|---|---|
| 拦截器只有 `HttpServletRequest` | 要解析 `@PathVariable` 的 `{id}`（`HandlerMethod` 的 `PathVariableMethodArgumentResolver` 可用但脆弱），且 `PUT /projects/{id}/custom-fields` 与 `GET /projects` 的 `{id}` 位置不同 |
| 拦截器属于 M03 的运行链路 | 项目角色是 M06 的概念。放进 M03 的拦截器 = M03 要知道项目表结构（**破坏模块边界**，与 §1.2 同一原则） |
| 拦截器不参与事务 | 判角色要读 `project_member`，放在事务外会有「判完就被移除」的竞态。应用服务层在事务内，可以用 `countActiveOwnersForUpdate` 锁行（`02-domain-model.md` §10） |

### 6.4 读操作为什么不要项目角色

`04-api-contract.md` §12 的注脚已说明，这里给出完整论证：

| 论点 | 内容 |
|---|---|
| 「看得见」与「读得了」是同一件事 | 可见性已经由数据范围决定（§7）。再要求 `≥ VIEWER` 会产生「列表里看得见，点进去 403」——自相矛盾 |
| `VIEWER` 的语义退化 | 若读也需要成员身份，那么 `VIEWER` 角色就没有意义（它唯一的作用就是不写）。**实际上 `VIEWER` 的语义是「只读成员」**，而这个语义可以完全由「权限点只给 `project:view`」表达 |
| 数据范围的粒度更细 | 数据范围能表达「本部门参与的项目」（`DEPARTMENT_AND_SUB`），而「必须是成员」表达不了「我的部门在项目里有人」这种间接可见性 |

**唯一的例外**：`GET /projects/{id}/views` 返回的**私有视图**（`shared = false`）只对
`ownerId` 或项目 `OWNER` 可见（`04-api-contract.md` §6.2）。这不是「读需要角色」，
而是「**私有资源**的读需要归属匹配」——与 `PROJECT_VIEW_NOT_FOUND` 的错误码语义一致
（返回 404 而非 403，不泄露「这个视图存在但你没权限」）。

### 6.5 治理者（Governor）：`ALL` 数据范围 = 隐式 `OWNER`（决策 D78）

**这是本稿引入的唯一一条「角色判定例外」，必须有，否则会有两处死锁。**

**死锁一：租户管理员看得见、改不了、也加不进自己**

```text
租户管理员（TENANT_ADMIN，数据范围 ALL，权限 project:* 全有）
  想归档一个别人创建的、自己不是成员的项目 P12
    ① project:archive ✅（有权限点）
    ② 可见性：ALL → 看得见 ✅
    ③ 未归档 ✅
    ④ ProjectMembershipPolicy.requireAtLeast(actual = null, OWNER) → ❌ 403
       → 想加自己为成员？POST /projects/12/members 也要求 ≥ OWNER → ❌ 403
          → **无路可走**
```

**死锁二：唯一负责人离职后项目无人能管**

```text
项目 P12 的唯一 OWNER 是员工 88
  员工 88 离职 → M02 EmployeeResignedEvent
    → M06 把成员置 INACTIVE（**不拒绝**，离职不可拒绝，02-domain-model.md §3.5）
       → P12 现在 0 个 ACTIVE OWNER
          → 无人能改成员、无人能归档、无人能转移负责人
             → **项目永久冻结**
```

**规则（唯一一处实现，在 `ProjectMembershipPolicy`）**

```text
调用方的数据范围类型为 ALL
  → 视为在**所有**项目上拥有 OWNER
  → 称为「项目治理者」（governor）
```

| 项 | 内容 |
|---|---|
| 判定输入 | `ProjectAccessContext(ProjectRole actualRole, boolean governor)` |
| 判定方法 | `requireAtLeast(ProjectAccessContext ctx, ProjectRole required)`——内部 `ctx.governor() \|\| ctx.actualRole().atLeast(required)` |
| 为什么用 `ALL` 而不是「某个权限点」 | 权限点只回答「能不能用这个功能」。若用「有 `project:member:manage` 就是治理者」，那 `TENANT_ADMIN` 会在**所有**项目上成为 OWNER，包括他本不该介入的项目——而 `ALL` 数据范围的语义本身就是「本租户全部数据」，**它已经声明了「这个人对本租户所有项目都有可见性」**，把可见性升级为身份是自然的 |
| 为什么不给 `ORGANIZATION` 数据范围同样待遇 | `ORGANIZATION` 只声明「某些企业的项目」，语义是**收窄**而非全权。给隐式 OWNER 会让「企业项目管理员」变成「企业项目所有者」——权限放大 |
| 治理者的边界 | **不能**改变「项目必须有 ≥ 1 个 ACTIVE OWNER」的不变式之外的东西——即治理者能做 OWNER 能做的一切（含移除真实 OWNER）。**唯一限制**：不能通过治理者身份把项目变成「零 OWNER」（`PROJECT_LAST_OWNER_REMOVAL` 仍生效） |
| 治理者能否移除自己 | 能（他不是真实成员，移除操作会因 `PROJECT_MEMBER_NOT_FOUND` 失败——这是可接受的：治理者本来就不该用成员操作来「退出」） |

**治理者身份必须进审计（决策 D79）**

| 项 | 内容 |
|---|---|
| 问题 | 审计里只有「谁做了什么」，看不出「他凭什么能做」——排查时无法区分「他是项目 OWNER」与「他是租户管理员」 |
| 做法 | `CommandSupport.audit(...)` 的 `detail` 增加 `"asRole": "GOVERNOR"` 或 `"OWNER"` |
| 为什么不是布尔 | 将来可能有第三种身份（如「项目模板创建者」），字符串更好扩展 |
| 不写的内容 | 不写「他为什么是治理者」（即不写数据范围类型）——审计 detail 应记**动作相关**信息，数据范围是「当时的权限配置」，会随时间变化，记下来反而误导 |

**治理者的使用纪律**

| 允许 | 不允许 |
|---|---|
| 用于「接管」（死锁一的恢复路径） | 用于日常管理（治理者不应替代项目 OWNER 的日常职责） |
| 用于「离职善后」（死锁二的恢复路径） | 作为「批量改所有项目」的快捷方式（那属于运维脚本，走平台工具） |
| **必须有告警**：治理者执行写操作时记 WARN 日志 | 静默执行 |

> **告警的理由**：治理者绕过项目角色是一处**权力集中点**。若某租户管理员频繁以治理者身份操作，
> 说明「项目角色配置不合理」或「有人在越权巡视」，两者都值得被看见。
> `02-domain-model.md` §11 的指标里应加一条 `project.governor.write`（按租户聚合）。

### 6.6 归档项目的判定（决策 D83）

| 操作 | 归档前 | 归档后 |
|---|---|---|
| `GET /projects/{id}` | 200 | **200**（可读，`01-module-design.md` D17） |
| `GET /projects/{id}/members` | 200 | **200** |
| `GET /projects/{id}/cycles` / `milestones` / `labels` / `views` | 200 | **200** |
| `GET /projects/{id}/custom-fields` | 200 | **200** |
| `PATCH /projects/{id}` | 200 | 409 `PROJECT_ARCHIVED` |
| `POST /projects/{id}/archive` | 200 | 409 `PROJECT_ARCHIVED` |
| `POST /projects/{id}/unarchive` | 409 `PROJECT_NOT_ARCHIVED` | **200** |
| 所有其它写接口 | 200 | 409 `PROJECT_ARCHIVED` |

**注意：归档后的写操作返回 409 而不是 403。** 理由：调用者**确实有权限**（权限点与角色都通过），
只是**对象状态不允许**。返回 403 会让前端提示「权限不足」，误导用户去找管理员。
这与 M05 的归档语义一致（M05 的归档是只读保护，不是权限收窄）。

---

## 7. 数据范围：`DataScopeSnapshot` → 查询条件

### 7.1 快照的六个取值与 M03 的实际行为

`DataScopeSnapshot(dataScopeType, organizationIds, departmentIds, selfUserId)`，
由 `IamQueryFacade.resolveDataScope(tenantId, userId, organizationId)` 返回 `Optional`。

**M03 的 `DataScopeResolver.resolve` 的真实映射（代码级）**：

| `data_scope_type` | `resolve` 的分支 | 快照内容 | **关键细节** |
|---|---|---|---|
| `ALL` | `case ALL -> DataScope.all()` | `("ALL", [], [], null)` | — |
| `CUSTOM` | `case CUSTOM -> DataScope.self(userId)` | `("SELF", [], [], userId)` | **已于 2026-09-18 修复为 fail-closed**（原折叠为 `ALL` 属权限放大），见 §7.5 |
| `ORGANIZATION` | `resolveOrganizationScope` | `("ORGANIZATION", [企业 id...], [], null)` | 若企业集合为空 → `("ORGANIZATION", [], [], null)`，见 §7.3 |
| `DEPARTMENT` | `resolveDepartmentScope` | `("DEPARTMENT", [], [部门 id...], null)` | 只取 `data_scope_value`，**不展开** |
| `DEPARTMENT_AND_SUB` | `resolveDepartmentAndSubScope` | `("DEPARTMENT_AND_SUB", [], [部门 id...], null)` | **企业级分配已展开子树；租户级分配未展开**，见 §7.5 |
| `SELF` | `DataScope.self(userId)` | `("SELF", [], [], userId)` | `selfUserId` 是 `Long` |
| **无任何生效分配** | `DataScope.self(userId)` | `("SELF", [], [], userId)` | 失败方向指向最小可见范围（源码注释明确） |

**合并规则**：取**最宽**（`min(Comparator.comparingInt(Enum::ordinal))`，靠 `DataScopeType` 的枚举顺序）。
即 `ALL` > `ORGANIZATION` > `DEPARTMENT_AND_SUB` > `DEPARTMENT` > `SELF`。

### 7.2 逐值映射表（**这是 M06 权限部分的核心实现规范**）

`ProjectVisibility` 是 M06 的值对象（`02-domain-model.md` §9.2）：

```java
record ProjectVisibility(
        VisibilityMode mode,              // ALL / ORGANIZATION / DEPARTMENT / SELF / NONE
        List<Long> organizationIds,       // 企业 id 列表（ORGANIZATION 模式）
        List<Long> departmentIds,         // 部门 id 列表（DEPARTMENT 模式）
        List<String> departmentPaths,     // 部门 path 前缀（DEPARTMENT 模式，子树展开用）
        Long selfUserId)
```

| 快照 | `VisibilityMode` | 生成的查询条件（MyBatis-Flex 伪代码） |
|---|---|---|
| `("ALL", ...)` | `ALL` | **无额外条件**（仅 `tenant_id = ?`） |
| `("ORGANIZATION", [10, 11], ...)` | `ORGANIZATION` | `p.organization_id IN (10, 11)` |
| `("ORGANIZATION", [], ...)` | `ALL` | **无额外条件**（见 §7.3 的语义解释） |
| `("DEPARTMENT", [], [5], ...)` | `DEPARTMENT` | `EXISTS (SELECT 1 FROM project_member m WHERE m.tenant_id = p.tenant_id AND m.project_id = p.id AND m.member_status = 'ACTIVE' AND m.department_id IN (5))` |
| `("DEPARTMENT_AND_SUB", [], [5], ...)` | `DEPARTMENT` | `EXISTS (... AND (m.department_id IN (5) OR m.department_path LIKE '/5/%'))` |
| `("DEPARTMENT_AND_SUB", [], [5, 7], ...)` | `DEPARTMENT` | 同上，`OR` 条件按每个根部门展开 |
| `("DEPARTMENT", [], [], ...)` | `NONE` | `1 = 0`（**空部门集合 = 看不见任何项目**） |
| `("SELF", [], [], 42)` | `SELF` | `(p.lead_employee_id = :selfEmployeeId OR p.created_by = :selfUserId OR EXISTS (SELECT 1 FROM project_member m WHERE m.tenant_id = p.tenant_id AND m.project_id = p.id AND m.user_id = 42))` |
| `Optional.empty()` | `NONE` | `1 = 0`（用户不存在 → 失败方向指向最小可见范围） |

**`SELF` 的三个分支（**必须三个都有**）**

| 分支 | 为什么需要 |
|---|---|
| `p.lead_employee_id = :selfEmployeeId` | 「我负责的项目」。`lead_employee_id` 是员工 id，需先经 `OrganizationQueryFacade.findEmployeeByUserId(tenantId, userId)` 解析（`02-domain-model.md` §2.4 的 `userId` 可空问题） |
| `p.created_by = :selfUserId` | 「我创建但还没加成员的项目」。`created_by` 是 Core 的操作人标识（字符串）。**没有这一条，创建者创建完项目后立刻看不见自己的项目**——因为创建时可能还没加成员 |
| `EXISTS (... m.user_id = 42)` | 「我参与的项目」 |
| 若 `selfUserId` 为 `null` | 只保留 `m.user_id` 与 `p.created_by` 分支（`p.created_by` 是字符串，用 `String.valueOf(userId)` 比较）；`lead_employee_id` 分支需 `selfEmployeeId`，解析不到则**跳过**（不能把 `lead_employee_id = NULL` 写进条件——那会让整个 `OR` 失效） |

> **`created_by` 的类型坑（~~需查证~~ 已查证）**：`DataScopeSnapshot.selfUserId` 是 `Long`，
> 而 `p.created_by` 是 `varchar(64)`（Core 的 `CurrentOperatorResolver` 产出）。
> **已查证（2026-09-18）：`CurrentOperatorResolver` 返回的是「用户数字主键的字符串」**
> （`AuthCommandService.java:124` 用 `StpUtil.login(user.getId())`；`CurrentOperatorResolver.java:36-39` 做 `String.valueOf`）。
> 因此 `p.created_by = String.valueOf(userId)` **成立**。见 `10-open-questions.md` Q1。

### 7.3 空集合的语义（**三种空，三种含义，必须区分**）

| 空的形式 | 来源 | 语义 | 本稿处理 |
|---|---|---|---|
| `("ORGANIZATION", [], [], null)` | `DataScopeResolver.resolveOrganizationScope` 的企业集合为空 | 「租户级角色声明了企业范围但没给具体企业，**企业上下文本身即是范围**」（源码注释原文） | **视为本租户全部项目**（`ALL`）。理由见下 |
| `("DEPARTMENT", [], [], null)` | `resolveDepartmentScope` 收集到空 | 「声明了部门范围但一个部门都没配」 | **视为无可见项目**（`NONE`）。理由见下 |
| `Optional.empty()` | `IamQueryFacade.resolveDataScope` 的 `Optional` 为空（用户不存在） | 「调用方主体无效」 | **视为无可见项目**（`NONE`） |

**为什么 `ORGANIZATION` 空集合视为 `ALL`（决策 D8 的权限侧论证）**

| 论点 | 内容 |
|---|---|
| 语义 | `resolveOrganizationScope` 的注释写明：空集合时「企业上下文本身即是范围」。而项目接口上企业上下文**恒为 0**（§2.1）——即「没有范围约束」 |
| 用户意图 | 一个 `TENANT_ADMIN` 被授予 `ORGANIZATION` 数据范围但没填企业，**不是想「看不见任何项目」**，而是「暂时不限定企业」 |
| 反向的后果 | 若视为 `NONE`，这个用户在项目列表里看到**空列表且没有任何提示**——他会以为「系统没有项目」，而实际上有几百个。这是**比越权更难排查**的故障（无错误、无日志） |
| 风险 | 若 M03 的本意是 `NONE`，则本稿存在**权限放大**。**因此这条必须评审确认，且必须在 M03 侧补充注释说明空集合的确切语义** |

**为什么 `DEPARTMENT` 空集合视为 `NONE`**

| 论点 | 内容 |
|---|---|
| 对称性 | 与上一条相反的方向，但理由一致：`DEPARTMENT` 的 `data_scope_value` 是**显式填写的部门 id 列表**。空列表是「明确配了但没有值」——更可能是配置错误 |
| 安全方向 | 部门范围是**收窄**语义（`DEPARTMENT` 比 `ALL` 窄）。收窄时遇到空值应指向**更严** |
| 一致性 | 与 `DataScopeResolver` 的「无任何生效分配 → `SELF`」同一原则：**失败方向必须指向最小可见范围** |

> **两条规则的区别在于「宽 / 窄」**：
> `ORGANIZATION` 在项目接口上无法解释（企业上下文为 0）→ 空集合只能理解为「不约束」；
> `DEPARTMENT` 有明确解释（部门列表为空）→ 空集合理解为「约束到空集」。
> 这条区别**必须写进代码注释**，否则后来的人会「统一处理」成一种。

### 7.4 `department_path` 前缀匹配的两个坑

**坑一：尾斜杠（**会导致跨部门误匹配**）**

```sql
-- 部门 5 的 path 是 '/1/5/'，部门 50 的 path 是 '/1/50/'
-- ❌ 错误写法：不带尾斜杠
m.department_path LIKE '/1/5%'
  → 匹配 '/1/5/'  ✅
  → 匹配 '/1/50/' ✅ ← **误匹配！部门 50 的人被当成部门 5 的子树**
  → 匹配 '/1/500/' ✅ ← 更严重

-- ✅ 正确写法：带尾斜杠
m.department_path LIKE '/1/5/%'
  → 匹配 '/1/5/'（自身，通过 OR 条件覆盖）
  → 匹配 '/1/5/9/' ✅
  → 不匹配 '/1/50/' ✅
```

**实现规范**：`departmentPaths` 里的每个元素**必须以 `/` 结尾**，由
`ProjectVisibilityResolver` 在构造时强制（`departmentPath + "/"`，若已以 `/` 结尾则不重复加）。
**不要**在 SQL 里拼 `LIKE CONCAT(?, '%')`——把「必须带尾斜杠」这条规则留在 Java 里，
可以写单测（`09-test-plan.md` §3.2）。

**坑二：`varchar_pattern_ops`（**不建就用不上索引**）**

```sql
-- 03-database-design.md §6 的索引定义
CREATE INDEX idx_project_member_dept_path
    ON core.project_member (tenant_id, department_path varchar_pattern_ops, project_id);
```

| 项 | 说明 |
|---|---|
| 为什么需要 | PostgreSQL 的 `LIKE 'prefix%'` 只在 **`pattern_ops` 操作符类**下才能用 btree 索引做前缀扫描；默认操作符类（`text_ops`）依赖数据库 locale 的排序规则，`LIKE` 无法直接用索引 |
| 不用会怎样 | **不报错**，只在数据量上来后表现为「项目列表偶尔很慢」（顺序扫描）。`09-test-plan.md` §3.3 用 `EXPLAIN` 断言 `Index Scan` 兜住 |
| 为什么不用 `pg_trgm` GIN | 前缀匹配用 btree 前缀扫描已足够；GIN 的写入成本更高，而 `project_member` 是会被频繁更新的表（部门变更刷新快照） |

### 7.5 三条不可违反的规则

| # | 规则 | 违反的后果 |
|---|---|---|
| 1 | **可见性过滤必须进 SQL**（`ProjectRepository.findByIdVisible` / `listVisible`），**禁止**「先查全量再在 Java 里 `if (!visible)`」 | ① 分页会错（`total` 与实际条目不一致）；② 两次调用之间项目可能被转走；③ 极易漏写 |
| 2 | **`tenant_id` 由仓储方法签名强制**，可见性条件由调用方显式传入（不提供「不带可见性」的重载） | 与 `01-module-design.md` §5 的租户级强制同一原则：**不给「忘记过滤」的机会** |
| 3 | **数据范围快照不缓存**（`01-module-design.md` §8） | 缓存会让「权限变更后旧范围继续生效」。M03 的 `EffectivePermissionResolver` 尚无缓存（`OPEN-DECISIONS.md` O-7），M06 再缓存一层会放大窗口 |

**规则 2 的具体签名约定**

```java
// 读：可见性必传
Optional<Project> findByIdVisible(long tenantId, long projectId, ProjectVisibility visibility);
Page<Project> listVisible(long tenantId, ProjectQuery query, ProjectVisibility visibility);

// 写：先按可见性加载，再改（不存在时 404）
Optional<Project> findByIdVisible(...)   // ← 写操作也复用它，保证 ② 的顺序

// 跨模块（api 包）：**不做可见性过滤**，由调用方（M07/M08）自己保证
Optional<ProjectSnapshot> findById(long tenantId, long projectId);
```

> **跨模块 Facade 不做可见性过滤是有意的**（`04-api-contract.md` §10）：
> M07 的「这个需求属于哪个项目」是**内部调用**，不是用户请求；若 M06 在这里做过滤，
> M07 就必须把「当前用户 + 数据范围」传进来，而 M07 的用户可能根本没有项目权限
> （例如他只是需求的处理人）。**可见性是入口（HTTP 层）的职责，不是 Facade 的职责。**
> 这条边界必须在 M06 的 api 包 Javadoc 里写明，否则 M07 的作者会以为「Facade 已经过滤过了」。

---

## 8. M03 的必做改动（`IamPermissionCatalog`）

### 8.1 现状（代码级事实）

```java
// backend/modules/Nexora_IAM/.../infrastructure/IamPermissionCatalog.java
private static final List<String> TENANT_COMMON_CROSS =
        List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                "system:custom-field:", "system:menu:view", "audit:log:view");   // ← 无 "project:"

private static final List<String> ORG_LEVEL_CROSS = List.of("organization:");     // ← 保持不动

PLATFORM_ADMIN   → List.of("tenant:", "organization:", "iam:", "system:", "audit:")  // ← 无 "project:"
TENANT_OWNER     → TENANT_OWNER_CROSS  = TENANT_COMMON_CROSS + "audit:log:export"
TENANT_ADMIN     → TENANT_COMMON_CROSS
TENANT_MEMBER    → List.of()                                                       // ← 需要改
ORG_OWNER/ADMIN/MEMBER → ORG_LEVEL_CROSS
```

**M05 的 `"audit:"` 修改已经落地**（`TENANT_COMMON_CROSS` 含 `audit:log:view`、
`TENANT_OWNER_CROSS` 含 `audit:log:export`、`PLATFORM_ADMIN` 含 `"audit:"`）。
**M06 的改动模式与 M05 完全相同**——可以直接参照 M05 的提交。

### 8.2 三处改动（**精确到行**）

| # | 位置 | 改动 | 若不改的后果 |
|---|---|---|---|
| 1 | `PLATFORM_ADMIN.crossModulePrefixes`（第 116 行） | 追加 `"project:"` | `IamPermissionCatalogTest.平台管理员持有全部权限点` **直接红**（`containsExactlyInAnyOrderElementsOf(registered)`）。**这是唯一一个会主动报错的改动**，其余两个都是静默的 |
| 2 | `TENANT_COMMON_CROSS`（第 81–83 行） | 追加 `"project:"` | `TENANT_OWNER` / `TENANT_ADMIN` **进不去项目页**，且**不报错**（菜单不显示、接口 403）。M04 与 M05 连续踩过这个坑 |
| 3 | `TENANT_MEMBER.crossModulePrefixes`（第 147 行） | `List.of()` → `List.of("project:view", "project:member:view")` | 普通成员**看不到项目菜单**。若选备选（给 `"project:"`）则见 §4.3 |

**改动后的形态（供实现时比对）**

```java
private static final List<String> TENANT_COMMON_CROSS =
        List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                "system:custom-field:", "system:menu:view", "audit:log:view",
                "project:");                                          // ← 新增

// PLATFORM_ADMIN
List.of("tenant:", "organization:", "iam:", "system:", "audit:", "project:")  // ← 新增

// TENANT_MEMBER
List.of("project:view", "project:member:view")                        // ← 由 List.of() 改为
```

### 8.3 为什么 `ORG_*` 一律不补

见 §4.4。**核心一句**：`UserRole.effectiveIn(tenantId, 0)` 对 `ORGANIZATION` 作用域恒 `false`，
补进去是无效授予，且会让「角色配置界面显示了权限点」与「实际不生效」不一致。

**唯一可考虑的例外**：若评审选择 §2.3 的方案 B 或 C（扩展企业上下文到项目路径），
则必须**同时**给 `ORG_LEVEL_CROSS` 补 `"project:"`。**这两个改动必须一起做**——
只做一半会产生「权限点有了但角色没给」或「角色给了但判定不生效」两种静默故障。
记为决策 D74。

### 8.4 守卫测试会怎么失败（**用于验证改动是否正确**）

`IamPermissionCatalogTest` 有四个测试，M06 交付后：

| 测试 | 期望结果 | 若失败说明什么 |
|---|---|---|
| 每个已注册的权限点至少被一个内置角色持有 | ✅ 通过 | 失败 → `"project:"` 没加进 `PLATFORM_ADMIN` 或 `TENANT_COMMON_CROSS`。**失败信息会列出所有孤儿权限点**，是最好用的排障入口 |
| 平台管理员持有全部权限点 | ✅ 通过 | 失败 → `PLATFORM_ADMIN` 漏了 `"project:"` |
| 租户所有者持有系统配置类权限 | ✅ 通过 | 不涉及项目（断言的是 `system:*`） |
| 企业级角色不持有系统管理权限 | ✅ 通过 | 断言 `noneMatch(code -> code.startsWith("system:"))`，**不检查 `project:`**——即这条测试**不会**拦住「给 `ORG_*` 加了 `project:`」。因此 §4.4 的约束**没有测试保护**，只能靠文档 + 评审 |

> **建议（记为待排期需求）**：把第四个测试扩展为「企业级角色不持有 `system:*` 与 `project:*`」，
> 让 §4.4 的约束变成**可执行的**而不是「文档里的承诺」。
> 但这属于 M03 的改动，M06 只能登记需求。

### 8.5 M03 的文档改动

| 文档 | 改动 | 原因 |
|---|---|---|
| `Nexora_IAM/05-permission-matrix.md` §4 | 矩阵表加 `project:*` 七行（或加一句「项目权限点见 `Nexora_Project/05-permission-matrix.md`，企业级角色一律 ❌」） | 避免两个模块的矩阵表各写一份而漂移。**本稿建议只加引用**——矩阵的唯一可信来源是各业务模块自己的文档，M03 只维护「角色 × 权限点归属」这一层 |
| `Nexora_IAM/05-permission-matrix.md` §5 | 补「**项目接口上企业上下文为 0**，企业级角色不参与 `project:*` 判定；企业级隔离请用『租户级角色 + `ORGANIZATION` 数据范围』」 | 这是本文档 §2 的结论。**不写的话，使用者会反复踩坑且无从排查** |
| `Nexora_IAM/05-permission-matrix.md` §5 | 补充 `resolveDataScope` 空集合语义的**权威说明**（`ORGANIZATION` 空 → 无约束；`DEPARTMENT` 空 → 空集） | §7.3 的两条规则需要 M03 侧确认（记为决策 D8 的延续） |

---

## 9. 高危操作与二次确认

### 9.1 高危动作清单

来源：`01-module-design.md` §10。**权限点风险等级 ≠ 动作风险等级**（§3.4）。

| 动作 | 权限点 | 项目角色 | 二次确认 | `audit` `highRisk` | 为什么高危 |
|---|---|---|---|:---:|---|
| `project.archive` | `project:archive` | `≥ OWNER`（或治理者） | ✅ | ✅ | 影响面是**一个项目**（不是一条数据），且 M07/M08 的数据一并只读 |
| `project.transfer-lead` | `project:update` | `≥ OWNER`（或治理者） | ✅ | ✅ | **转移项目控制权**（新负责人可改成员与设置），与 M03 的「授予 `PLATFORM_ADMIN`」同级 |
| `project.member.remove` | `project:member:manage` | `≥ OWNER`（或治理者） | ✅ | ✅ | **隐性权限变更**：移除会同时收窄他的数据范围，他可能因此看不到项目里的历史内容 |
| `project.member.role-change` | `project:member:manage` | `≥ OWNER`（或治理者） | ❌ | ✅ | 降级 `OWNER → MEMBER` 与移除成员的影响相同。**不要求二次确认是因为降级是可逆的**（移除后重新加入会丢掉 `joined_at` 等历史，降级不会） |
| `project.member.add` | `project:member:manage` | `≥ OWNER` | ❌ | ❌ | 加人是**扩大**范围，风险低；且成员上限 500 是硬护栏 |
| `project.update` | `project:update` | `≥ OWNER` | ❌ | ❌ | 改名字 / 描述 |
| `project.custom-field.update` | `project:custom-field:manage` | `≥ MEMBER` | ❌ | ❌ | 只影响增强属性（`04-api-contract.md` D71） |
| 迭代 / 里程碑 / 标签 / 视图 / 文档链接 | 各自 | `≥ MEMBER` | ❌ | ❌ | 都是项目内协作数据 |

### 9.2 二次确认的实现位置

| 项 | 内容 |
|---|---|
| 机制 | Core 的 `ErrorCode.CONFIRMATION_REQUIRED`（428），由 `CommandSupport` 统一处理（`01-module-design.md` §10） |
| 请求形态 | `{"confirmed": true}` 字段（`04-api-contract.md` §2.5、§3.4） |
| **谁判** | **应用服务层，不是拦截器**——因为「要不要二次确认」可能依赖业务状态（例如：移除成员时若他不是 `OWNER`，风险更低，本稿仍要求确认，因为规则简单比聪明更重要） |
| 为什么不用「前端弹窗 + 前端传 `confirmed`」就够 | 前端弹窗是**体验**，`confirmed` 是**契约**。任何绕过前端的调用（脚本、Postman、其它服务）都必须受同一约束——**二次确认是服务端强制，不是前端礼貌** |
| **治理者是否需要额外确认** | **不需要额外一层**。治理者已通过 `confirmed` 与高危审计留下痕迹；再加一层会让「接管」这个恢复路径变得难用 |

### 9.3 审计

**不在本文档重复**——完整清单见 `01-module-design.md` §10。此处只记与权限相关的三条约束：

| # | 约束 |
|---|---|
| 1 | 审计走 `CommandSupport.audit(...)`，调用点在**持久化之后**（避免「记了审计但事务回滚」） |
| 2 | `detail` **不得包含自定义字段的值**（可能是租户的任意文本），只记「改了哪几个字段」 |
| 3 | `detail` **必须包含** `asRole`（`GOVERNOR` / `OWNER` / `MEMBER` / …），否则看不出调用者凭什么能执行（§6.5） |

---

## 10. 权限拒绝的审计（**M06 不得重复实现**）

### 10.1 埋点唯一

```java
// PermissionCheckerImpl（M03，唯一实现）
@Override
public void require(String permission) {
    if (hasPermission(permission)) {
        return;
    }
    publishDenied(permission);                                    // ← 唯一埋点
    throw new NexoraException(ErrorCode.FORBIDDEN, "缺少权限 " + permission);
}
```

`PermissionDeniedEvent(tenantId, userId, permission)` 由 M05 订阅落库
（M05 的 `06-event-contract.md` 明确：M05 只订阅 `PermissionDeniedEvent`，不订阅业务事件）。

### 10.2 M06 不得做的事

| 禁止 | 原因 |
|---|---|
| 在控制器 / 应用服务里再发一次 `PermissionDeniedEvent` | **同一规则两套实现**（AGENTS.md）。且会造成同一拒绝落两条审计 |
| 在 M06 里发「项目角色不足」的 `PermissionDeniedEvent` | ① 事件载荷是 `permission`（权限点编码），项目角色不是权限点，塞进去会让 M05 的 `permission` 列出现非权限点值；② **项目角色不足是否值得审计尚未决定**（见决策 D80b） |
| 用 `ErrorCode.FORBIDDEN` 之外的自定义错误码表达「缺少权限点」 | M03 的埋点绑在 `require` 上，自定义错误码会绕过埋点。**权限点不足一律用 `ErrorCode.FORBIDDEN`** |

**「项目角色不足」是否审计（决策 D80b）**

| 方案 | 本稿选择 | 理由 |
|---|---|---|
| **不落审计表，只记结构化日志 + 指标** | ✅ | ① 项目角色不足是**高频的正常拒绝**（`VIEWER` 点了一个写按钮就会产生一次），落审计表会淹没真正的安全事件；② 它**不是权限点判定**，塞进 `PermissionDeniedEvent` 会污染语义；③ 真正的越权（无权限点）已经由 M03 落库 |
| 落审计表 | | 与 M03 的拒绝审计同构，便于统一分析。**代价**是噪音 |

**日志与指标的具体要求**

| 项 | 内容 |
|---|---|
| 日志 | `WARN`，字段：`tenantId` / `userId` / `projectId` / `requiredRole` / `actualRole` / `governor` |
| 指标 | `project.role_denied`（按 `requiredRole` 打标），用于观察「是不是大量 `VIEWER` 在尝试写」 |
| 不记录 | 项目名、项目描述（日志里不需要，且项目名可能敏感） |

---

## 11. 前端权限与菜单

### 11.1 菜单的 `permissionCode` 与权限点的对应

M03 的 `VisibleMenuAssembler` 按 `permissionCode` + 角色勾选的菜单集合裁剪菜单树
（`MenuSnapshot.code` 是跨模块稳定标识）。M06 通过 Core 新增的
`MenuCatalogContributor` 贡献菜单（`01-module-design.md` D10）。

| 菜单 `code` | 名称 | `path` | `permissionCode` | `parentCode` |
|---|---|---|---|---|
| `project` | 项目 | `/projects` | `project:view` | —（顶级） |
| `project-list` | 项目列表 | `/projects` | `project:view` | `project` |
| `project-my` | 我的项目 | `/projects/my` | `project:view` | `project` |

**项目内部的二级页面（概览 / 看板 / 迭代 / 里程碑 / 成员 / 设置 / 视图）不贡献菜单**：

| 理由 | 内容 |
|---|---|
| 它们是**项目内的标签页**，不是导航项 | 左侧导航只需要「项目」一个入口；项目内的导航由前端路由与项目详情页自己渲染 |
| 每个项目都要有自己的 URL | 菜单 `path` 是静态的，无法表达 `/projects/{id}/board`。**用菜单表达动态路径会把菜单表变成路由表** |
| 权限已在入口处判定 | 进入 `/projects/{id}` 需要 `project:view`；进入后各标签页的可见性由前端按 `project:member:view` 等权限点决定（§11.2） |

> **与 M04 的差异是有意的**：M04 的每个配置页都是独立菜单（`system-menu`、`system-dictionary`、…），
> 因为它们是**平级的导航目的地**；M06 的项目内页面是**同一实体的不同视图**。

### 11.2 前端按钮级权限的来源

| 来源 | 用途 |
|---|---|
| `GET /api/v1/iam/permissions/mine`（M03 已有） | 权限点集合 → 控制按钮的**显示**（如「创建项目」按钮） |
| `GET /api/v1/iam/menus/visible`（M03 已有） | 菜单树 → 控制导航项 |
| `GET /projects/{id}` 的响应里的 `myRole`（`04-api-contract.md` §2.3） | 项目内角色 → 控制项目内的操作按钮（如「归档」「转移负责人」） |
| `GET /projects/{id}` 的响应里的 `archived` | 归档状态 → 整体置灰（比逐个按钮判断更可靠） |

**`myRole` 必须由后端给出，前端不得自行推断**

| 若前端推断 | 后果 |
|---|---|
| 从成员列表里找自己 | 成员列表需要 `project:member:view`，没有这个权限的人**看不到自己是什么角色** → 按钮全隐藏，包括他该有的 |
| 从「我是创建者」推断 | 创建者是 `created_by`，与 `member_role` 是两回事（治理者、被转移负责人后都会不一致） |

> **前端权限判定只是「隐藏」，不是「保护」**。所有判定必须在服务端重复执行——
> 这是 §12.1 的测试要守住的东西（对每个接口用无权限的账号直接调用，断言 403）。

### 11.3 前端路由守卫

| 路由 | 需要的权限点 | 不足时的行为 |
|---|---|---|
| `/projects` | `project:view` | 重定向到 403 页（**不要**静默跳首页——用户会以为链接坏了） |
| `/projects/my` | `project:view` | 同上 |
| `/projects/:id/*` | `project:view` | 同上；**后端返回 404 时显示「项目不存在或你没有访问权限」**（统一文案，不区分两种情况，与 `PROJECT_NOT_FOUND` 的语义一致） |

**菜单裁剪与路由守卫必须一致**：菜单不显示「项目」时，直接输入 `/projects` 也应被守卫拦住。
**两者的权限点来源必须是同一个**（都来自 `project:view`），否则会出现「菜单能看见但进不去」
（M04 曾出现同类不一致）。

---

## 12. 权限矩阵如何被守住

### 12.1 自动化测试清单

| # | 测试 | 类型 | 断言 |
|---|---|---|---|
| 1 | **注解完整性** | 架构测试 | 遍历 `com.nexora.project.adapter.input.web` 下所有 `@RestController` 的 `@RequestMapping` 方法，断言每个都有 `@RequiresPermission`（白名单显式列出「确实不需要」的，当前为空）。**这是防「漏写注解 = 静默越权」的唯一手段** |
| 2 | **注解与文档一致** | 架构测试 | 用一张**硬编码的期望表**（本文档 §5.2 的 27 行）逐条比对 `方法签名 → 权限点`。表与代码不一致就红。**这张表就是本文档 §5.2 的机器可读版本** |
| 3 | **权限点全部被内置角色持有** | 集成测试（M03 已有） | `IamPermissionCatalogTest` 的四个测试全绿。**M06 交付时必须跑**（`09-test-plan.md` §5.1） |
| 4 | **企业级角色在项目接口上不生效** | 集成测试 | 用 `ORG_ADMIN`（租户级也给了 `project:view` 之外的角色）登录 → `GET /projects` 返回 403 或空列表，**不返回项目**。用于固化 §2.1 的既有约束 |
| 5 | **`TENANT_MEMBER` 只读** | 集成测试 | `TENANT_MEMBER` → `GET /projects` 200；`POST /projects` 403；`GET /projects/{id}/members` 200；`POST /projects/{id}/members` 403 |
| 6 | **数据范围 `SELF` 三分支** | 集成测试 | 分别构造「我负责」「我创建但非成员」「我是成员」三个项目，断言 `SELF` 用户三者都看得见；再构造一个「我不相关的项目」，断言看不见 |
| 7 | **数据范围 `ORGANIZATION`** | 集成测试 | `ORGANIZATION + [10]` 的用户只看得到 `organization_id = 10` 的项目 |
| 8 | **`department_path` 前缀不误匹配** | 集成测试 | 构造部门 5（`/1/5/`）与部门 50（`/1/50/`），`DEPARTMENT_AND_SUB + [5]` 的用户**只看得到部门 5 的项目，看不到部门 50 的**。**这是 §7.4 坑一的回归测试** |
| 9 | **`DEPARTMENT` 空集合 = 空集** | 集成测试 | 数据范围为 `("DEPARTMENT", [], [], null)` 时列表为空，**不是全部** |
| 10 | **`ORGANIZATION` 空集合 = 全部** | 集成测试 | 数据范围为 `("ORGANIZATION", [], [], null)` 时能看到全部项目（§7.3，**与 D8 一起评审**） |
| 11 | **治理者可以接管无 OWNER 的项目** | 集成测试 | 构造「唯一 OWNER 已离职（`INACTIVE`）」的项目 + 一个 `ALL` 数据范围的 `TENANT_ADMIN` → 断言他能加成员 / 归档（§6.5 死锁二） |
| 12 | **治理者不能把 OWNER 减到 0** | 集成测试 | 治理者移除最后一个 `ACTIVE OWNER` → 409 `PROJECT_LAST_OWNER_REMOVAL` |
| 13 | **非治理者不能绕过项目角色** | 集成测试 | `ORGANIZATION` 数据范围 + 全 `project:*` 权限点的自定义角色用户，对非成员项目 `PATCH` → 403 `PROJECT_ROLE_INSUFFICIENT` |
| 14 | **可见性过滤在 SQL 里** | 集成测试 | 断言分页 `total` 与 `items.size()` 一致（若在 Java 里过滤，`total` 会是全量） |
| 15 | **归档项目可读不可写** | 集成测试 | 归档后 `GET` 200，`PATCH` 409 `PROJECT_ARCHIVED`（**不是 403**） |
| 16 | **不可见项目返回 404** | 集成测试 | `GET /projects/{不可见id}` → 404 `PROJECT_NOT_FOUND`（不是 403） |
| 17 | **执行顺序** | 集成测试 | 归档项目 + `VIEWER` 角色用户 `PATCH` → 断言返回 `PROJECT_ARCHIVED`（409）**而非** `PROJECT_ROLE_INSUFFICIENT`（403）。**这是 §6.2 顺序的回归测试** |
| 18 | **`asRole` 进审计** | 集成测试 | 治理者归档项目 → 审计 `detail` 含 `"asRole": "GOVERNOR"` |
| 19 | **拒绝审计不重复** | 集成测试 | 一次 403 只产生**一条** `PermissionDeniedEvent`（防 M06 重复实现） |
| 20 | **M06 不发 `PermissionDeniedEvent`** | 架构测试 | 断言 `com.nexora.project` 包下不引用 `PermissionDeniedEvent` |

### 12.2 手工验证清单（**发布前必做**）

| # | 步骤 | 期望 |
|---|---|---|
| 1 | 用 `TENANT_MEMBER` 登录 | 侧栏能看到「项目」菜单；项目列表可打开；**「创建项目」按钮不可用**，且鼠标悬停或点击有**可读的**权限提示（不是空白 403）。**这是 §4.3 的验收点** |
| 2 | 用 `TENANT_ADMIN` 登录 | 能创建项目；创建后自己是 `OWNER`；能归档、转移负责人（均弹二次确认） |
| 3 | 用 `TENANT_ADMIN` 归档一个**自己不是成员**的项目 | **成功**（治理者规则，§6.5）；日志里有 `WARN` |
| 4 | 给某人配 `ORG_ADMIN` + 尝试给该角色勾 `project:archive` | **确认是否有一个可见的提示**（灰显 / 警告 / 保存后提示无效）。**这是 §4.4 的验收点，也是最可能的缺口** |
| 5 | 给某人配**自定义租户级角色** + `project:view` + 数据范围 `ORGANIZATION + [企业A]` | 项目列表只显示企业 A 的项目；企业 B 的项目**在列表里不出现**（不是显示但打不开） |
| 6 | 同上，数据范围改为 `DEPARTMENT_AND_SUB + [部门X]` | 只显示「成员里有部门 X 及子树员工」的项目；**部门 X0（名字以 X 开头的另一个部门）的项目不显示**（§7.4 坑一） |
| 7 | 把某个项目的唯一 `OWNER` 员工设为离职（M02） | 该成员变 `INACTIVE`；日志有 `WARN` + 指标；**`TENANT_ADMIN` 能接管该项目** |
| 8 | 员工换部门（M02） | 刷新后，新部门的人能看见他参与的项目，旧部门的人**看不见了**（快照已刷新） |
| 9 | 移动部门（M02） | 子树内所有成员的项目可见性**不出现错位**（`department_path` 已按前缀替换） |
| 10 | 停用企业（M02） | 企业名缓存失效；已停用企业**不能新建项目**（409 `PROJECT_ORGANIZATION_DISABLED`），已有项目仍可读 |
| 11 | 停用 `project` 模块（`nexora.modules.project.enabled=false`） | **写接口 503 `MODULE_DISABLED`，读接口正常**（Core 的 `ModuleGuardInterceptor` 语义：写拒绝、读放行） |
| 12 | 用 M06 的每个接口的**最小权限账号**直接调用（绕过前端） | 每个接口的权限点缺失时返回 403 `FORBIDDEN`，**没有一个是 200**（§12.1 #1 的补充） |

---

## 13. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D72 | `resolveDataScope` 返回 `Optional.empty()`（用户不存在）时的处理 | **视为 `NONE`**（列表空、详情 404），失败方向指向最小可见范围 | 视为 `ALL`（与 `DataScopeResolver` 的「无分配 → SELF」原则相反） |
| D73 | `TENANT_MEMBER` 的默认 `project:*` | **只给 `project:view` + `project:member:view`**（默认值方向指向更严，因 O-13 决定默认值发出去就改不回来） | 给全部 `"project:"`（普通成员可创建项目，体验好但不可回退） |
| D74 | 是否为 `ORG_*` 授予 `project:*` | **不授予**（无效授予，且会误导配置者）；若选 §2.3 的方案 B/C 则**必须同时**给 `ORG_LEVEL_CROSS` 补 `"project:"` | 授予（静默无效） |
| D75 | 项目权限点粒度 | **11 个**（读写分离 + 子资源分离），并额外拆出 `project:member:view` | 4 个粗粒度（`view`/`create`/`update`/`manage`）／6 个（仅读写分离，成员名单不独立） |
| D76 | 是否定义 `project:delete` | **不定义**（无对应接口，定义了就是空头权限点） | 定义（与 §13 示例对齐，但与 D3「不做物理删除」矛盾） |
| D77 | 权限点判定与项目角色判定的执行顺序 | **拦截器（403 FORBIDDEN）→ 可见性（404）→ 归档（409）→ 项目角色（403 ROLE_INSUFFICIENT）→ 乐观锁（409）** | 项目角色先在应用服务判（会让归档项目的错误语义随身份变化） |
| D78 | `ALL` 数据范围是否等同项目 `OWNER`（**治理者**） | **是**——唯一能解「看得见改不了」与「唯一负责人离职后项目冻结」两处死锁的规则 | 否（两处死锁无恢复路径）／只用于「无 ACTIVE OWNER 的项目」（规则变复杂，且不能解死锁一） |
| D79 | 治理者身份是否写进审计 | **写**（`detail.asRole = "GOVERNOR"`），并记 `WARN` 日志 + `project.governor.write` 指标 | 不写（审计看不出「他凭什么能做」） |
| D80a | 项目角色不足返回 403 还是 404 | **403 `PROJECT_ROLE_INSUFFICIENT`**（可见性已由数据范围决定，再返回 404 会让人以为项目不存在） | 404（隐藏项目内的成员结构） |
| D80b | 「项目角色不足」是否落审计表 | **不落**，只记结构化 `WARN` 日志 + 指标（高频正常拒绝会淹没真实安全事件；且它不是权限点判定，塞进 `PermissionDeniedEvent` 会污染语义） | 落审计（与 M03 的拒绝审计同构，便于统一分析） |
| D81 | 数据范围过滤的 SQL 形态 | **`EXISTS` 半连接**（成员维度） | `JOIN project_member` + `DISTINCT`（会放大行数、破坏分页与 `total`） |
| D82 | `department_path` 前缀是否带尾斜杠 | **必须带**（`LIKE '/1/5/%'`），由 `ProjectVisibilityResolver` 强制 | 不带（`/1/50/` 会被 `/1/5` 误匹配，属跨部门越权） |
| D83 | 归档项目的权限判定 | 读放行（200）；写由**领域层**返回 409 `PROJECT_ARCHIVED`（**不是 403**） | 归档即隐藏（「项目消失了」比「项目只读」更糟） |
| D84 | 自定义字段写权限是否独立 | **独立** `project:custom-field:manage`（改项目设置与改业务属性是两件事） | 复用 `project:update`（权限点更少但语义混淆） |
| D85 | 视图配置权限是否独立 | **独立** `project:view-config:manage`，且私有视图再加 `ownerId` 约束（404 而非 403） | 复用 `project:update` |
| D86 | 前端菜单 / 按钮的权限判定 | 由 M03 的 `visibleMenus` + `permissions/mine` + 项目详情的 `myRole` 驱动，**仅隐藏不保护**；服务端重复判定 | 前端自维护权限清单（会与后端漂移） |
| D87 | `CUSTOM` 数据范围的处理 | **按 M03 现状等同 `SELF`**（`DataScopeResolver` 已把 `CUSTOM` 折叠为 `DataScope.self`，2026-09-18 起为 fail-closed）；`PROJECT_DATA_SCOPE_UNSUPPORTED` 仍**不可达**（M06 永远看不到 `CUSTOM`） | 自行实现 `CUSTOM`（M03 未提供取值语义，需先改 M03） |
| D88 | 「企业级项目管理员」如何表达 | **租户级自定义角色 + `ORGANIZATION` 数据范围**（§4.5） | 新增企业级项目角色（在项目接口上无效，见 §2.1） |

---

## 14. 需查证事项（**不要当成已知事实使用**）

> **已查证（2026-09-18）**：§14.1 三项与 §14.2 的 F1 结论见 `10-open-questions.md`。
> 摘要：**Q1** = `created_by` 是**数字主键的字符串**（前提**成立**）；
> **Q2** = `EmployeeSnapshot.userId` 与 `DataScopeSnapshot.selfUserId` **是同一标识空间**（都是 IAM 用户主键，仅 Java 类型不同）；
> **Q3** = M03 权限点界面**无法**按作用域过滤（`Permission` 类型不含作用域字段）；
> **F1 的事实描述已过期**（见下，**须改写**）。

### 14.1 三项需查证

| # | 事项 | 为什么重要 | 验证方式 |
|---|---|---|---|
| Q1 | `CurrentOperatorResolver` 在 M06 的接口上返回的是**数字字符串**还是登录名？<br>**已查证：数字主键的字符串 → 前提成立** | §7.2 的 `SELF` 分支用 `p.created_by = String.valueOf(userId)`。若是登录名则**永不匹配**，导致「创建者看不见自己刚建的项目」 | 创建项目后查 `core.project.created_by` 的实际值 |
| Q2 | `EmployeeSnapshot.userId` 是 `String`，`DataScopeSnapshot.selfUserId` 是 `Long`——是否同一标识空间？<br>**已查证：是同一标识空间（IAM 用户主键）** | §7.2 的 `SELF` 分支要把 `selfUserId`（`Long`）与成员表的 `user_id`（`bigint`）比较。若 `EmployeeSnapshot.userId` 其实是登录名，两者不是一回事 | 读 `EmployeeSnapshot` 的实现（`EmployeeSnapshot.userId` 的赋值来源）。**若假设错误，`SELF` 数据范围会静默失效**（已记为 `02-domain-model.md` D21） |
| Q3 | M03 的权限点选择界面是否按作用域过滤（`ORGANIZATION` 作用域是否隐藏 `project:*`）？<br>**已查证：不过滤（界面拿不到作用域信息）** | §4.4 的「无效授予」是**静默**的。若 M03 界面已按作用域过滤，则本稿 §4.4 的担忧大幅降低 | 读 M03 的角色配置前端页面 / `RoleController` 的权限点查询接口 |

### 14.2 两处**已确认**的事实与它们的后果

> ⚠️ **更正（2026-09-18 查证）**：本节的 **F1 事实描述已过期**，结论**失效**。
> 核对当日 M03 已提交 `7091bbe 【fix(Nexora_IAM)】CUSTOM 数据范围由 fail-open 改为 fail-closed`
> （2026-09-18 22:37:01），`DataScopeResolver.java:66-71` 现为 **`case CUSTOM -> DataScope.self(userId)`**（**fail-closed**，注释逐字说明「折叠为 ALL 会让角色拿到全租户数据：越权且静默」）。
> 故：**无「权限放大」风险**（折叠方向为**收窄**）；「需反馈 M03 的缺陷」这一行动项**不成立**；
> 但 F1 的另一半**仍然成立**——`PROJECT_DATA_SCOPE_UNSUPPORTED`（403）**依然不可达**（`CUSTOM` 仍被折叠，M06 永远看不到它）。
> 详见 `10-open-questions.md` §3 **E1**（含时序证据）。**F2 经核对成立，无需修改。**
> 本稿正文**未改动**，改写与否由评审决定。

| # | 事实（代码级） | 后果 | 本稿处理 |
|---|---|---|---|
| F1 | ~~`DataScopeResolver.resolve` 把 `CUSTOM` **折叠成 `ALL`**~~ **已于 2026-09-18 修复**（现为 `case CUSTOM -> DataScope.self(userId)`，fail-closed） | ① `PROJECT_DATA_SCOPE_UNSUPPORTED`（403）**仍不可达**——`CUSTOM` 依然被折叠，M06 永远看不到它；② 原「权限放大」问题**已消除**：`CUSTOM` 现在收窄为「仅本人」，不再放大为全租户 | ① 保留错误码作为防御（若 M03 将来实现 `CUSTOM` 取值语义，M06 无需改动）；② **仍建议 M03 在授予时拒绝 `CUSTOM`**——「能分配却收窄」会让用户困惑「为什么配了却看不到数据」 |
| F2 | `DataScopeSnapshot` 的 Javadoc 写 `departmentIds`「部门及子树时已展开」，但 `DataScopeResolver.resolveDepartmentAndSubScope` 对**租户级分配**返回**未展开**的声明值（源码注释：「由消费方按 path 前缀自行匹配」） | Javadoc 与实现不一致。若 M06 按 Javadoc 假设「已展开」，会漏掉子树（可见性**过窄**，比越权好，但会表现为「我的下级部门参与的项目我看不见」） | **本稿按实现（未展开）处理**：`DEPARTMENT_AND_SUB` 一律用 `department_id IN (...) OR department_path LIKE '...'`（§7.2），**不假设已展开**。同时记为需修正 M03 的 Javadoc |

> **F1 与 F2 都是「文档与实现不一致」**，而两者的后果方向相反：
> F1 是**放大**（危险），F2 是**收窄**（安全但难排查）。
> **M06 的取法是「按实现，不按文档」**——因为运行时行为由实现决定。
> 这一条原则应写进 M06 的代码注释，避免后来的人「按 Javadoc 修正」而引入缺陷。
