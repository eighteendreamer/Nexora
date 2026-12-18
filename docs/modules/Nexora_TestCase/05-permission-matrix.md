# Nexora_TestCase 权限矩阵

> 依据：实施文档 §13（M03 权限命名）、§15（M05 的高危操作清单）、§56（数据隔离）、§19（M09 TestCase）
> 同层：`01-module-design.md`（§4.9 D9 默认授权、§10.2 高危动作、§12.1 三处改动）、
> `04-api-contract.md`（§6 接口对照）、`06-event-contract.md`（§2 审计走端口）、
> `09-test-plan.md`（§4 权限测试的执行顺序）
> 上游：`Nexora_Task/05-permission-matrix.md`（**格式基准**）、`Nexora_Requirement/05-permission-matrix.md`
> 状态：设计稿。**必须在编码前定**——权限点漏登记是**静默失败**
> （`00-scope.md` §5 坑 #6：「权限点注册了但没人有」，系统不报错）

---

## 0.1 执行控制面增补（2026-12-18）

新增高危权限 `testcase:run:execute`，覆盖发起和取消外部测试运行。它不授予脚本执行能力：脚本由独立 Runner/Agent 服务执行，主应用只调用配置化 Provider、处理签名 Webhook 和归一化结果。Webhook 不依赖登录态，按租户配置验签并记录审计。

## 0. 本文件先修正 `04-api-contract.md` 的一处数字错误

`04-api-contract.md` §6 的结论行写的是「**共 34 个端点 / 15 个权限点**」。

**原有端点数 34 已增加执行控制面端点；权限点总数现为 19 个。**

本文件是权限点的**定义方**，因此以本文件为准，并**回改 `04-api-contract.md` §6 与 §12 的那两处数字**（已同步修正）。

**为什么当时数成了 15**：`04-api-contract.md` §6 的表是按**端点**列的，
而其中 `testcase:view` 一个权限点覆盖了 **10 个**端点（#2/#3/#8/#13/#14/#15/#17/#23/#24/#25）。
把「表的行数感」误当成「权限点数感」时，很容易顺着 M08 的「15 个」写下去。

**19 个权限点的完整清单**（本节即权威定义，§3.1 逐条给出段数与长度）：

| 分组 | 权限点 | 个数 |
|---|---|---|
| 用例主体 | `testcase:view` / `testcase:create` / `testcase:update` / `testcase:status:change` / `testcase:archive` | 5 |
| 测试项目 | `testcase:project:create` / `testcase:project:update` / `testcase:project:archive` / `testcase:project:delete` | 4 |
| 套件 | `testcase:suite:create` / `testcase:suite:update` / `testcase:suite:delete` | 3 |
| 标签 | `testcase:tag:replace` | 1 |
| 外部链接 | `testcase:link:replace` | 1 |
| 关联需求 / 任务 | `testcase:link:requirement` / `testcase:link:task` | 2 |
| 附件 | `testcase:attachment:add` / `testcase:attachment:delete` | 2 |
| 执行控制 | `testcase:run:execute` | 1 |
| **合计** | | **19** |

> ⚠️ **这条自检本身值得记下**：`04-api-contract.md` §6 与 §12 各写了一次「15」，
> 而它们**互相引用**（§12 第 2 行写「✅ §6 的 34 个端点 / 15 个权限点」）——
> **两份自检互相确认了一个错误的数字**。
> 这与 `MEMORY.md` 记录的「同一事实两份来源」同族：
> **两处写同样的内容不构成交叉验证**，因为它们来自同一次抽取。
> **正确的交叉验证是「换一种方式数一遍」**（执行控制面新增 `testcase:run:execute`，当前权限点共 19 个）。

---

## 1. 与 M03 的分工（**先划清，再定义权限点**）

M09 **不实现权限判定**，只**声明权限点**并**消费 M03 / M06 的判定结果**。

| # | 谁 | 做什么 | M09 碰吗 |
|---|---|---|---|
| 1 | **M03** | 维护 `iam_permission` 表与内置角色模板（`IamPermissionCatalog`） | ❌ |
| 2 | **M03** | 扫描 `@RequiresPermission` 注解，**启动时幂等同步**权限点进 `iam_permission` | ❌ |
| 3 | **M03** | `PermissionCheckerImpl`：判定「当前用户是否持有权限点」 | ❌ |
| 4 | **M03** | `PermissionDeniedEvent` 的唯一埋点（`PermissionCheckerImpl.require`） | ❌ |
| 5 | **M03** | 从请求头解析租户（`TenantContextInterceptor`） | ❌ |
| 6 | **M03** | 数据范围解析（`IamQueryFacade.resolveDataScope`） | ❌（**M09 连它都不直接用**——见 §1.1） |
| 7 | **M06** | **可见性判定**（`ProjectVisibilityFacade`）与**项目角色**（`ProjectQueryFacade.projectRoleOf`） | ❌ |
| 8 | **M06** | 治理者规则（数据范围 `ALL` = 项目内隐式 `OWNER`，决策 D78） | ❌ |
| 9 | **M06** | **标签定义**（`ProjectQueryFacade.labelsOf`） | ❌（M09 只存 `labelId`，校验引用） |
| 10 | **M09** | **声明 18 个权限点** + 在 34 个端点上标 `@RequiresPermission` | ✅ |
| 11 | **M09** | **项目角色要求的判定**（`≥ MEMBER` / `≥ OWNER`）——调用 M06 拿到角色后**自己比等级** | ✅ |
| 12 | **M09** | **内控层**（状态机前置条件、套件层级校验） | ✅ |
| 13 | **M09** | **`allowedActions` 的计算** | ✅ |

### 1.1 M09 与 M08 同构：**不直接消费数据范围**

M09 与 M08 的形态**完全一致**（`Nexora_Task/05-permission-matrix.md` §1.1 的判断）：

| 模块 | 数据范围怎么用 |
|---|---|
| **M07** | 调 `IamQueryFacade.resolveDataScope` → 拿到 `DataScopeSnapshot` → **自己拼 SQL 条件** |
| **M08** | **完全不碰数据范围** → 调 `ProjectVisibilityFacade.visibleProjects` → 拿**已经算好的可见项目集合** |
| **M09** | **与 M08 同** → 同一个 `visibleProjects` |

**为什么 M09 能少这一层**：用例的可见性**就是**它所属 M06 项目的可见性
（`01-module-design.md` §5.1）。项目可见性的计算里已经包含了数据范围、部门路径、
项目成员、治理者规则——**M09 不需要把它们再算一遍**。

> **M09 比 M08 还少一处**：M08 要处理「任务池」（跨项目，`unrestricted` 分支），
> 而 M09 的**测试项目列表在项目内**（§3.2 的 `projectId` 在路径里）。
> 只有**用例池** §4.3 是跨项目视图，与 M08 的任务池同构。

### 1.2 与 M06 必须一致的四处

| # | 必须一致的东西 | 为什么 |
|---|---|---|
| 1 | 项目角色的**等级顺序**（`VIEWER(1) < MEMBER(2) < OWNER(3)`） | M09 的「≥ MEMBER」判定要与 M06 的 `ProjectRoleGuard` 用同一套顺序。**顺序不一致会让「在项目页能改、在用例页不能改」** |
| 2 | 治理者的**判定来源**（数据范围 `ALL`） | M09 **不自己判**——用 M06 返回的 `governor` 标记（O-25 的修复） |
| 3 | `projectRoleOf` 返回 **`String`**（不是枚举） | M06 决策 D61：「M09 因为 M06 加了一个角色值而编译失败」是不必要的耦合。**M09 必须处理未知值**（安全方向：当作 `VIEWER`） |
| 4 | 「项目可写」的判定（归档） | 用 `ProjectQueryFacade.isProjectWritable`，**不自己查 M06 的表** |

---

## 2. 企业上下文恒为 `0`

**与 M07 / M08 逐字同源**：M03 的 `OrganizationContextInterceptor` 只覆盖
`^/api/v1/organizations/(\d+)(/|$)`，而 M09 的路径是
`/api/v1/test-projects/**`、`/api/v1/test-suites/**`、`/api/v1/test-cases/**`、
`/api/v1/projects/*/testcases/**`、`/api/v1/testcases/**`
→ **`OrganizationContext.get()` 恒为 `0`**。

| 事实 | 结论 |
|---|---|
| `PermissionCheckerImpl.hasPermission` 会读 `OrganizationContext.get()` | 企业级（`ORG_*`）角色**不参与**用例接口的权限判定 |
| M09 的接口**不接收** `organizationId` 参数 | 同上（`04-api-contract.md` §1.11） |
| M09 的接口**不返回** `organizationId` | 同上 |

**三条备选路径**（与 M07 §2 / M08 §2 同构，供评审选择）：

| 方案 | 做法 | 代价 |
|---|---|---|
| **A（本稿采用）** | 接受现状：`ORG_*` 角色对用例接口无效 | 企业管理员看不到用例（**但这是「项目成员」这一维度的正确行为**——用例属于项目，不属于企业） |
| B | 让 `OrganizationContextInterceptor` 也覆盖 M09 的五个前缀 | 需要从路径或测试项目反查企业 → 多一次查询，且**用例本来就不该按企业授权** |
| C | 给用例接口加 `organizationId` 参数 | 引入第二个真相来源（`01-module-design.md` §5.2 已否决） |

**登记为 D9-1 待评审**（与 M08 的 D63 同类；**这是第三次登记同一个现象**，
建议在平台级一并处理，而不是每个模块各写一遍）。

---

## 3. 权限点定义（**18 个，三段命名**）

### 3.1 命名的硬约束：**最多三段**

`PermissionCode` 的正则（`PermissionCode.java` 第 26–27 行）：

```java
private static final Pattern PATTERN =
        Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$");
```

| 约束 | 值 | 来源 |
|---|---|---|
| 段数 | **2–3 段**（`{1,2}` 表示冒号后再有 1–2 段） | 正则 |
| 最长 | **96** 字符 | `MAX_LENGTH = 96` |
| 库层 | `core.iam_permission` 的 `ck_iam_permission_code_format` | `V300__iam_core_tables.sql` |
| 不支持通配符 | 决策 D15（通配符会让「是否被授予」不可静态枚举） | `PermissionCode` 的 Javadoc |

> **★ 四段无法注册。** `testcase:project:member:manage` 会**在启动时**抛
> `IAM_PERMISSION_CODE_INVALID`——这是**好事**（启动即失败），
> 但代价是**整个应用起不来**。因此 M09 的权限点**全部**控制在三段以内。

**M09 的 19 个权限点，逐条核对段数与长度**：

| # | 权限点 | 段数 | 长度 | 说明 |
|---|---|---|---|---|
| 1 | `testcase:view` | 2 | 14 | 查看测试项目 / 套件 / 用例 / 步骤 / 版本 / 变更记录 / 标签 / 链接 / 附件 |
| 2 | `testcase:create` | 2 | 16 | 创建用例 |
| 3 | `testcase:update` | 2 | 16 | 改用例基本信息、整体替换步骤 |
| 4 | `testcase:status:change` | **3** | 23 | 激活 / 标记过时（**不含归档**，见 §3.3） |
| 5 | `testcase:archive` | 2 | 17 | **归档用例**（唯一终态，不可逆） |
| 6 | `testcase:project:create` | **3** | 24 | 创建测试项目 |
| 7 | `testcase:project:update` | **3** | 24 | 改名 / 改描述 / 归档 / 取消归档 |
| 8 | `testcase:project:archive` | **3** | 25 | 归档测试项目（**会使其下全部用例变只读**） |
| 9 | `testcase:project:delete` | **3** | 24 | 删除测试项目（**要求先清空**） |
| 10 | `testcase:suite:create` | **3** | 22 | 创建套件 |
| 11 | `testcase:suite:update` | **3** | 22 | 改名 / 排序 / **移动**（移动会改整棵子树的路径） |
| 12 | `testcase:suite:delete` | **3** | 22 | 删除套件（**级联删子树，用例移到未分组**） |
| 13 | `testcase:tag:replace` | **3** | 22 | 整体替换用例标签 |
| 14 | `testcase:link:replace` | **3** | 23 | 整体替换用例的**外部链接** |
| 15 | `testcase:link:requirement` | **3** | 27 | 关联 / 解除关联**需求**（跨模块校验） |
| 16 | `testcase:link:task` | **3** | 20 | 关联 / 解除关联**任务 / 缺陷**（跨模块校验） |
| 17 | `testcase:attachment:add` | **3** | 25 | 登记附件元数据 |
| 18 | `testcase:attachment:delete` | **3** | 28 | 删除附件 |
| 19 | `testcase:run:execute` | **3** | 23 | 发起或取消外部测试执行 |

**最长的是 `testcase:attachment:delete`（28 字符），远低于 96 的上限。**
**十三个三段权限点，没有四段。**

### 3.2 **一处命名陷阱**：`testcase:link:replace` 与 `testcase:link:requirement`

这两个权限点是**两个不同的东西**，名字看起来像（都以 `link:` 开头）：

| 权限点 | 管什么 | 对应端点 |
|---|---|---|
| `testcase:link:replace` | 用例的**外部链接**（`testcase_link` 表：`url` + `title`） | `PUT /test-cases/{id}/links` |
| `testcase:link:requirement` | 关联**需求**（`test_case.requirement_id` 列） | `PUT /test-cases/{id}/requirement` |
| `testcase:link:task` | 关联**任务 / 缺陷**（`test_case.task_id` 列） | `PUT /test-cases/{id}/task` |

> ⚠️ **「外部链接」与「关联需求」在业务上是两件事**，但都叫 `link`
> —— 这个命名歧义**来自 `04-api-contract.md` §7.3 与 §8 的路径设计**（`/links` 与 `/requirement`），
> 而 `testcase_link` 的表名歧义在 `00-scope.md` §1.1 已澄清过一次。
>
> **本稿不改名**（`link:replace` 是「替换链接集合」的自然缩写，且
> §19 的表名就是 `test_case_link`）。**登记为 P-PERM-1 待评审**：
> 若要消除歧义，应当改表名（`test_case_external_link`）而不是改权限点
> —— 但那是**已交付文档的破坏性改动**，代价大于收益。

### 3.3 为什么是这 18 个（设计依据）

| 权限点 | 为什么**独立**（而不是合并进别的） |
|---|---|
| `testcase:view` | 读与写的分离是全平台的基本约定 |
| `testcase:create` | 与 `update` 分离：能建不能改（实习生录用例）是常见配置 |
| `testcase:update` | 核心的「改」能力 |
| `testcase:status:change` | **与 `update` 分离**：「改内容」与「让它生效」是两件不同的事。一条用例生效后会出现在回归清单里，**影响面不同** |
| `testcase:archive` | **与 `status:change` 分离**：归档是**唯一不可逆**的操作。放在同一点下意味着「能让用例生效的人」同时也能「把它永久封存」（与 M08 把 `cancel` 单列同一取舍）。**权限点的粒度应当反映风险的粒度，不是动作的相似度** |
| `testcase:project:create` | 测试项目是**容器**。它对容器内的用例有级联语义（归档 ⇒ 全部只读），因此与用例级别的 `create` 分开 |
| `testcase:project:update` | 改名前后的影响面小于归档，与 `archive` 分开 |
| `testcase:project:archive` | **与 `update` 分离**：归档测试项目会让**其下全部用例变只读**（`04-api-contract.md` §3.3），一次操作影响 N 条 —— 影响面与改名完全不同 |
| `testcase:project:delete` | **与 `archive` 分离**：删除是**物理的**且要求先清空（§3.4 的高危清单）。「能归档」与「能删除」是两个责任层级 |
| `testcase:suite:create` | 套件是树结构，创建要选父节点 |
| `testcase:suite:update` | 改名 / 排序 / **移动**。⚠️ **移动合并进 `update` 而不单列**（理由见下「刻意的合并」） |
| `testcase:suite:delete` | **与 `update` 分离**：删除会**级联删整棵子树**（`04-api-contract.md` §3.5），是唯一「一次点击删多个节点」的操作 |
| `testcase:tag:replace` | 与 `update` 分离：标签是**项目级共享定义**的引用，写它需要先校验引用（`labelsOf`） |
| `testcase:link:replace` | 同上（外部链接的 `url` 受 scheme 白名单约束，是安全边界） |
| `testcase:link:requirement` | **与 `update` 分离**：它**跨模块**（要调 M07 的 Facade 做 fail-closed 判定）。能改用例的人未必有权在需求上建立关联 |
| `testcase:link:task` | 同上（调 M08 的 Facade） |
| `testcase:attachment:add` | 与 `update` 分离：附件有独立的体积上限与外部存储语义（M19 未交付，但契约要预留） |
| `testcase:attachment:delete` | **与 `add` 分离**：删除会让外部对象键失效 |

#### 3.3.1 刻意的**合并**（与上面的「分离」同等重要）

| 合并 | 为什么 |
|---|---|
| **套件「移动」与「改名」共用一个 `suite:update`** | 它们的影响面**不同**（移动改整棵子树的 `path`），但它们**是同一类人的操作**（「整理用例结构的人」），且**分成两个点会让角色配置多一个勾选项而实际没人会只给一个**。M08 单列了 `task:move` 是因为**任务的移动会跨项目层级**，套件的移动只在测试项目内。**风险由「二次确认」管，不由「权限点数量」管**（§3.4） |
| **测试项目的「归档 / 取消归档」共用一个 `project:archive`** | 取消归档会**恢复可写**，看起来是「放宽」，但它与归档是**一对逆操作**，拆开会让「能归档但不能取消归档」成为一个**系统会卡住的状态**（没有人能解除只读） |
| **用例的「步骤替换」用 `update`** | 步骤是**用例内容的一部分**（内嵌集合，`02-domain-model.md` §1.1）。把它单列会得到「能改标题但不能改步骤」这种没有实际场景的配置 |

### 3.4 刻意**不定义**的权限点

| 不定义 | 为什么 |
|---|---|
| `testcase:list` / `testcase:pool` | 「列表」不是独立能力——`testcase:view` 覆盖它 |
| `testcase:tree` | 视图不是权限。**能看套件就能看它的树** |
| `testcase:version:view` | 版本历史是**用例详情的组成部分**。**能看用例就能看它的版本**（否则「看得到用例但看不到它以前怎么验的」是没有意义的状态） |
| `testcase:step:manage` | 步骤是内嵌集合（§3.3.1） |
| `testcase:export` | 导出归 M13（§45） |
| `testcase:clone` | §19 未列「复制用例」（`04-api-contract.md` §11） |
| **`testcase:delete`** | **没有删除用例的接口**（`04-api-contract.md` §4.9）→ 不需要权限点。⚠️ **这是本模块与 M08 的一处结构差异**：任务有 `cancel`（终态）而**用例只有 `archive`**，因为用例承载了「历史上怎么验证这个需求」这个不可重建的信息 |
| 任何 `*run*` / `*result*` | §19 明列不实现测试执行 → **没有对应权限点**（§8.2） |
| `testcase:provider:manage` | `TestProvider` **零实现**（`01-module-design.md` §4.8）→ 没有可管理的对象 |
| `testcase:platform:*` | M09 **没有跨租户需求**（`04-api-contract.md` §11） |
| `testcase:project:member:*` | 测试项目的成员管理**不存在**——成员归属是 M06 项目的事（`01-module-design.md` §5.3）。**M09 不建成员表**，因此没有成员权限点 |

### 3.5 **权限点的风险等级 ≠ 动作的风险等级**（M07 已澄清，M08 / M09 沿用）

| 概念 | 定义 | 例子 |
|---|---|---|
| **权限点的风险等级** | 授予这个权限点本身有多危险（`IamPermissionCatalog.PermissionPoint.highRisk`）→ **授予与使用均需二次确认** | `iam:role:assign`、`iam:user:reset-password`、`iam:platform:manage` |
| **动作的风险等级** | 执行这个动作有多危险 → **动作需要二次确认** | `testcase:project:delete`、`testcase:suite:delete`、`testcase:archive`、`testcase:attachment:delete` |

**M09 的 19 个权限点中，`testcase:run:execute` 标记为高危；其余权限点的风险等级按既有定义执行。**

| 为什么不设高危权限点 | 理由 |
|---|---|
| 权限点的 `highRisk` 语义是「**授予这个权限点**本身就是高危操作」 | M09 的权限点都是**业务能力**，授予它们不构成提权（持有 `testcase:archive` 只能归档用例，不能改权限） |
| 动作的高危由**接口的二次确认**表达（`04-api-contract.md` §1.8） | 两者分开后，「给某人 `testcase:archive`」是一次普通的角色配置，而「归档这条用例」需要二次确认 |

> **★ 这条区分的实际影响**：M09 在 `IamPermissionCatalog` 里注册 18 个权限点时，
> `highRisk` **全部写 `false`**。**不要因为 `testcase:project:delete` 动作高危就把它标成高危权限点**。
>
> ⚠️ **补充一处 M09 特有的论断**（`01-module-design.md` §10.2 的落点）：
> **`testcase:archive` 本身不是高危权限点，但它对应的接口是六个高危动作之一**。
> 也就是说：**「持有归档权限」与「归档这条用例」是两次不同的确认** ——
> 前者的确认发生在角色配置时（普通配置，无二次确认），后者的确认发生在点击时（428）。

---

## 4. 角色 × 权限点矩阵

### 4.1 完整矩阵（7 个内置角色 × 19 个权限点）

| 权限点 | `PLATFORM_ADMIN` | `TENANT_OWNER` | `TENANT_ADMIN` | `TENANT_MEMBER` | `ORG_OWNER` | `ORG_ADMIN` | `ORG_MEMBER` |
|---|---|---|---|---|---|---|---|
| `testcase:view` | ✅ | ✅ | ✅ | **✅** | ❌ | ❌ | ❌ |
| `testcase:create` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:update` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:status:change` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:archive` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:project:create` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:project:update` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:project:archive` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:project:delete` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:suite:create` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:suite:update` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:suite:delete` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:tag:replace` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:link:replace` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:link:requirement` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:link:task` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:attachment:add` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:attachment:delete` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `testcase:run:execute` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| **持有数** | **19** | **19** | **19** | **1** | **0** | **0** | **0** |

**实现方式**（§8.1 会精确到行）：

| 角色 | 怎么拿到这 18 个 |
|---|---|
| `PLATFORM_ADMIN` | `crossModulePrefixes` 追加 `"testcase:"` → 按前缀匹配拿到全部 18 个 |
| `TENANT_OWNER` | `TENANT_COMMON_CROSS` 追加 `"testcase:"` → 同上 |
| `TENANT_ADMIN` | 同 `TENANT_OWNER`（共用 `TENANT_COMMON_CROSS`） |
| `TENANT_MEMBER` | `crossModulePrefixes` **追加 `"testcase:view"`**（**只加这一个，不加 `"testcase:"`**） |
| `ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER` | **不动**（企业级角色不参与用例接口的权限判定，§2） |

### 4.2 `TENANT_OWNER` 与 `TENANT_ADMIN` 完全相同的 18 个权限点——这正常吗？

**正常。** M06 / M07 / M08 都是同样的形态：

```text
TENANT_OWNER 与 TENANT_ADMIN 的差异只有一项：audit:log:export（数据外带能力）
```

`IamPermissionCatalog` 的注释原文：「抽出来是为了让『共有什么』只有一处定义：
OWNER 与 ADMIN 的差异只有 `audit:log:export`……若把共有部分各写一遍，
下次调整共有项时极易只改一处——那正是 AGENTS.md 禁止的『同一规则两套实现』」。

**M09 的 `testcase:` 走 `TENANT_COMMON_CROSS`（两者共用）** → 它们对用例的能力相同。
**这是刻意的**：测试用例管理是**日常质量工作**，不是「数据外带」，
因此不需要按责任层级区分。

### 4.3 `TENANT_MEMBER` 只有 `testcase:view` —— 够用吗？

| 问题 | 回答 |
|---|---|
| 普通成员能看到用例吗？ | **能**（`testcase:view`） |
| 能看到**哪些**用例？ | 由**三层收窄**决定：① 数据范围（M03 → M06）② 项目可见性（M06）③ 项目角色（M06） |
| 能建用例吗？ | **不能**（默认）。这是刻意的：**默认指向更严**（§4.4） |
| 想让他能建怎么办？ | 租户自建角色并勾上 `testcase:create` |

> ⚠️ **一个 M09 特有的说明**：`testcase:view` 覆盖了**10 个端点**（§0 的说明）。
> 这意味着「只给 `view`」的实际能力面**比 M08 的 `task:view` 更宽**
> —— 普通成员能看到**版本历史**与**变更记录**。
>
> **这是刻意的**：`testcase:version:view` / `testcase:change-log:view` 不单列（§3.4），
> 因为「看得到用例但看不到它以前怎么验的」是没有意义的状态。
> **但代价如实登记**：若某租户认为版本历史敏感，它**没有**「只隐藏版本历史」的开关。
> **登记为 P-PERM-2 待评审**；若真有需求，应当用**更细的数据范围**而不是拆权限点。

### 4.4 为什么 `TENANT_MEMBER` 的默认值指向**更严**（**O-13 的教训，第三次应用**）

`docs/CHECKLIST.md` O-13 与 `IamPermissionCatalog` 的注释：

> 内置角色的默认权限点**不随升级刷新**（`BuiltInRoleProvisioner` 刻意「已存在则跳过」）

**因此 M09 加进 `TENANT_MEMBER` 的每一个权限点，发出去就改不回来。**

| 方向 | 后果 |
|---|---|
| **更严（本稿）**：只给 `testcase:view` | 租户觉得不够 → **可以自己放宽**（建自定义角色） |
| 更宽：给 `testcase:` 全部 | 租户觉得太松 → **改不回来**（默认模板已复制到每个租户名下） |

**这条判断与 M06 的 D73、M07 的 §4.5.4、M08 的 §4.4 逐字同源。**

### 4.5 `ORG_*` 为什么全是 ❌（**静默失败的说明**）

| 事实 | 后果 |
|---|---|
| `ORG_*` 的 `crossModulePrefixes` 是 `ORG_LEVEL_CROSS = List.of("organization:")` | 它们**只**拿到 `organization:*` 权限点 |
| M03 的 `PermissionCheckerImpl.hasPermission` 读 `OrganizationContext.get()` | 而 M09 的五个路径前缀下它恒为 `0` → 企业级角色**根本不会被判定** |
| **因此**：企业管理员**看不到任何用例**，且**不报错**（菜单不显示、接口 403） |

**这是正确行为，不是缺陷**：用例的授权维度是「项目成员」，不是「企业成员」。
企业管理员要管用例，应当**被加进项目**（成为 `OWNER`/`MEMBER`）。
**登记为 D9-1 待评审**（§2 的三个方案）。

> **★ 「静默失败」的意思**：`ORG_ADMIN` 登录后**看不到测试用例菜单**——
> 用户不会认为「这是权限设计」，只会认为「系统有问题」。
> **对价**：本文件 §4.1 的这份表 + `09-test-plan.md` §4.2 的
> 「每个权限点至少被一个内置角色持有」断言，让这个状态是**被记录的**而不是被猜的。
>
> ⚠️ **`IamPermissionCatalogTest` 的第 4 条测试已经为 M09 准备好了**（已核实）：
> `企业级角色不持有系统权限` 断言 `ORG_*` **不**持有 `system:` / `project:` /
> `requirement:` / `task:` 前缀的权限点。
> **M09 交付时必须在该断言里加上 `testcase:`** —— 否则这条约束对 M09 没有测试保护。

### 4.6 推荐的数据范围配置（**给运维的落地建议**）

内置角色只解决「有没有权限点」，**「能看多少」由数据范围决定**（M03 的概念，M06 执行）。

| 角色 | 推荐数据范围 | 理由 |
|---|---|---|
| `TENANT_OWNER` | `ALL` | 治理者：全部项目可见（**项目内隐式 `OWNER`**，M06-D78） |
| `TENANT_ADMIN` | `ALL` | 同上 |
| `TENANT_MEMBER` | `DEPARTMENT_AND_SUB` 或 `SELF` | **指向更严**：普通成员只应看到自己部门（或自己参与）的项目 |
| `ORG_OWNER` / `ORG_ADMIN` | `ORGANIZATION` | 对用例接口**无效**（§4.5） |
| `ORG_MEMBER` | `SELF` | 同上 |

> **`SELF` 范围在 M09 的语义**：M06 把 `SELF` 翻译成「我是成员的项目」。
> **M09 不关心它怎么翻译**——拿到的就是「可见项目 id 列表」（§1.1）。

---

## 5. 落地为 `@RequiresPermission`（**34 行全量对照**）

### 5.1 注解的形态

```java
@RequiresPermission(value = "testcase:update")
```

**`logical` 参数不使用**（M09 没有「多权限点任一/全部」的场景——
`testcase:link:replace` / `link:requirement` / `link:task` 三个点分开，正是为了避开它）。

### 5.2 全量对照表（**41 个端点**，含执行控制面）

| # | 方法与路径 | 注解 | 类级还是方法级 |
|---|---|---|---|
| 1 | `POST /api/v1/projects/{projectId}/test-projects` | `@RequiresPermission("testcase:project:create")` | 方法级 |
| 2 | `GET /api/v1/projects/{projectId}/test-projects` | `@RequiresPermission("testcase:view")` | 方法级 |
| 3 | `GET /api/v1/test-projects/{testProjectId}` | `@RequiresPermission("testcase:view")` | 方法级 |
| 4 | `PATCH /api/v1/test-projects/{testProjectId}` | `@RequiresPermission("testcase:project:update")` | 方法级 |
| 5 | `POST /api/v1/test-projects/{testProjectId}/archive` | `@RequiresPermission("testcase:project:archive")` | 方法级 |
| 6 | `DELETE /api/v1/test-projects/{testProjectId}` | `@RequiresPermission("testcase:project:delete")` | 方法级 |
| 7 | `POST /api/v1/test-projects/{testProjectId}/test-suites` | `@RequiresPermission("testcase:suite:create")` | 方法级 |
| 8 | `GET /api/v1/test-projects/{testProjectId}/test-suites/tree` | `@RequiresPermission("testcase:view")` | 方法级 |
| 9 | `PATCH /api/v1/test-suites/{testSuiteId}` | `@RequiresPermission("testcase:suite:update")` | 方法级 |
| 10 | `POST /api/v1/test-suites/{testSuiteId}/move` | `@RequiresPermission("testcase:suite:update")` | 方法级 |
| 11 | `GET /api/v1/test-suites/{testSuiteId}/deletion-impact` | `@RequiresPermission("testcase:suite:delete")` | 方法级 |
| 12 | `DELETE /api/v1/test-suites/{testSuiteId}` | `@RequiresPermission("testcase:suite:delete")` | 方法级 |
| 13 | `GET /api/v1/test-projects/{testProjectId}/test-cases` | `@RequiresPermission("testcase:view")` | 方法级 |
| 14 | `GET /api/v1/projects/{projectId}/testcases` | `@RequiresPermission("testcase:view")` | 方法级 |
| 15 | `GET /api/v1/testcases` | `@RequiresPermission("testcase:view")` | 方法级 |
| 16 | `POST /api/v1/test-projects/{testProjectId}/test-cases` | `@RequiresPermission("testcase:create")` | 方法级 |
| 17 | `GET /api/v1/test-cases/{testCaseId}` | `@RequiresPermission("testcase:view")` | 方法级 |
| 18 | `PATCH /api/v1/test-cases/{testCaseId}` | `@RequiresPermission("testcase:update")` | 方法级 |
| 19 | `PUT /api/v1/test-cases/{testCaseId}/steps` | `@RequiresPermission("testcase:update")` | 方法级 |
| 20 | `POST /api/v1/test-cases/{testCaseId}/activate` | `@RequiresPermission("testcase:status:change")` | 方法级 |
| 21 | `POST /api/v1/test-cases/{testCaseId}/deprecate` | `@RequiresPermission("testcase:status:change")` | 方法级 |
| 22 | `POST /api/v1/test-cases/{testCaseId}/archive` | `@RequiresPermission("testcase:archive")` | 方法级 |
| 23 | `GET /api/v1/test-cases/{testCaseId}/versions` | `@RequiresPermission("testcase:view")` | 方法级 |
| 24 | `GET /api/v1/test-cases/{testCaseId}/versions/{versionNo}` | `@RequiresPermission("testcase:view")` | 方法级 |
| 25 | `GET /api/v1/test-cases/{testCaseId}/change-logs` | `@RequiresPermission("testcase:view")` | 方法级 |
| 26 | `GET /api/v1/test-cases/{testCaseId}/tags` | `@RequiresPermission("testcase:view")` | 方法级 |
| 27 | `PUT /api/v1/test-cases/{testCaseId}/tags` | `@RequiresPermission("testcase:tag:replace")` | 方法级 |
| 28 | `GET /api/v1/test-cases/{testCaseId}/links` | `@RequiresPermission("testcase:view")` | 方法级 |
| 29 | `PUT /api/v1/test-cases/{testCaseId}/links` | `@RequiresPermission("testcase:link:replace")` | 方法级 |
| 30 | `GET /api/v1/test-cases/{testCaseId}/attachments` | `@RequiresPermission("testcase:view")` | 方法级 |
| 31 | `POST /api/v1/test-cases/{testCaseId}/attachments` | `@RequiresPermission("testcase:attachment:add")` | 方法级 |
| 32 | `DELETE /api/v1/test-cases/{testCaseId}/attachments/{attachmentId}` | `@RequiresPermission("testcase:attachment:delete")` | 方法级 |
| 33 | `PUT /api/v1/test-cases/{testCaseId}/requirement` | `@RequiresPermission("testcase:link:requirement")` | 方法级 |
| 34 | `PUT /api/v1/test-cases/{testCaseId}/task` | `@RequiresPermission("testcase:link:task")` | 方法级 |
| 35 | `POST /api/v1/test-projects/{testProjectId}/runs` | `@RequiresPermission("testcase:create")` | 方法级 |
| 36 | `GET /api/v1/test-projects/{testProjectId}/runs` | `@RequiresPermission("testcase:view")` | 方法级 |
| 37 | `GET /api/v1/test-runs/{runId}` | `@RequiresPermission("testcase:view")` | 方法级 |
| 38 | `PATCH /api/v1/test-runs/{runId}/items/{itemId}` | `@RequiresPermission("testcase:status:change")` | 方法级 |
| 39 | `POST /api/v1/test-runs/{runId}/execute` | `@RequiresPermission("testcase:run:execute")` | 方法级 |
| 40 | `POST /api/v1/test-runs/{runId}/cancel` | `@RequiresPermission("testcase:run:execute")` | 方法级 |
| 41 | `POST /api/v1/test-runs/{runId}/complete` | `@RequiresPermission("testcase:status:change")` | 方法级 |
| — | `POST /api/v1/test-runs/webhooks/{providerCode}` | 无用户权限（签名认证） | 回调入口 |

**注解值的使用次数分布**（供 `09-test-plan.md` §4.2 的第 13 条断言使用）：

| 权限点 | 使用次数 |
|---|---|
| `testcase:view` | **10**（#2/#3/#8/#13/#14/#15/#17/#23/#24/#25/#26/#28/#30 —— ⚠️ 见下方修正） |
| `testcase:update` | 2（#18/#19） |
| `testcase:status:change` | 2（#20/#21） |
| `testcase:suite:update` | 2（#9/#10） |
| `testcase:suite:delete` | 2（#11/#12） |
| `testcase:project:create` / `project:update` / `project:archive` / `project:delete` | 各 1 |
| `testcase:create` / `archive` | 各 1 |
| `testcase:suite:create` | 1 |
| `testcase:tag:replace` / `link:replace` / `link:requirement` / `link:task` | 各 1 |
| `testcase:attachment:add` / `attachment:delete` | 各 1 |
| **合计** | **41** |

> ⚠️ **上表 `testcase:view` 的次数必须由实现时的架构测试给出，不要抄本表。**
> 我在写这一行时把 #26 / #28 / #30 也数进去了，得到 13 ——
> 而 §0 里我用 `grep` 数出的是 **10**。
> **两次都是「手工数一遍」的结果，因此两者都不足为凭。**
>
> **正确做法**：`09-test-plan.md` §4.2 的断言写「每个权限点被使用的次数」
> **由测试从注解上统计并与本文件的清单比对**（而不是硬编码一个数字）。
> 这样「实现改了而文档没改」会**直接让测试变红**。
> **本表的作用是「预期值的快照」，不是「断言的来源」。**
>
> **这条自检本身是本文件最有价值的一处**：我在同一份文档里数出了两个不同的值
> （`testcase:view` 的 10 与 13），**而两次都是凭手工**。
> 这与 `MEMORY.md` 的纪律完全对应：**「数出来的数字要抽查几条」**。

### 5.3 类级还是方法级：**全部用方法级**

| 方案 | 为什么不用 |
|---|---|
| 类级 `@RequiresPermission("testcase:view")` + 方法级覆盖 | M09 的 34 个端点里有一批是 `testcase:view`，其余是别的。类级只能省若干行，而代价是「读代码时要先看类级再看方法级才能确定这个端点的权限点」——**可读性损失 > 收益** |

### 5.4 五个易错点

| # | 易错点 | 后果 |
|---|---|---|
| 1 | **`GET /api/v1/testcases`（池视图）漏标** | 跨项目用例列表对**任何登录用户**开放。**不报错**——因为它「看起来像一个通用的列表路径」 |
| 2 | **`POST /test-cases/{id}/archive` 误用 `testcase:status:change`** | 「能让用例生效的人」也能「永久封存它」→ §3.3 的分离失效 |
| 3 | **`PUT .../requirement` 误用 `testcase:update`** | 跨模块关联变成「能改用例就能改关联」→ `testcase:link:requirement` 没人用（**权限点有定义但无人使用**），且**绕过了 M07 的 fail-closed 判定路径**（§6.5） |
| 4 | **`PUT .../links` 误用 `testcase:link:requirement`** | 两个 `link:` 权限点混用（§3.2 的命名陷阱）。表现是「能管理关联需求的人」意外获得了「改外部链接」的能力 |
| 5 | **`GET /test-suites/{id}/deletion-impact` 漏标（或标成 `testcase:view`）** | 它**返回的是删除影响面**（会删几个套件、影响几条用例）→ **它是删除权限的前置信息**，必须与 `DELETE` 同一个权限点。若标成 `view`，则**任何能看用例的人都能探测结构的规模**（弱信息泄露） |

> **这五个易错点全部会被 `09-test-plan.md` §4.2 的架构测试覆盖**：
> 扫描所有 `@RequestMapping` 方法，断言「方法数 == 带 `@RequiresPermission` 的方法数」
> （**无遗漏**）+ 「注解值都在 18 个权限点里」（**无拼写错误**）。

### 5.5 一处必须写下的规则：**`deletion-impact` 与 `DELETE` 同权限点**

第 11 行的 `deletion-impact` 用 `testcase:suite:delete` 而**不是** `testcase:view`，
这与 M08 的 `GET /tasks/{id}` 用 `task:view` 看似矛盾。**判据是**：

| 接口 | 返回什么 | 用它的人是谁 | 权限点 |
|---|---|---|---|
| `GET /test-cases/{id}` | 用例内容 | **读用例的人** | `testcase:view` |
| `GET /test-suites/{id}/deletion-impact` | **「删除会有什么后果」** | **正在准备删除的人** | `testcase:suite:delete` |

> **规则**：**「写操作的辅助接口」应当与写操作同权限点，而不是与读操作同。**
> 否则「能不能看影响面」与「能不能执行」会成为两个独立的能力，
> 而**任何只有读权限的人都能通过它推断出目录结构的规模**。

---

## 6. 五层判定与**不可调换的顺序**

### 6.1 读操作的判定（3 层）

```text
① 权限点（@RequiresPermission → M03 的 PermissionChecker）
② 可见性（用例所属 M06 项目是否可见 → M06 的 ProjectVisibilityFacade）
③ 项目角色（≥ VIEWER → M06 的 ProjectQueryFacade.projectRoleOf + 本地比等级）
```

> **③ 对读操作的要求是「≥ VIEWER」**：只要是项目成员（含观察者）就能看用例。
> 而**可见性（②）已经覆盖了「非成员但项目可见」的情况**（例如治理者）。
> **因此 ③ 在读路径上实际上不构成额外限制**——它存在的意义是
> **让「读」与「写」用同一套判定骨架**（写是 `≥ MEMBER`）。

### 6.2 写操作的判定（7 步，**顺序不可调换**）

```text
① 登录态（M03 的拦截器，未登录 401）
② 权限点（@RequiresPermission，不通过 403）
③ 可见性（isProjectVisible；不可见 → TEST_CASE_NOT_FOUND，**不是 403**）
④ 项目只读（isProjectWritable；M06 项目已归档 → TEST_CASE_NOT_WRITABLE）
⑤ 项目角色（≥ MEMBER，或 governor）
⑥ 状态机 + 额外前置条件（TestCaseStatusPolicy / SuiteHierarchyPolicy）
⑦ 内控（套件层级校验、跨模块可写性校验）
```

> ⚠️ **第 ④ 步在 M09 比 M08 多一层**：M08 只判「M06 项目是否归档」，
> 而 M09 有**两层容器**（M06 项目 + M09 测试项目），因此第 ④ 步实际是**两步**：
>
> ```text
> ④a. M06 项目是否归档（isProjectWritable）  → TEST_CASE_NOT_WRITABLE
> ④b. M09 测试项目是否归档（本地判定）        → TEST_CASE_NOT_WRITABLE
> ```
>
> **两者返回同一个错误码**（`04-api-contract.md` §2.1.2 的取舍），
> 但**文案必须指出三种可能**（用例已归档 / 测试项目已归档 / M06 项目已归档）——
> 因为**三者的排查动作不同**（恢复用例 / 取消测试项目归档 / 取消项目归档）。
> **落点**：`02-domain-model.md` §3.6 与 `09-test-plan.md` §3.6。

### 6.3 顺序不可调换的**四个理由**

| # | 顺序 | 调换的后果 |
|---|---|---|
| 1 | **权限点（②）在可见性（③）之前** | 反过来会让「没权限的人」与「看不到的人」都得到 `TEST_CASE_NOT_FOUND`——**用户无法区分「我该找管理员开权限」与「这个用例不在我的范围」** |
| 2 | **可见性（③）在项目角色（⑤）之前** | 反过来会对「看不到这个项目的人」返回权限错误——**泄露了「这个用例存在」这一事实** |
| 3 | **项目只读（④）在状态机（⑥）之前** | 反过来会对**归档容器**下的用例返回「状态流转非法」——**用户会去查状态机，而真正的原因是容器归档了**（O-27 的同类问题：错误指向错误的字段） |
| 4 | **状态机（⑥）在持久化之前** | 反过来会**先改数据再报错**（M05 的教训） |

### 6.4 治理者（`governor`）

| 层 | 治理者是否豁免 |
|---|---|
| ② 权限点 | **不豁免**（治理者也必须持有权限点） |
| ③ 可见性 | 治理者的数据范围是 `ALL` → **可见性判定必然通过**（M06 的 `VisibleProjects.all()`） |
| ④ 项目只读 | **不豁免**（归档是冻结） |
| ⑤ 项目角色 | **豁免**（治理者视为隐式 `OWNER`，M06 决策 D78） |
| ⑥ 状态机 | **不豁免** |
| ⑦ 内控（套件层级、跨模块可写性） | **不豁免** |

**治理者的判定来源**：**不自己判**——用 M06 返回的 `governor` 标记（O-25 的修复）。

> **★ O-25 的教训必须写在这里**：O-25 的根因是「后端允许、界面挡住」，
> 而它之所以发生，是因为**前端拿不到「你是治理者」这个事实**。
> M06 已修，**M09 的用例详情与每个列表项都必须返回 `governor`**
> （`04-api-contract.md` §4.4.2）。
> **`09-test-plan.md` §3.11 的核心断言**：「后端 `allowedActions` 里的每个动作，
> 前端对应按钮**必须可点**」——这条断言的**根因检查**就是「`governor` 有没有传对」。
>
> ⚠️ **M09 比 M08 多一个 `governor` 的落点**：`04-api-contract.md` §4.4.2 说明
> M09 的**列表项**也要带 `governor`（因为「从池视图快捷创建到某项目」这类交互）。
> **这是 O-25 修复模式的直接沿用，不是新发现。**

### 6.5 内控层（M09 的三个纯内控规则）

M09 **没有四眼原则**（用例没有「验收」环节），但有**三个内控校验**：

| # | 规则 | 触发 | 失败码 | 治理者豁免 |
|---|---|---|---|---|
| 1 | **套件必须在同一测试项目内** | 创建用例 / 改 `testSuiteId` / 创建套件 / 移动套件 | `TEST_SUITE_NOT_IN_SAME_PROJECT`（400） | **否** |
| 2 | **不能把套件移到自己的子树下** | 移动套件 | `TEST_SUITE_MOVE_INTO_DESCENDANT`（409） | **否** |
| 3 | **关联目标必须可写**（调 M07 / M08 的 Facade） | 关联需求 / 关联任务 | `TEST_CASE_LINK_TARGET_NOT_WRITABLE`（409） | **否** |

**为什么它们属于「内控」而不是「权限」**：

- 第 1 / 2 条是**结构完整性**（不是「谁能做什么」）——
  一个持有 `testcase:suite:update` 的人**可以**移动套件，
  但**不能**把它移进自己的子树（那会产生一个自引用的循环，让树遍历无限递归）
- 第 3 条是**跨模块的职责边界**——一个人**可以**持有 `testcase:link:requirement`，
  但**不能**关联一个已完结或所在项目已归档的需求

**第 3 条与 M08 的 `isProjectWritable` 的区别**（必须写清）：

| | M08 的 ④ 层 | M09 的第 3 条 |
|---|---|---|
| 判的是谁 | **用例自己所属的 M06 项目** | **要关联的那个外部对象**（需求 / 任务） |
| 谁提供判定 | `ProjectQueryFacade.isProjectWritable` | `RequirementQueryFacade.isRequirementWritable` / `TaskQueryFacade.isTaskWritable` |
| fail-closed | 是 | **是**（M06 不可用 → `false`） |

> ⚠️ **第 3 条是 M09 唯一一处「跨模块的 fail-closed」**，
> 它在 `02-domain-model.md` §9.1.2 与 `04-api-contract.md` §8.1 的五步里已经定义。
> **本文件只登记它的权限归属**：它**不是**权限判定（不产生 403），
> 而是**写前的可写性校验**（产生 409）。
> **因此它落在第 ⑦ 层（内控），不在第 ② 层**。

### 6.6 一个必须写下的边界：**`allowedActions` 不是权限判定**

`allowedActions` 是**给前端渲染用的**（`04-api-contract.md` §4.4.1）。
**后端不信任它**——每个写请求仍然**独立**走完 §6.2 的 7 步。

```text
前端：allowedActions 里有 "archive" → 渲染「归档」按钮
后端：收到 POST /archive → 重新走 7 步 → 可能仍然拒绝
      （因为两次请求之间状态变了、角色变了、容器被归档了……）
```

**这不是冗余，是必须的**：`allowedActions` 是一个**快照**，
而快照与真实状态之间**必然**有时间差。

---

## 7. 数据范围由 M06 决定（**M09 不消费 `DataScopeSnapshot`**）

### 7.1 三种分支的映射

| `VisibleProjects` | M09 的 SQL 条件 | 响应 |
|---|---|---|
| `unrestricted = true` | **不加项目条件** | 正常 |
| `unrestricted = false, truncated = false` | `project_id IN (:projectIds)` | 正常 |
| `unrestricted = false, truncated = true` | `project_id IN (:projectIds)` | **额外带 `degradations`**（可见范围被截断） |

### 7.2 三条不可违反的规则

| # | 规则 | 违反的后果 |
|---|---|---|
| 1 | **M06 不可用时，用例池返回空列表**（**不是「全部」**） | 一次跨模块故障会让**每个租户看到别人的用例**——这不是降级，是**越权** |
| 2 | **写操作时 M06 不可用 → fail-closed（拒绝）** | 放行的代价是「数据被改错且无法回滚」；拒绝的代价只是「暂时不能写」 |
| 3 | **`projectIds` 为空列表时返回空结果，不返回全部** | 空列表的含义是「没有可见项目」，不是「不过滤」 |

### 7.3 一个坑：`unrestricted` 与「`projectIds` 为空」的区分

```text
unrestricted = true,  projectIds = []      → 不加条件（全租户可见）
unrestricted = false, projectIds = []      → 必须返回空结果（一个项目都不可见）
```

**两者的 SQL 不同**（前者无 `WHERE project_id`，后者是 `WHERE project_id IN ()` → 空集）。
**若把两者都实现成「不加条件」，第二个场景会泄露全租户的用例。**

> `VisibleProjects` 提供了两个静态工厂（`all()` / `none()`），
> **`none()` 刻意不叫 `unrestricted()`**——就是为了避免调用方误用。
> M09 的实现必须**显式判断 `unrestricted`**，不能只看 `projectIds.isEmpty()`。
> `09-test-plan.md` §3.4 会**专门测这两个场景**。

### 7.4 M09 的一处**特有简化**：容器层级不引入第二套可见性

M09 有 **M06 项目 → M09 测试项目 → 套件 → 用例** 四层结构，
但**可见性只有一层**（M06 项目）：

| 层 | 可见性来源 |
|---|---|
| M06 项目 | `visibleProjects` |
| **M09 测试项目** | **继承**它所属的 M06 项目（`01-module-design.md` §5.1） |
| **套件** | **继承**同一个 M06 项目 |
| **用例** | **继承**同一个 M06 项目 |

> ⚠️ **这三层的继承关系是一条不变式**：
> `test_project.project_id` / `test_suite.project_id` / `test_case.project_id`
> **必须指向同一个 M06 项目**（`03-database-design.md` §4.1 的复合外键让它**在库层成立**）。
>
> **因此 M09 的可见性判定只需要一次**（拿到 `visibleProjects` 后按 `project_id IN (...)` 过滤），
> **不需要「逐层校验」**——而这是「两层容器」这个设计**没有变复杂**的关键。

---

## 8. M03 的必做改动（**四处，精确到行**）

### 8.1 `IamPermissionCatalog` 的三处（**已核实当前行号**）

**文件**：`backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/IamPermissionCatalog.java`

| # | 位置（当前行号） | 改动 | 不改的后果 |
|---|---|---|---|
| 1 | 第 **98–110** 行的 `TENANT_COMMON_CROSS` | 在 `"task:"` 之后追加 `"testcase:"` | `TENANT_OWNER` / `TENANT_ADMIN` 进不去测试用例页，且**不报错**（菜单不显示、接口 403） |
| 2 | 第 **143–155** 行的 `PLATFORM_ADMIN.crossModulePrefixes` | 在 `"task:"` 之后追加 `"testcase:"` | 平台管理员缺 `testcase:*` → **守卫测试直接红**（`IamPermissionCatalogTest` 第 73–90 行断言「平台管理员持有全部已注册权限点」）——**这是三处里唯一会主动报错的一处** |
| 3 | 第 **193–194** 行的 `TENANT_MEMBER.crossModulePrefixes` | 在 `"task:view"` 之后追加 `"testcase:view"`（**只加这一个**） | 普通成员默认看不到用例（**静默**） |

**改动后的预期形态**：

```java
// 第 1 处（第 98–110 行）
private static final List<String> TENANT_COMMON_CROSS =
        List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                "system:custom-field:", "system:menu:view", "audit:log:view",
                "project:",
                "requirement:",
                "task:",
                // M09 Nexora_TestCase 交付时新增（Nexora_TestCase/05-permission-matrix.md §8.1）：
                // 不加这一项，TENANT_OWNER / TENANT_ADMIN 进不去测试用例页且**不报错**
                "testcase:");

// 第 2 处（第 143–155 行，PLATFORM_ADMIN）
List.of("tenant:", "organization:", "iam:", "system:", "audit:",
        "project:", "requirement:", "task:",
        // M09：同上，这是三处改动里**唯一会主动报错**的一处
        "testcase:")

// 第 3 处（第 193–194 行，TENANT_MEMBER）
List.of("project:view", "project:member:view", "requirement:view", "task:view",
        // M09：普通成员默认**只读**（01-module-design.md §4.9 D9）。
        // 放宽是租户可以自己做的，收紧会让已用起来的租户突然失去能力
        "testcase:view")
```

> **三处改动与 M06（`project:`）、M07（`requirement:`）、M08（`task:`）的交付改动逐字同构**
> —— 这是「新增模块必须同步这里」的**第四次执行**。
> **建议**：M11 / M13 交付时还会做第五、第六次。
> **若某次重构要把这 18 个权限点的默认授权收敛成一份声明式配置，那是平台级重构**
> ——**登记为跨模块待办**（与 M08 §8.1 的同一建议）。

### 8.2 `IamPermissionCatalogTest` 的第一处（**这处很容易漏**）

**文件**：`backend/Nexora_App/src/test/java/com/nexora/iam/IamPermissionCatalogTest.java`

| # | 位置（当前行号） | 改动 | 不改的后果 |
|---|---|---|---|
| 4 | 第 **130–135** 行的断言 | 在 `noneMatch` 的四个前缀后加 `\|\| code.startsWith("testcase:")` | **M09 的 `ORG_*` 不持有点没有测试保护**——只能靠本文档与评审。**若将来有人给 `ORG_*` 加了 `"testcase:"`，测试不会红** |

**改动后的预期形态**：

```java
assertThat(permissions)
        .as("企业级角色 %s 不应持有系统管理权限", definition.code())
        .noneMatch(code -> code.startsWith("system:")
                || code.startsWith("project:")
                || code.startsWith("requirement:")
                || code.startsWith("task:")
                // M09 Nexora_TestCase 交付时新增（05-permission-matrix.md §4.5）
                || code.startsWith("testcase:"));
```

> ⚠️ **为什么要单独列这一处**：M06 / M07 / M08 交付时**都改了它**
> （注释原文：「M06 / M07 / M08 交付时按各自 `05-permission-matrix.md` §8.4 扩展」），
> 说明它是一条**每次都要改的既有惯例**，而不是一次性的。
> **M09 的 §8.4 就是本节的落点**（与前三者的编号一致）。

### 8.3 `iam_permission` 表（**不需要手写迁移**）

**权限点由 M03 的启动初始化器扫描 `@RequiresPermission` 自动收集**，
`IamPermissionCatalog.PERMISSION_POINTS` 只列 **`iam:*`** 的权限点（M03 自己的）。
**M09 的 18 个 `testcase:` 权限点不写进 `PERMISSION_POINTS`**——
它们由注解扫描收集（`IamPermissionCatalog` 的类注释原文：
「其它模块的权限点（`tenant:*` / `organization:*` 等）不在此列，由启动初始化器扫描
`@RequiresPermission` 注解自动收集」）。

**因此 M09 不需要任何 `iam` 的迁移脚本。**

### 8.4 **不需要**改 `iam_permission` 的 CHECK

`ck_iam_permission_code_format` 的正则与 `PermissionCode` 的正则一致
（`^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$`），
M09 的 18 个权限点**全部满足**（§3.1 逐条核对）→ **不需要改 CHECK**。

---

## 9. 高危操作与二次确认

### 9.1 六个高危动作（与 `01-module-design.md` §10.2 一致）

| # | 审计动作 | 端点 | 二次确认 | 为什么高危 |
| 0 | `testcase.run.execute` | `POST /test-runs/{runId}/execute` / `cancel` | **是** | 会触发或取消外部执行服务动作 |
|---|---|---|---|---|
| 1 | `testcase.project.delete` | `DELETE /test-projects/{testProjectId}` | **是** | **物理删除**测试项目 + **要求先清空**（不级联，但删除本身不可逆） |
| 2 | `testcase.project.archive` | `POST /test-projects/{testProjectId}/archive` | **是** | **一次操作让 N 条用例变只读**（返回 `affectedCaseCount`） |
| 3 | `testcase.suite.move` | `POST /test-suites/{testSuiteId}/move` | **是** | **一次改动影响整棵子树的 `path`** |
| 4 | `testcase.suite.delete` | `DELETE /test-suites/{testSuiteId}` | **是** | **级联删整棵子树**；用例被移到未分组 |
| 5 | `testcase.archive` | `POST /test-cases/{testCaseId}/archive` | **是** | **唯一终态，不可逆**（`02-domain-model.md` §3.2） |
| 6 | `testcase.attachment.delete` | `DELETE /test-cases/{testCaseId}/attachments/{attachmentId}` | **是** | **物理删除**元数据，且外部对象键失效 |

**执行/取消及原有 6 个高危操作均要求二次确认；Webhook 通过签名与重放保护，不走用户权限点。**

> ⚠️ **M09 与 M08 的一处差异**：M08 有 5 个要确认、1 个不要（删除评论是软删除，可追溯）。
> **M09 的 6 个全部要确认**——因为 **M09 没有任何软删除的实体**：
> 关联（`test_case_link` / 标签 / 关联需求）走**整体替换**（不是删除，§7.2）
> 而附件与套件是**物理删除**。
> **这同时说明「为什么 M09 没有『删除用例』的接口」**（§3.4）。

### 9.2 实现方式（**复用 Core，不自己实现**）

```java
CommandSupport.requireConfirmed(command.confirmed(), "删除测试项目");
// 未确认 → ErrorCode.CONFIRMATION_REQUIRED（HTTP 428）
// 消息："删除测试项目属高危操作，需二次确认"
```

**Core 的 `CommandSupport` 的 Javadoc 原文**：「二次确认的拒绝语义
（错误码 `CONFIRMATION_REQUIRED`）必须全平台一致。它是一道安全闸门，
各模块各写一份，闸门就会随抄写次数逐渐走样（例如某一份被改成默认放行），
而这类缺陷不会在任何单模块测试里暴露。」

> ⚠️ **`CommandSupport.requireConfirmed` 收的是包装类型 `Boolean`**（O-31 的修复）：
> **`false` 与「未传」是两个不同的语义**（前者 400、后者 428）。
> **`04-api-contract.md` §1.8 的注记是这一条的契约侧说明。**

### 9.3 一个必须写下的边界：**二次确认不是权限**

| 概念 | 回答的问题 | 失败码 |
|---|---|---|
| 权限点 | 「你能不能用这个功能」 | 403 |
| 项目角色 | 「在这个项目里你是谁」 | 403 |
| **二次确认** | 「你是否明确知道自己在做什么」 | **428**（`CONFIRMATION_REQUIRED`） |

**一个持有 `testcase:project:delete` 的人，仍然需要 `confirmed: true`。**
反之，一个没有它的人，**带不带 `confirmed` 都是 403**——
因为**权限点在二次确认之前判定**（§6.2 的 ② 在 ⑦ 之前）。

### 9.4 为什么 `testcase.suite.delete` 要**两次**知情（本模块特有）

删除套件是本模块唯一的「破坏性 + 影响面不自明」的操作，因此它有两道知情机制：

```text
① GET /test-suites/{id}/deletion-impact   → 前端在弹窗里显示「将删除 4 个套件，12 条用例移到未分组」
② DELETE /test-suites/{id} { confirmed: true } → 用户点「确认删除」
```

> **这两步都不构成权限判定**（§9.3），但**第一步让第二步成为「知情同意」而不是「盲点」**。
> **`04-api-contract.md` §3.6 是本节的契约侧落点**；
> **它是 M09 唯一一个「超出 §19 明文要求」的接口**，理由就在这里。

---

## 10. 权限拒绝的审计（**M09 不得重复实现**）

### 10.1 事实基线

| 事实 | 位置 |
|---|---|
| `PermissionDeniedEvent` 的**唯一埋点**在 M03 | `PermissionCheckerImpl.require` |
| M09 **不发布**任何「权限拒绝」事件 | — |
| M09 **不写**任何「权限拒绝」的审计 | — |

**理由**（与 M07 §10 / M08 §10 同源）：
若 M09 也写一份「权限拒绝」的审计，同一次拒绝会在审计表里出现**两条**
（M03 一条 + M09 一条），而两条的字段口径可能不同 →
**审计表里出现两种口径**，这正是 `CommandSupport` 的 Javadoc 要避免的。

### 10.2 内控层的拒绝**要不要**审计？

| 拒绝类型 | 谁负责审计 | M09 做什么 |
|---|---|---|
| 权限点不足（403） | **M03** | 什么都不做 |
| 项目角色不足（403） | **M06** 的 `ProjectAccessGuard` | 什么都不做 |
| **套件层级非法**（400 / 409） | **M09**（这是 M09 独有的内控规则） | **不写审计**（理由同下） |
| **关联目标不可写**（409） | **M09**（跨模块 fail-closed） | **不写审计**（理由同下） |

**两类内控拒绝都**不写审计****：

1. 它们**不是**「有人做了坏事」，而是「一次不合规的尝试被拦下」
2. 写审计需要 `CommandSupport.audit`，而它要求「**持久化之后**」调用
   （其 Javadoc 原文：「调用点必须位于持久化**之后**，否则会出现
   『审计说改了、实际没改』」）。内控拒绝时**没有持久化** → 不该写审计
3. **访问日志已经记录了这次 409 / 400**

**登记为 D9-2 待评审**（与 M08 的 D64 同类；若合规要求「所有内控拒绝都要留痕」，
则需平台级方案，而不是 M09 单独加）。

---

## 11. 前端权限与菜单

### 11.1 前端只做**展示层显隐**，不是安全边界

```text
前端：Can / RequirePermission / ProjectRoleGuard → 隐藏按钮
后端：@RequiresPermission + 五层判定 → 真正的拦截
```

**隐藏按钮只是体验优化。** 本文件的这份表 + `09-test-plan.md` §4.2
的架构测试，是**后端**的保证。

### 11.2 M09 的权限点常量（`frontend/src/modules/testcase/permissions.ts`）

```ts
export const TESTCASE_PERMISSIONS = {
  VIEW: "testcase:view",
  CREATE: "testcase:create",
  UPDATE: "testcase:update",
  STATUS_CHANGE: "testcase:status:change",
  ARCHIVE: "testcase:archive",
  PROJECT_CREATE: "testcase:project:create",
  PROJECT_UPDATE: "testcase:project:update",
  PROJECT_ARCHIVE: "testcase:project:archive",
  PROJECT_DELETE: "testcase:project:delete",
  SUITE_CREATE: "testcase:suite:create",
  SUITE_UPDATE: "testcase:suite:update",
  SUITE_DELETE: "testcase:suite:delete",
  TAG_REPLACE: "testcase:tag:replace",
  LINK_REPLACE: "testcase:link:replace",
  LINK_REQUIREMENT: "testcase:link:requirement",
  LINK_TASK: "testcase:link:task",
  ATTACHMENT_ADD: "testcase:attachment:add",
  ATTACHMENT_DELETE: "testcase:attachment:delete",
} as const;
```

**18 个常量与后端 §3.1 的 18 个权限点一一对应**。
`09-test-plan.md` §5.3 会加一条**契约测试**（前端常量的数量与拼写 == 后端文档的清单）。

### 11.3 三层判定（**与 M07 / M08 同构**）

```text
① 权限点（Can / RequirePermission）      → 「你能不能用这个功能」
② 项目角色（≥ MEMBER）+ governor         → 「在这个项目里你是谁」
③ 状态（allowedActions）                  → 「现在这个状态允许做什么」
```

**三层都是 AND 关系**。**第 ③ 层的来源是后端的 `allowedActions`**——
前端**不维护状态机副本**（`01-module-design.md` §4.5）。

> ⚠️ **M09 的 ③ 层比 M08 多一个依赖**：`activate` 依赖于 **`steps.total >= 1`**
> （`04-api-contract.md` §4.4.1）——
> 它是 `allowedActions` 里唯一需要**额外查询**才能算出的动作。
> **它必须由后端算**：若前端自己判，它就要拉步骤列表再数一遍
> ——**同一规则的第二份实现**（硬约束 2），且会与后端漂移。

### 11.4 角色等级比较的**跨模块待办**（**第四次登记**）

`frontend/src/modules/requirement/permissions.ts` 的注释原文：

> **登记为跨模块待办**：M08/M09 也需要同一套等级比较，届时一并上提。

**M09 的处理**：**与 M07 / M08 完全一致**——从 `@/modules/project/permissions` 导入
（`PROJECT_ROLE_LEVELS` / `roleAtLeast` / `roleAtLeastOrGovernor`），
**不复制一份**（复制会立刻产生「两处各写一份、后端加角色时必然分叉」的问题）。

**并把待办再挂一轮**（`07-ui-pages.md` §7.3 会写）：

```text
登记为跨模块待办（第四次）：
  M07 交付时已登记，M08 第二次，M09 第三次确认仍未上提
  （硬约束：不改其它模块的文件）。
  上提目标：@/app/permissions/role-levels.ts
  触发条件：下一次「允许改其它模块文件」的交付。
  代价（继续不上提）：M06 的 permissions.ts 被 M07/M08/M09 依赖，
                    而它一旦重命名导出，三个模块同时编译失败。
```

> ⚠️ **四次登记是同一个模式的**症状**，不是解决方案**。
> 本稿的立场：**M09 交付时若允许改 `frontend/src/modules/project/permissions.ts`
> 之外的文件（即新建一个共享模块），应当一并做掉**；
> **若不允许，就继续挂第五次**——但**应当在 `ROADMAP.md` 里把它列为一个显式的技术债条目**，
> 而不是继续散落在四个模块的注释里。
> **落点**：Task #350 同步 `ROADMAP.md` 时会加这条。

### 11.5 菜单与 Tab

| 贡献 | 值 | 说明 |
|---|---|---|
| `navItems` | `{ to: "/testcases", label: "测试用例", icon: … }` | 用例池（跨项目） |
| `projectTabs` | **无** | ⚠️ **M09 不加项目详情页 Tab**（`01-module-design.md` §11.2） |
| `projectRoutes` | **无** | 同上 |

> ⚠️ **「不加项目 Tab」是一个必须解释的决策**（`01-module-design.md` §11.2）：
>
> 1. **M06 的 `project-tabs.ts` 没有给 M09 留位**（已核实）：
>    它只预留了 M07 的 `requirements`(20) 与 M08 的 `board`(5) / `issues`(25)。
>    **若 M09 要加 Tab，必须改 M06 的文件** —— 违反「M09 只改自己的文件」的硬约束。
> 2. **M09 的核心入口是「测试项目」而不是「项目」**（`01-module-design.md` §4.1 的三层容器）：
>    测试用例挂在**测试项目**下，而一个 M06 项目可以有很多测试项目。
>    在项目详情页放一个 Tab 会**诱导用户以为「这个项目的所有用例都在这里」**，
>    而实际只显示了其中一部分（还要再选测试项目）。
> 3. **因此 M09 的入口是 `navItems` 里的「测试用例」**（池视图 §4.3）
>    —— 用户从那里选项目、选测试项目、选套件。
>
> **登记为 P-PERM-3 待评审**。**若评审认为必须加 Tab**，
> 则要改 `project-tabs.ts`（那是 M06 的文件），
> **且 `order` 需要 M06 现在预留**（M08 的注释原文：「它们交付时**不需要改本文件**」
> —— M09 若破了这个约定，应当在 M06 的文件里显式留位。）

---

## 12. 测试清单

### 12.1 自动化测试（**28 条**）

**本清单是权限矩阵的验收标准。`09-test-plan.md` 的编号是执行顺序的编号，
若两份清单不一致，以本清单为准。**

| # | 用例 | 层 | 断言 |
|---|---|---|---|
| 1 | 18 个权限点全部匹配 `PermissionCode` 正则 | 单元 | 逐个构造 `PermissionCode` 不抛异常 |
| 2 | 18 个权限点的**段数 ≤ 3** | 单元 | 逐个断言 `value.split(":").length <= 3` |
| 3 | 18 个权限点的长度 ≤ 96 | 单元 | 逐个断言 `value.length() <= 96` |
| 4 | 前端常量的数量 == 18 | 契约 | 读 `permissions.ts`，断言 `Object.keys(TESTCASE_PERMISSIONS).length === 18` |
| 5 | 前端常量的拼写与后端文档一致 | 契约 | 逐条比对 §3.1 的清单 |
| 6 | **每个权限点至少被一个内置角色持有** | 架构 | 遍历 18 个权限点，断言在 7 个内置角色的授权里**至少出现一次**（`IamPermissionCatalogTest` 第 55–70 行已有此测试） |
| 7 | `PLATFORM_ADMIN` 持有全部 18 个 `testcase:*` | 单元 | `IamPermissionCatalogTest` 第 72–90 行的既有守卫（**这是三处改动里唯一会主动报错的**） |
| 8 | `TENANT_OWNER` / `TENANT_ADMIN` 持有全部 18 个 | 单元 | 通过 `TENANT_COMMON_CROSS` 的 `"testcase:"` 前缀 |
| 9 | `TENANT_MEMBER` 持有**恰好 1 个**（`testcase:view`） | 单元 | 断言 `testcase:create` / `testcase:update` / `testcase:archive` **不**被持有 |
| 10 | `ORG_*` 持有 **0 个** `testcase:*` | 单元 | **`IamPermissionCatalogTest` 第 130–135 行的断言必须扩展**（§8.2），否则这条无保护 |
| 11 | **每个 `@RequestMapping` 方法都有 `@RequiresPermission`** | 架构 | 扫描 M09 的 Controller，断言「方法数 == 带注解的方法数」（**无遗漏**） |
| 12 | 注解值都在 18 个权限点里 | 架构 | 扫描全部 `@RequiresPermission` 的值，断言集合 == §3.1 的清单（**无拼写错误**） |
| 13 | 注解的**数量分布**与 §5.2 一致 | 架构 | **从注解上统计**并与 §5.2 的清单比对（**不要硬编码数字，见 §5.2 的注记**） |
| 14 | `archive` 端点用 `testcase:archive`，**不是** `testcase:status:change` | 架构 | 防 §5.4 易错点 2 |
| 15 | `PUT .../requirement` 用 `testcase:link:requirement` | 架构 | 防 §5.4 易错点 3 |
| 16 | `PUT .../links` 用 `testcase:link:replace`（**不是** `link:requirement`） | 架构 | 防 §5.4 易错点 4（§3.2 的命名陷阱） |
| 17 | `GET .../deletion-impact` 用 `testcase:suite:delete`（**不是** `view`） | 架构 | 防 §5.4 易错点 5（§5.5 的规则） |
| 18 | `GET /api/v1/testcases`（池）**有** `testcase:view` 注解 | 架构 | 防 §5.4 易错点 1 |
| 19 | 无 `testcase:view` 时，用例池返回 **403** | 集成 | 用只持有 `project:view` 的角色 |
| 20 | 无 `testcase:create` 时创建返回 **403** | 集成 | |
| 21 | `TENANT_MEMBER` 能读用例列表（200）、**不能**创建（403） | 集成 | §4.4 的「默认更严」的端到端验证 |
| 22 | `TENANT_MEMBER` **不能**看到版本历史之外的东西？ | 集成 | **不适用**——`view` 覆盖版本历史（§4.3 的登记）。此条改为：`TENANT_MEMBER` 能读版本列表（200） |
| 23 | 非项目成员（但项目可见）能读用例（200） | 集成 | ③ 层的「≥ VIEWER」 |
| 24 | 非项目成员（但项目可见）**不能**写用例（403） | 集成 | ⑤ 层的「≥ MEMBER」 |
| 25 | **治理者**（数据范围 `ALL`）能写用例，且详情返回 `governor: true` | 集成 | **O-25 的核心断言** |
| 26 | **治理者的 `allowedActions` 非空**（在状态允许时） | 集成 | **O-25 的正面验证**：后端放行 ⇒ `allowedActions` 里有它 |
| 27 | **治理者的 `governor` 在列表项上也返回 `true`** | 集成 | `04-api-contract.md` §4.4.2 的 M09 特有要求 |
| 28 | **M06 项目归档 ⇒ 所有写操作 403 `TEST_CASE_NOT_WRITABLE`**；**M09 测试项目归档 ⇒ 同上** | 集成 | §6.2 的 ④a 与 ④b，且**错误码相同**（文案区分） |

### 12.2 手工验证（**9 条**）

| # | 场景 | 期望 |
|---|---|---|
| 1 | `ORG_ADMIN` 登录 | **看不到「测试用例」菜单**（§4.5 的静默失败——确认它是「按设计」而不是「坏了」） |
| 2 | `TENANT_MEMBER` 登录 | 看得到「测试用例」菜单；**所有写按钮不可见**；能看版本历史 |
| 3 | `TENANT_OWNER` 登录 | 全部按钮可见；删除套件时先看到影响预览，再弹二次确认 |
| 4 | 治理者（数据范围 `ALL` 的普通员工）登录 | **写按钮可见**（O-25 的验收） |
| 5 | 从用例池快捷创建一个用例到某项目 | **不需要逐个点进项目详情**（`governor` 在列表项上的验收，§4.4.2） |
| 6 | 在 `DRAFT` 状态且**0 步**的用例上 | 「激活」按钮**不可见**（`allowedActions` 不含 `activate`，§11.3 的注记） |
| 7 | 归档一条 `ACTIVE` 用例 | 得到明确的二次确认；归档后版本历史**仍可查**（§4.8 的语义） |
| 8 | 关联一个**已完结**的需求 | 得到「关联目标当前不可修改」的**具体**消息（不是笼统的「失败」） |
| 9 | 关联一个**别的项目**的健康需求 | 得到「只能关联本项目的需求或任务」（**与第 8 条不同的消息**，§6.5 的 4b/4c 分工） |

---

## 13. 待评审确认（P-PERM 起）

| # | 事项 | 本稿的倾向 | 依据强度 |
|---|---|---|---|
| **P-PERM-1** | `testcase:link:replace` 与 `testcase:link:requirement` 的命名歧义 | **不改名**（改名要动表名，代价大于收益，§3.2） | 中 |
| **P-PERM-2** | `testcase:view` 覆盖版本历史与变更记录（无「只看用例不看历史」的配置） | **采用**（§4.3）；若需区分，应当用更细的数据范围 | 中高 |
| **P-PERM-3** | **不加项目详情页 Tab**（入口只在 `navItems`） | **采用**（§11.5 的三条理由） | 中高 |
| **P-PERM-4** | 18 个权限点的 `highRisk` 全部为 `false` | **采用**（§3.5） | 高 |
| **P-PERM-5** | 套件的「移动」与「改名」共用 `testcase:suite:update` | **采用**（§3.3.1）；风险由二次确认管 | 中高 |
| **P-PERM-6** | 测试项目的「归档 / 取消归档」共用 `testcase:project:archive` | **采用**（§3.3.1）；拆开会产生「没人能解除只读」的死结 | 高 |
| **P-PERM-7** | 全部用**方法级** `@RequiresPermission`（不用类级） | **采用**（§5.3） | 中高 |
| **P-PERM-8** | `GET /test-suites/{id}/deletion-impact` 用 **`testcase:suite:delete`** 而非 `view` | **采用**（§5.5 的规则） | 高 |
| **P-PERM-9** | 角色等级比较**继续不上提**（第四次登记） | **采用**；但建议在 `ROADMAP.md` 里列为显式技术债（§11.4） | 中 |
| **P-PERM-10** | **不加** `testcase:version:view` / `change-log:view` / `step:manage` | **采用**（§3.4） | 中高 |
| **P-PERM-11** | `ORG_*` 角色对用例接口无效（企业上下文恒为 0） | **接受现状**（§2 方案 A） | 中高 |
| **P-PERM-12** | 内控层的拒绝**不写审计** | **接受**（§10.2）；若合规要求留痕，走平台级方案 | 中 |

---

## 14. 需查证事项

| # | 需查证 | 核对结论（**核对日期 2026-09-27**） |
|---|---|---|
| **Q1** | `PermissionCode` 的正则与 `MAX_LENGTH`？ | ✅ **已核对**。`PermissionCode.java`：`MAX_LENGTH = 96`；`Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$")` —— **2–3 段** |
| **Q2** | 库层 `ck_iam_permission_code_format` 与正则一致吗？ | ✅ **已核对**（沿用 M08 §14 Q2 的结论）。`V300__iam_core_tables.sql` 的 CHECK；`IamPermissionCatalog` 的注释原文：「权限点编码受控为最多三段……四段无法注册」 |
| **Q3** | `TENANT_COMMON_CROSS` 现在有哪些项？ | ✅ **已核对**。第 98–110 行：`"tenant:"`, `"organization:"`, `"system:config:"`, `"system:dictionary:"`, `"system:custom-field:"`, `"system:menu:view"`, `"audit:log:view"`, `"project:"`, `"requirement:"`, `"task:"` —— **无 `"testcase:"`** |
| **Q4** | `PLATFORM_ADMIN.crossModulePrefixes` 现在有哪些项？ | ✅ **已核对**。第 143–155 行：`"tenant:"`, `"organization:"`, `"iam:"`, `"system:"`, `"audit:"`, `"project:"`, `"requirement:"`, `"task:"` —— **无 `"testcase:"`** |
| **Q5** | `TENANT_MEMBER.crossModulePrefixes` 现在有哪些项？ | ✅ **已核对**。第 193–194 行：`List.of("project:view", "project:member:view", "requirement:view", "task:view")` —— **无 `"testcase:view"`** |
| **Q6** | `PermissionPoint` 的 `highRisk` 语义？ | ✅ **已核对**。`IamPermissionCatalog` 的注释：「是否高危（**授予与使用均需二次确认**）」 |
| **Q7** | `IamPermissionCatalogTest` 有几条测试、分别断言什么？ | ✅ **已核对**（本会话打开读了全文）。**4 条**：① 每个已注册权限点至少被一个内置角色持有（第 55–70 行）② 平台管理员持有全部已注册权限点（第 72–90 行）③ 租户所有者持有系统配置类权限（第 92–110 行）④ **企业级角色不持有系统管理权限**（第 112–137 行，`noneMatch` 四个前缀）→ **M09 必须扩展 ④**（§8.2） |
| **Q8** | M06 / M07 / M08 交付时是否真的改了 `IamPermissionCatalog` 的三处？ | ✅ **已核对**。三处都有各自的注释（第 101–103 行 M06、104–106 行 M07、107–110 行 M08；第 149–155 行 M06/M07/M08；第 186–194 行 M06/M07/M08） |
| **Q9** | `PermissionDeniedEvent` 的埋点在哪？ | ✅ **已核对**（沿用 M07 §14 Q9 / M08 §14 Q9）：`PermissionCheckerImpl.require`。**M09 不重复实现** |
| **Q10** | `ProjectQueryFacade.projectRoleOf` 对治理者返回什么？ | ✅ **已核对**（沿用 M08 §14 Q10）。`Optional.empty()`；Javadoc：「数据范围为 `ALL` 的用户在**项目内等同 OWNER**，但他未必是成员」 |
| **Q11** | M06 是否已有 `governor` 标记？ | ✅ **已核对**（`docs/OPEN-DECISIONS.md` O-25）：已按方案 A 修复，项目详情返回 `governor: boolean`，前端有 `roleAtLeastOrGovernor` |
| **Q12** | M06 是否为 M09 预留了项目 Tab 的 order？ | ✅ **已核对**：**没有**。`project-tabs.ts` 只预留了 M07 的 `requirements`(20) 与 M08 的 `board`(5) / `issues`(25)（注释原文：「它们交付时**不需要改本文件**」）→ §11.5 第 1 条理由成立 |
| **Q13** | `ModuleGuardInterceptor` 的写方法判定？ | ✅ **已核对**。`ModuleGuardInterceptor.java` 第 79 行的 `isWriteRequest` 只放行 `GET`/`HEAD`/`OPTIONS`/`TRACE`，**其余全是写**（含 `PUT` / `PATCH`） |
| **Q14** | M07 / M08 的 `06-event-contract.md` 是否承诺 M09 订阅某些事件？ | ✅ **已核对**：**都没有**（M08 §4.1 的六个「预期订阅方含 M08」的表里**没有 M09**）→ M09 订阅 0 个是**有依据的**，不是「忘了写」 |
| **Q15** | `04-api-contract.md` §6 的「15 个权限点」是否需要回改？ | ✅ **已核对**：**需要**，实际 **18**（§0）。**已在本文件 §0 修正并回改 04** |
