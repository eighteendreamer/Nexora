# Nexora_Requirement 权限矩阵

> 依据：实施文档 §13（权限模型与命名）、§15（高危操作）、§44（URL 约定）、§56（数据隔离）、§17（M07 业务范围）
> 上游：`Nexora_IAM/05-permission-matrix.md`（三级数据范围）、`Nexora_IAM/01-module-design.md` §3.3（权限点声明/注册/判定分工）
> 同层：`Nexora_Requirement/01-module-design.md` §4.1/§4.5/§10/§12；`02-domain-model.md` §3.4/§9.1/§9.4；
> `04-api-contract.md` §12；**`Nexora_Project/05-permission-matrix.md`（M06 的同类文档，本模块的结构基准）**
> 状态：设计稿

---

## 1. 与 M03 的分工

### 1.1 三件事，三个归属（**与 M06 完全同构**）

| 职责 | 归属 | M07 的具体动作 |
|---|---|---|
| **声明**需要哪些权限点 | 本模块（M07） | 在控制器方法上写 `@RequiresPermission("requirement:xxx")` |
| **注册**权限点（落 `core.iam_permission` + 校验存在性） | M03 | 启动时扫描 `@RequiresPermission` 自动收集，**M07 不写注册代码** |
| **判定**「有没有这个权限点」 | M03 | `PermissionCheckerImpl.require(...)`，M07 只依赖 Core 的 `PermissionChecker` 端口 |
| **判定**「在这个项目里是什么身份」 | 本模块（M07） | `RequirementAccessPolicy`（`02-domain-model.md` §9.4），**数据来自 M06 的 `ProjectQueryFacade.projectRoleOf`** |
| **判定**「能看见哪些需求」 | **M06（不是 M07）** | M07 **不实现**数据范围解析；它消费 M06 的 `ProjectVisibilityFacade`（`01-module-design.md` §4.1.5） |
| **判定**「需求的八态能不能流转」 | 本模块（M07） | `RequirementStatusPolicy`（`02-domain-model.md` §9.1） |
| **判定**「能不能批自己提的需求」 | 本模块（M07） | `RequirementReviewPolicy`（`02-domain-model.md` §9.4） |
| **拒绝的审计** | M03 | 埋点在 `PermissionCheckerImpl.require`，**M07 不得再写一套**（§10） |
| **角色的业务含义**（谁该有 `requirement:*`） | 本模块（M07） | 本文档 §4；但**改哪张表**是 M03 的事（§8） |

> **这条分工的净效果**：**M07 的权限相关代码只有两类**——
> ① 控制器上的注解；② 把 M06 给的可见项目范围翻译成查询条件（**不解析数据范围**）。
> 其余全部由 M03 与 M06 承担。任何「M07 里出现 `DataScopeSnapshot`」的代码都是设计走偏。

### 1.2 为什么 M07 的数据范围**不由 M07 拼条件**（**与 M06 的关键差异**）

M06 的 `05-permission-matrix.md` §1.2 说：

> 业务模块取到快照后**自行拼查询条件**——「哪些列是部门列」只有业务模块自己知道。

**这句话对 M06 成立，对 M07 不成立。** 理由是：

| 模块 | 「部门列」在哪 | 能不能自己拼 |
|---|---|---|
| M06 | `project_member.department_id`（**M06 自己的表**） | ✅ 能 |
| **M07** | `project_member.department_id`（**M06 的表**） | ❌ **不能**（跨模块读表被 §4.2 禁止） |

**M07 的「可见性」不是「需求的某个列满足条件」，而是「需求所属的项目满足条件」——
而「项目满足什么条件」这件事，只有 M06 知道。**

因此 M07 的分工是：

```text
M06 回答：「你能看见哪些项目」        ← ProjectVisibilityFacade（01-module-design.md §4.1.3）
M07 回答：「这些项目下有哪些需求」     ← 把项目 id 集合拼进 WHERE
```

**这是「机制归 M06、策略归消费方」的第二次应用**（第一次是 M06 对 M07/M08 的项目角色）。

### 1.3 M07 与 M06 的权限文档必须保持一致的四处

| # | 一致的约定 | 在哪两处写 |
|---|---|---|
| 1 | 接口上企业上下文恒为 0 | M06 `05-permission-matrix.md` §2；本文档 §2 |
| 2 | 治理者规则（`ALL` 数据范围 = 隐式 `OWNER`） | M06 的决策 D78；本文档 §6.5 |
| 3 | 五步执行顺序（权限 → 可见性 → 状态 → 角色 → 乐观锁） | M06 §6.2；本文档 §6.2 |
| 4 | 拒绝审计的唯一埋点在 M03 | M06 §10；本文档 §10 |

> **第 1 条要特别注意**：M06 已要求 M03 的文档**一次写清两个模块**
> （M06 `05-permission-matrix.md` §8.5 的第 2 项）。**M07 交付时必须落实这一条**（§8.5），
> 否则会有人以为「`/api/v1/requirements/**` 上的企业上下文是有效的」。

---

## 2. 一个必须先承认的既有约束：需求接口上企业上下文恒为 0

**这一节与 M06 的 `05-permission-matrix.md` §2 逐字同构**——
因为它来自**同一处代码**（`OrganizationContextInterceptor`），只是 URL 前缀不同。

### 2.1 事实（代码级，非推测）

```java
// backend/modules/Nexora_IAM/.../infrastructure/OrganizationContextInterceptor.java
private static final Pattern ORGANIZATION_PATH =
        Pattern.compile("^/api/v1/organizations/(\\d+)(/|$)");
```

`/api/v1/requirements/**` 与 `/api/v1/projects/**` **都不匹配**这个正则。判定链路的完整推演：

```text
请求 PATCH /api/v1/requirements/456
  → OrganizationContextInterceptor 不匹配（路径不是 /organizations/{id}/...）
     → OrganizationContext.get() == 0
        → PermissionCheckerImpl.hasPermission("requirement:update")
           → effectivePermissionResolver.resolve(tenantId, userId, 0)
              → UserRole.effectiveIn(tenantId, 0)
                 → case ORGANIZATION -> organizationId > 0L && scopeId == organizationId
                    → 0 > 0 为 false → **企业级分配一律不生效**
        → （M07 不调 resolveDataScope；它调 M06 的 ProjectVisibilityFacade，
           而 M06 内部同样以 organizationId = 0 解析数据范围）
```

**所以这不是缺陷，是既有实现的必然结果。** M07 无法通过改自己的代码绕开它。

### 2.2 三个直接后果

| 后果 | 说明 | M07 的动作 |
|---|---|---|
| `requirement:*` 只对 **PLATFORM / TENANT** 作用域的角色生效 | 给 `ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER` 授予 `requirement:*` 是**无效授予**——配了也进不去，**而且不报错** | §4.4：`ORG_*` 列全部写 ❌，并在 M03 文档里补说明（§8.5） |
| 数据范围的解析基准是**租户级分配** | 想表达「某企业的人只看本企业需求」，必须给他**租户级角色 + `ORGANIZATION` 数据范围** | §4.5 给出「推荐数据范围配置」表 |
| 企业级隔离**完全靠数据范围**，不靠企业级角色 | M07 **没有企业维度**（`03-database-design.md` §2.2），企业隔离是**项目可见性的下游** | §7 的映射表 |

### 2.3 三条备选路径（与 M06 的 D2 同一决策，**必须一起裁决**）

| 方案 | 做法 | 代价 |
|---|---|---|
| **A（本稿，与 M06 一致）** | 遵循 §44 的 `/api/v1/{module}/...`，需求权限只给租户级/平台级角色；企业级隔离靠数据范围 | 「企业级角色直接管本企业需求」第一阶段不支持 |
| B | 扩展 `OrganizationContextInterceptor` 支持需求路径 | 「需求 → 企业」的映射需要**查库**（正则做不到，且 M07 没有 `organization_id` 列，需要 JOIN 到 M06）；且 M03 要知道「需求」概念，破坏模块边界 |
| C | 把需求 API 挂在 `/api/v1/organizations/{orgId}/requirements/**` 下 | 与 §44/§17 的 URL 约定冲突；「我的所有需求」没有自然的 URL |

> **本稿选 A**，且**与 M06 的选择一致**。这一点很重要：
> 若 M06 选了 A 而 M07 选了 B，就会出现「项目接口上企业角色无效、需求接口上有效」
> 这种**同一批用户在相邻页面行为不一致**的故障，且**极难排查**。
> **两个模块的这条决策必须一起裁决。** 记为决策 D74。

---

## 3. 权限点定义

### 3.1 命名规范

延续 M03 的受控三级扩展 `资源:子资源:动作`（`Nexora_IAM/05-permission-matrix.md` §2）：

| 规则 | 说明 |
|---|---|
| 全小写，冒号分隔，段内用连字符 | `requirement:comment:delete`、`requirement:custom-field:manage` |
| 资源段固定为 `requirement` | 与模块短名一致（`nexora.modules.requirement`），便于 `IamPermissionCatalog` 用前缀匹配 |
| 动作段用**能力动词**而非 HTTP 动词 | `manage` 而非 `post`；`view` 而非 `get`。否则改 HTTP 方法就会改权限点 |
| 长度 ≤ 96 字符 | `core.iam_permission.code` 是 `varchar(96)` |

> **不引入 `requirement:delete`**：本模块不提供物理删除（`04-api-contract.md` §3.6）。

### 3.2 权限点清单（**15 个**）

| 权限点 | 说明 | 风险等级 | 对应动作（`01-module-design.md` §10） |
|---|---|---|---|
| `requirement:view` | 查看需求列表 / 详情 / 树 / 评论 / 附件 / 变更记录 / 模板 | 低 | —（读） |
| `requirement:create` | 创建需求（含从模板创建） | 中 | `requirement.create` / `.create-from-template` |
| `requirement:update` | 修改需求基本信息、开始开发、完成、重开 | 中（**含高危动作**，见 §3.4） | `requirement.update` / `.start` / `.complete` / `.reopen` |
| `requirement:move` | 移动需求（改父，**会批量改后代**） | **高** | `requirement.move` |
| `requirement:submit` | 提交 / 重新提交 | 中 | `requirement.submit` |
| `requirement:review` | 开始评审（接单） | 低 | `requirement.review-start` |
| `requirement:approve` | 批准（**会消耗研发资源**） | **高** | `requirement.approve` / `.approve-as-governor` |
| `requirement:reject` | 驳回 | 中 | `requirement.reject` |
| `requirement:cancel` | 取消（可级联） | **高** | `requirement.cancel` / `.cancel-cascade` |
| `requirement:comment` | 添加评论 | 低 | `requirement.comment.add` |
| `requirement:comment:delete` | 删除评论（**含他人评论**） | 中 | `requirement.comment.delete` |
| `requirement:attachment` | 登记 / 更新附件元数据 | 低 | `requirement.attachment.add` |
| `requirement:attachment:delete` | 删除附件 | 中 | `requirement.attachment.delete` |
| `requirement:custom-field:manage` | 写需求级自定义字段取值 | 中 | `requirement.custom-field.update` |
| `requirement:template:manage` | 需求模板的增删改 | 低 | `requirement.template.save` / `.delete` |

**粒度取舍（决策 D75）**

| 选择 | 本稿：15 个（读写分离 + 子资源分离 + **动作分离**） |
|---|---|
| 理由 1 | **读写分离是必须的**：`TENANT_MEMBER` 要能看需求但不能改（§4.3），合并成一个 `requirement:manage` 就表达不了 |
| 理由 2 | **审批动作必须独立**：`approve` 与 `reject` 是**两个方向相反**的决策。让同一个人既能批又能驳是**合理的**（通常就是同一个评审人），但让「只能驳不能批」可表达，对**分级审批**场景是必要的（例如「技术负责人只能驳回，产品负责人才能批准」） |
| 理由 3 | **`submit` 与 `approve` 必须分离** | 这是**四眼原则的权限侧体现**（`02-domain-model.md` §3.4）。若合并成一个 `requirement:workflow`，那么「谁都能提交、谁都能批」无法区分 |
| 理由 4 | **`move` 独立** | 移动会**批量改后代的 `path`**（`01-module-design.md` §4.2.4），影响面是「一棵子树」而不是「一条数据」。这与「改标题」的风险等级差一个数量级 |
| 理由 5 | **评论删除独立于评论添加** | 「能评论」与「能删别人的评论」是两个能力。合并会让每个能评论的人都能删别人的评论 |
| 备选 | 6 个粗粒度（`view`/`create`/`update`/`manage`/`workflow`/`comment`）——**更省事但表达不了四眼原则的权限侧、也表达不了「能改标签不能移动」** |

### 3.3 刻意不定义的权限点

| 不定义 | 理由 |
|---|---|
| `requirement:delete` | 无物理删除接口（`04-api-contract.md` §3.6）。定义了就是**空头权限点**——管理员配了它，什么也发生不了 |
| `requirement:transfer-owner` | **刻意不单独立点**：它复用 `requirement:update`。理由见 §3.4——**「权限点风险等级」与「动作风险等级」是两个概念** |
| `requirement:statistics:view` | **无统计接口**（`04-api-contract.md` §11）。定义了就是空头权限点 |
| `requirement:export` | §17 未要求导出；导出属数据外带，需独立评估（与 M05 的 `audit:log:export` 同级处理） |
| `requirement:review-start` | `start-review` 复用 `requirement:review`。它是「接单」而不是「决策」，与 `approve` 的风险等级不同，但**不需要独立权限点**（能评审的人当然能接单） |
| `requirement:governor` | **治理者不是一个权限点**，它是数据范围为 `ALL` 的**派生身份**（§6.5）。若做成权限点，就变成「配了这个点就能在全部项目上做 OWNER」——那是**比 `PLATFORM_ADMIN` 更危险的授权**，且与 M06 的机制冲突 |

### 3.4 「权限点风险等级」与「动作风险等级」的区别（**与 M06 同构**）

```text
requirement:update        ← 权限点，风险等级「中」（包含改标题、改描述这类日常操作）
  ├─ PATCH /requirements/{id}                → 动作风险「低」→ 审计 highRisk = false
  ├─ PATCH /requirements/{id}（改负责人）      → 动作风险「高」→ 审计 highRisk = true（requirement.owner-change）
  ├─ POST  /requirements/{id}/start          → 动作风险「低」→ 审计 highRisk = false
  ├─ POST  /requirements/{id}/complete       → 动作风险「低」→ 审计 highRisk = false
  └─ POST  /requirements/{id}/reopen         → 动作风险「高」→ 审计 highRisk = true + 二次确认 ✅
```

**为什么「改负责人」不单独立权限点**：

| 若单独立 `requirement:transfer-owner` | 后果 |
|---|---|
| 权限点数量膨胀 | 每个高危动作一个点，15 个会变成 20+，而高危性已经由审计 + 二次确认表达了 |
| 「谁能改负责人」不可组合 | 实际需求是「项目 OWNER 可以改负责人」——这由**项目角色**管（§6），不是由权限点管 |
| 与 M06 的取舍不一致 | M06 的 `project:transfer-lead` **也不单独立点**（复用 `project:update`），理由相同 |

> **与 M06 的差异**：M06 的「转移负责人」是**独立接口**（因为它是「转移项目控制权」）；
> M07 的「换负责人」**放在 `PATCH` 里**（`04-api-contract.md` §3.4 的 D64）。
> **但两者在权限点上都不独立**——这是刻意的：**接口的拆分取决于「是否需要独立的请求体/权限点」，
> 而权限点的拆分取决于「风险等级是否真的不同」。**

---

## 4. 角色 × 权限点矩阵

### 4.1 三级作用域回顾

```text
平台级  ── PLATFORM_ADMIN                          → 需求接口上**生效**（effectiveIn 恒 true）
租户级  ── TENANT_OWNER / TENANT_ADMIN / TENANT_MEMBER → 需求接口上**生效**
企业级  ── ORG_OWNER / ORG_ADMIN / ORG_MEMBER       → 需求接口上**不生效**（§2）
```

### 4.2 矩阵

| 权限点 | PLATFORM_ADMIN | TENANT_OWNER | TENANT_ADMIN | TENANT_MEMBER | ORG_OWNER | ORG_ADMIN | ORG_MEMBER |
|---|:---:|:---:|:---:|:---:|:---:|:---:|:---:|
| `requirement:view` | ✅ | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ |
| `requirement:create` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:update` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:move` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:submit` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:review` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:approve` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:reject` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:cancel` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:comment` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:comment:delete` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:attachment` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:attachment:delete` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:custom-field:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `requirement:template:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| **持有方式** | 前缀 `"requirement:"` | 前缀 `"requirement:"` | 前缀 `"requirement:"` | **完整编码 ×1**（仅 `view`） | — | — | — |

> **`PLATFORM_ADMIN` 必须持有全部**：`IamPermissionCatalogTest.平台管理员持有全部权限点` 会断言
> 「PLATFORM_ADMIN 的解析结果 == 全部已注册权限点」，漏一个就红。

### 4.3 设计取舍

**① `TENANT_MEMBER` 只给一个只读点（决策 D76）**

| 项 | 内容 |
|---|---|
| 本稿选择 | `TENANT_MEMBER` 的 `crossModulePrefixes` 由 `List.of("project:view", "project:member:view")` 改为**追加** `"requirement:view"` |
| 备选 | 给全部 `"requirement:"`（每个租户成员都能提需求） |
| 理由 | **默认值的方向必须指向更严**。`OPEN-DECISIONS.md` O-13 已确认「内置角色默认权限点不随升级刷新」——即**默认值一旦发出去就改不回来了**。放宽是租户可以自己做的（建自定义角色）；收紧会让已用起来的租户**突然失去能力** |
| 代价 | 新租户装好后，普通成员**提不了需求**，必须由 `TENANT_OWNER` / `TENANT_ADMIN` 提，或由管理员建自定义角色。**这是有意的摩擦** |
| **与 M06 的差异（必须说清）** | M06 给 `TENANT_MEMBER` 的是 `project:view` + `project:member:view`；M07 只给 `requirement:view`（**不给 `requirement:comment`**）。理由：M06 的 `member:view` 是「看成员名单」，与「看项目内容」是同一层级的只读能力；而**评论是写操作**，即使它「很轻」 |

**② 一个必须评审的问题：「需求是内部发布，普通成员不该能提吗？」**

```text
§17 的原文：「这是『企业内部需求发布』模块。」
  → 「内部需求发布」的语义暗示：**租户内的成员应该能提需求**
  → 若 TENANT_MEMBER 没有 requirement:create，那「内部发布」就变成了
     「管理员发布」，与 §17 的定位不符
```

| 方案 | 内容 | 代价 |
|---|---|---|
| **A（本稿）** | `TENANT_MEMBER` 只给 `requirement:view`；提需求需要管理员建自定义角色或给成员加角色 | 与 §17 的「内部发布」定位**不完全吻合**，但**可回退**（管理员可以随时加权限） |
| B | `TENANT_MEMBER` 给 `requirement:view` + `requirement:create` + `requirement:submit` + `requirement:comment` | 更贴合「内部发布」，但**不可回退**（O-13：默认值发出去就改不回来） |

> **本稿选 A，但把它标为「需评审的实质性取舍」**。
> 理由：O-13 的约束是**单向**的——「给多了」改不回来，「给少了」可以随时补。
> 在**不确定**的情况下，选可回退的一侧。
> **若评审确认「内部发布 = 人人可提」是产品定位**，则选 B，但**必须在 M07 交付前**决定
> （因为默认值一旦随版本发出去，已存在的租户就再也拿不到了）。记为决策 D77。

**③ `TENANT_OWNER` 与 `TENANT_ADMIN` 在需求上完全一致**

M03 的两者差异只有 `audit:log:export`（数据外带能力）。需求没有导出接口（§3.3），
因此**不引入差异**。**不为了「看起来有区分度」而造一个没有场景的差异。**

**④ 企业级角色的需求权限一律由自定义角色表达**

`ORG_*` 三个内置角色一个 `requirement:*` 都不给（原因见 §4.4）。
需要「企业管理员管本企业需求」时，用 M03 的**自定义角色**（§4.5）。

### 4.4 `ORG_*` 列为什么是 ❌（**不是「不给」，是「给了也不生效」**）

**这一节与 M06 的 §4.4 逐字同构**——同一处代码，同一处后果。

| 说法 | 正确表述 |
|---|---|
| ❌ 「本稿决定不给企业级角色需求权限」 | ✅ 「**企业级角色在需求接口上不参与判定**（§2.1），授予是无效授予」 |
| 为什么无效 | `UserRole.effectiveIn(tenantId, 0)` 对 `scopeType == ORGANIZATION` 恒返回 `false` |
| 最坏的情况 | **静默失败**：管理员在角色配置界面勾上 `requirement:approve`，保存成功、界面显示已勾选，但那个 `ORG_ADMIN` 用户永远是 403。**没有任何日志、没有任何提示** |

**因此 M07 的必做动作不是「不授予」，而是「让无效授予不可发生」**：

| 动作 | 归属 | 说明 |
|---|---|---|
| `IamPermissionCatalog` 的 `ORG_LEVEL_CROSS` 保持 `List.of("organization:")`，**不加 `"requirement:"`** | M03（§8.2） | 保证**内置**企业级角色不持有需求权限点 |
| **自定义角色配置界面需要提示**：当作用域为 `ORGANIZATION` 时，`requirement:*` 应灰显或带警告 | M03（**已查证：界面当前无法按作用域过滤**，M06 `10-open-questions.md` Q3） | 本稿只能记录需求，不能要求 M03 立刻改 |
| M03 文档补一条说明 | M03（§8.5） | 至少让「文档里写了」——排障时能找到 |

> **这条「静默失败」是本文档识别出的最危险的一处**（与 M06 的结论相同）。
> M07 能做的是**把需求登记给 M03**，并在 §12.2 的手工验证里加一条
> 「确认无效授予至少有一个可见提示」。

### 4.5 推荐数据范围配置（**这才是「企业级隔离」的正确做法**）

`data_scope_type` **没有默认值**——授予角色时必须显式选择
（`core.iam_user_role.data_scope_type NOT NULL`）。

**所以「某个角色能看到哪些需求」不取决于角色，取决于授予时选的数据范围。**
而这个数据范围**最终作用于项目**（因为需求的可见性 = 项目的可见性，`01-module-design.md` §4.1）。

| 想表达的业务含义 | 角色配置 | 数据范围 | M07 的实际效果 |
|---|---|---|---|
| 租户管理员看全部需求 | `TENANT_ADMIN` | `ALL` | 全部需求（并成为**治理者**，§6.5）；走 `unrestricted` 分支，**永不降级** |
| 普通员工只看自己相关的需求 | `TENANT_MEMBER` | `SELF` | 只看「我是项目成员」「我是需求负责人」「我是需求创建者」的需求 |
| **某企业的人只看本企业项目下的需求** | **自定义角色**（租户级作用域）+ `requirement:*` | `ORGANIZATION` + `data_scope_value = "[10]"` | 只看 `organization_id ∈ {10}` 的**项目下**的需求 |
| **某部门及下级只看本部门参与的项目下的需求** | **自定义角色**（租户级作用域） | `DEPARTMENT_AND_SUB` + `data_scope_value = "[5]"` | 只看「成员里有 5 号部门及子树员工」的**项目下**的需求 |
| 只看本部门参与的项目下的需求 | 同上 | `DEPARTMENT` + `data_scope_value = "[5]"` | 只看「成员里恰有 5 号部门员工」的**项目下**的需求 |
| **只看自己提的 / 负责的需求** | 同上 | `SELF` + 自定义角色 | 只看 `created_by = 自己` 或 `owner_employee_id = 自己` 的需求 |

**这张表要放进 M03 的角色配置界面文档或运维手册**——否则租户管理员会去给 `ORG_ADMIN` 配 `requirement:*`，
然后来报 Bug。

**「企业级隔离」在 M07 侧的实际形态（**必须理解**）**：

```text
数据范围 ORGANIZATION + [10]
  → M06 的 ProjectVisibilityFacade 返回「organization_id = 10 的项目 id 集合」
  → M07 把项目 id 拼进 WHERE project_id IN (...)
  → 需求列表被限制在这些项目下

M07 自己**完全不知道「企业」这个概念**（它的表里没有 organization_id，03-database-design.md §2.2）
```

**数据范围与权限点、项目角色、需求状态的独立性（**四个正交维度，AND 关系**）**：

> 注意与 §6 的「五层判定」区分：**§6 讲的是「一次请求按什么顺序被拒绝」**（顺序不可调换），
> 这里讲的是「**哪几个维度的组合决定了最终结果**」（维度之间相互独立）。
> 两个视角不冲突：顺序保证**错误码正确**，正交保证**判定不遗漏**。

```text
权限点（requirement:view）  = 「你能不能调用『查看需求』这个功能」
数据范围（ALL/ORG/DEPT）     = 「调用之后，你能看见哪些**项目**」（→ 进而决定哪些需求）
项目角色（OWNER/MEMBER）     = 「在这个具体项目里，你能做什么」
需求状态（DRAFT/.../DONE）   = 「这条需求现在允许做什么」

四者是 AND 关系，缺一不可：
  ❌ 有 requirement:view 但数据范围是 SELF 且不在任何项目里、也不是任何需求的负责人 → 空列表（**不是 403**）
  ❌ 有 requirement:view 且数据范围 ALL，但需求是 CANCELLED → 能看，不能改（409）
  ❌ 有 requirement:update 且数据范围 ALL，但项目角色是 VIEWER 且不是治理者 → 403 REQUIREMENT_PROJECT_ROLE_INSUFFICIENT
  ❌ 有 requirement:approve 且项目角色 OWNER，但创建者就是自己 → 403 REQUIREMENT_SELF_REVIEW_FORBIDDEN（**四眼原则**）
```

> **第四行是 M07 独有的第五层**：M06 没有「内控规则」这一层。
> 它是**权限之外**的约束——即使所有权限都满足，四眼原则仍然会拒绝。

---

## 5. 落地为 `@RequiresPermission`

### 5.1 注解机制（**M07 必须遵守的三条实现细节**，与 M06 同构）

| 细节 | 行为 | M07 的写法要求 |
|---|---|---|
| 解析顺序 | **方法级注解优先于类级注解** | 一个控制器内权限不一致时，**必须写在方法上** |
| 多权限默认关系 | `logical = Logical.AND`（逐个 `require`） | 需要「任一即可」时显式写 `logical = Logical.OR` |
| **无注解** | 直接放行（`annotation == null \|\| value().length == 0`） | **漏写注解 = 无保护**。这是本模块最可能出的安全缺陷，§12.1 用测试兜住 |
| 运行位置 | 在 `AuthenticationInterceptor` 之后 | 到这里一定是已登录主体，**M07 不需要判「登录了吗」** |

> **`@RequiresPermission` 只做「有没有这个权限点」，不做数据范围判定、不做项目角色判定、
> 不做状态判定、不做四眼原则判定。**
> 拦截器拿不到 `{id}` 对应的需求，因此**后四者必须在应用服务层**（§6.2）。

### 5.2 全量对照表（接口 → 权限点 → 注解）

| # | 接口 | 权限点 | 类 / 方法 | 注解写法 |
|---|---|---|---|---|
| 1 | `GET /api/v1/requirements` | `requirement:view` | 方法 | `@RequiresPermission("requirement:view")` |
| 2 | `POST /api/v1/requirements` | `requirement:create` | 方法 | `@RequiresPermission("requirement:create")` |
| 3 | `GET /api/v1/requirements/{id}` | `requirement:view` | 方法 | 同 1 |
| 4 | `PATCH /api/v1/requirements/{id}` | `requirement:update` | 方法 | `@RequiresPermission("requirement:update")` |
| 5 | `POST /api/v1/requirements/{id}/move` | `requirement:move` | 方法 | `@RequiresPermission("requirement:move")` |
| 6 | `POST /api/v1/requirements/{id}/submit` | `requirement:submit` | 方法 | `@RequiresPermission("requirement:submit")` |
| 7 | `POST /api/v1/requirements/{id}/resubmit` | `requirement:submit` | 方法 | 同 6 |
| 8 | `POST /api/v1/requirements/{id}/start-review` | `requirement:review` | 方法 | `@RequiresPermission("requirement:review")` |
| 9 | `POST /api/v1/requirements/{id}/approve` | `requirement:approve` | 方法 | `@RequiresPermission("requirement:approve")` |
| 10 | `POST /api/v1/requirements/{id}/reject` | `requirement:reject` | 方法 | `@RequiresPermission("requirement:reject")` |
| 11 | `POST /api/v1/requirements/{id}/start` | `requirement:update` | 方法 | 同 4 |
| 12 | `POST /api/v1/requirements/{id}/complete` | `requirement:update` | 方法 | 同 4 |
| 13 | `POST /api/v1/requirements/{id}/reopen` | `requirement:update` | 方法 | 同 4 |
| 14 | `POST /api/v1/requirements/{id}/cancel` | `requirement:cancel` | 方法 | `@RequiresPermission("requirement:cancel")` |
| 15 | `GET /api/v1/projects/{pid}/requirements` | `requirement:view` | 方法 | 同 1 |
| 16 | `GET /api/v1/projects/{pid}/requirements/tree` | `requirement:view` | 方法 | 同 1 |
| 17 | `GET /api/v1/requirements/{id}/comments` | `requirement:view` | 方法 | 同 1 |
| 18 | `POST /api/v1/requirements/{id}/comments` | `requirement:comment` | 方法 | `@RequiresPermission("requirement:comment")` |
| 19 | `DELETE /api/v1/requirements/{id}/comments/{cid}` | `requirement:comment:delete` | 方法 | `@RequiresPermission("requirement:comment:delete")` |
| 20 | `GET /api/v1/requirements/{id}/attachments` | `requirement:view` | 方法 | 同 1 |
| 21 | `POST /api/v1/requirements/{id}/attachments` | `requirement:attachment` | 方法 | `@RequiresPermission("requirement:attachment")` |
| 22 | `PATCH /api/v1/requirements/{id}/attachments/{aid}` | `requirement:attachment` | 方法 | 同 21 |
| 23 | `DELETE /api/v1/requirements/{id}/attachments/{aid}` | `requirement:attachment:delete` | 方法 | `@RequiresPermission("requirement:attachment:delete")` |
| 24 | `GET /api/v1/requirements/{id}/custom-fields` | `requirement:view` | 方法 | 同 1 |
| 25 | `PUT /api/v1/requirements/{id}/custom-fields` | `requirement:custom-field:manage` | 方法 | `@RequiresPermission("requirement:custom-field:manage")` |
| 26 | `GET /api/v1/requirements/{id}/change-logs` | `requirement:view` | 方法 | 同 1 |
| 27 | `GET /api/v1/requirement-templates` | `requirement:view` | 方法 | 同 1 |
| 28 | `GET /api/v1/requirement-templates/{id}` | `requirement:view` | 方法 | 同 1 |
| 29 | `POST /api/v1/requirement-templates` | `requirement:template:manage` | 方法 | `@RequiresPermission("requirement:template:manage")` |
| 30 | `PATCH /api/v1/requirement-templates/{id}` | `requirement:template:manage` | 方法 | 同 29 |
| 31 | `DELETE /api/v1/requirement-templates/{id}` | `requirement:template:manage` | 方法 | 同 29 |

> **与 `04-api-contract.md` §12 完全一致**，本文档是它的**可执行版本**（多了注解写法一列）。
> 两份表若出现分歧，**以本文档为准**（因为这里是实现约束，04 是契约描述）。

### 5.3 类级 vs 方法级的写法约定

**结论：M07 一律写在方法上，不使用类级注解。**

| 控制器 | 权限是否一致 | 写法 |
|---|---|---|
| `RequirementController` | 读 `view`，写 `create` / `update` / `move` | **方法级**（不一致） |
| `RequirementWorkflowController` | 9 个动作有 **6 种不同权限点** | **方法级**（严重不一致） |
| `RequirementCommentController` | 读 `view`，写 `comment` / `comment:delete` | **方法级** |
| `RequirementAttachmentController` | 读 `view`，写 `attachment` / `attachment:delete` | **方法级** |
| `RequirementCustomFieldController` | 读 `view`，写 `custom-field:manage` | **方法级** |
| `RequirementChangeLogController` | 只有读 | **可以类级**（该类所有方法权限一致） |
| `RequirementTemplateController` | 读 `view`，写 `template:manage` | **方法级** |

> **只有 `RequirementChangeLogController` 可以安全使用类级注解**（它只有读接口）。
> 其余**全部方法级**。这是一个明确的实现约定，写进 `01-module-design.md` §7.2 的目录结构说明里。

### 5.4 四个容易写错的地方

| 易错点 | 后果 | 正确做法 |
|---|---|---|
| **漏写注解** | 接口无保护，任何登录用户可访问（**静默越权**） | §12.1 的架构测试：遍历 M07 所有 `@RestController` 方法，断言每个都有 `@RequiresPermission`（白名单显式列出「确实不需要」的方法，**当前为空**） |
| **用 `Logical.OR` 表达降级** | 审计里记 `"a \| b"`，排障分不清走了哪条；且 OR 的语义是「任一即可」，会让权限**放宽** | 降级走 `degradations` 响应字段（`04-api-contract.md` §1.7），**不用权限点表达** |
| **在控制器里写 `if (!permissionChecker.hasPermission(...))`** | 绕过了 `require` 的审计埋点（§10），拒绝事件不落库 | 只用注解；需要「拿到权限点编码做提示」时用 `hasPermission` **做只读判断**（不抛异常），拒绝仍由注解负责 |
| **把 `requirement:view` 写成类级注解 + 写方法覆盖** | 依赖「方法级优先」这一实现细节。一旦 M03 的拦截器实现变更，**写接口会静默降级为只读权限** | 全部方法级（§5.3） |

---

## 6. 五层判定：权限点 → 可见性 → 状态 → 项目角色 → 内控（**写操作展开为 7 步**）

### 6.1 五层各管什么

| 层级 | 问题 | 数据来源 | 实现位置 | 失败形状 |
|---|---|---|---|---|
| **① 能力** | 「你能不能用『修改需求』这个功能」 | M03 有效权限集合 | `@RequiresPermission` 拦截器 | 403 `FORBIDDEN` |
| **② 可见性** | 「这条需求你能看见吗」 | **M06 的 `ProjectVisibilityFacade`** | `RequirementAccessGuard` | 404 `REQUIREMENT_NOT_FOUND` |
| **③ 状态** | 「这条需求现在允许这个动作吗」 | `requirement.status` | `RequirementStatusPolicy` | 409 `REQUIREMENT_STATUS_TRANSITION_INVALID` |
| **④ 身份** | 「在这个项目里你是谁」 | M06 的 `projectRoleOf` + 治理者 | `RequirementAccessPolicy` | 403 `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT` |
| **⑤ 内控** | 「你能批自己提的需求吗」（**M07 独有**） | `requirement.created_by_employee_id` | `RequirementReviewPolicy` | 403 `REQUIREMENT_SELF_REVIEW_FORBIDDEN` |

**为什么不能合并任何两层**：

| 若合并 | 后果 |
|---|---|
| ② 与 ④ 合并 | 「可见」与「是成员」在 M07 **确实高度相关**（可见性通常来自项目成员关系），但**不完全等价**：`ALL` 数据范围的治理者可见但**不是成员**；`DEPARTMENT` 范围的用户可能因为同事是成员而**可见但自己不是成员**。合并后治理者规则无处安放 |
| ③ 与 ④ 合并 | 状态是**对象属性**，身份是**调用者属性**。合并后无法表达「同一个人在 `DRAFT` 的需求上能做 X、在 `DONE` 的需求上不能做 X」 |
| ⑤ 与 ① 合并 | 内控规则**不产生权限点**（§3.3）。若做成权限点，就变成「配了这个点就能自批」——那是**把内控变成可配置项**，而内控不应该由配置决定 |
| ⑤ 与 ④ 合并 | 治理者在 ④ 上等同 `OWNER`（§6.5），但 ⑤ **不豁免治理者**（§6.6）。合并后治理者会自动豁免四眼原则 |

### 6.2 执行顺序（**写操作的五步，顺序不可调换**）

```text
① 拦截器：@RequiresPermission("requirement:update")
     无权限 → 403 FORBIDDEN（M03 记审计）                                【能力】
② 应用服务：RequirementAccessGuard.requireVisible(requirementId)
     查不到 / 不在可见范围 → 404 REQUIREMENT_NOT_FOUND                   【可见性】
③ 应用服务：ProjectQueryFacade.isProjectWritable(projectId)
     项目已归档 → 409 REQUIREMENT_PROJECT_ARCHIVED                       【项目状态】
④ 领域服务：RequirementStatusPolicy.requireTransition(from, to)
     非法流转 → 409 REQUIREMENT_STATUS_TRANSITION_INVALID                【需求状态】
⑤ 领域服务：RequirementAccessPolicy.requireAtLeast(actor, MEMBER)
     不足 → 403 REQUIREMENT_PROJECT_ROLE_INSUFFICIENT                     【身份】
⑥ 领域服务：RequirementReviewPolicy.requireCanReview(requirement, actor)   ← 仅 approve / reject
     创建者自批 → 403 REQUIREMENT_SELF_REVIEW_FORBIDDEN                   【内控】
⑦ 持久化：带 version 条件更新
     影响行数 0 → 409 REQUIREMENT_CONCURRENT_MODIFICATION                 【并发】
```

**顺序不可调换，四个理由**：

| 顺序 | 理由 |
|---|---|
| ① 必须在最前 | 拦截器在控制器之前，物理上就是最先执行；且「有没有这个功能」是最粗的筛子，先拒绝最省资源 |
| ② 必须在 ③④⑤⑥ 之前 | **不先确认可见性就返回 403 会泄露存在性**（与 M06 的 D58 同构）。若顺序反了，「不存在」与「存在但没权限」会返回不同的码，攻击者可枚举 |
| ③ 在 ④⑤ 之前 | 归档项目的写操作应统一返回 `REQUIREMENT_PROJECT_ARCHIVED`（**与调用者身份无关**）。若先判角色，一个 `VIEWER` 在归档项目上会收到「角色不足」而不是「项目已归档」——**同一个人在不同项目上收到不同的错误语义** |
| ④ 在 ⑤⑥ 之前 | **M05 的教训**（`01-module-design.md` §4.3.6）：**先校验状态再产生副作用**。若 ④ 在 ⑤ 之后，一个非法状态的请求会先做角色校验——**错误码变成「角色不足」而不是「状态非法」**，用户看到的提示是错的 |
| ⑥ 在 ⑤ 之后 | 内控是**最后一层**（最细的筛子）。若 ⑥ 在 ⑤ 之前，一个非成员会收到「不能自批」而不是「角色不足」——**错误语义反了**（他根本不是成员，谈不上自批） |

> **② 的实现细节**：`RequirementRepository.findByIdVisible(tenantId, id, visibility)`。
> **禁止**先 `findById` 再在 Java 里 `if (!visible) throw`——那会在两次调用之间产生
> 「需求被移到别的项目」的窗口，且容易漏写。**过滤条件必须进 SQL**（§7.4 规则 1）。

#### 6.2.1 ⑤ 的前置依赖失败时：**503，不是 403**（2026-10-28 补）

`requireAtLeast(actor, MEMBER)` 的 `actor` 要先由「当前用户 → 员工标识」（M02）
再问 M06「该员工在项目里的角色」得出。M02 **运行期故障**时这一步拿不到答案：

| 实现 | 结果 | 为什么错 |
|---|---|---|
| ❌ 用读路径的 `findEmployeeByUserIdQuietly` | 降级为空 → 角色 `NONE` → **403** | 把「依赖挂了」说成「你没权限」，用户会去找管理员加角色，而管理员改什么都不会生效 |
| ✅ 用写路径的 `requireEmployeeByUserId` | `REQUIREMENT_ORGANIZATION_UNAVAILABLE` → **503** | 与 `04-api-contract.md` §1.7.2 一致；用户知道「等一会儿再试」 |

**位置要求**：这个 503 必须发生在 ② ③ **之后**——先 404（不可见）再 409（已归档）
再 503（依赖不可用），否则一次依赖故障会盖掉「这条需求根本不存在」，
重新打开**存在性泄露**的口子（§6.2 的理由 2）。

**三个不需要 M02 的分支照旧通过**（它们本来就不该被这条依赖拖累）：

| 分支 | 角色来源 | M02 故障时 |
|---|---|---|
| 治理者（数据范围 `ALL`） | 不需要角色 | 放行 |
| 无项目草稿 | `created_by` 与当前账号比对 | 放行 |
| 员工**无档案**（门面返回空 `Optional`） | 有效答案 | 403（确实不是成员） |

**实现收口**：写路径只准用 `RequirementAccessGuard#requireActorOf` /
`#requireActorOfProject`；`#actorOf` / `#actorOfProject` 是读路径（审计、展示）用的，
**不得用于授权**。回归测试：`RequirementAccessGuardDependencyFailureTest`（4 条）。

### 6.3 为什么不在拦截器里判项目角色与需求状态

| 若放进拦截器 | 问题 |
|---|---|
| 拦截器只有 `HttpServletRequest` | 要解析 `@PathVariable` 的 `{id}`（`HandlerMethod` 的 `PathVariableMethodArgumentResolver` 可用但脆弱），且 `PUT /requirements/{id}/custom-fields` 与 `POST /requirements/{id}/move` 的 `{id}` 语义不同（一个是需求 id，一个是需求 id） |
| 拦截器属于 M03 的运行链路 | 项目角色与需求状态是 **M06 / M07 的概念**。放进 M03 的拦截器 = M03 要知道项目表与需求表（**破坏模块边界**） |
| 拦截器不参与事务 | 判角色要读 `project_member`（M06 的表，通过 Facade），判状态要读 `requirement`。放在事务外会有「判完就被改」的竞态 |
| **性能** | 每个请求都查一次需求状态 + 项目角色，即使这个请求最终因为别的原因被拒绝 |

### 6.4 读操作为什么不要项目角色

与 M06 同一论证（M06 `05-permission-matrix.md` §6.4）：

| 论点 | 内容 |
|---|---|
| 「看得见」与「读得了」是同一件事 | 可见性已经由 M06 的数据范围决定（§7）。再要求 `≥ VIEWER` 会产生「列表里看得见，点进去 403」——自相矛盾 |
| 数据范围的粒度更细 | 数据范围能表达「本部门参与的项目下的需求」（`DEPARTMENT_AND_SUB`），而「必须是成员」表达不了「我的部门在项目里有人」这种间接可见性 |
| **M07 更明显的理由** | M07 的项目角色是**从 M06 查来的**（多一次跨模块调用）。读接口加角色判定会让**每次读**都多一次 M06 调用 |

**唯一的例外**：`DELETE /requirements/{id}/comments/{cid}` 要求「评论作者本人 或 ≥ `OWNER`」。
这不是「读需要角色」，而是「**私有资源**的写需要归属匹配」（与 M06 的私有视图同构）。

### 6.5 治理者（Governor）：`ALL` 数据范围 = 隐式 `OWNER`（**继承 M06 的 D78**）

**这是本稿引入的唯一一条「角色判定例外」，必须有，否则会有死锁。**

**死锁（M07 版本）**：

```text
租户管理员（TENANT_ADMIN，数据范围 ALL，权限 requirement:* 全有）
  想批准一条别人提的需求 R-456（他不是该项目的成员）
    ① requirement:approve ✅（有权限点）
    ② 可见性：unrestricted = true → 看得见 ✅
    ③ 项目未归档 ✅
    ④ 状态 SUBMITTED，可批准 ✅
    ⑤ RequirementAccessPolicy.requireAtLeast(actor, MEMBER)
       → 他不是项目成员（actualRole = NONE）→ ❌ 403
       → 想加自己为成员？那是 M06 的操作，且同样要求 ≥ OWNER → ❌ 403
          → **无路可走**
```

**规则（唯一一处实现，在 `RequirementAccessPolicy`）**：

```text
调用方的数据范围为 ALL
  → 视为在**所有**项目上拥有 OWNER
  → 称为「需求治理者」（governor）
```

| 项 | 内容 |
|---|---|
| 判定输入 | `RequirementAccessContext(ProjectRole actualRole, boolean governor)` |
| 判定方法 | `requireAtLeast(actor, required)`——内部 `actor.governor() \|\| actor.projectRole().atLeast(required)` |
| `governor` 的来源 | `ProjectVisibilityFacade.visibleProjects(...).unrestricted()`（**M06 的判定**，M07 不自己算） |
| 为什么用 `ALL` 而不是「某个权限点」 | 权限点只回答「能不能用这个功能」。若用「有 `requirement:approve` 就是治理者」，那 `TENANT_ADMIN` 会在**所有项目**上成为 OWNER，包括他本不该介入的项目——而 `ALL` 数据范围的语义本身就是「本租户全部数据」 |
| 治理者的边界 | **能做 OWNER 能做的一切**（含批准别人提的需求）。**唯一限制**：**四眼原则不豁免**（§6.6） |
| 治理者能否删别人的评论 | 能（§6.4 的唯一例外允许 ≥ `OWNER`，治理者等同） |

**治理者身份必须进审计与变更记录**（与 M06 的 D79 同构）

| 项 | 内容 |
|---|---|
| 审计 | `CommandSupport.audit(...)` 的 `detail` 增加 `"asRole": "GOVERNOR"` |
| 变更记录 | `requirement_change_log.as_role = 'GOVERNOR'`（库层 CHECK 已包含该值） |
| 接口 | 详情的 `asGovernor` 字段（`04-api-contract.md` §3.3） |
| 不写的内容 | 不写「他为什么是治理者」（即不写数据范围类型）——数据范围是「当时的权限配置」，会随时间变化 |

**治理者的使用纪律**

| 允许 | 不允许 |
|---|---|
| 用于「接管」（死锁的恢复路径） | 用于日常管理（治理者不应替代项目 OWNER 的日常职责） |
| 用于「离职善后」（`02-domain-model.md` §3.5 的代批） | 作为「批量改所有需求」的快捷方式（那属于运维脚本） |
| **必须有告警**：治理者执行写操作时记 WARN 日志 + 指标 `requirement.governor.write` | 静默执行 |

### 6.6 四眼原则：**治理者不豁免**（**M07 独有的第五层**）

```text
规则：需求创建者不能批准 / 驳回自己创建的需求。
     即 approve / reject 要求：actor.employeeId ≠ requirement.createdByEmployeeId
```

| 项 | 内容 |
|---|---|
| 唯一实现 | `RequirementReviewPolicy.requireCanReview(requirement, actor)`（`02-domain-model.md` §3.4） |
| **治理者是否豁免** | **不豁免**（`01-module-design.md` §4.7） |
| 唯一例外 | 创建者已离职（员工 `RESIGNED`）+ 无人可批 → 治理者代批，**必须二次确认 + `highRisk = true` 审计** |
| 例外条件的验证 | **必须查 M02**（`EmployeeSnapshot.status == "RESIGNED"`，或 `!EmployeeSnapshot.active`）。**M02 不可用时拒绝**（503）——无法验证条件就不能开例外通道 |

> **⚠️ 2026-09-21 查证修正（字段名写错了）**：本节原写 `INACTIVE`，**该取值不存在**。
> 一手依据：`backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/domain/model/EmployeeStatus.java:23-34`
> 的枚举为 **`PENDING` / `ACTIVE` / `RESIGNED` / `DISABLED`**——**没有 `INACTIVE`**；
> `.../organization/api/EmployeeSnapshot.java:38-53` 含 `status`（`String`）与 `active`（`boolean`），
> **没有 `resigned` 字段**（只有 `resignedAt`）。
> **✅ 正确写法**：`status == "RESIGNED"` 或 **`!active`**。
> **⚠️ 注意这是「静默失效」型缺陷**：`status` 是 `String` 不是枚举，写错**编译通过**，
> 运行时例外通道**永远不触发**，需求被永久卡住且**无任何报错**。
> 完整核对记录见 `10-open-questions.md` §6 E2（同一错误在 `02-domain-model.md:518` / `:534`、`09-test-plan.md` 用例 35 也有）。

**为什么治理者不豁免（这是一个容易搞反的地方）**：

| 说法 | 正确表述 |
|---|---|
| ❌ 「治理者等同 OWNER，所以能做 OWNER 能做的一切」 | ✅ 「治理者等同 OWNER **在权限维度上**。四眼原则是**内控规则**，不是权限规则——它约束的是『这个人不能批自己提的东西』，与他的角色无关」 |
| 若豁免会怎样 | 租户管理员可以自提自批，评审环节彻底失效 |
| **与 M06 的治理者豁免的对比** | M06 的治理者豁免（可归档别人的项目）**不涉及内控**——归档是管理动作，不是审批。**M07 的代批是审批**，因此必须走例外通道（二次确认 + 高危审计）而不是默认豁免 |

> **「权限」与「内控」的分界线**：
> 权限回答「**你能不能**」，内控回答「**应不应该由你**」。
> 治理者规则解决的是前者（他确实能管这个租户的全部项目）；
> 四眼原则约束的是后者（即使他能批，也不该批自己提的）。
> **这是 M07 相对 M06 在权限模型上唯一的实质性扩展。** 记为决策 D78。

---

## 7. 数据范围：**由 M06 决定，M07 只消费**

### 7.1 M07 **不解析** `DataScopeSnapshot`（**本节是最重要的一处纪律**）

```java
// ❌ 严禁出现在 M07 的代码里
IamQueryFacade.resolveDataScope(tenantId, userId, organizationId);
```

| 原因 | 说明 |
|---|---|
| **技术上做不到** | `DEPARTMENT` / `DEPARTMENT_AND_SUB` 维度需要 `project_member.department_id`（M06 的表），M07 读不到 |
| **会造成两套可见性真相** | M06 在项目页用一套规则，M07 在需求页用另一套——**同一个用户在相邻页面看到的范围不一致**，且**不报错** |
| **`ALL` 的判定也不该自己算** | 虽然 `ALL` 无附加条件，但「哪些用户是 `ALL`」这件事是 M06 通过 `ProjectVisibilityFacade` 统一回答的。M07 自己调 `resolveDataScope` 判断 `dataScopeType == "ALL"` 会**重复解析**，且可能与 M06 的判定不一致（例如 M06 对空 `organizationIds` 的处理，M06 的 D8） |

### 7.2 M07 消费的接口

```java
// M06 的 api 包（01-module-design.md §4.1.3 的硬前置）
public interface ProjectVisibilityFacade {
    VisibleProjects visibleProjects(long tenantId, long userId, int limit);
    boolean isProjectVisible(long tenantId, long userId, long projectId);
}

public record VisibleProjects(boolean unrestricted, List<Long> projectIds, boolean truncated) {
}
```

### 7.3 三种分支到查询条件的映射（**M07 权限部分的核心实现规范**）

`RequirementVisibility` 是 M07 的值对象（`02-domain-model.md` §10.1）：

```java
record RequirementVisibility(
        boolean unrestricted,
        List<Long> projectIds,
        String selfUserId,        // 当前账号标识（created_by 比对用）
        Long selfEmployeeId) {    // 当前员工标识（owner_employee_id 比对用），可为 null
}
```

| M06 返回 | `unrestricted` | 生成的查询条件 |
|---|:---:|---|
| `(unrestricted = true, ...)` | `true` | **无额外项目条件**（仅 `tenant_id = ?`） |
| `(false, [12, 15], truncated = false)` | `false` | `(project_id IN (12, 15) OR created_by = :selfUserId OR owner_employee_id = :selfEmployeeId)` |
| `(false, [...], truncated = true)` | `false` | `(created_by = :selfUserId OR owner_employee_id = :selfEmployeeId)` + **`degradations`** |
| `(false, [], truncated = false)` | `false` | 同上（**空项目集合 = 只能看自己相关的**） |
| **M06 不可用** | `false` | `(created_by = :selfUserId OR owner_employee_id = :selfEmployeeId)` + **`degradations`**（**不是「全部」**，见 §7.5） |

**「空项目集合」与「truncated」的条件相同，但语义不同**：

| 情况 | 是否带 `degradations` | 用户看到 |
|---|:---:|---|
| 空项目集合（数据范围是 `SELF`，或 `DEPARTMENT` 但不在任何项目里） | ❌ | 「你没有相关的需求」（**正常结果**） |
| `truncated = true`（可见项目超过 limit） | ✅ | 「可见项目过多，已按『与我相关』过滤」（**降级提示**） |
| M06 不可用 | ✅ | 「需求列表暂时不可用」（**故障提示**） |

> **三种情况生成同样的 SQL，但必须给用户不同的提示**——否则「因为项目太多而降级」
> 会被误解为「我没有需求」，而「M06 挂了」会被误解为「系统里没有需求」。
> **这是「降级必须可见」原则在 M07 的具体落地。**

### 7.4 三条不可违反的规则（**与 M06 的 §7.5 同构**）

| # | 规则 | 违反的后果 |
|---|---|---|
| 1 | **可见性过滤必须进 SQL**（`RequirementRepository.findByIdVisible` / `listVisible`），**禁止**「先查全量再在 Java 里 `if (!visible)`」 | ① 分页会错（`total` 与实际条目不一致）；② 两次调用之间需求可能被移走；③ 极易漏写 |
| 2 | **`tenantId` 由仓储方法签名强制**，可见性条件由调用方显式传入（不提供「不带可见性」的重载） | 不给「忘记过滤」的机会 |
| 3 | **可见项目集合不缓存**（`01-module-design.md` §8） | 缓存会让「权限变更后旧范围继续生效」 |

**规则 2 的具体签名约定**

```java
// 读：可见性必传
Optional<Requirement> findByIdVisible(long tenantId, long id, RequirementVisibility visibility);
PageSlice<Requirement> listVisible(long tenantId, RequirementQuery query,
                                   RequirementVisibility visibility);

// 写：先按可见性加载，再改（不存在时 404）
Optional<Requirement> findByIdVisible(...)   // ← 写操作也复用它，保证 §6.2 ② 的顺序

// 跨模块（api 包）：**不做可见性过滤**，由调用方（M08/M09）自己保证
Optional<RequirementSnapshot> findById(long tenantId, long requirementId);
```

### 7.5 M06 不可用时为什么是「空列表」而不是「全部」（**降级方向的论证**）

```text
若 M06 不可用 → 拿不到可见项目集合
   方案 ①「当作全部可见」：任何登录用户都能看到全租户的需求 ← **静默越权**
   方案 ②「当作空」（只返回「我相关的」）：用户看到的是自己的需求 ← **不泄露数据**
```

| 论点 | 内容 |
|---|---|
| 失败方向必须指向更严 | 与 M03 的 `DataScopeResolver`「无任何生效分配 → `SELF`」同一原则 |
| **「我相关的」比「空」更好** | 严格说「什么都不返回」是最严的，但它会让用户在 M06 故障时**完全无法工作**。而「我提的 / 我负责的」这条路径**不依赖 M06**（`01-module-design.md` §5.2），返回它是**免费的** |
| **必须带 `degradations`** | 否则用户会以为「系统里只有我的需求」 |
| 这与 M06 的差异 | M06 在 M02/M04 不可用时是「显示 `#<id>`」（**内容降级**）；M07 在 M06 不可用时是「范围收窄」（**范围降级**）。**M07 的降级更危险**，因为它可能让用户看不到本该看到的数据——因此 `degradations` 是**强制**的 |

### 7.6 `selfEmployeeId` 为 `null` 时的处理（**一个真实的坑**）

```java
// ❌ 错误：把 null 写进条件
if (selfEmployeeId != null) { ... }   // 忘了 else 分支，导致 owner_employee_id = NULL 被写进 SQL

// ❌ 更错误：直接拼
cond.or(REQUIREMENT.OWNER_EMPLOYEE_ID.eq(selfEmployeeId));   // 当 selfEmployeeId 为 null 时，
                                                              // 生成 "owner_employee_id = NULL"，
                                                              // SQL 三值逻辑下恒为 UNKNOWN
```

**正确的做法**：`selfEmployeeId` 为 `null` 时**跳过** `owner_employee_id` 分支。

| 为什么 `= NULL` 是错的 | 说明 |
|---|---|
| SQL 三值逻辑 | `x = NULL` 的结果是 `UNKNOWN`，不是 `TRUE` 也不是 `FALSE` |
| `OR` 的行为 | `A OR UNKNOWN` 在 `A` 为 `FALSE` 时结果是 `UNKNOWN`（被 `WHERE` 当作不通过）。**看起来「没影响」，但实际上把 `OR` 的语义从「三分支任一」变成了「两分支任一 + 一个永假项」** |
| 若不小心写成 `AND` | `A AND UNKNOWN` 恒为 `UNKNOWN` → **整个条件永远不通过 → 列表恒为空**，且**不报错** |

> **这是 M06 的 `SELF` 数据范围踩过的同一处细节**（M06 `05-permission-matrix.md` §7.2 的注脚）。
> **M07 直接复用这条结论**，并在 `09-test-plan.md` §3.5 用一条「`selfEmployeeId` 为 null」的
> 集成用例锁住它。

---

## 8. M03 的必做改动（`IamPermissionCatalog`）

### 8.1 现状（代码级事实）

```java
// backend/modules/Nexora_IAM/.../infrastructure/IamPermissionCatalog.java

private static final List<String> TENANT_COMMON_CROSS =
        List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                "system:custom-field:", "system:menu:view", "audit:log:view",
                "project:");                                  // ← M06 已加，**无 "requirement:"**

private static final List<String> ORG_LEVEL_CROSS = List.of("organization:");   // ← 保持不动

PLATFORM_ADMIN   → List.of("tenant:", "organization:", "iam:", "system:", "audit:", "project:")
                                                            // ← M06 已加 project:，**无 "requirement:"**
TENANT_OWNER     → TENANT_OWNER_CROSS  = TENANT_COMMON_CROSS + "audit:log:export"
TENANT_ADMIN     → TENANT_COMMON_CROSS
TENANT_MEMBER    → List.of("project:view", "project:member:view")   // ← M06 已改，**需追加 requirement:view**
ORG_OWNER/ADMIN/MEMBER → ORG_LEVEL_CROSS
```

**M06 的改动已落地**（`TENANT_COMMON_CROSS` 含 `project:`、`PLATFORM_ADMIN` 含 `project:`、
`TENANT_MEMBER` 含两个 project 点）。
**M07 的改动模式与 M06 完全相同**——可以直接参照 M06 的提交。

### 8.2 三处改动（**精确到行**）

| # | 位置 | 改动 | 若不改的后果 |
|---|---|---|---|
| 1 | `PLATFORM_ADMIN.crossModulePrefixes` | 追加 `"requirement:"` | `IamPermissionCatalogTest.平台管理员持有全部权限点` **直接红**。**这是唯一一个会主动报错的改动**，其余两个都是静默的 |
| 2 | `TENANT_COMMON_CROSS` | 追加 `"requirement:"` | `TENANT_OWNER` / `TENANT_ADMIN` **进不去需求页**，且**不报错**（菜单不显示、接口 403）。M04/M05/M06 连续踩过这个坑 |
| 3 | `TENANT_MEMBER.crossModulePrefixes` | 由 `List.of("project:view", "project:member:view")` 改为**追加** `"requirement:view"` | 普通成员**看不到需求**。若选备选（给 `"requirement:"` 或加 `create`/`submit`）则见 §4.3 ② |

**改动后的形态（供实现时比对）**

```java
private static final List<String> TENANT_COMMON_CROSS =
        List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                "system:custom-field:", "system:menu:view", "audit:log:view",
                "project:",
                "requirement:");                                       // ← M07 新增

// PLATFORM_ADMIN
List.of("tenant:", "organization:", "iam:", "system:", "audit:",
        "project:", "requirement:")                                    // ← M07 新增

// TENANT_MEMBER
List.of("project:view", "project:member:view", "requirement:view")     // ← M07 新增
```

### 8.3 为什么 `ORG_*` 一律不补

见 §4.4。**核心一句**：`UserRole.effectiveIn(tenantId, 0)` 对 `ORGANIZATION` 作用域恒 `false`，
补进去是无效授予。

**唯一可考虑的例外**：若评审选择 §2.3 的方案 B 或 C（扩展企业上下文到需求路径），
则必须**同时**给 `ORG_LEVEL_CROSS` 补 `"requirement:"`。**这两个改动必须一起做**——
只做一半会产生「权限点有了但角色没给」或「角色给了但判定不生效」两种静默故障。
记为决策 D79。

> **且必须与 M06 的决策一起做**（§2.3）。**若 M06 选了 A 而 M07 选了 B，两个模块的行为会不一致。**

### 8.4 守卫测试会怎么失败（**用于验证改动是否正确**）

`IamPermissionCatalogTest` 的四个测试，M07 交付后：

| 测试 | 期望结果 | 若失败说明什么 |
|---|---|---|
| 每个已注册的权限点至少被一个内置角色持有 | ✅ 通过 | 失败 → `"requirement:"` 没加进 `PLATFORM_ADMIN` 或 `TENANT_COMMON_CROSS`。**失败信息会列出所有孤儿权限点**，是最好用的排障入口 |
| 平台管理员持有全部权限点 | ✅ 通过 | 失败 → `PLATFORM_ADMIN` 漏了 `"requirement:"` |
| 租户所有者持有系统配置类权限 | ✅ 通过 | 不涉及需求（断言的是 `system:*`） |
| 企业级角色不持有系统管理权限 | ✅ 通过 | 断言 `noneMatch(code -> code.startsWith("system:"))`，**不检查 `project:` 与 `requirement:`**——即这条测试**不会**拦住「给 `ORG_*` 加了 `requirement:`」 |

> **M06 已登记该测试的扩展需求但未落地**（M06 `05-permission-matrix.md` §8.4 的「建议（记为待排期需求）」）。
> **M07 交付时必须一并做**（§9 的「需同步修改的其它模块」），
> 否则 §4.4 的约束**没有测试保护**，只能靠文档 + 评审。
> 扩展后的断言：`noneMatch(code -> code.startsWith("system:") || code.startsWith("project:")
>                                     || code.startsWith("requirement:"))`。

### 8.5 M03 的文档改动

| 文档 | 改动 | 原因 |
|---|---|---|
| `Nexora_IAM/05-permission-matrix.md` §4 | 矩阵表加 `requirement:*` 十五行（或加一句「需求权限点见 `Nexora_Requirement/05-permission-matrix.md`，企业级角色一律 ❌」） | 避免两个模块的矩阵表各写一份而漂移。**本稿建议只加引用**——矩阵的唯一可信来源是各业务模块自己的文档 |
| `Nexora_IAM/05-permission-matrix.md` §5 | **把「项目接口上企业上下文为 0」的说明扩展为「项目与需求接口上企业上下文均为 0」**（`/api/v1/projects/**` 与 `/api/v1/requirements/**` 都不匹配正则） | **这是 M06 已登记的需求**（M06 §8.5 的第 2 项）。**M07 交付时必须落实**，否则会有人以为需求接口上的企业上下文是有效的 |
| `Nexora_IAM/05-permission-matrix.md` §5 | 补充 `resolveDataScope` 空集合语义的**权威说明**（`ORGANIZATION` 空 → 无约束；`DEPARTMENT` 空 → 空集） | M06 的 D8 需要 M03 侧确认。**M07 不消费 `resolveDataScope`**，因此这条对 M07 是间接的（它影响 M06 的判定，进而影响 M07） |

---

## 9. 高危操作与二次确认

### 9.1 高危动作清单

来源：`01-module-design.md` §10。**权限点风险等级 ≠ 动作风险等级**（§3.4）。

| 动作 | 权限点 | 项目角色 | 二次确认 | `audit` `highRisk` | 为什么高危 |
|---|---|---|---|---|:---:|
| `requirement.approve` | `requirement:approve` | ≥ `MEMBER`（或治理者）+ **四眼原则** | ❌ | ✅ | 批准意味着**需求正式进入研发**（会消耗研发资源）。误批的影响面是「一个团队的工作量」 |
| `requirement.approve-as-governor` | `requirement:approve` | 治理者（**必须是治理者**） | ✅ | ✅ | **绕过了四眼原则**（内控的例外通道） |
| `requirement.owner-change` | `requirement:update` | ≥ `MEMBER`（或治理者） | ❌ | ✅ | **转移责任**。负责人通常是唯一有权限推进该需求的人 |
| `requirement.reopen` | `requirement:update` | ≥ `MEMBER`（或治理者） | ✅ | ✅ | **推翻一个已经对外宣布的事实**（「已完成」） |
| `requirement.cancel` | `requirement:cancel` | ≥ `MEMBER`（或治理者） | ✅ | ✅ | **终止工作** |
| `requirement.cancel-cascade` | `requirement:cancel` | ≥ `MEMBER`（或治理者） | ✅ | ✅ | **一次终止多条**（影响面是一棵子树） |
| `requirement.move` | `requirement:move` | ≥ `MEMBER`（或治理者） | ✅ | ✅ | **批量改后代的 `path`**（影响面是一棵子树），且改变树结构 |
| `requirement.reject` | `requirement:reject` | ≥ `MEMBER`（或治理者）+ **四眼原则** | ❌ | ❌ | 驳回是**可逆的**（`resubmit` 可回到 `SUBMITTED`），且它不消耗资源（反而**阻止**资源被消耗） |
| `requirement.submit` / `.resubmit` | `requirement:submit` | ≥ `MEMBER`（或治理者） | ❌ | ❌ | 提交是**进入流程**，不是决策 |
| `requirement.review-start` | `requirement:review` | ≥ `MEMBER`（或治理者） | ❌ | ❌ | 只是「接单」，不产生决策 |
| `requirement.update` | `requirement:update` | ≥ `MEMBER`（或治理者） | ❌ | ❌ | 改标题 / 描述 |
| `requirement.start` / `.complete` | `requirement:update` | ≥ `MEMBER`（或治理者） | ❌ | ❌ | 推进执行状态，不涉及决策 |
| `requirement.custom-field.update` | `requirement:custom-field:manage` | ≥ `MEMBER`（或治理者） | ❌ | ❌ | 只影响增强属性 |
| `requirement.comment.add` | `requirement:comment` | ≥ `MEMBER`（或治理者） | ❌ | ❌ | 协作内容 |
| `requirement.comment.delete` | `requirement:comment:delete` | 作者本人 或 ≥ `OWNER` | ❌ | ❌ | 软删除，可运维恢复 |
| `requirement.attachment.*` | `requirement:attachment[:delete]` | ≥ `MEMBER`（或治理者） | ❌ | ❌ | 元数据操作 |
| `requirement.template.delete` | `requirement:template:manage` | —（租户级配置） | ✅ | ❌ | **不可逆**且**共享**（删掉会影响所有用它的人） |

**`reject` 为什么不是高危（**一个反直觉的判断**）**：

| 论点 | 内容 |
|---|---|
| 影响面 | 驳回**阻止**一条需求进入研发，它**不消耗**资源 |
| 可逆性 | `REJECTED → SUBMITTED` 是合法流转（`resubmit`）。**可逆的动作风险低** |
| 与 `approve` 的对称性 | 审批的两个方向风险**不对称**：批准需要"承担"（投入资源），驳回只是"退回"。**「看起来对称」不代表「风险对称」** |
| **但审计仍然记录** | `requirement.reject` 会被审计（`highRisk = false`），因为「谁驳回了什么」是重要的协作信息 |

> **若评审认为驳回也应高危**：改一行即可（`highRisk = true`）。**本稿的判断依据是「可逆性 + 是否消耗资源」。**

### 9.2 二次确认的实现位置

| 项 | 内容 |
|---|---|
| 机制 | Core 的 `ErrorCode.CONFIRMATION_REQUIRED`（428），由 `CommandSupport.requireConfirmed(boolean confirmed, String action)` 统一处理 |
| 请求形态 | `{"confirmed": true}` 字段（`04-api-contract.md` §3.5、§4.7、§10.3） |
| **谁判** | **应用服务层，不是拦截器**——因为「要不要二次确认」可能依赖业务状态（例如 `cancel` 时若没有子需求，风险更低，本稿仍要求确认，因为**规则简单比聪明更重要**） |
| 为什么不用「前端弹窗 + 前端传 `confirmed`」就够 | 前端弹窗是**体验**，`confirmed` 是**契约**。任何绕过前端的调用（脚本、Postman、其它服务）都必须受同一约束——**二次确认是服务端强制，不是前端礼貌** |
| **治理者是否需要额外确认** | **不需要额外一层**（除代批）。治理者已通过 `confirmed` 与高危审计留下痕迹 |

### 9.3 审计

**不在本文档重复**——完整清单见 `01-module-design.md` §10。此处只记与权限相关的四条约束：

| # | 约束 |
|---|---|
| 1 | 审计走 `CommandSupport.audit(...)`，调用点在**持久化之后**（避免「记了审计但事务回滚」） |
| 2 | `detail` **不得包含**：需求正文、自定义字段的值、附件内容、**驳回理由全文**、**取消理由全文** |
| 3 | `detail` **必须包含** `asRole`（`GOVERNOR` / `OWNER` / `MEMBER` / `VIEWER` / `SYSTEM`） |
| 4 | **变更记录与审计都必须写**（`01-module-design.md` §4.6.1）——它们服务不同的读者，不能互相替代 |

---

## 10. 权限拒绝的审计（**M07 不得重复实现**）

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

### 10.2 M07 不得做的事（**与 M06 同构**）

| 禁止 | 原因 |
|---|---|
| 在控制器 / 应用服务里再发一次 `PermissionDeniedEvent` | **同一规则两套实现**（AGENTS.md）。且会造成同一拒绝落两条审计 |
| 在 M07 里发「项目角色不足」的 `PermissionDeniedEvent` | ① 事件载荷是 `permission`（权限点编码），项目角色不是权限点，塞进去会让 M05 的 `permission` 列出现非权限点值；② 与 M06 的结论一致 |
| **在 M07 里发「四眼原则拒绝」的 `PermissionDeniedEvent`** | **同理**。四眼原则不是权限点判定，它是**内控**。塞进 `PermissionDeniedEvent` 会让「权限拒绝」的统计里混入内控拒绝 |
| 用 `ErrorCode.FORBIDDEN` 之外的自定义错误码表达「缺少权限点」 | M03 的埋点绑在 `require` 上，自定义错误码会绕过埋点 |

**三类「非权限点」的拒绝如何处理（**M07 新增的第三类**）**

| 拒绝类型 | 错误码 | 是否落审计表 | 处理 |
|---|---|---|---|
| 缺少权限点 | `ErrorCode.FORBIDDEN` | ✅（M03 的埋点） | 不重复实现 |
| 项目角色不足 | `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT` | ❌ | 结构化 `WARN` 日志 + 指标（M06 的 D80b 已确立） |
| **四眼原则拒绝** | `REQUIREMENT_SELF_REVIEW_FORBIDDEN` | ❌ | **同上**：`WARN` 日志 + 指标 `requirement.self_review_denied` |

**为什么四眼原则拒绝不落审计表**：

| 论点 | 内容 |
|---|---|
| 它是**正常的业务拒绝** | 「我想批自己提的需求」→ 被拒绝。这是**规则在正常工作**，不是安全事件 |
| 落审计会淹没真实事件 | 与项目角色不足同理 |
| **但需要指标** | `requirement.self_review_denied` 按租户聚合。**若某个租户的计数很高**，说明「提需求的人同时也是唯一的评审人」——那是**流程配置问题**，值得被看见 |

**日志与指标的具体要求**

| 项 | 内容 |
|---|---|
| 项目角色不足日志 | `WARN`，字段：`tenantId` / `userId` / `requirementId` / `projectId` / `requiredRole` / `actualRole` / `governor` |
| 指标 | `requirement.role_denied`（按 `requiredRole` 打标） |
| 四眼原则拒绝日志 | `WARN`，字段：`tenantId` / `userId` / `requirementId` / `creatorEmployeeId` |
| 指标 | `requirement.self_review_denied`（按租户聚合） |
| 治理者写操作日志 | `WARN`，字段：`tenantId` / `userId` / `requirementId` / `action` |
| 指标 | `requirement.governor.write`（按租户聚合） |
| **不记录** | 需求标题、需求正文、驳回理由（日志里不需要，且可能敏感） |

---

## 11. 前端权限与菜单

### 11.1 前端入口的形态（**与 M06 不同**）

| 项 | M06 | M07 |
|---|---|---|
| 主入口 | 侧栏「项目」菜单 | **项目详情页内的「需求」Tab** |
| 侧栏菜单 | ✅ 有（`navItems: [{ to: "/projects", ... }]`） | ❌ **无独立侧栏项**（除非评审要求「需求池」入口，见下） |
| Tab 贡献 | 贡献 6 个 `projectTabs` | 贡献 **1 个**：`{ path: "requirements", label: "需求", order: 20, permission: "requirement:view" }` |

**为什么 M07 不占侧栏项**：

| 论点 | 内容 |
|---|---|
| 需求**属于项目** | 离开项目的「需求池」是一个**视图**，不是**主体**。M06 已就「我的项目」不占侧栏项做过同样的决策（M06 的 D108） |
| 侧栏会膨胀 | 每个模块一个侧栏项 → M23 交付时侧栏会有 20+ 项 |
| **但「需求池」有真实用途** | 「企业内部需求发布」的语义是「任何人可以提需求」——而「提需求」时**可能还不知道属于哪个项目**。因此需要一个**跨项目的入口** |

**本稿的方案**：

| 入口 | 位置 | 权限 |
|---|---|---|
| **项目内的需求 Tab** | `/projects/:id/requirements` | `requirement:view` |
| **需求池** | `/requirements`（**需要贡献一个侧栏菜单**，见下） | `requirement:view` |

```typescript
// frontend/src/modules/requirement/module.ts
export const requirementModule: FrontendModule = {
  name: "requirement",            // 必须与后端 nexora.modules.requirement 一致
  artifact: "Nexora_Requirement",
  displayName: "需求",
  order: 70,                      // 必须与后端 nexora.modules.requirement.order 一致
  navItems: [{ to: "/requirements", label: "需求池", icon: FileText }],
  projectTabs: [
    { path: "requirements", label: "需求", order: 20, permission: "requirement:view" },
  ],
};
```

**`order: 20` 的取值理由**（`ProjectTab.order` 的注释要求「各模块的取值留间隔」）：

M06 已交付的 `PROJECT_TABS`（`frontend/src/modules/project/project-tabs.ts`，**真实代码**）：

| Tab | 来源 | order |
|---|---|---|
| 概览 | M06 | 10 |
| **需求** | **M07** | **20** ← **M06 已在注释里为 M07 预留** |
| 迭代 | M06 | 30 |
| 里程碑 | M06 | 40 |
| 成员 | M06 | 60 |
| 视图 | M06 | 70 |
| 设置 | M06 | 90 |
| 看板 / 任务（缺陷） | M08（未交付） | 5 / 25（**M06 已预留**） |

M06 的 `project-tabs.ts` 注释原文：

> `order` 留了间隔（10/30/40/60/70/90），给 M07 的 `requirements`(20)
> 与 M08 的 `board`(5) / `issues`(25) 留位——它们交付时**不需要改本文件**。

> **M07 的 `order: 20` 不是本稿自选的，而是 M06 已经预留的位置**。
> 这消除了「M07 与 M08/M09 的 Tab 顺序由谁决定」的问题——
> **M06 的 `project-tabs.ts` 是 Tab 顺序的唯一可信来源**（它作为容器持有者，
> 负责为后续模块留位）。M07 **只需要按预留值填**，不改 M06 的文件。
> 记为决策 D80。

### 11.2 菜单的 `permissionCode` 与权限点的对应

M03 的 `VisibleMenuAssembler` 按 `permissionCode` + 角色勾选的菜单集合裁剪菜单树。
M07 通过 Core 的 `MenuCatalogContributor` 贡献菜单（M06 已提出该扩展点）。

| 菜单 `code` | 名称 | `path` | `permissionCode` | `parentCode` |
|---|---|---|---|---|
| `requirement` | 需求池 | `/requirements` | `requirement:view` | —（顶级） |

**项目内的需求 Tab 不贡献菜单**（与 M06 的项目内页面同理，M06 `05-permission-matrix.md` §11.1）：

| 理由 | 内容 |
|---|---|
| 它是**项目内的标签页**，不是导航项 | 左侧导航只需要「需求池」一个入口；项目内的导航由前端路由与 `ProjectLayout` 渲染 |
| 每个项目都要有自己的 URL | 菜单 `path` 是静态的，无法表达 `/projects/{id}/requirements`。**用菜单表达动态路径会把菜单表变成路由表** |
| 权限已在入口处判定 | 进入 `/projects/{id}` 需要 `project:view`；进入需求 Tab 需要 `requirement:view`（由 `ProjectTab.permission` 控制） |

### 11.3 前端按钮级权限的来源

| 来源 | 用途 |
|---|---|
| `GET /api/v1/iam/permissions/mine`（M03 已有） | 权限点集合 → 控制按钮的**显示**（如「创建需求」按钮） |
| `GET /api/v1/iam/menus/visible`（M03 已有） | 菜单树 → 控制导航项 |
| **`GET /api/v1/requirements/{id}` 的响应里的 `allowedActions`** | **需求状态允许的动作** → 控制状态流转按钮（如「批准」「驳回」） |
| `GET /api/v1/requirements/{id}` 的响应里的 `myRole` | 项目内角色 → 控制项目角色相关的按钮 |
| `GET /api/v1/requirements/{id}` 的响应里的 `asGovernor` | 治理者身份 → 显示「以管理员身份操作」的提示条 |
| `GET /api/v1/projects/{id}` 的响应里的 `archived`（M06） | 项目归档状态 → **整体置灰**（比逐个按钮判断更可靠） |

**`allowedActions` 必须由后端给出，前端不得自行推断**（**M07 的核心前端约定**）

| 若前端推断 | 后果 |
|---|---|
| 前端自己维护一份状态机 | **两套状态机**（AGENTS.md 明令禁止）。M07 加一个状态时，前端不同步就会显示错误的按钮 |
| 前端从 `status` 字符串硬编码映射 | 同上；且状态机的**例外**（`SUBMITTED → APPROVED` 允许跳过 `REVIEWING`）在前端极易漏掉 |

**`myRole` 必须由后端给出，前端不得自行推断**（与 M06 的 §11.2 同构）

| 若前端推断 | 后果 |
|---|---|
| 从成员列表里找自己 | 成员列表需要 `project:member:view`，没有这个权限的人**看不到自己是什么角色** → 按钮全隐藏 |
| 从「我是创建者」推断 | 创建者是 `created_by_employee_id`，与 `member_role` 是两回事（治理者、被转移负责人后都会不一致） |
| **从 `allowedActions` 反推角色** | 反推不可靠（同一个动作可能对多个角色开放） |

> **前端权限判定只是「隐藏」，不是「保护」**。所有判定必须在服务端重复执行——
> 这是 §12.1 的测试要守住的东西（对每个接口用无权限的账号直接调用，断言 403）。

### 11.4 前端路由守卫

| 路由 | 需要的权限点 | 不足时的行为 |
|---|---|---|
| `/requirements` | `requirement:view` | 重定向到 403 页（**不要**静默跳首页——用户会以为链接坏了） |
| `/requirements/:id` | `requirement:view` | 同上；**后端返回 404 时显示「需求不存在或你没有访问权限」**（统一文案，不区分两种情况） |
| `/projects/:id/requirements` | `requirement:view`（Tab 的 `permission`） | Tab 不渲染；直接输入 URL 被守卫拦住 |
| `/requirements/templates` | `requirement:view` | 同上（**模板列表是只读的**，管理操作由按钮级权限控制） |

**菜单裁剪与路由守卫必须一致**：菜单不显示「需求池」时，直接输入 `/requirements` 也应被守卫拦住。
**两者的权限点来源必须是同一个**（都来自 `requirement:view`），否则会出现「菜单能看见但进不去」。

---

## 12. 权限矩阵如何被守住

### 12.1 自动化测试清单

| # | 测试 | 类型 | 断言 |
|---|---|---|---|
| 1 | **注解完整性** | 架构测试 | 遍历 `com.nexora.requirement.adapter.input.web` 下所有 `@RestController` 的 `@RequestMapping` 方法，断言每个都有 `@RequiresPermission`（白名单显式列出「确实不需要」的，**当前为空**）。**这是防「漏写注解 = 静默越权」的唯一手段** |
| 2 | **注解与文档一致** | 架构测试 | 用一张**硬编码的期望表**（本文档 §5.2 的 31 行）逐条比对 `方法签名 → 权限点`。表与代码不一致就红 |
| 3 | **权限点全部被内置角色持有** | 集成测试（M03 已有） | `IamPermissionCatalogTest` 的四个测试全绿。**M07 交付时必须跑**（`09-test-plan.md` §5.1） |
| 4 | **企业级角色在需求接口上不生效** | 集成测试 | 用 `ORG_ADMIN`（且给了 `requirement:view` 的自定义角色）登录 → `GET /requirements` 返回 403 或空列表，**不返回需求**。用于固化 §2.1 的既有约束 |
| 5 | **`TENANT_MEMBER` 只读** | 集成测试 | `TENANT_MEMBER` → `GET /requirements` 200；`POST /requirements` 403；`POST /requirements/{id}/approve` 403 |
| 6 | **可见性三种分支** | 集成测试 | 分别构造 `unrestricted`（`ALL`）/ 有可见项目集合 / `truncated` 三种用户，断言列表结果与 `degradations` 符合 §7.3 的表 |
| 7 | **M06 不可用时降级为「我相关的」** | 集成测试 | 让 M06 的 Facade 抛异常 → 断言列表**只含「我提的 / 我负责的」**，且**带 `degradations`**（**不是空列表，也不是全部**） |
| 8 | **`selfEmployeeId` 为 null 时不产生 `= NULL`** | 集成测试 | 构造一个「有账号但无员工档案」的用户 → 断言列表**不恒为空**（若 `= NULL` 被写进 SQL，列表会恒空） |
| 9 | **治理者可以批准非成员项目的需求** | 集成测试 | `ALL` 数据范围的 `TENANT_ADMIN` + 一条别人提的、他不参与的需求 → 断言能批准（§6.5 死锁的恢复路径） |
| 10 | **治理者不豁免四眼原则** | 集成测试 | `ALL` 数据范围的 `TENANT_ADMIN` **自己提的**需求 → `approve` → 断言 403 `REQUIREMENT_SELF_REVIEW_FORBIDDEN`（**这是 §6.6 的回归测试**） |
| 11 | **治理者代批需二次确认** | 集成测试 | 创建者已离职 + `approve` 不带 `confirmed` → 428；带 `confirmed` + `asGovernor` → 成功，且审计含 `asRole = "GOVERNOR"` |
| 12 | **非治理者不能绕过项目角色** | 集成测试 | `ORGANIZATION` 数据范围 + 全 `requirement:*` 权限点的自定义角色用户，对非成员项目的需求 `PATCH` → 403 `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT` |
| 13 | **可见性过滤在 SQL 里** | 集成测试 | 断言分页 `total` 与 `items.size()` 一致（若在 Java 里过滤，`total` 会是全量） |
| 14 | **状态非法时返回 409 而不是 403** | 集成测试 | `DRAFT` 的需求 + 有 `requirement:approve` 的 `VIEWER` → 断言返回 `REQUIREMENT_STATUS_TRANSITION_INVALID`（409）**而非** `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT`（403）。**这是 §6.2 顺序 ④ 在 ⑤ 之前的回归测试** |
| 15 | **不可见需求返回 404** | 集成测试 | `GET /requirements/{不可见id}` → 404 `REQUIREMENT_NOT_FOUND`（不是 403） |
| 16 | **归档项目下的需求不可写** | 集成测试 | 项目归档后 `PATCH /requirements/{id}` → 409 `REQUIREMENT_PROJECT_ARCHIVED`（**不是 403**） |
| 17 | **`asRole` 进审计与变更记录** | 集成测试 | 治理者批准 → 审计 `detail` 含 `"asRole": "GOVERNOR"`；变更记录的 `as_role = 'GOVERNOR'` |
| 18 | **拒绝审计不重复** | 集成测试 | 一次 403（缺权限点）只产生**一条** `PermissionDeniedEvent`（防 M07 重复实现） |
| 19 | **M07 不发 `PermissionDeniedEvent`** | 架构测试 | 断言 `com.nexora.requirement` 包下不引用 `PermissionDeniedEvent` |
| 20 | **M07 不引用 `DataScopeSnapshot`** | 架构测试 | 断言 `com.nexora.requirement` 包下不引用 `com.nexora.iam.api.DataScopeSnapshot`。**这是「M07 不解析数据范围」的机器可读约束**（§7.1） |
| 21 | **M07 不引用 `com.nexora.project.domain` / `application` / `adapter`** | 架构测试 | 只能引用 `com.nexora.project.api`（模块边界，与 M06 的同类测试同构） |
| 22 | **项目内需求接口的模块守卫** | 集成测试 | 禁用 `requirement` 模块 → `GET /projects/12/requirements` **写方法**（若有）返回 503；读放行。禁用 `project` 模块 → 同一路径的写方法返回 503（**由 project 的守卫拒绝**，§1.4） |

### 12.2 手工验证清单（**发布前必做**）

| # | 步骤 | 期望 |
|---|---|---|
| 1 | 用 `TENANT_MEMBER` 登录 | 侧栏能看到「需求池」菜单；需求列表可打开；**「创建需求」按钮不可用**，且点击有**可读的**权限提示。**这是 §4.3 的验收点** |
| 2 | 用 `TENANT_ADMIN` 登录 | 能创建需求；能提交、批准、驳回、取消（高危的弹二次确认） |
| 3 | 用 `TENANT_ADMIN` 批准一条**自己不是项目成员**的需求 | **成功**（治理者规则，§6.5）；日志里有 `WARN` + 指标 |
| 4 | 用 `TENANT_ADMIN` 批准一条**自己提的**需求 | **失败**（403，四眼原则，§6.6）。**这是 M07 独有的验收点，也是最容易被误认为 Bug 的一处**——提示文案必须说清「不能评审自己创建的需求」 |
| 5 | 给某人配 `ORG_ADMIN` + 尝试给该角色勾 `requirement:approve` | **确认是否有一个可见的提示**（灰显 / 警告 / 保存后提示无效）。**这是 §4.4 的验收点，也是最可能的缺口** |
| 6 | 给某人配**自定义租户级角色** + `requirement:view` + 数据范围 `ORGANIZATION + [企业A]` | 需求列表只显示企业 A 项目下的需求；企业 B 项目下的需求**在列表里不出现** |
| 7 | 同上，数据范围改为 `DEPARTMENT_AND_SUB + [部门X]` | 只显示「成员里有部门 X 及子树员工」的项目下的需求；**部门 X0（编号相邻的另一个部门）的项目下的需求不显示**（M06 的 `department_path` 坑） |
| 8 | 创建一个租户管理员可见项目数 > `requirement.visible-project.limit` 的场景 | 需求池列表**显示降级提示条**，且列表内容是「我相关的」（**不是空列表**）。**这是 §7.3 的验收点** |
| 9 | 停用 M06（`nexora.modules.project.enabled=false`） | 需求池列表**返回「我相关的」+ 降级提示**；写接口 503 |
| 10 | 停用 M07（`nexora.modules.requirement.enabled=false`） | **写接口 503 `MODULE_DISABLED`，读接口正常** |
| 11 | 停用 M06 但访问 `/projects/12/requirements` | 写接口 503（由 project 的守卫拒绝）；**提示信息是「项目模块已禁用」**（而不是「需求模块已禁用」）。**这是 §1.4 的验收点** |
| 12 | 移动一个有 7 个后代的需求 | 成功；响应里的 `affectedDescendants = 7`；树视图刷新后**所有后代的 `path` 都已更新**（无残留） |
| 13 | 尝试把一个需求移到自己的子需求下 | **失败**（409 `REQUIREMENT_HIERARCHY_CYCLE`），提示可读 |
| 14 | 用 M07 的每个接口的**最小权限账号**直接调用（绕过前端） | 每个接口的权限点缺失时返回 403 `FORBIDDEN`，**没有一个是 200**（§12.1 #1 的补充） |

---

## 13. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D74 | 企业级角色能否操作需求 | **不能**（需求接口上 `OrganizationContext` 为 0）；企业级隔离靠**数据范围**。**必须与 M06 的 D2 一起裁决** | 扩展 M03 的 `OrganizationContextInterceptor`（需查库，破坏边界；且会与 M06 的行为不一致） |
| D75 | 需求权限点粒度 | **15 个**（读写分离 + 子资源分离 + **动作分离**） | 6 个粗粒度（表达不了四眼原则的权限侧与 `move` 的高风险） |
| D76 | `TENANT_MEMBER` 的默认 `requirement:*` | **只给 `requirement:view`**（默认值方向指向更严，因 O-13 决定默认值发出去就改不回来） | 给全部 `"requirement:"`（普通成员可提需求，但**不可回退**） |
| D77 | **「内部需求发布」是否意味着普通成员可提需求** | **本稿选 A（只读）**，但**标为实质性取舍**——若评审确认「人人可提」是产品定位，必须在交付前选 B（`view` + `create` + `submit` + `comment`） | 选 B（更贴合 §17 的定位，但默认值不可回退） |
| D78 | 四眼原则是否豁免治理者 | **不豁免**（内控规则不是权限规则）（§6.6）。唯一例外是「创建者已离职」+ 二次确认 + 高危审计 | 豁免（租户管理员可自提自批，评审环节失效） |
| D79 | 是否为 `ORG_*` 授予 `requirement:*` | **不授予**（无效授予）；若选 §2.3 的方案 B/C 则**必须同时**给 `ORG_LEVEL_CROSS` 补 `"requirement:"`，**且必须与 M06 一起改** | 授予（静默无效） |
| D80 | `ProjectTab` 的 `order` 取值 | **`requirement` = 20**（在迭代之后、看板之前）；**必须与 M08/M09 的文档一致** | 其它取值（会导致「需求在任务后面」还是「任务在需求后面」的两套说法） |
| D81 | `reject` 是否高危 | **不是**（可逆 + 不消耗资源）（§9.1） | 是（审批的两个方向「看起来对称」，但风险不对称） |
| D82 | 四眼原则拒绝是否落审计表 | **不落**（正常业务拒绝会淹没安全事件），只记 `WARN` 日志 + 指标 `requirement.self_review_denied` | 落（与 M03 的拒绝审计同构，但噪音大） |
| D83 | 治理者代批的 `asGovernor` 是否必须显式传 | **必须显式传 `true`**（让「我知道我在绕过四眼原则」成为有意识的操作） | 自动判断（静默绕过内控） |
| D84 | `start-review` 是否需要独立的权限点 | **不需要**（复用 `requirement:review`） | 需要（「能接单」与「能决策」分开，但当前无场景） |
| D85 | 是否定义 `requirement:delete` | **不定义**（无对应接口） | 定义（空头权限点） |
| D86 | 是否定义 `requirement:governor` | **不定义**（治理者是数据范围派生的身份，不是权限点） | 定义（会变成「比 `PLATFORM_ADMIN` 更危险的授权」，且与 M06 的机制冲突） |
| D87 | 需求池是否占侧栏项 | **占**（`/requirements`，因为「提需求时可能还不知道属于哪个项目」） | 不占（只做项目内 Tab，但「内部需求发布」的语义会丢失） |
| D88 | 前端 `allowedActions` 是否由后端给出 | **是**（前端不判断状态，避免两套状态机） | 前端维护状态机（M07 加状态时会漂移） |

---

## 14. 需查证事项（**不要当成已知事实使用**）

> **✅ 已全部查证（2026-09-21）**。结论见下表「查证结论」列，完整依据见 `10-open-questions.md` §4.3。

| # | 事项 | 为什么重要 | 验证方式 | **查证结论（2026-09-21）** |
|---|---|---|---|---|
| Q1 | M06 是否接受新增 `ProjectVisibilityFacade`（`01-module-design.md` §12 的硬前置）？ | 若不接受，§7 的整个可见性方案要重做 | 评审 M06 的 `04-api-contract.md`；查 `com.nexora.project.api` 下是否新增了该接口 | **【已交付，假设一致】** 提交 `07d3404` 新增 `ProjectVisibilityFacade.java` / `VisibleProjects.java`，**与本文档 §7 的假设逐字一致**。**可见性方案不需要重做，硬前置已解除**（M06 侧文档待补，见 `10-open-questions.md` §3 R1） |
| Q2 | `ModuleGuardInterceptor` 把哪些 HTTP 方法视为「写」？ | §1.4 与 §12.1 #22 依赖这个判定。`PUT` / `PATCH` / `DELETE` 必须都被视为写 | 读 `com.nexora.core.module.ModuleGuardInterceptor` 的实现（M06 已用它，但 M06 没有 `PUT` 之外的写方法场景需要验证） | **【非安全方法即写】** `ModuleGuardInterceptor.java:79-85`：只放行 `GET` / `HEAD` / `OPTIONS` / `TRACE`，**其余全部视为写**（含 `PUT` / `PATCH` / `DELETE` / `POST`）。**判定成立**。<br>**⚠️ 注册范围**：`:37-40` 要求「限定在本模块的 API 前缀上」——M07 必须限定 `/api/v1/requirements/**` |
| Q3 | `IamPermissionCatalogTest` 的第四个测试（企业级角色不持有系统管理权限）是否已扩展？ | M06 登记了该需求但未落地（M06 §8.4）。M07 依赖它把 §4.4 的约束变成可执行的 | 读 `IamPermissionCatalogTest` 的第四个测试方法 | **【测试存在，但未扩展】** `backend/Nexora_App/src/test/java/com/nexora/iam/IamPermissionCatalogTest.java:112-130` 确有第 4 个 `@Test`（`企业级角色不持有系统权限()`），但断言仍是 `noneMatch(code -> code.startsWith("system:"))`——**只覆盖 `system:`**，因此 **§4.4 的 `requirement:*` 约束同样没有测试保护**（与 M06 §8.4 的判断一致）。<br>**⚠️ 建议**：与其写「不持有 `system:*` 与 `project:*` 与 `requirement:*`」（每加模块都要改），不如改为 **「企业级角色只持有 `organization:*`」**——与 `IamPermissionCatalog.java:96` 的 `ORG_LEVEL_CROSS = List.of("organization:")` **同源**，**新增模块时自动覆盖** |
| Q4 | M03 的 `VisibleMenuAssembler` 是否支持「顶级菜单 + 无子菜单」的形态？ | §11.2 的 `requirement` 菜单是**顶级且无子菜单**（与 M06 的 `project` 有 `project-list` / `project-my` 两个子菜单不同） | 读 `VisibleMenuAssembler`；或参考 M05 的 `audit` 菜单（M05 是否有顶级无子菜单的形态） | **【支持】** `VisibleMenuAssembler.java:69-87` 的 `filterNode`：**只有 `DIRECTORY` 类型**才会因「无可见子级」而被丢弃（`return children.isEmpty() ? null : ...`）；非目录类型走 `granted` 判定后**即使 `children` 为空也照常返回**。`MenuEntity.java:29-30` 的 `type` 取值为 `DIRECTORY` / `MENU` / `BUTTON`。<br>**✅ 实现指引**：M07 的 `requirement` 菜单**只要 `type = 'MENU'` 即可**（不要建 `DIRECTORY`）。建议在 §11.2 注明这一依赖，否则后来者可能误以为「顶级必须建目录」 |
| Q5 | 前端 `Can` 组件是否支持「非权限点」的条件（如 `asGovernor`）？ | §11.3 的按钮需要同时看权限点、`allowedActions`、`myRole`、`asGovernor` 四个来源 | 读 `frontend/src/modules/project/` 下的 `Can` 用法；M06 的 `07-ui-pages.md` §7.2 提到「按钮 → 权限点 + 项目角色（两层都要）」 | **【不支持】** `frontend/src/app/permissions/Can.tsx:5-11` 的 `CanProps` **只有 `permission: string`**，无角色维度。<br>**✅ 建议形态**：`Can`（横向能力）+ `RequirementRoleGuard`（纵向身份）**嵌套**，照 M06 的 `ProjectRoleGuard` 形态（它是纯展示组件，`role` 由 prop 传入；`≥ OWNER` 用 `fieldset[disabled]` 强制禁用、`≥ MEMBER` 直接不渲染——**M07 若沿用这个两档行为需在文档写明**）。<br>**⚠️ 关键**：M06 的 `ProjectContext` **不含 `governor`**（`project-context.ts:31-36` 明确说明 `ProjectDetailResponse` 没有该字段）→ **M07 的 `asGovernor` 必须由 M07 自己的响应/上下文提供** |

> ~~**Q1 是阻塞项**：它决定 M07 能否交付。~~
> **✅ 2026-09-21 状态更新：Q1–Q5 全部查证完毕。**
> **Q1 的阻塞项已解除**（Facade 已交付，且与假设逐字一致）——**M07 的权限矩阵本身不需要改动**。
> **Q2 确认无误**；**Q3 需要 M07 推动 M03 扩展测试**（建议改为白名单写法）；
> **Q4 确认支持**（`type = 'MENU'`）；**Q5 确认不支持**（需自建角色守卫，且 `asGovernor` 须自供）。
