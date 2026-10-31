# Nexora_Project 测试计划

> 依据：实施文档 §49（测试策略）、§50（CI 质量门禁）、§52（Definition of Done）、§15（高危操作）、§56（数据隔离）
> 同层：`Nexora_Project/02-domain-model.md`（领域服务）、`03-database-design.md`（索引与约束）、`04-api-contract.md`（错误码）、`05-permission-matrix.md`（§12 测试清单）、`06-event-contract.md`（事件）
> 上游：`Nexora_Audit/09-test-plan.md`（格式基准）
> 状态：设计稿

---

## 1. 测试分层

| 层 | 工具 | 覆盖什么 | 本模块的规模预估 |
|---|---|---|---|
| **单元** | JUnit 5 + AssertJ（无 Spring 容器） | 领域服务、值对象、策略、解析器 | ~120 个用例 |
| **集成** | `AbstractIntegrationTest`（`@SpringBootTest` + Testcontainers PostgreSQL）+ MockMvc | 仓储、SQL 条件、约束、并发、事务、事件订阅、API | ~90 个用例 |
| **架构** | ArchUnit + `ApplicationModules.verify()` | 模块边界、分层、注解完整性 | ~12 条规则 |
| **E2E** | 前端 E2E（~~Playwright / Cypress——**需查证现有选型**~~ **已查证：项目未配置任何 E2E 框架（仅 vitest）→ 本阶段收缩为「组件级集成测试」，或先由平台引入 Playwright**） | 核心流程 | 3 条 |

**CI 门禁顺序**（§50）：Lint → Compile → Unit → Architecture → Integration → Frontend → E2E Smoke → Build。
**任一失败禁止合并。**

### 1.1 本模块的测试重点与其它模块不同

| 模块 | 测试重心 | 为什么 |
|---|---|---|
| M03 IAM | 权限判定的**纯函数**正确性 | 判定是纯函数，可以大量单测覆盖 |
| M04 System | **缓存失效**与配置的层级合并 | 配置是热路径，缓存与失效是主要缺陷源 |
| M05 Audit | **不可变性**与**不丢** | 审计表只增不改，且有降级路径 |
| **M06 Project** | **① 数据范围 → SQL 条件的翻译**；**② 并发下的不变式**（最后一个负责人）；**③ 部门路径前缀匹配的边界** | ① M06 是第一个真正接入数据范围的模块，翻译错了就是**越权**；② 项目有「至少一个负责人」这个会被并发破坏的不变式，而 M01–M05 的对象都没有这种「集合级不变式」；③ `LIKE '/1/5/%'` 少一个尾斜杠就是跨部门越权（`05-permission-matrix.md` §7.4） |

> **一句话**：M05 的测试重点是「数据不丢」，**M06 的测试重点是「数据不越界」**。

---

## 2. 单元测试

### 2.1 `ProjectMembershipPolicy`（**本模块最核心的用例集**）

**为什么这是最核心的**：它同时承载「项目角色判定」与「治理者规则」（`05-permission-matrix.md` §6.5），
而治理者是本模块**唯一的权限例外**——例外没有测试覆盖就会在重构中扩散。

#### 2.1.1 角色等级比较

| # | 用例 | 输入 | 期望 |
|---|---|---|---|
| 1 | OWNER 满足 OWNER | `actual=OWNER, required=OWNER` | 通过 |
| 2 | OWNER 满足 MEMBER | `OWNER, MEMBER` | 通过 |
| 3 | OWNER 满足 VIEWER | `OWNER, VIEWER` | 通过 |
| 4 | MEMBER 不满足 OWNER | `MEMBER, OWNER` | 抛 `PROJECT_ROLE_INSUFFICIENT` |
| 5 | MEMBER 满足 MEMBER | `MEMBER, MEMBER` | 通过 |
| 6 | VIEWER 不满足 MEMBER | `VIEWER, MEMBER` | 抛 `PROJECT_ROLE_INSUFFICIENT` |
| 7 | VIEWER 满足 VIEWER | `VIEWER, VIEWER` | 通过 |
| 8 | **非成员（`actual = null`）不满足 VIEWER** | `null, VIEWER` | 抛 `PROJECT_ROLE_INSUFFICIENT` |

> **用例 8 与「读不要求项目角色」的关系**（**最容易搞混的一点**）：
> `05-permission-matrix.md` §6.4 说「读不要求项目角色」，而用例 8 说「`null` 不满足 `VIEWER`」。
> **两者不矛盾**：`requireAtLeast` 是**判定入口**，「阈值可以是无要求」——
> 读操作调用的是 `requireAtLeast(ctx, /* 无要求 */)`，**根本不进比较逻辑**。
> **因此测试要覆盖两条路径**：
> ① `requireAtLeast(ctx, OWNER)` 对非成员拒绝；
> ② **读路径不调用 `requireAtLeast`**（由架构测试或 API 测试断言：非成员可以 `GET /projects/{id}`）。

#### 2.1.2 治理者规则（**决策 D78 的验收**）

| # | 用例 | `governor` | `actualRole` | `required` | 期望 |
|---|---|---|---|---|---|
| 9 | 治理者满足 OWNER（**死锁一的解**） | `true` | `null` | `OWNER` | 通过 |
| 10 | 治理者满足 OWNER（即使是 VIEWER） | `true` | `VIEWER` | `OWNER` | 通过 |
| 11 | 非治理者的 VIEWER 不满足 OWNER | `false` | `VIEWER` | `OWNER` | 抛 `PROJECT_ROLE_INSUFFICIENT` |
| 12 | 治理者身份不影响「最后一个负责人」约束 | `true` | — | — | 见 §2.1.3 |
| 13 | **治理者的 `asRole` 是 `GOVERNOR`** | `true` | `OWNER` | — | `asRole` 返回 `GOVERNOR`（不是 `OWNER`）——**审计要能区分「他为什么能做」**（`05-permission-matrix.md` §6.5） |
| 14 | 非治理者的 `asRole` 是真实角色 | `false` | `MEMBER` | — | `asRole` 返回 `MEMBER` |

> **用例 13 是一个容易被写错的点**：若 `asRole` 在治理者场景下返回 `OWNER`，
> 审计里就看不出「他是租户管理员（治理者）」还是「他真的是项目负责人」——
> 而这两者的**责任归属完全不同**。

#### 2.1.3 「最后一个负责人」的不变式（**纯领域逻辑部分**）

| # | 用例 | 场景 | 期望 |
|---|---|---|---|
| 15 | 移除负责人时还有 ≥2 个负责人 | `owners = 2`，移除 1 | 允许 |
| 16 | 移除负责人时只剩 1 个 | `owners = 1`，移除它 | 抛 `PROJECT_LAST_OWNER_REMOVAL` |
| 17 | 降级负责人时还有 ≥2 个 | `owners = 2`，降级 1 | 允许 |
| 18 | 降级负责人时只剩 1 个 | `owners = 1`，降级它 | 抛 `PROJECT_LAST_OWNER_REMOVAL` |
| 19 | **治理者移除最后一个负责人** | `owners = 1`，`governor = true`，移除 | **抛 `PROJECT_LAST_OWNER_REMOVAL`**（治理者**不能**破坏这个不变式，`05-permission-matrix.md` §6.5） |
| 20 | 移除普通成员（非负责人） | `owners = 1`，移除一个 `MEMBER` | 允许 |
| 21 | 把 `MEMBER` 提升为 `OWNER` | `owners = 1` | 允许（增加负责人不破坏不变式） |
| 22 | **离职（`reason = RESIGNED`）移除最后一个负责人** | `owners = 1` | **允许**（外部事件不可拒绝，`02-domain-model.md` §3.5）+ 返回「需要告警」的信号 |

> **用例 22 与用例 16/19 的对比是本模块最重要的一条测试设计**：
> 同一个「把负责人减到 0」的动作，**用户操作要拒绝、外部事件要允许**。
> 不变式的准确表述是「**不允许通过项目成员操作把负责人减到 0**」，
> 而不是「负责人数量恒 ≥ 1」（`02-domain-model.md` §3.5）。
> **实现上必须有一个显式参数区分这两个来源**（如 `enforceOwnerInvariant: boolean`），
> 而**不能靠「调用方是否传了 `confirmed`」这类间接信号**——那会让不变式与二次确认耦合。

### 2.2 `ProjectVisibilityResolver`（数据范围 → `ProjectVisibility`）

**为什么必须单测**：它是「数据范围」到「查询条件」的翻译层，翻译错了就是越权或漏数据，
而集成测试只能覆盖「翻译结果在 SQL 上是否正确」，覆盖不到**全部六种取值的组合**。

| # | 输入 `DataScopeSnapshot` | 期望 `ProjectVisibility` |
|---|---|---|
| 23 | `("ALL", [], [], null)` | `mode = ALL` |
| 24 | `("ORGANIZATION", [10, 11], [], null)` | `mode = ORGANIZATION`，`organizationIds = [10, 11]` |
| 25 | **`("ORGANIZATION", [], [], null)`** | **`mode = ALL`**（空企业集合 = 不约束，`05-permission-matrix.md` §7.3 决策 D8） |
| 26 | `("DEPARTMENT", [], [5], null)` | `mode = DEPARTMENT`，`departmentIds = [5]`，**`departmentPaths = []`**（`DEPARTMENT` 不展开子树） |
| 27 | `("DEPARTMENT_AND_SUB", [], [5], null)` | `mode = DEPARTMENT`，`departmentIds = [5]`，**`departmentPaths = ["/5/"]`**（**必须带尾斜杠**） |
| 28 | `("DEPARTMENT_AND_SUB", [], [5, 7], null)` | `departmentPaths = ["/5/", "/7/"]` |
| 29 | **`("DEPARTMENT", [], [], null)`** | **`mode = NONE`**（空部门集合 = 空集，§7.3） |
| 30 | **`("DEPARTMENT_AND_SUB", [], [], null)`** | **`mode = NONE`** |
| 31 | `("SELF", [], [], 42)` | `mode = SELF`，`selfUserId = 42` |
| 32 | **`Optional.empty()`**（用户不存在） | **`mode = NONE`**（失败方向指向最小可见范围，D72） |
| 33 | **`("CUSTOM", [], [], null)`**（M03 不会返回，但防御性） | **`mode = NONE`** + 记 `WARN`（`04-api-contract.md` 的 `PROJECT_DATA_SCOPE_UNSUPPORTED` 语义） |
| 34 | 未知的 `dataScopeType` 字符串（防御性） | `mode = NONE` + 记 `WARN`（**不抛异常**——数据范围解析失败不该让整个请求 500） |

**`departmentPaths` 的构造规则（用例 27–28 的细化）**

| # | 输入部门 id | 期望路径前缀 | 说明 |
|---|---|---|---|
| 35 | `5` | `"/5/"` | 加尾斜杠 |
| 36 | `5`（若 M02 返回的已是 `/5/`） | `"/5/"` | **不重复加**（幂等） |
| 37 | `5`（若 M02 返回的是 `/1/5/`——**完整路径**） | **已查证：M02 提供 `DepartmentSnapshot.path`（形如 `/1/5/`，完整路径）→ M06 可用 `listDepartments(tenantId, organizationId)` 一次性建 `departmentId → path` 映射，从而构造出 `/1/5/` 这样的**前缀**（而非猜测）** | `10-open-questions.md` Q4。**由此新增一个更优解法（方案 D，建议评估）**：见下 |

> **用例 37 是一个真实的歧义**：`DataScopeSnapshot.departmentIds` 是**部门 id 列表**
> （不是路径列表）。因此 `ProjectVisibilityResolver` **必须自己把 id 转成路径前缀**，
> 而它**不知道部门的完整路径**（`/1/5/` 里的 `/1/` 是父链）。
>
> 两种可能的解法：
>
> | 方案 | 做法 | 问题 |
> |---|---|---|
> | A | 只用 `/5/` 作为前缀 | 若成员的 `department_path` 是 `/1/5/`（完整路径），`LIKE '/5/%'` **匹配不到**！ |
> | **B（本稿）** | 前缀写成 `'%/' + id + '/%'` 的**中缀匹配** | 无法走索引（前导通配符）——但 `department_path` 的**每一段都是某个部门 id**，因此 `%/<id>/%` 能正确匹配 `/1/5/` 与 `/1/5/9/`，且不会误匹配 `/1/50/` |
> | C | 让 M03 在快照里返回**完整路径**而不是 id | 需要改 M03 的 `DataScopeSnapshot`（**记为改进项**） |
> | **D（已查证后可用的新解法，建议评估）** | 用 M02 的 `DepartmentSnapshot.path` 查出根部门自身的路径（如 `/1/5/`），前缀写成 `'/1/5/%'` | **前导无通配符 → 可走索引**。代价：需在解析可见性时调一次 M02（可缓存）。依据：`DepartmentSnapshot.java:14,27` 与 `OrganizationQueryFacade.listDepartments`（`:61`），见 `10-open-questions.md` Q4 |
>
> **本稿选 B**（`10-open-questions.md` Q4 查证后**建议改选 D**——D 既保留了 B 的正确性，
> 又恢复了索引可用性；B 的「两段式缩范围」在成员数增长后会成为瓶颈）。
> 无论选 B 还是 D，`03-database-design.md` §6 的索引说明都需保留：
> `idx_project_member_dept_path` 用的是 `varchar_pattern_ops`，
> **对 `LIKE '%/5/%'` 这种前导通配符无效**（对 D 的 `LIKE '/1/5/%'` 则有效）。
> **这条必须在编码时用 `EXPLAIN` 验证**（§3.3）。

### 2.3 `ProjectCodePolicy`

| # | 用例 | 输入 | 期望 |
|---|---|---|---|
| 38 | 合法编码 | `PRJ` | 通过 |
| 39 | 单字符编码 | `A` | **拒绝**（正则要求 `{1,9}` 即长度 2–10） |
| 40 | 最短合法 | `AB` | 通过 |
| 41 | 最长合法（10 字符） | `ABCDEFGHIJ` | 通过 |
| 42 | 超长（11 字符） | `ABCDEFGHIJK` | 拒绝 `PROJECT_CODE_INVALID` |
| 43 | 小写 | `prj` | 归一为 `PRJ` 后通过（与现有值对象、02领域模型及04 API约定一致） |
| 44 | 含连字符 | `PRJ-1` | 拒绝 |
| 45 | 含空格 | `PRJ 1` | 拒绝 |
| 46 | 首字符是数字 | `1PRJ` | 拒绝 |
| 47 | 纯数字 | `123` | 拒绝 |
| 48 | 含中文 | `项目` | 拒绝 |
| 49 | `null` / 空白 | `""` | 拒绝 `PROJECT_CODE_INVALID` |
| 50 | 前后空白 | `" PRJ "` | 去首尾空白后得到 `PRJ` 并通过 |

2026-10-28 时效性同步：旧用例43/50要求拒绝，与 `ProjectCode`、`ProjectCodePolicy`、
已有 `ProjectLifecyclePolicyTest`、02领域模型§2.2/§9.5及04创建API约定冲突。
以现有代码和契约为依据：先trim及Locale.ROOT大写归一，再按格式校验；本次仅修正文档，不改变生产行为。
`normalize` 本身不校验格式；`parse` 委托值对象完成归一和校验，二者都不查重。

`ProjectCodePolicyTest` 另直接验证 `requireUnique`：创建时排除ID为null、占用/未占用、
非null排除ID透传及仍按仓储结果拒绝、不同租户及不同编码逐次查询、仓储异常原样传播。
生产创建入口使用null，非null用例仅守现有策略接口，不表示允许修改项目编码。
这些是仓储入参与领域判定的单元测试，不证明SQL租户过滤、排除自身SQL或并发唯一索引；
真正唯一性仍依赖库层约束，不将友好查重当作并发保证。

### 2.4 `ProjectLifecyclePolicy`

| # | 用例 | 场景 | 期望 |
|---|---|---|---|
| 51 | 活跃项目可写 | `status = ACTIVE` | 通过 |
| 52 | 归档项目不可写 | `status = ARCHIVED` | 抛 `PROJECT_ARCHIVED` |
| 53 | 归档项目可读 | `status = ARCHIVED`，调用读校验 | 通过 |
| 54 | 归档已归档的项目 | `status = ARCHIVED`，调 `archive()` | 抛 `PROJECT_ARCHIVED`（不是「幂等成功」——重复归档是客户端错误） |
| 55 | 恢复未归档的项目 | `status = ACTIVE`，调 `unarchive()` | 抛 `PROJECT_NOT_ARCHIVED` |
| 56 | 归档 / 恢复的状态迁移矩阵 | 全部 4 种组合 | 只有 `ACTIVE → ARCHIVED` 与 `ARCHIVED → ACTIVE` 合法 |

### 2.5 `ProjectCustomFieldValidator`

| # | 用例 | 场景 | 期望 |
|---|---|---|---|
| 57 | 字段定义不存在 | `fieldId = 999` | 抛 `PROJECT_CUSTOM_FIELD_UNKNOWN` |
| 58 | 字段定义不属于 `project` | 定义是 `entityType = "task"` | 抛 `PROJECT_CUSTOM_FIELD_UNKNOWN`（**不能跨实体类型取字段**） |
| 59 | 字段已停用 | `enabled = false` | 抛 `PROJECT_CUSTOM_FIELD_DISABLED` |
| 60 | 必填字段缺失 | 定义 `required = true`，未提供 | 抛 `PROJECT_CUSTOM_FIELD_REQUIRED_MISSING` |
| 61 | 类型不匹配（`number` 字段给文本） | `"abc"` | 抛 `PROJECT_CUSTOM_FIELD_TYPE_MISMATCH` |
| 62 | `select` 字段的值不在选项内 | `"无效选项"` | 抛 `PROJECT_CUSTOM_FIELD_TYPE_MISMATCH` |
| 63 | **`server` 类型字段** | 定义 `type = "server"` | 抛 `PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE`（M10 未交付） |
| 64 | **`user` / `department` / `project` 的引用校验** | 引用一个不存在的 id | 抛 `PROJECT_CUSTOM_FIELD_REFERENCE_INVALID` |
| 65 | **敏感值形态检测** | 值是 `AKIA...`（AWS Key 形态） | 抛 `PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE`（**拒绝写入**，§57） |
| 66 | 敏感值形态检测（`-----BEGIN PRIVATE KEY-----`） | — | 拒绝 |
| 67 | 正常文本含「password」字样 | `"用于 password 重置的说明"` | **允许**（形态检测不是关键词匹配——误报会让用户无法写正常文本） |
| 68 | 超长取值 | 超过字段定义的长度上限 | 抛 `PROJECT_CUSTOM_FIELD_TYPE_MISMATCH` |
| 69 | **未知字段 id**（定义里没有的 id） | 整体替换时传入 `fieldId = 999` | 拒绝（**整体替换不允许「顺便创建字段」**） |

> **用例 65–67 的边界是刻意设计的**：M05 的脱敏是「**键值形态**」匹配（`password: xxx`），
> 而 M06 的拒绝是「**凭据形态**」匹配（`AKIA...`、私钥块、JWT 的三段式）。
> **两者的判据不同是刻意的**：
> M05 面对的是「任意 detail 文本」，只能用宽泛的键值规则；
> M06 面对的是「租户填写的业务字段值」，**必须更精确**——误报会让正常业务无法录入。
> **共用的部分**：`SensitiveValueRedactor`（M05 已实现）~~能否复用**需查证**~~ **已查证（2026-09-18）：它在 `com.nexora.audit.domain.service` 包内 → 不可跨模块引用（架构测试会拦）→ M06 必须自己实现**（`10-open-questions.md` Q12）。

### 2.6 值对象与其它

| # | 用例 | 期望 |
|---|---|---|
| 70 | `ProjectRole.atLeast` 的传递性 | `OWNER.atLeast(MEMBER) && MEMBER.atLeast(VIEWER)` |
| 71 | `ProjectName` 的空白校验 | `"   "` 拒绝 `PROJECT_NAME_INVALID` |
| 72 | `ProjectName` 的长度上限 | 超长拒绝 |
| 73 | `DateRange`（迭代起止）的 `start > end` | 拒绝 `PROJECT_CYCLE_DATE_INVALID` |
| 74 | `DateRange` 的 `start == end`（单日迭代） | **允许**（单日迭代是合法的，如「一天的故障复盘」） |
| 75 | `ViewLayout` 的未知取值 | 拒绝 `PROJECT_VIEW_LAYOUT_INVALID` |
| 76 | `ViewFilter` 的 JSON 合法性校验 | 非法 JSON 拒绝 `PROJECT_VIEW_FILTER_INVALID` |
| 77 | `ViewFilter` 的超长 | 拒绝 |
| 78 | `ProjectLabelColor` 的 `#RRGGBB` / `#RGB` | 允许 |
| 79 | `ProjectLabelColor` 的 `red` / `#GGGGGG` | 拒绝 `PROJECT_LABEL_COLOR_INVALID` |
| 80 | 文档链接 URL 的 scheme 校验 | 只允许 `http` / `https`（`javascript:` / `file:` / `data:` 拒绝） |
| 81 | `ProjectStatus` 与 `archived` 布尔的一致性 | 两者必须同步（`03-database-design.md` 的 `ck_project_archived_consistency`） |

### 2.7 枚举与库层 `CHECK` 的一致性守卫（用例 82–97，**已实现**）

> **为什么单列一节**：M06 有**六条「同一条业务规则在库层与领域层各写一遍」**——
> 项目编码 / 标签编码 / 标签颜色 / 文档链接协议 / 三条「状态 ⇔ 时间戳」双向条件 /
> 成员离开原因的豁免式约束。任一处漂移只有两个方向：
> **领域层松、库层严 ⇒ 用户拿到 500**；领域层严、库层松 ⇒ 合法输入被 400。
> 前者是本组要挡的主要风险，而它**只有真实数据库能发现**，单测看不出来。

落点：`src/test/java/com/nexora/project/domain/model/ProjectEnumConsistencyTest.java`（16 项）。
做法：`getResourceAsStream` 读三个迁移 → 按 `CONSTRAINT <名>` 截块 → 用正则取
`IN (...)` / `= 'X'` / `~ '正则'` / `BETWEEN` / `LIKE '前缀%'` → 与枚举或值对象比对。

| # | 断言（= 一个测试方法） | 手法 |
|---|---|---|
| 82 | `ProjectCode.FORMAT` ≡ `ck_project_code_format` | 探针等价（13 串）+ 归一单独钉住 |
| 83 | `LabelCode.FORMAT` ≡ `ck_project_label_code_format`，且与项目编码**大小写相反** | 探针等价（15 串）+ 两条正则不相等 |
| 84 | `LabelColor.FORMAT` ≡ `ck_project_label_color_format` | 探针等价（11 串）+ 归一为大写后仍被库层接受 |
| 85 | `DocLinkUrl.ALLOWED_SCHEMES` ≡ `ck_project_doc_link_url_scheme`；库层放行 `http://` 而值对象拒绝（**刻意不对称**） | 白名单 4 串 + 黑名单 6 串 + 方向断言 |
| 86 | `ProjectStatus` ≡ `ck_project_status`（两态）+ `readOnly()` 只对 `ARCHIVED` 为真 | 集合相等 |
| 87 | `ck_project_archived_consistency` 放行的状态 == `readOnly()` 为真的状态；`archive()` 正向 + 两个反向 | 取 `= 'ARCHIVED'` 反查枚举 + 三条构造 |
| 88 | `ProjectRole` ≡ `ck_project_member_role`，且**等级两两不同**（全序） | 集合相等 + `atLeast` 双向互推 |
| 89 | `MemberStatus` ≡ `ck_project_member_status` | 集合相等 |
| 90 | `CycleStatus` ≡ `ck_project_cycle_status`，且**终态集合 == 关闭一致性放行的状态** | `terminal()` 推导后与 `= 'COMPLETED'` 比对 |
| 91 | 迭代关闭双向条件 + `COMPLETED` 不可回退 | 三条构造 + `reopen()` 必抛 |
| 92 | 里程碑 `COMPLETED` **可回退**（与迭代刻意相反），双向条件与 `ck_project_milestone_completed_consistency` 一致 | 同一字面量、相反语义 |
| 93 | `ViewLayout` ≡ `ck_project_view_layout`（五种） | 集合相等 |
| 94 | 成员离开双向条件（`INACTIVE` ⇔ `leftAt` 有值）+ `rejoin()` 一起清空 | 正向 + 两个反向 |
| 95 | 离开原因的**豁免状态** == `ck_project_member_left_reason` 里放行的那个；原因集合 ≡ `MemberLeftReason` | 取 `= 'ACTIVE'` 反查枚举 + 两侧同向验证 |
| 96 | 部门快照「要么都有、要么都没有」+ 路径必须首尾带斜杠（`/1/5` 会命中 `/1/50/`） | `DepartmentRef.of` 四种组合 + `contains()` |
| 97 | 排序序号 `>= 0` 与两条 `ck_project_*_sort_order` 同向；标签表的同类校验**只在领域层** | 解析下界 + 三个聚合各一条 |

#### ⚠️ 两个必须记住的判据坑

1. **`~` 是包含匹配，`matches()` 是整串匹配**。其余约束的正则自带 `^...$`，两种调用等价；
   而 `ck_project_doc_link_url_scheme` 写的是 `~* '^https?://'`（**没有结尾锚点**）——
   用 `matches()` 会把 `http://example.com/a` 判成「库层拒绝」，得出与事实相反的结论。
   本测试对该约束改用 `find()`，并在 `assertProbesAgree` 的注释里写明「它只适用于自带锚点的正则」。
2. **探针等价必须先扣掉「归一」**。`ProjectCode` 与 `LabelColor` 在构造时归一
   （去空白 + 转大写），库层看到的是归一后的值。把 `"nex"` 放进探针列表会得到**假红**
   （领域放行、库层拒绝）——那不是漂移，是归一在生效。归一本身用**另一条断言**单独钉住。

#### 变异验证（16 次，全部报红；每次定向还原并核对 `git diff --stat -- src/main` 为空）

| 变异 | 报红的断言 |
|---|---|
| `ProjectCode` 长度下界 1→2 | 82 |
| `LabelCode` 长度上界 63→62 | 83 |
| `LabelColor` 位数 6→5 | 84 |
| `DocLinkUrl` 白名单加 `ftp` | 85 |
| `ProjectStatus.readOnly()` 指向 `ACTIVE` | 86 + 87 |
| `Project` 归档双向条件取反（`!=` → `==`） | 87 |
| `ProjectRole.MEMBER(2)` → `MEMBER(3)`（撞 OWNER 等级） | 88 |
| `CycleStatus.terminal()` 指向 `ACTIVE` | 90 + 92 |
| `ProjectCycle` 关闭双向条件取反 | 91 |
| 里程碑 `reopen` 改成拒绝已完成 | 92 |
| `ViewLayout` 多加 `GANTT` | 93 |
| 成员离开原因校验改为反向（`== null` → `!= null`） | 94 + 95 |
| `DepartmentRef.of` 不再拒绝空白路径 | 96 |
| `ProjectLabel` 排序校验方向取反（`< 0` → `> 0`） | 97 |
| **迁移** `V602` 移除 `ck_project_view_layout` 的 `'TABLE'` | 93 |
| **迁移** `V600` 移除 `ck_project_member_left_reason` 的 `'DISABLED'` | 95 |

> **变异独立性证据**：`readOnly()` / `terminal()` / 离开原因三处变异各红 **2 条**
> （各自的集合用例 + 各自的双向条件或豁免用例），**其余 14 条保持绿**——
> 说明每条断言盯着自己的那一条规则，没有靠「整体一起红」蒙对。

---

## 3. 集成测试

### 3.1 数据库策略

| 项 | 内容 |
|---|---|
| 基类 | `AbstractIntegrationTest`（`@SpringBootTest` + `@ActiveProfiles("integration")` + `@Import(TestcontainersConfiguration.class)` + `@Tag("integration")`） |
| 数据库 | Testcontainers 启动的 PostgreSQL（与生产同版本） |
| 事务 | 沿用 M01–M05 的做法：用例级 `@Transactional` 回滚 |
| **例外** | **§3.6 的并发用例不能加 `@Transactional`**——它需要真实的两个并发事务，而外层事务会让「另一个事务看不到未提交的数据」从而让用例失去意义 |
| 迁移 | Flyway 在容器启动时跑全部迁移（含 V600–V602） |

### 3.2 `department_path` 前缀匹配（**安全关键，本模块最重要的集成用例集**）

**背景**：`05-permission-matrix.md` §7.4 的「坑一」——少一个尾斜杠就是跨部门越权。

**数据构造**（每个用例都基于这棵部门树）：

```text
部门 1  总部            path = /1/
├── 部门 5   研发        path = /1/5/
│   ├── 部门 9   后端     path = /1/5/9/
│   └── 部门 50  前端     path = /1/5/50/      ← 注意：50 是 5 的**子部门**
└── 部门 50  市场        path = /1/50/        ← 注意：50 也是**部门 5 的子部门**的编号冲突？
```

> ⚠️ **部门 id 全局唯一**，所以「部门 5 下有一个部门 50」与「总部下有一个部门 50」不能同时存在。
> **因此测试数据必须避免 id 的数字前缀冲突**，用真实的层级：

```text
部门 5   研发        path = /5/
├── 部门 50  后端      path = /5/50/
└── 部门 51  前端      path = /5/51/
部门 500  市场        path = /500/        ← **这是关键**：'5' 是 '500' 的数字前缀
```

| # | 用例 | 数据范围 | 断言 |
|---|---|---|---|
| 82 | **前缀不误匹配（核心回归）** | `DEPARTMENT_AND_SUB + [5]` | 看得见「成员在部门 5 / 50 / 51」的项目；**看不见「成员在部门 500」的项目** |
| 83 | 自身部门 | `DEPARTMENT + [5]` | 看得见「成员恰在部门 5」的项目 |
| 84 | `DEPARTMENT` 不展开子树 | `DEPARTMENT + [5]` | **看不见**「成员只在部门 50」的项目（50 是 5 的子部门，但 `DEPARTMENT` 不展开） |
| 85 | `DEPARTMENT_AND_SUB` 展开子树 | `DEPARTMENT_AND_SUB + [5]` | **看得见**「成员只在部门 50」的项目 |
| 86 | 多根部门 | `DEPARTMENT_AND_SUB + [5, 500]` | 两者的成员都能看见 |
| 87 | **`DEPARTMENT` 空集合** | `DEPARTMENT + []` | 列表**为空**（不是全部） |
| 88 | `ORGANIZATION` 空集合 | `ORGANIZATION + []` | 列表**为全部**（§7.3 D8） |
| 89 | 深层子树 | 部门 5 下加 `52` → `53`（`/5/52/53/`） | `DEPARTMENT_AND_SUB + [5]` 看得见部门 53 的成员 |
| 90 | 成员**同时**在多个部门（若支持） | 成员的 `department_id` 是主部门 | 按主部门判定（**已查证：一人可属多部门，主部门由 `is_primary` 部分唯一索引保证至多一个**；`10-open-questions.md` Q15） |
| 91 | 部门移动后 | 部门 50 从 `/5/50/` 移到 `/500/50/` | 刷新后，`DEPARTMENT_AND_SUB + [5]` **看不见**原部门 50 的成员；`[500]` **看得见** |
| 92 | 部门移动的前缀替换不误伤 | 部门 5 下同时有 `50` 与 `500` | 移动 `5` 时，`/5/500/` **不应**被误改为 `/新/500/` 之外的错误路径（`06-event-contract.md` §4.2.3 的第二个陷阱） |

> **用例 82 与 92 是本模块的「越权回归测试」**。
> 它们的价值在于：**没有它们，代码看起来完全正常**——
> `LIKE '/5%'` 在只有部门 5 的测试数据下行为与 `LIKE '/5/%'` 完全一致。

### 3.3 查询计划断言（`EXPLAIN`）

| # | 用例 | 断言 |
|---|---|---|
| 93 | 项目列表（`mode = ALL`） | 走 `idx_project_tenant_status` 或 `idx_project_tenant_org`，**不出现 `Seq Scan on project`** |
| 94 | 项目列表（`mode = ORGANIZATION`） | 走 `idx_project_tenant_org` |
| 95 | 项目列表（`mode = DEPARTMENT`，`department_id = 5`） | `project_member` 上出现 `Index Scan` 或 `Bitmap Index Scan`（用 `idx_project_member_department`） |
| 96 | 项目列表（`mode = DEPARTMENT`，**只有路径前缀**） | **允许 `Seq Scan on project_member`**，但断言**行数上限**（见 §3.3.1） |
| 97 | 分页查询的 `total` 与 `items.size()` 一致 | 断言相等（**若在 Java 里过滤，`total` 会是全量**——§3.9 用例 116 是同一件事的 API 层版本） |

**实现方式**：在测试里执行 `EXPLAIN (FORMAT JSON) <SQL>` 并断言计划节点的类型。
**用 `FORMAT JSON` 而不是文本**：文本格式在不同 PostgreSQL 小版本间会变，JSON 的结构更稳定。

#### 3.3.1 用例 96 的「允许 Seq Scan 但断言行数上限」

```text
EXPLAIN (ANALYZE, FORMAT JSON)
SELECT ... FROM core.project p
WHERE p.tenant_id = ?
  AND EXISTS (SELECT 1 FROM core.project_member m
              WHERE m.tenant_id = p.tenant_id AND m.project_id = p.id
                AND m.member_status = 'ACTIVE'
                AND m.department_path LIKE '%/5/%')
```

| 断言 | 内容 | 理由 |
|---|---|---|
| 计划可接受 | `Seq Scan on project_member` **允许**（前导通配符无法走索引） | 强行要求走索引会导致「为了通过测试而建无效索引」 |
| **行数上限** | `project_member` 的扫描行数 < 50,000 | 这是**护栏**：超过说明数据量已不适用「全表扫描」方案，必须推动 §2.2 用例 37 的方案 C（让 M03 返回完整路径） |
| 断言方式 | `EXPLAIN (ANALYZE)` 的 `Plan.Actual Rows` | 需要 `ANALYZE`（真实执行），因此该用例的数据量要小（避免测试变慢） |

> **这是本稿唯一一条「允许不最优」的性能断言**。
> 写下来的目的是**把「技术债的阈值」变成可执行的**——
> 否则「全表扫描」会在数据量增长后静默变成事故，而没人知道阈值在哪。

### 3.4 跨租户隔离（**安全关键**）

| # | 用例 | 断言 |
|---|---|---|
| 98 | 租户 A 的用户查租户 B 的项目 | 404 `PROJECT_NOT_FOUND` |
| 99 | 租户 A 的用户按编码查租户 B 的项目编码 | 租户 B 的项目**不可见**（编码查重只在租户内） |
| 100 | **两个租户可以用相同的项目编码** | 都能创建成功（`uk_project_code (tenant_id, code)`） |
| 101 | 租户 A 的用户把租户 B 的员工加进自己的项目 | 抛 `PROJECT_MEMBER_EMPLOYEE_NOT_FOUND` |
| 102 | 租户 A 的用户把项目归属到租户 B 的企业 | 抛 `PROJECT_ORGANIZATION_NOT_FOUND` |
| 103 | **仓储层：不提供不带 `tenantId` 的方法** | 架构测试断言（§4.1 用例 124） |

### 3.5 数据范围六种取值的端到端

**构造固定的数据集**（一个租户内）：

```text
企业 A（id=10）                    企业 B（id=11）
├── 部门 5  研发                    └── 部门 7  销售
│   ├── 部门 50 后端
│   └── 部门 51 前端

项目：
  P1  归属 A，成员：员工 88（部门 5）    创建者：用户 42    负责人：员工 88
  P2  归属 A，成员：员工 89（部门 50）   创建者：用户 43    负责人：员工 89
  P3  归属 B，成员：员工 90（部门 7）    创建者：用户 42    负责人：员工 90
  P4  归属 A，成员：（无）              创建者：用户 42    负责人：（无）← 见用例 110
```

| # | 数据范围（用户 42） | 期望可见项目 | 说明 |
|---|---|---|---|
| 104 | `ALL` | P1, P2, P3, P4 | — |
| 105 | `ORGANIZATION + [10]` | P1, P2, P4 | 归属企业 A |
| 106 | `ORGANIZATION + [11]` | P3 | — |
| 107 | `ORGANIZATION + []` | P1, P2, P3, P4 | **空集合 = 全部**（D8） |
| 108 | `DEPARTMENT + [5]` | P1 | 成员恰在部门 5 |
| 109 | `DEPARTMENT_AND_SUB + [5]` | P1, P2 | 部门 5 及子树（含 50、51） |
| 110 | `DEPARTMENT + [7]` | P3 | 部门 7 的成员 |
| 111 | `SELF`（用户 42） | **P1, P3, P4** | ① P4 是「我创建但无成员」（`created_by` 分支）；② P1/P3 是「我参与」（`m.user_id` 分支）；③ **P2 不可见**（我不是成员、不是创建者、不是负责人） |
| 112 | `SELF`（用户 42，且他是 P1 的负责人） | 含 P1（`lead_employee_id` 分支） | 需构造「用户 42 同时是员工 88」的场景 |
| 113 | `DEPARTMENT + []` | **空** | — |
| 114 | 用户不存在（`Optional.empty()`） | **空** | — |

> **用例 111 是本模块最容易漏的一条**：`SELF` 有**三个分支**（`lead_employee_id` / `created_by` / `m.user_id`），
> 少任何一个都会产生「用户看不见自己刚创建的项目」这类**看起来像 Bug 但不会报错**的故障。
> **三个分支必须各有一个用例**（111 覆盖 `created_by` 与 `m.user_id`，112 覆盖 `lead_employee_id`）。

### 3.6 并发：最后一个负责人（**本模块特有的并发用例**）

**为什么这是本模块最需要测的并发场景**：它是一个**集合级不变式**（「OWNER 集合大小 ≥ 1」），
而 M01–M05 的对象都只有「单行不变式」（状态机、唯一约束）。

```text
初始状态：项目 P1 有 2 个 ACTIVE OWNER（成员 M1、M2）

并发请求 A：移除 M1        ← 事务 A
并发请求 B：移除 M2        ← 事务 B

若实现是「先查 count，再删」：
  事务 A：count = 2 → 允许 → 删 M1
  事务 B：count = 2 → 允许 → 删 M2
  → **P1 变成 0 个 OWNER**（不变式被破坏）
```

| # | 用例 | 实现 | 断言 |
|---|---|---|---|
| 115 | **并发移除两个负责人** | 两个线程（`CountDownLatch` 同步起点）+ 各自独立事务（**不能用 `@Transactional`**） | 恰好一个成功、一个抛 `PROJECT_LAST_OWNER_REMOVAL`；**最终 OWNER 数 = 1** |
| 116 | 并发「移除」与「降级」 | 同上 | 同上 |
| 117 | 并发「移除 M1」与「提升 M3 为 OWNER」 | 同上 | **两者都成功**（提升不破坏不变式），最终 OWNER 数 = 2 |
| 118 | 并发「移除 M1」与「归档项目」 | 同上 | 归档成功 + 移除成功（两者不冲突） |

**实现方案（决策 D137）**：`ProjectMemberRepository.countActiveOwnersForUpdate(tenantId, projectId)`
用 `SELECT ... FOR UPDATE` 锁住该项目的成员行（`02-domain-model.md` §10）。

| 方案 | 做法 | 代价 |
|---|---|---|
| **A（本稿）** | `SELECT ... FOR UPDATE` 锁成员行，在锁内 count + 删 | 需要真实并发测试（不能用 `@Transactional` 回滚，需手工清理） |
| B | 用 `project.version` 乐观锁（每次成员变更都 `UPDATE project SET version = version + 1`） | 会把「成员变更」与「项目基本信息变更」耦合到同一个版本号——两者互相冲突，用户会频繁收到 409 |
| C | 数据库约束（如「每个项目至少一个 OWNER」的部分唯一索引 / 触发器） | PostgreSQL 无法用唯一索引表达「至少一个」；触发器把业务规则下沉到库，难以测试 |

**测试注意**：用例 115–118 需要在 `@AfterEach` 里**手工清理**数据（因为不用事务回滚），
且要设 `@Timeout`（避免死锁时测试挂起）。**死锁是预期内的可能结果**——若两个事务以不同顺序锁行，
PostgreSQL 会检测死锁并让其中一个失败（`40P01`）。**实现必须保证锁的顺序一致**（都先锁 `project` 行再锁成员行）。

### 3.7 乐观锁

| # | 用例 | 断言 |
|---|---|---|
| 119 | 用旧 `version` 更新项目 | 抛 `PROJECT_CONCURRENT_MODIFICATION`（409） |
| 120 | 用正确 `version` 更新 | 成功，`version` +1 |
| 121 | 并发两次更新（同一 `version`） | 一个成功、一个 409 |
| 122 | **成员变更是否影响 `project.version`** | **不影响**（见决策 D138）——成员表有自己的并发控制（§3.6） |

> **决策 D138**：`project.version` **只保护 `project` 表自身的字段**。
> 若成员变更也 +1，会让「A 在改项目名、B 在加成员」互相冲突——而这两件事**完全无关**。
> **代价**：`version` 不能作为「项目整体版本」（不能用它做 ETag 缓存）。**本阶段不需要 ETag**。

### 3.8 归档的只读语义

| # | 用例 | 断言 |
|---|---|---|
| 123 | 归档后 `GET /projects/{id}` | 200 |
| 124 | 归档后 `GET /projects/{id}/members` / `cycles` / `milestones` / `labels` / `views` / `custom-fields` / `doc-links` | 全部 200 |
| 125 | 归档后所有写接口 | **409 `PROJECT_ARCHIVED`**（**不是 403**——调用者确实有权限，是对象状态不允许，`05-permission-matrix.md` §6.6） |
| 126 | **归档 + `VIEWER` 角色写** | **409**（不是 403）——顺序验证：状态检查在角色检查之前（`05-permission-matrix.md` §6.2 用例 17） |
| 127 | 归档后 `POST /unarchive` | 200 |
| 128 | 未归档时 `POST /unarchive` | 409 `PROJECT_NOT_ARCHIVED` |

### 3.9 库层约束（安全兜底）

| # | 用例 | 断言 |
|---|---|---|
| 129 | 同租户重复项目编码 | 唯一约束 `uk_project_code` 报错 |
| 130 | 同项目重复成员 | 唯一约束 `uk_project_member` 报错 |
| 131 | 同项目两个 `ACTIVE` 迭代 | 部分唯一索引 `uk_project_cycle_active` 报错 |
| 132 | 同项目重复标签编码 | 唯一约束报错 |
| 133 | `organization_id = 0` | `CHECK ck_project_organization_positive` 报错 |
| 134 | `status = 'ARCHIVED'` 但 `archived = false` | `CHECK ck_project_archived_consistency` 报错 |
| 135 | `member_status = 'INACTIVE'` 但 `left_at` 为空 | `CHECK ck_project_member_left_consistency` 报错 |
| 136 | 文档链接的 `url = 'javascript:alert(1)'` | `CHECK ck_project_doc_link_url_scheme` 报错 |
| 137 | 跨租户外键（成员指向别的租户的员工） | **无库层约束**（员工表在 M02 的 `core.organization_employee`，跨表外键会耦合模块）→ 由应用层校验（用例 101） |

> **用例 137 是一条必须写下的「约束缺口」**：`project_member.employee_id` **没有外键**
> （`03-database-design.md` §3 的说明）。理由是跨模块外键会把 M02 的表结构固化进 M06 的迁移。
> **代价**：库层无法阻止「成员指向不存在的员工」。**缓解**：应用层校验 + §3.10 的离职事件订阅。
> **这类「刻意不加的约束」必须在文档里写明**，否则后来的人会以为是遗漏而加上外键。

### 3.10 M02 事件订阅

| # | 用例 | 场景 | 断言 |
|---|---|---|---|
| 138 | `EmployeeResignedEvent` | 员工 88 是所有项目的成员 | 所有相关成员行置 `INACTIVE`，`leftReason = RESIGNED` |
| 139 | **幂等**：重复投递同一事件 | 第二次投递 | 影响 0 行，**不报错** |
| 140 | **离职者是唯一负责人** | `owners = 1` | 成员置 `INACTIVE` + 记 `WARN` + 指标 `project.ownerless` + **不抛异常** |
| 141 | 离职者不在任何项目 | — | 静默返回（不是错误） |
| 142 | `ProjectMemberRemovedEvent(reason = RESIGNED)` 被发布 | 离职处理完成后 | 事件被发布，`reason = RESIGNED` |
| 143 | `EmployeeDepartmentChangedEvent` | 员工换部门 | `department_id` / `department_path` 被覆盖为**新值** |
| 144 | 同事件重复投递 | 第二次 | 写同样的值（幂等） |
| 145 | `DepartmentMovedEvent` | 部门 5 从 `/1/5/` 移到 `/3/5/` | 所有 `department_path LIKE '%/5/%'` 的成员被更新为 `/3/5/...` |
| 146 | **前缀替换不误伤**（`/5/` vs `/50/`） | 同时存在部门 50 与 500 | 移动部门 5 时，部门 50/500 的成员**不受影响** |
| 147 | `OrganizationDisabledEvent` | — | Redis 键 `nexora:project:org:{tenantId}:{orgId}` 被删除 |
| 148 | **订阅方不调用命令服务** | 架构测试 | 见 §4.3 用例 126 |
| 149 | **订阅方不发审计** | 事件处理后 | 审计表**没有**新增记录（`06-event-contract.md` §4.5） |
| 150 | **订阅方不发 `PermissionDeniedEvent`** | — | 架构测试（§4.4） |
| 151 | **`@ApplicationModuleListener` 的线程** | 事件处理时 | 记录 `Thread.currentThread().getName()` 与 `TenantContext.get()`（**回答 `06-event-contract.md` Q5**） |

> **用例 151 是一条「调查型测试」**：它不断言业务行为，而是**回答一个未确认的事实**
> （`@Async` 是否生效）。**这种测试是合法的**——它把「需查证」变成了可重复执行的证据，
> 而不是靠一次性的手工观察。**查证完成后应把它改成正式断言**（断言线程名与租户上下文的具体期望）。

### 3.11 API 层测试（MockMvc）

| # | 用例 | 断言 |
|---|---|---|
| 152 | 创建项目的完整请求 | 201 + `code` / `name` / `organizationId` 正确 |
| 153 | 创建项目的必填校验 | 缺 `name` → 400 |
| 154 | 创建项目的 `organizationId` 不在可见范围 | 403 `FORBIDDEN`（`04-api-contract.md` D65） |
| 155 | 列表的分页与排序 | 默认 `pageSize = 20`、`updated_at DESC` |
| 156 | 列表的 `pageSize = 1000` | 400（超过上限 100） |
| 157 | 列表的 `organizationId` 筛选与数据范围取交集 | 不可见则返回**空**（不是 403，`04-api-contract.md` D64） |
| 158 | 详情不在可见范围 | **404**（不是 403，D58） |
| 159 | 成员列表的 `keyword` 过滤 | 命中姓名或编码（**已查证：M02 无员工搜索接口，故本用例的 `keyword` 由 M06 在自己的成员列表上过滤，不依赖 M02**；`10-open-questions.md` Q8） |
| 160 | 批量加成员的**整批失败** | 其中一个员工无效 → 全部不加入（D63） |
| 161 | 移除成员的二次确认 | 无 `confirmed` → 428 `CONFIRMATION_REQUIRED` |
| 162 | 归档的二次确认 | 无 `confirmed` → 428 |
| 163 | 恢复归档**不需要**二次确认 | 无 `confirmed` → 200（D69） |
| 164 | 转移负责人的二次确认 | 无 `confirmed` → 428 |
| 165 | 自定义字段的整体替换 | 传 2 个字段（定义有 3 个）→ 第 3 个被清空（**整体替换语义**） |
| 165a | **空 `values` 表示不修改**（2026-10-28 补） | 传 `{}` / `null` → 不写库、已有取值保留、不触发必填校验。与 M07 同语义；原先当「清空全部」会绕过必填并删光取值 |
| 166 | 自定义字段的敏感值 | 400 `PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE` |
| 167 | **降级响应形状** | 组织模块不可用时，`GET /projects` 返回 200 + `data.degradations` 含 `ORGANIZATION_NAME`（`04-api-contract.md` §1.6） |
| 168 | **写接口在依赖不可用时** | 503 `PROJECT_ORGANIZATION_UNAVAILABLE`（**不是降级成功**） |
| 169 | 模块禁用时的读 | 200（`ModuleGuardInterceptor` 读放行） |
| 170 | 模块禁用时的写 | 503 `MODULE_DISABLED` |
| 171 | **可见性过滤在 SQL 里**（§3.3 用例 97 的 API 版本） | 分页 `total` 与 `items.length` 一致 |
| 172 | 统计接口只含 M06 数据 | 响应**不含** `taskCount` 字段（D68） |
| 173 | 审计 `detail` 含 `asRole` | 治理者归档 → 审计详情含 `"asRole": "GOVERNOR"` |
| 174 | **一次 403 只产生一条 `PermissionDeniedEvent`** | 断言事件计数 = 1（防 M06 重复实现审计） |

### 3.12 自定义字段编排（跨模块）

| # | 用例 | 断言 |
|---|---|---|
| 175 | 读取自定义字段 | 走 M04 的 `CustomFieldFacade.definitions` / `.values`（**只读**） |
| 176 | 写入自定义字段 | 走 M04 的**新增写入 Facade**（`01-module-design.md` D5）——**若 M04 未提供，该用例失败**（这是「依赖未满足」的显式信号） |
| 177 | M04 不可用时的读 | 降级：自定义字段区块隐藏 + `degradations` 含 `CUSTOM_FIELD` |
| 178 | M04 不可用时的写 | 503 `PROJECT_DEPENDENCY_UNAVAILABLE` |
| 179 | 字段定义停用后 | 已存的取值仍可读（不删除数据），但不能再写（`PROJECT_CUSTOM_FIELD_DISABLED`） |

> **用例 176 是一条「前置条件测试」**：它显式依赖 M04 的改动。
> **若 M04 未改，这条用例会红**——这正是我们想要的：让「跨模块依赖未满足」变成 CI 上的红灯，
> 而不是运行时的 500。

### 3.13 降级矩阵

**三类降级的完整覆盖**（`01-module-design.md` §4.6.3 的矩阵）：

| 降级类型 | 模拟方式 | 期望 |
|---|---|---|
| **模块被禁用** | `nexora.modules.organization.enabled = false` | 读放行 + 降级；写 503 |
| **Facade Bean 缺失** | `@MockBean` 移除 / `ObjectProvider` 为空 | 读降级（企业名显示 `企业 #10`）；写 503 |
| **调用失败**（超时 / 异常） | Mock 抛异常 | 读降级；写 503 |

| # | 用例 | 断言 |
|---|---|---|
| 180 | 组织模块禁用时列表 | 200 + `degradations = ["ORGANIZATION_NAME", "EMPLOYEE_NAME"]` |
| 181 | 组织模块禁用时创建项目 | 503 `PROJECT_ORGANIZATION_UNAVAILABLE` |
| 182 | 组织模块禁用时归档项目 | **200**（归档不需要组织数据）——**降级要按接口的实际依赖精确判定**，不能一刀切 |
| 183 | 组织模块禁用时移除成员 | **200**（移除不需要组织数据） |
| 184 | 降级方向必须指向「更严更少」 | 断言降级时**不会**出现「因为查不到员工所以放行」这类反向行为 |
| 185 | 降级必须可见 | 断言 `degradations` 非空（**不允许静默降级**） |

> **用例 182/183 揭示了一条容易被忽略的规则**：降级判定必须**按接口的实际依赖**，
> 而不是「只要 M02 不可用就全部 503」。
> 归档项目只需要 `project` 表的数据；把它也 503 会让「组织模块故障」升级为「整个项目模块不可用」。
> **这条规则必须写在降级适配器的实现里**（`OrganizationFacadeAdapter` 的每个方法各自判定）。

---

## 4. 架构测试

### 4.1 模块边界（沿用 M02 的模板）

⚠️ **2026-10-27 核实**：本类**长期不存在**（`ModuleArchitectureTest` 只有 5 条**全平台通用**规则，不含本模块的分层纪律与跨模块禁令）⇒ **已补上** `ProjectArchitectureTest`，**22 条全绿**、**红验证已做**（塞一个领域层依赖 `@Component` 的类 ⇒ 报红）。

`ProjectArchitectureTest`（与 `OrganizationArchitectureTest` 同构）：

| # | 规则 | 断言 |
|---|---|---|
| 186 | 其它模块只能依赖 `project.api` 与 `project.domain.event` | `noClasses().that().resideInAPackage("com.nexora..").and().resideOutsideOfPackage("com.nexora.project..").should().dependOnClassesThat(Project内部实现)` |
| 187 | 领域层不得依赖框架 | `domain..` 不得依赖 Spring / MyBatis |
| 188 | `api` 包不得依赖领域实体 | 只能暴露快照 |
| 189 | 领域层不得依赖适配层 | 依赖倒置 |
| 190 | 控制器不得触达持久化层 | 不得依赖 Entity / Mapper |
| 191 | 持久化层不得依赖 Web 层 | — |
| 192 | **M06 不得依赖 M02 的内部实现** | 只能依赖 `organization.api` 与 `organization.domain.event`（与 M03 的 `EmployeeResignedListener` 一致） |
| 193 | **M06 不得依赖 M03 的内部实现** | 只能依赖 `iam.api`（`DataScopeSnapshot` / `IamQueryFacade`）与 `core.security`（`PermissionChecker` 端口） |
| 194 | **M06 不得依赖 M04 的内部实现** | 只能依赖 `system.api`（`CustomFieldFacade` / `MenuCatalogFacade`） |
| 195 | **M06 不得依赖 M07/M08/M09** | 依赖方向禁止（`01-module-design.md` §1） |
| 196 | **M06 不得依赖 M05** | M06 的审计走端口，不需要认识 M05 |
| 197 | `com.nexora.project.domain.event` 的 `package-info` 有 `@NamedInterface("events")` | 静态断言（读注解） |
| 198 | `com.nexora.project.api` 的 `package-info` 有 `@NamedInterface("api")` | 同上 |
| 199 | `ApplicationModules.verify()` 通过 | 由 `NexoraModulithTest` 覆盖（M00 已有） |
| 200 | **循环依赖** | `ModuleArchitectureTest.模块之间不得存在循环依赖`（M00 已有）会覆盖 |

### 4.2 注解完整性（**本模块新增的防线**）

| # | 规则 | 断言 |
|---|---|---|
| 201 | **每个控制器方法都有 `@RequiresPermission`** | 遍历 `com.nexora.project.adapter.input.web` 下所有 `@RestController` 的 `@RequestMapping` 方法，断言 `AnnotatedElementUtils.findMergedAnnotation(method, RequiresPermission.class) != null` **或**其所在类有该注解。**白名单显式列出「确实不需要」的方法——当前为空** |

**为什么这是必须的**：

```text
漏写 @RequiresPermission 的后果：
  接口无保护 → 任何登录用户可访问 → **静默越权**
  不报错、不告警、无日志
```

**这条测试的价值不在于「发现漏写」，而在于「让漏写不可能发生」**。
它用**白名单为空**这个事实表达「M06 没有任何不需要权限的接口」——
若将来有人要加一个公开接口，他必须**显式修改白名单**，而修改白名单会在 code review 中被看见。

| # | 规则 | 断言 |
|---|---|---|
| 202 | **注解与文档一致** | 硬编码一张「方法名 → 权限点」的期望表（`05-permission-matrix.md` §5.2 的 27 行），逐条比对。表与代码不一致就红 |

> **用例 202 的期望表就是 `05-permission-matrix.md` §5.2 的机器可读版本**。
> **两份表并存是刻意的**：文档给人看（含理由），测试给 CI 看（只有事实）。
> **不一致时必须改代码或改文档，而不允许改测试**——这条要写进测试类的 Javadoc。

### 4.3 订阅方不得调用命令服务

| # | 规则 | 断言 |
|---|---|---|
| 203 | `adapter.input.event` 包不得依赖 `application.command` | `noClasses().that().resideInAPackage("com.nexora.project.adapter.input.event..").should().dependOnClassesThat().resideInAPackage("com.nexora.project.application.command..")` |

**理由**（`06-event-contract.md` §7.2）：① 会形成「事件 → 命令 → 事件」的潜在环；
② 审计的租户归属会错（`TenantContext` 在异步线程为空）；
③ 命令服务含业务前置（成员上限、归档检查），在系统派生场景下不该拦截。

### 4.4 不发 `PermissionDeniedEvent`

| # | 规则 | 断言 |
|---|---|---|
| 204 | `com.nexora.project..` 不得引用 `com.nexora.iam.domain.event.PermissionDeniedEvent` | `noClasses().that().resideInAPackage("com.nexora.project..").should().dependOnClassesThat().haveFullyQualifiedName("com.nexora.iam.domain.event.PermissionDeniedEvent")` |

**理由**：拒绝的审计埋点只有一处（`PermissionCheckerImpl.require`）。
M06 若发该事件，会造成同一拒绝落两条审计（`05-permission-matrix.md` §10.2）。

### 4.5 不发审计的订阅路径

| # | 规则 | 断言 |
|---|---|---|
| 205 | `adapter.input.event` 包不得引用 `AuditEventPublisher` | 断言（`06-event-contract.md` §4.5：订阅方产生的动作不审计） |

---

## 5. E2E 测试

### 5.1 M06 在 §49 的 E2E 链中的位置

§49 的核心流程：

```text
登录 → 创建企业 → **创建项目** → 创建需求 → 创建任务 → 创建测试用例
     → 添加服务器 → 发现资源 → 创建 Pipeline → 构建 → 发布 → 查看日志 → 查看监控
```

**M06 只负责「创建项目」这一段**，但它是**下游全部环节的前提**（需求/任务/用例都归属项目）。
因此 M06 的 E2E 必须是**「可被下游接续」的**：

| # | E2E | 步骤 | 断言 |
|---|---|---|---|
| 206 | **项目主流程** | 登录（`TENANT_ADMIN`）→ 创建企业 → **创建项目**（填编码、名称、企业、负责人）→ 添加 2 个成员 → 创建迭代 → 创建里程碑 → 创建标签 → 归档项目 | 每一步成功；归档后列表显示「已归档」；所有写按钮禁用 |
| 207 | **只读用户的完整旅程** | 登录（`TENANT_MEMBER`）→ 侧栏可见「项目」→ 打开项目列表 → 打开某项目详情 → 打开成员页 → **看不到任何创建/编辑按钮** | 无 403 弹窗（按钮根本不出现）；页面无报错 |
| 208 | **数据范围收窄的可见性** | 用 `ORGANIZATION + [企业A]` 数据范围的用户登录 → 项目列表**只显示企业 A 的项目** → 直接访问企业 B 的项目 URL → **404 页面**（不是 403） | — |

> **用例 206 的「可被下游接续」含义**：M07/M08 交付后，这条 E2E 会在「创建项目」之后
> **追加**「创建需求 / 任务」的步骤，而**不需要修改 M06 的部分**。
> 因此 M06 的 E2E 要保证「创建完的项目能被按 `projectId` 引用」——
> 即创建后的跳转 URL 是 `/projects/{id}/overview`（含 id），而不是 `/projects`。

### 5.2 明确不做的 E2E

| 不做 | 理由 |
|---|---|
| 完整 §49 链路 | M07–M19 未交付 |
| 并发 E2E（两个浏览器同时移除负责人） | 并发由 §3.6 的集成测试覆盖。E2E 做并发的稳定性差、定位难 |
| 性能 E2E（1000 个项目下的列表响应时间） | 属性能测试，本阶段不做（决策 D146） |

### 5.3 前端降级通道（用例 209–216，2026-10-31 补）

**为什么单开一节**：`04-api-contract.md` §1.6 早在 2026-10-29 就写着
「本节的设计意图（前端必须展示降级提示）**已经在兑现**」—— 那句话只核对了**后端**。
前端到 2026-10-31 才接上：`api.ts` 的四个读接口全用 `api.get`，
`degradations` 在客户端第一层就被丢掉，提示文案由「名称为 `null`」**反推**。

通道上有四段，任一段断掉时其余段的用例都仍然全绿：

```text
后端 Result.success(data, degradations())
  → api-client（信封）  → api.ts 的方法  → 页面接线  → 用户看见
        ↑ 用例 209–212        ↑ 213–215        ↑ 214 / 216
```

| # | 用例 | 断言 | 落点 |
|---|---|---|---|
| 209 | 项目列表能拿到 `degradations` | `projectApi.list()` 返回 `{data, degradations, traceId}` | `api.test.ts` |
| 210 | 「我的项目」能拿到（它返回数组，但**同样有信封**） | `result.data` 是数组，`result.degradations` 非空 | `api.test.ts` |
| 211 | 项目详情能拿到 | 同上 | `api.test.ts` |
| 212 | 成员列表**保持** `api.get` | `"degradations" in result === false`，且 `result.total` 可读 | `api.test.ts` |
| 213 | 两个 `impact` 的文案**必须不同**且都**不是兜底** | 断言各自的专属关键词；断言无一条含「影响标识」 | `project-format.test.ts` |
| 214 | 外壳：有降级时渲染提示条，页面其余部分仍然渲染 | 恰好 1 条 `alert`，含「组织模块当前不可用」；项目名仍在 | `ProjectLayout.test.tsx` |
| 215 | **名称为 `null` 但没有降级记录时不提示** | 0 条 `alert`（与 214 用同一份数据 + 一条降级记录对照） | `ProjectLayout.test.tsx` |
| 216 | 列表页：降级提示与空态**并列**，且「我的项目」读自己的信封 | 降级时提示条与空态同时出现；`?scope=my` 下不拿列表的降级冒充 | `ProjectListPage.test.tsx` |

**变异验证（9 次，9 红）**：

| 变异 | 结果 |
|---|---|
| M1 列表退回 `api.get` | 1 红（209） |
| M2 详情退回 `api.get` | 1 红（211） |
| M3 外壳不渲染提示条 | 2 红（214 / 215 的对照项） |
| M4 外壳把信封当载荷用 | 3 红 |
| M5 列表页不渲染提示条 | 2 红（216） |
| M6 列表页的降级统一读 `listQuery`（`my` 视图也用） | 1 红（216 的 scope 项） |
| M7 两条 `impact` 的文案合并成一条 | 4 红（213 等） |
| M8 丢掉 `hint` | 1 红 |
| M9 去掉去重 | 1 红 |

> **★ 三个必须记住的点**
>
> **① 改 `api.get` → `getEnvelope` 会打断跨模块消费方，`tsc` 会抓到。**
> `useProjectList` 被 M07 / M08 的 `use-visible-projects`、M11 的 `LinkProjectDialog`
> 与本模块的 `ProjectCodeInput` 复用，它们都写 `query.data?.records ?? []`。
> 改成信封后这一句**静默得到 `[]`**（项目选择器永远是空的、不报错）。
> 本轮 `typecheck` 一次报出 4 个文件 6 处 —— **改这一层必须跑 typecheck，
> 不能只跑测试**（测试只覆盖本模块）。
>
> **② 降级态与空态是并列关系。** M02 不可用时后端返回空列表 + `degradations`（不是 503）。
> 只看到空列表就渲染「还没有项目」会让用户以为数据丢了 ——
> 用例 216 因此要求两者**同时**出现。
>
> **③ 「文案互不相同」不够，还要「都不是兜底」。** 兜底文案里带 `dependency` 名，
> 多条兜底彼此也不相同；只比 `new Set(texts).size` 会假绿。
> 必须断言 `texts.filter(t => t.includes("影响标识"))` 为空。

---

## 6. 覆盖率与质量门禁（§50）

| 项 | 要求 | 说明 |
|---|---|---|
| **领域层（`domain`）行覆盖** | **≥ 90%** | 领域层是纯逻辑，可测且必须测 |
| **应用层（`application`）行覆盖** | ≥ 80% | 含编排与事务边界 |
| **适配层（`adapter`）行覆盖** | ≥ 70% | 含 DTO 映射等样板代码 |
| **整体行覆盖** | ≥ 80% | — |
| 架构测试 | **100% 通过** | 任何一条失败禁止合并（§50） |
| 注解完整性（用例 201） | **100% 通过** | 同上 |
| 单元测试 | 全部通过 | — |
| 集成测试 | 全部通过 | — |
| **Checkstyle / Spotless** | 通过 | 沿用 M00–M05 的配置 |
| E2E Smoke | 通过 | 用例 206（主流程）必须通过；207/208 可标记为非阻塞 |

**决策 D143**：覆盖率门禁的**数值**~~沿用 M03/M04 的现有配置（**需查证具体数值**）~~ → **已查证（2026-09-18）：项目未配置任何覆盖率门禁**（`backend/pom.xml` 无 JaCoCo，`frontend/package.json` 无 coverage 阈值）→ **不存在「现有配置」可沿用**。本稿的 `domain ≥ 90%` 是**建议值**，须由评审显式确认；若要引入门禁，建议作为**平台级基建**统一引入（见 `10-open-questions.md` Q14）。

---

## 7. 明确不测试的内容

| 不测试 | 理由 |
|---|---|
| M04 的自定义字段定义管理（增删改） | 属 M04，M06 只消费 |
| M03 的权限判定逻辑（`EffectivePermissionResolver`） | 属 M03。M06 只测「M06 的接口在给定权限集合下的行为」 |
| M02 的部门树维护 | 属 M02 |
| Spring 框架 / MyBatis-Flex 的行为 | 不是本项目的代码 |
| **前端组件的视觉细节**（颜色、间距） | §7 已规定基线，不需要逐像素测试。**但组件的「逻辑」要测**（决策 D141） |
| **`department_path` 的生成逻辑** | 由 M02 生成，M06 只消费（M06 测的是「消费正确」，见 §3.2） |
| `EXPLAIN` 的具体计划文本 | 只断言**计划节点的类型与行数上限**，不断言完整文本（不同 PostgreSQL 小版本会变） |

### 7.1 前端测试的范围（决策 D141）

| 测 | 不测 |
|---|---|
| `PROJECT_PERMISSIONS` 的常量值与后端一致 | 视觉快照（visual regression） |
| 项目角色等级比较（`atLeast`）与后端同序 | 组件样式的具体 CSS |
| `Can` / `ProjectRoleGuard` / `RequirePermission` 的显隐逻辑 | 第三方组件（shadcn/ui）的行为 |
| 降级响应的渲染（`degradations` → 文案映射） | 网络层的重试策略 |
| 错误码 → 文案的映射（§6.2 的五个特有错误态） | 路由跳转的动画 |

**理由**：前端的**安全边界是后端**（前端守卫只是体验）。
因此前端测试的重点是「**显示逻辑与后端契约一致**」，而不是「像素正确」。

---

## 8. 需要一并补的其它模块测试（**跨模块遗漏**）

M06 的交付会暴露其它模块的测试缺口。**这些不是 M06 的测试，但必须与 M06 一起做**——
否则 M06 的 CI 会红，而红灯的原因在别的模块。

| # | 模块 | 需要补的测试 | 为什么 M06 会暴露它 |
|---|---|---|---|
| 1 | **M03** | `IamPermissionCatalogTest` 需要新增两条断言：① `TENANT_MEMBER` 持有 `project:view` / `project:member:view`；② **企业级角色不持有任何 `project:*`** | 现有第四个测试只断言 `noneMatch(code -> code.startsWith("system:"))`，**不检查 `project:`** → `05-permission-matrix.md` §4.4 的约束**没有测试保护** |
| 2 | **M03** | `DataScopeResolver` 的**空集合语义**测试：`ORGANIZATION + []` → 快照的 `organizationIds` 为空（当前行为）；`DEPARTMENT + []` → `departmentIds` 为空 | M06 的 §7.3 决策 D8 依赖这个行为的**确切语义**。当前只有实现，没有测试锁住 |
| 3 | **M03** | `DataScopeResolver` 的 **`CUSTOM` 折叠为 `ALL`** 的测试 + 注释 | `05-permission-matrix.md` §14.2 的 F1：这是**权限放大**风险（配了 `CUSTOM` 得到全租户可见）。当前行为未测试、未注释 |
| 4 | **M03** | `DataScopeSnapshot` 的 Javadoc 与实现一致性 | §14.2 的 F2：Javadoc 说「已展开」，实现对租户级分配**未展开**。需要修正 Javadoc 或补测试说明 |
| 5 | **M02** | `DepartmentMovedEvent` 的**订阅方清单**测试 | M02 的事件契约漏登记 M06（`06-event-contract.md` §8.2 #2）。**事件契约没有测试**，只能靠文档——但至少应有「事件被发布」的 `@ApplicationModuleTest` |
| 6 | **M02** | `EmployeeResignedEvent` 的**事务边界**测试（是否在事务内发布） | `06-event-contract.md` Q6：`@TransactionalEventListener` 的 `fallbackExecution = false`，事务外发布时订阅方**不会被调用**（静默） |
| 7 | **M04** | `CustomFieldWriteFacade` 的测试 | M06 的用例 176 依赖它。M04 未提供则 M06 的 CI 红 |
| 8 | **M04** | `SystemBootstrapInitializer` 收集 `MenuCatalogContributor` 的测试 | M06 的菜单通过贡献机制注册（`01-module-design.md` D10）。若收集逻辑未实现，M06 的菜单不出现且**不报错** |
| 9 | **M00** | `JsonbStringTypeHandler` 上提到 Core 后的测试 | M06 的 `project_view.filter_json` 依赖它 |
| 10 | **M05** | 一条「M05 不订阅业务事件」的回归测试 | M05 的 `06-event-contract.md` §6.2 要求修正 M02/M03/M04 的文档。**文档改不了，但可以加一条测试**：断言 M05 的监听器只处理 `PermissionDeniedEvent` |

> **第 1 条是最高优先级的**：M06 的 `project:*` 权限点一旦注册，
> 「企业级角色不持有 `project:*`」这条约束若没有测试，就会在某人「顺手给 `ORG_ADMIN` 加上 `project:view`」时被打破——
> 而那个改动**看起来完全合理**（「企业管理员应该能看本企业项目」），实际是无效授予（`05-permission-matrix.md` §4.4）。

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D137 | 并发「最后一个负责人」的实现与测试方式 | **`SELECT ... FOR UPDATE` 锁成员行** + 真实并发集成测试（**不用 `@Transactional`**，需手工清理 + `@Timeout`） | 用 `project.version` 乐观锁（会把成员变更与项目信息变更耦合，用户频繁 409）／数据库触发器（无法用唯一索引表达「至少一个」，且业务规则下沉到库） |
| D138 | `project.version` 是否覆盖成员变更 | **不覆盖**（只保护 `project` 表自身字段）；理由：改项目名与加成员完全无关，耦合会让两者互相冲突 | 覆盖（可作 ETag 用，但会产生无意义的 409） |
| D139 | 数据范围用例的实现方式 | **参数化测试**（六种取值 × 固定数据集，用例 104–114） | 逐个手写（重复且容易漏） |
| D140 | 注解完整性测试的白名单 | **为空**（M06 没有任何不需要权限的接口）；将来若加公开接口必须显式修改白名单 | 允许白名单（会变成「什么都往里加」的垃圾桶） |
| D141 | 前端测试的范围 | 只测**逻辑**（权限常量、角色比较、显隐、降级渲染、错误码映射），不测视觉 | 视觉快照测试（收益低、维护成本高） |
| D142 | E2E 的范围 | **3 条**（主流程 / 只读旅程 / 数据范围可见性），且保证「可被下游接续」 | 只做 1 条主流程（覆盖不到「只读用户」与「数据范围」这两个最容易出错的场景） |
| D143 | 覆盖率门禁数值 | 领域层 ≥ 90%（**建议值**）；若与现有全局配置冲突，**以现有配置为准** | 为 M06 单独提高门禁（不为了一个模块改全局规则） |
| D144 | 是否测试降级路径 | **是**（§3.13 的 6 条用例，含「按接口精确判定」的 182/183） | 不测（降级路径是生产才走的，但它恰恰是「不报错」的路径） |
| D145 | 是否测试治理者告警 | **是**（断言 `WARN` 日志 + `project.governor.write` 指标） | 不测（告警会静默失效，而治理者是权力集中点） |
| D146 | 是否做性能测试 | **不做**（除 §3.3 的 `EXPLAIN` 断言） | 做（需要 JMeter/Gatling + 稳定的测试环境，本阶段不具备） |
| D147 | 是否测试模块禁用 | **是**（用例 169/170/180–183） | 不测（`ModuleGuardInterceptor` 是 Core 的，但 M06 的**降级适配器**是自己写的） |
| D148 | `department_path` 前缀用例的数据构造 | **用 `5` / `50` / `51` / `500` 制造数字前缀冲突**（用例 82/92） | 用不冲突的 id（会让前缀 bug 完全测不出来） |
| D149 | 是否引入 Testcontainers 之外的测试依赖 | **不引入**（ArchUnit 与 Testcontainers 已在 M00–M05 使用） | 引入（每加一个测试库都要评估维护成本） |
| D150 | 是否测试自定义字段的敏感值拒绝 | **是**（用例 65–67，含**误报边界**） | 只测「能拒绝」（不测误报会让正常业务文本被拒，而这是最难排查的一类故障） |
| D151 | `EXPLAIN` 断言是否进 CI | **进**（用例 93–97 标记为 `integration`，与其它集成测试一起跑） | 不进（作为手工检查项——但手工检查会永远不被执行） |
| D152 | 是否允许「调查型测试」（用例 151） | **允许**，但查证完成后必须改为正式断言 | 不允许（会失去「把需查证项变成可重复证据」的能力） |

---

## 10. 需查证事项（与测试相关）

> **已查证（2026-09-18）**：本节五项结论见 `10-open-questions.md`。
> 摘要：**Q12** = `SensitiveValueRedactor` 在 `com.nexora.audit.domain.service` → **不可跨模块复用**，M06 需自实现；
> **Q13** = 项目**未配置任何 E2E 框架**（只有 vitest）→ §5 的 E2E 需收缩或引入；
> **Q14** = 项目**未配置覆盖率门禁**（`pom.xml` 无 JaCoCo）→ D143 的「沿用现有配置」**前提不成立**；
> **Q15** = 一人可属多部门，主部门由 `is_primary` 唯一约束保证 → 用例 90 按 `primaryDepartmentId` 判定；
> **Q16** = M02 **无**批量员工查询 → 快照刷新逐行调，D97 的自动对账**不可实现**（设计已收缩）。

| # | 事项 | 影响 | 验证方式 |
|---|---|---|---|
| Q12 | M05 的 `SensitiveValueRedactor` 是否可跨模块复用（它在哪个包？）<br>**已查证：在 `domain.service`，不可复用** | 决定 M06 的敏感值检测是复用还是自己实现（§2.5 用例 65–67） | 读 `com.nexora.audit.domain.service.SensitiveValueRedactor` 的包与可见性；若在 `domain.service`（内部实现），M06 **不能**引用（架构测试会拦） |
| Q13 | 前端 E2E 的现有选型（Playwright / Cypress？）<br>**已查证：无 E2E 框架（只有 vitest）** | 决定 §5 的 E2E 怎么写 | 读 `frontend/package.json` 与 `e2e/` 目录 |
| Q14 | 现有覆盖率门禁的具体数值与配置位置<br>**已查证：项目未配置覆盖率门禁** | 决策 D143 | 读 `pom.xml` 的 JaCoCo 配置与 CI 配置 |
| Q15 | `EmployeeDepartmentChangedEvent` 的 `SET_PRIMARY` 语义（一个员工能否属于多个部门？主部门如何确定？）<br>**已查证：一人可属多部门；主部门由 `is_primary` 部分唯一索引保证至多一个** | 决定用例 90 的期望（成员有多个部门时按哪个判定） | 读 M02 的 `EmployeeAffiliation` 模型与事件发布逻辑 |
| Q16 | M02 是否提供批量员工查询接口<br>**已查证：没有** | 决定 §3.10 的用例 143 是「逐行调 `findEmployee`」还是「批量」；也决定 `06-event-contract.md` D97 的对账任务能否实现 | 读 `OrganizationQueryFacade` 的方法清单（当前**无**批量方法） |
