# Nexora_Project 存疑事实查证结论

> 模块编号：M06　文档性质：**查证结论**（不是设计文档，不改变任何设计决策的效力）
> 查证对象：`docs/PROGRESS.md` §「需查证事项」列出的 **Q1–Q16**（`docs/PROGRESS.md:865-882`）
> 　　　　　＋ `08-reference-projects.md` §3.2 的 **P1–P6**（`docs/modules/Nexora_Project/08-reference-projects.md:148-188`）
> 　　　　　＋ 9 份文档正文中另外标注的 9 处「需查证」（见 §1.2）
> 查证日期：2026-09-18
> 信源优先级（`AGENTS.md:6-13`）：① 仓库既有代码/配置/迁移　② 项目开发计划与工程实施文档
> 　　　　　　　　　　　　　　　　　③ 官方文档与官方示例　④ 联网检索（一手来源优先）

---

## 0. 阅读须知：结论分类口径

本文档所有结论被归入以下四类之一，**请勿混用**：

| 分类 | 标记 | 含义 | 效力 |
|---|---|---|---|
| **项目已规定** | `【项目规定】` | 能在实施文档、AGENTS.md、既有代码/配置/迁移中找到明确条款 | **有约束力**，设计必须遵守 |
| **项目未规定** | `【未规定】` | 查遍了上述信源，确实没有条款 | 设计自由度；下列「建议」仅供评审 |
| **项目现状如此** | `【现状】` | 不是「规定」，而是代码/迁移事实（如某列的实际类型） | 是事实基线，改动需走评审 |
| **查不到** | `【查不到】` | 依赖尚未交付的模块、一手来源不可得，或核对路径已失效 | 不能据此下结论，须移交责任方 |

> **「业界建议」一律单独标注**，与「项目规定」分开写。
> 本文字节级引用的仓库文件路径与行号，均以查证当日（2026-09-18）的仓库状态为准。
> 官方文档引用为**一手来源**（Spring 官方 Javadoc / 参考文档、Plane 官方仓库源码），未引用博客或二手总结。

### 0.1 一句话总览

| 类别 | 项数 | 编号 |
|---|---|---|
| 项目已规定 | 3 | Q_D42（schema 归属）、Q_文档存储、Q_容量（「未规定」也是结论） |
| 项目现状如此（非规定） | 9 | Q1、Q2、Q3、Q3'、Q4（部分）、Q5、Q6、Q7、Q15 |
| 项目未规定（需建议） | 7 | Q8、Q9、Q10、Q11、Q12、Q13、Q14、Q16 |
| 查不到 | 1 | P6 |
| **发现设计基于错误前提** | **6 处** | 见 §3（其中 **E1 最严重**，E3/E5 为二手资料/未验证假设导致） |

> 说明：`docs/PROGRESS.md` 的清单是 **16 项**（Q1–Q16）；`08-reference-projects.md` §3.2 另有 **P1–P6**；
> M06 正文另标注 9 处（Q17–Q25，见 §1.2）。故本文档实际逐项查证 **31 项**，编号对照见 §1.1、§1.2。

---

## 1. 查证清单与编号对照

### 1.1 与 `docs/PROGRESS.md:865-882` 的 16 项对照

| 本文编号 | `docs/PROGRESS.md` 行 | 标注处（首现） |
|---|---|---|
| Q1 | 867 | `04-api-contract.md:828`、`05-permission-matrix.md:993` |
| Q2 | 868 | `05-permission-matrix.md:994` |
| Q3 | 869 | `05-permission-matrix.md:995` |
| Q4 | 870 | `06-event-contract.md:629` |
| Q5 | 871 | `06-event-contract.md:630` |
| Q6 | 872 | `06-event-contract.md:631` |
| Q7 | 873 | `06-event-contract.md:632` |
| Q8 | 874 | `04-api-contract.md:829`、`07-ui-pages.md:708` |
| Q9 | 875 | `04-api-contract.md:830`、`07-ui-pages.md:709` |
| Q10 | 876 | `04-api-contract.md:831`、`07-ui-pages.md:710` |
| Q11 | 877 | `07-ui-pages.md:711` |
| Q12 | 878 | `09-test-plan.md:740` |
| Q13 | 879 | `09-test-plan.md:741` |
| Q14 | 880 | `09-test-plan.md:742` |
| Q15 | 881 | `09-test-plan.md:743` |
| Q16 | 882 | `09-test-plan.md:744` |

### 1.2 M06 文档正文中额外标注的 9 项（Q17–Q25）

| 本文编号 | 标注处 | 原表述（摘要） |
|---|---|---|
| Q17 | `01-module-design.md:100`、`:778`、`:831`、`:854` | 项目方是否计划做文档存储（决策 D6） |
| Q18 | `01-module-design.md:359` | M04 `sys_custom_status` 无 Facade（决策 D7） |
| Q19 | `01-module-design.md:425` | 两套菜单源（前端 `REGISTERED_MODULES` vs 后端 `sys_menu`）如何收敛 |
| Q20 | `02-domain-model.md:200`、`:279`、`:840`；`03-database-design.md:756` | 单项目成员上限（决策 D37，本稿给 500） |
| Q21 | `03-database-design.md:322` | M03 是否有账号删除场景（`created_by` 是否需刷 NULL） |
| Q22 | `03-database-design.md:775-778` | 数据量与容量估算（实施文档未给租户规模假设） |
| Q23 | `05-permission-matrix.md:223` | M03 的 `FORBIDDEN` 响应是否透出权限点编码 |
| Q24 | `05-permission-matrix.md:253` | M03 权限点选择界面是否按作用域过滤（＝Q3 的另一视角） |
| Q25 | `07-ui-pages.md:228`、`:683` | 「项目时间线」的归属（§16 列在 M06，但无页面路由） |

---

## 2. 逐项查证结论

> 每条给：**结论分类 → 结论 → 依据（可核对）→ 建议**。
> 「查证来源」列同时给出仓库路径+行号 或 官方文档 URL。

### 2.1 Q1 — `created_by` 是数字主键还是登录名

| 项 | 内容 |
|---|---|
| **编号** | Q1（**本模块最危险的一条**） |
| **问题** | `CurrentOperatorResolver` 在 M06 接口上返回的是数字字符串还是登录名？ |
| **查证来源** | ① `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/application/AuthCommandService.java:124`<br>② `backend/Nexora_Core/src/main/java/com/nexora/core/security/CurrentOperatorResolver.java:36-39`<br>③ `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/adapter/input/web/WebSupport.java:37-47`<br>④ `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/PermissionCheckerImpl.java:86-93`<br>⑤ 各模块迁移的 `created_by varchar(64)`：`V100__tenant_core_tables.sql:16`、`V200__organization_core_tables.sql:144`、`V300__iam_core_tables.sql:25` |
| **结论** | **`【现状】` 数字主键的字符串形式**（`String.valueOf(iam_user.id)`），**不是登录名** |
| **依据** | 登录时 `StpUtil.login(user.getId())`（`AuthCommandService.java:124`）——Sa-Token 的 loginId **就是 `iam_user` 的数字主键**；`CurrentOperatorResolver.resolve()` 返回 `String.valueOf(loginId)`（`:37-38`）；M03 自己的 Web 层把同一 loginId 按数值解析并显式注释「解析当前登录用户标识（**数值型**）」（`WebSupport.java:37-47`），权限检查同样按主键解析（`PermissionCheckerImpl.java:86-93`）。列类型为 `varchar(64)`，故落库是「数字的字符串」。 |
| **建议** | **设计前提正确**：`p.created_by = String.valueOf(userId)` 成立。Q1 **不是**错误前提。<br>两点补强：① 未登录时返回常量 `"anonymous"`（`CurrentOperatorResolver.java:29`），此时 `SELF` 分支不匹配——建议 M06 在 `SELF` 分支加 `selfUserId != null` 前置判断，避免 `"anonymous"` 参与比较；② 建议在 `09-test-plan.md` 保留「创建后立刻 `GET /projects/my` 能看见」这条用例（它正是该缺陷的唯一可见信号）。 |

### 2.2 Q2 — `EmployeeSnapshot.userId` 与 `DataScopeSnapshot.selfUserId` 是否同一标识空间

| 项 | 内容 |
|---|---|
| **编号** | Q2 |
| **问题** | `EmployeeSnapshot.userId`（`String`）与 `DataScopeSnapshot.selfUserId`（`Long`）是否同一标识空间？ |
| **查证来源** | ① `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/EmployeeSnapshot.java:33`<br>② `backend/modules/Nexora_Organization/src/main/resources/db/migration/organization/V200__organization_core_tables.sql:133`、`:166-168`<br>③ `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/EmployeeResignedListener.java:73-80`<br>④ `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/api/DataScopeSnapshot.java:21` |
| **结论** | **`【现状】` 是同一标识空间（IAM 用户主键）**，仅 Java 类型不同 |
| **依据** | `core.employee.user_id` 是 `varchar(64)`，列注释写明「关联的**账号标识**，来自 Nexora_IAM……仅存标识，不建跨模块外键（§4.2）」（`V200:166-168`）；M03 自己在 `EmployeeResignedListener.java:73-80` 把 `EmployeeSnapshot.userId` **当账号主键解析**（`Long.valueOf(rawUserId)`，注释「标识非数值……无法停用账号」）——这是「同一标识空间」最直接的代码级证据。`DataScopeSnapshot.selfUserId` 是 `Long`，由 `DataScopeResolver` 从 `iam_user.id` 传入（`DataScopeResolver.java:49-56,71,75`）。 |
| **建议** | **设计前提正确**（归一为字符串比较即可）。Q2 **不是**错误前提。<br>建议：`【未规定】` 项目未规定「跨模块员工-账号标识的规范化形态」。M06 内部统一用 `String` 比较，并在 `02-domain-model.md` 把「`userId` 可空」的语义（档案可先于账号存在）与「同一标识空间」写在一处，避免后来者误判。 |

### 2.3 Q3 / Q24 — M03 权限点选择界面是否按作用域过滤

| 项 | 内容 |
|---|---|
| **编号** | Q3（＝Q24） |
| **问题** | M03 的角色配置界面是否按作用域过滤（`ORGANIZATION` 作用域是否隐藏 `project:*`）？ |
| **查证来源** | ① `frontend/src/modules/iam/components/PermissionTree.tsx:32-40`<br>② `frontend/src/modules/iam/types.ts:62-68`<br>③ `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/IamPermissionCatalog.java:81-93` |
| **结论** | **`【现状】` 不过滤** —— 界面无法按作用域过滤，因为它拿不到作用域信息 |
| **依据** | `PermissionTree.tsx:32-40` 只按 `permission.resource` 分组渲染，**全文无 `scope` 字样**；根因是 `Permission` 类型（`types.ts:62-68`）只有 `code` / `resource` / `action` / `description` / `highRisk`，**不含作用域字段**。另：`IamPermissionCatalog.TENANT_COMMON_CROSS`（`:81-83`）只授予 `tenant:` / `organization:` / `system:*` / `audit:log:view`，**不含 `project:`**——即内置角色默认都拿不到 `project:*`。 |
| **建议** | 设计 §4.4 的担忧**成立**（「无效授予」是静默的）。<br>三条可选路径（按代价升序）：① M06 交付前**不改 M03**，改在 M06 的角色配置说明里显式警告；② 建议 M03 在 `Permission` 响应里补 `scope` 字段并在界面灰显；③ 建议 M03 在 `IamPermissionCatalog` 增加 `project:` 前缀授予（**注意**：这会改变内置角色的默认权限，属安全影响，须独立评审）。**不推荐**③，因为「内置角色默认拿到 `project:*`」与 `05-permission-matrix.md:85` 的「`project:*` 只对 PLATFORM/TENANT 作用域生效」并非同一问题，会混淆。 |

### 2.4 Q3' / Q23 — M03 的 `FORBIDDEN` 响应是否透出权限点编码

| 项 | 内容 |
|---|---|
| **编号** | Q23（`05-permission-matrix.md:223`） |
| **问题** | M03 的拒绝响应里是否带权限点编码，让前端能提示「请联系管理员开通『创建项目』权限」？ |
| **查证来源** | ① `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/PermissionCheckerImpl.java:77`<br>② `backend/Nexora_Core/src/main/java/com/nexora/core/common/exception/GlobalExceptionHandler.java:29-34`<br>③ `backend/Nexora_Core/src/main/java/com/nexora/core/common/response/Result.java:56-59` |
| **结论** | **`【现状】` 透出** —— 权限点编码出现在响应体 `message` 字段里 |
| **依据** | `PermissionCheckerImpl.java:77` 抛异常时 message = `"缺少权限 " + permission`（含完整权限点编码）；`GlobalExceptionHandler.java:32-33` 用 `Result.failure(errorCode, ex.getMessage())` 包装；`Result.java:56-59` 把 message 放进响应体的 `message` 字段（`Result` 的对外契约字段为 code / message / data / traceId，见 `Result.java:75-76` 的注释）。 |
| **建议** | **M06 无需改 M03**。前端可直接解析 `message`（或更稳妥地解析 `code` + 约定前缀）做提示。<br>`【未规定】` 项目未规定「拒绝响应必须携带机器可读的权限点编码字段」。**建议**：不要在 M06 侧依赖 `message` 的**文本格式**（它是给人读的，随时可能改文案）；若前端需要精确提示，应向 M03 提需求「在 `data` 里返回 `requiredPermission` 字段」，而不是解析 message。 |

### 2.5 Q4 — `EmployeeSnapshot` 是否含部门 id 与 `department.path`（**编码阻塞**）

| 项 | 内容 |
|---|---|
| **编号** | Q4（**编码阻塞**） |
| **问题** | `EmployeeSnapshot` 是否含部门 id 与物化路径 `path`？ |
| **查证来源** | ① `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/EmployeeSnapshot.java:9-11`、`:26`、`:43`<br>② `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/DepartmentSnapshot.java:7-8`、`:14`、`:27`<br>③ `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/OrganizationQueryFacade.java:61`、`:71`<br>④ `backend/modules/Nexora_Organization/src/main/resources/db/migration/organization/V200__organization_core_tables.sql:78-81` |
| **结论** | **`【现状】` 含部门 id（`primaryDepartmentId`），不含 `path`** |
| **依据** | `EmployeeSnapshot` 有 `Long primaryDepartmentId`（`:26` 的 `@param` 与 `:43` 的组件），其 Javadoc 明确「**刻意不返回部门 / 团队关系集合**：调用方若需要结构数据，应显式调用 `OrganizationQueryFacade` 的对应方法」（`:9-11`）。`path` 只存在于 `DepartmentSnapshot.path`（`:14` 注释「物化路径，形如 `/1/5/`」、`:27` 组件），需经 `OrganizationQueryFacade.listDepartments(tenantId, organizationId)`（`:61`）或 `listSubtree(...)`（`:71`）获取。底层 `core.department.path varchar(512)` 有格式约束 `ck_department_path_format CHECK (path ~ '^/(\d+/)+$')`（`V200:78-81`）。 |
| **建议** | **这是设计前提的偏差（半处）**：`06-event-contract.md` §4.2.2 假设「取 `EmployeeSnapshot` 里的部门归属」——**部门 id 可取，`path` 取不到**。若按原假设实现，`department_path` 列无法填充 → `DEPARTMENT_AND_SUB` 的 path 前缀匹配失效（可见性**收窄**，不会越权，但会表现为「我的下级部门参与的项目我看不见」）。<br>**建议实现方式**：用 `listDepartments(tenantId, organizationId)` **一次性**拉该企业全部部门快照，在 M06 内存里建 `departmentId → path` 映射并随 `DepartmentMovedEvent` 失效（这正是 `03-database-design.md` 的 `department_path` 快照列存在的意义），**不要**逐员工调用（N+1，即 `PROGRESS.md:845` 记录的改进项②）。<br>**若产品要求「员工任一部门命中即可见」**：M02 现有接口**做不到**（`EmployeeSnapshot` 只给主部门），需向 M02 提需求。 |

### 2.6 Q5 — `@ApplicationModuleListener` 的 `@Async` 是否生效

| 项 | 内容 |
|---|---|
| **编号** | Q5 |
| **问题** | `@ApplicationModuleListener` 的 `@Async` 是否生效？决定「订阅方审计落到 `tenant_id=0`」这个缺陷是否存在 |
| **查证来源** | ①（官方 Javadoc）https://docs.spring.io/spring-modulith/docs/current/api/org/springframework/modulith/events/ApplicationModuleListener.html<br>②（官方参考文档）https://docs.spring.io/spring-framework/reference/integration/scheduling.html<br>③ `backend/Nexora_Core/pom.xml:47`<br>④ `backend/Nexora_App/src/main/java/com/nexora/NexoraApplication.java:18`<br>⑤ 全仓搜索 `@EnableAsync`（含 `src/test`）→ **0 处**<br>⑥ `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/EmployeeResignedListener.java:58`、`TenantCreatedListener.java:46`、`Nexora_Organization/.../TenantCreatedEventListener.java:40` |
| **结论** | **`【现状】` 注解确实 meta-annotate 了 `@Async`，但仓库无 `@EnableAsync` → `@Async` 是 no-op → 监听器在「原请求线程」同步执行 → `TenantContext`（ThreadLocal）仍在 → 「订阅方审计落到 `tenant_id=0`」的缺陷当前不存在** |
| **依据** | **官方一手来源**：Spring Modulith 2.1.1 的 `ApplicationModuleListener` Javadoc 的注解摘要逐字列出 `@Async`、`@Transactional(propagation=REQUIRES_NEW)`、`@TransactionalEventListener`（并描述为 "an **Async** Spring `TransactionalEventListener` that runs in a transaction itself"）。Spring Framework 参考文档「Enable Scheduling Annotations」节写明 `@Async` 需在 `@Configuration` 上加 `@EnableAsync` 才启用（"To enable support for `@Scheduled` and `@Async` annotations, you can add `@EnableScheduling` and `@EnableAsync`…"），且 `@Async` 默认 `proxy` 通知模式，无 `@EnableAsync` 则不注册后处理器、不产生代理拦截 → 方法按普通同步方式执行。**仓库侧**：全仓 `@EnableAsync` 0 处；启动类 `NexoraApplication.java:18` 只有 `@SpringBootApplication`（无任何 `@Enable*`）；已有 3 个监听器使用 `@ApplicationModuleListener`（`EmployeeResignedListener.java:58` 等）。 |
| **建议** | 设计取法（D89「订阅方**只操作仓储**、不调命令服务」）是**正确的防御**：一旦将来有人加 `@EnableAsync`，缺陷立即出现（`CommandSupport.audit` 内部取 `TenantContext.get()`，`CommandSupport.java:105`）。<br>**三条建议**：① **修正事实描述**：`06-event-contract.md:630` 与 `PROGRESS.md:774` 称「也未引入 `spring-modulith-starter-core`」——实际 **`backend/Nexora_Core/pom.xml:47` 已引入**（详见 §3 E2）；② 在 M06 监听器代码注释里写明「**不得**加 `@EnableAsync`，否则审计租户归属失效」；③ 若要「异步」与「审计归属」兼得，应在监听器内**显式传 `tenantId`**（事件载荷已带 `tenantId`），而不是依赖 ThreadLocal——这也是 M02/M03 现有事件设计的可取之处。<br>④ `【未规定】` 项目未规定「监听器的线程模型与租户上下文传递方式」。**建议**：把「跨模块事件订阅不得依赖 ThreadLocal 上下文」写成一条**平台级约定**（当前 `CommandSupport.audit` 只取 ThreadLocal，`CommandSupport.java:94-111`，不提供显式 `tenantId` 参数——这是 M06 与 M05 都提到过的结构性隐患，建议提给 M00/Core 评审）。 |

### 2.7 Q6 — M02 的 `EmployeeResignedEvent` / `DepartmentMovedEvent` 是否在事务内发布

| 项 | 内容 |
|---|---|
| **编号** | Q6 |
| **问题** | M02 的事件是否在**事务内**发布？（`@TransactionalEventListener` 的 `fallbackExecution` 默认 `false`，事务外发布 → 订阅方静默不生效） |
| **查证来源** | ① `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/application/EmployeeCommandService.java:76`、`:99`、`:116`、`:149`、`:163`、`:173`、`:192`、`:207`、`:221`、`:231`、`:244`、`:250`<br>② `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/application/DepartmentCommandService.java:78`、`:115`、`:136`、`:158`、`:176`、`:193`、`:218`、`:241` |
| **结论** | **`【现状】` 在事务内发布** —— M06 的四个订阅不会静默失效 |
| **依据** | `EmployeeCommandService` 的 6 个写方法**全部**标注 `@Transactional`（`:76,116,163,192,221,244`），且**全部**在方法体内调用 `CommandSupport.publish(eventPublisher, employee.pullDomainEvents())`（`:99,149,173,207,231,250`）——发布点位于事务边界内。`DepartmentCommandService` 同理（4 个写方法 `:78,136,176,218` 标 `@Transactional`，`:115,158,193,241` 发布）。 |
| **建议** | **设计前提正确**。Q6 **不是**错误前提。<br>但这是**代码现状**而非**规定**：`【未规定】` 项目未规定「领域事件必须在事务内发布」。**建议**：① 保留 M06 的集成测试覆盖「事件确实到达订阅方」（把现状固化为可重复证据）；② 在 `06-event-contract.md` 的契约里写明「发布方**必须**在事务内发布，否则订阅方静默不生效」——这是对 M02 的**约束**，而不只是对 M06 的假设。 |

### 2.8 Q7 — `OrganizationQueryFacade.findOrganization` 是否返回企业可用状态

| 项 | 内容 |
|---|---|
| **编号** | Q7 |
| **问题** | `findOrganization` 是否返回企业的可用状态？ |
| **查证来源** | ① `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/OrganizationSnapshot.java:17-18`<br>② `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/OrganizationQueryFacade.java:28` |
| **结论** | **`【现状】` 返回** —— 同时有 `status` 与 `active` |
| **依据** | `OrganizationSnapshot` 含 `String status`（`:17`，「企业状态」）与 `boolean active`（`:18`，「当前是否可用（状态为 ACTIVE）」）；`findOrganization(long tenantId, long organizationId)` 返回 `Optional<OrganizationSnapshot>`（`OrganizationQueryFacade.java:28`）。 |
| **建议** | **设计前提正确**。Q7 **不是**错误前提。<br>**建议用 `active`（布尔）而不是比较 `status` 字符串**：`active` 的语义由 M02 维护（`status == "ACTIVE"`），M02 若新增状态值，用 `active` 的调用方无需改动，比较字符串的调用方会静默漏判。M06 只需 `findOrganization(...).map(OrganizationSnapshot::active).orElse(false)`。 |

### 2.9 Q8 — M02 是否已提供员工列表 / 搜索接口（**编码阻塞**）

| 项 | 内容 |
|---|---|
| **编号** | Q8（**编码阻塞**） |
| **问题** | M02 是否已提供「员工列表 / 搜索」接口（成员选择器的数据源）？ |
| **查证来源** | `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/OrganizationQueryFacade.java:28`、`:41`、`:52`、`:61`、`:71`、`:83`、`:94`（方法全清单） |
| **结论** | **`【现状】` 没有** —— Facade 全量方法为 7 个，**无「按关键字搜员工」** |
| **依据** | 方法清单：`findOrganization`(`:28`)、`findEmployee`(`:41`)、`findEmployeeByUserId`(`:52`)、`listDepartments`(`:61`)、`listSubtree`(`:71`)、`listEmployeeIdsByDepartment`(`:83`)、`isActiveEmployee`(`:94`)。无任何接受 `keyword` / `page` 的查询方法。设计文档 `07-ui-pages.md:708` 已正确预判该结论。 |
| **建议** | **编码阻塞，需在编码前定方案**。两条路径：<br>① **向 M02 提需求**（推荐，但需排期）：新增 `searchEmployees(long tenantId, long organizationId, String keyword, int page, int pageSize)`，返回含 `primaryDepartmentId` 的分页快照。**理由**：`core.employee` 已有 `idx_employee_org_status (tenant_id, organization_id, status)` 索引（`V200:159`），实现成本低；且 M07/M08 的成员选择器都会用到，属平台级复用。<br>② **M06 侧降级**（不依赖 M02 改动）：成员选择器改为「**部门树逐级选择**」——用现有 `listDepartments`(`:61`) 渲染部门树 + `listEmployeeIdsByDepartment`(`:83`) 列出部门下员工。**代价**：不能按姓名/工号搜索，大部门下选择体验差；且 `listEmployeeIdsByDepartment` 只返回 `List<Long>`，**不含姓名**，还需逐 id 调 `findEmployee`（N+1）。<br>**结论**：若走②，成员选择器「可用但难用」；建议**至少**同时向 M02 提「`listEmployeeIdsByDepartment` 改为返回快照」这一最小需求。 |

### 2.10 Q9 — M02 是否提供「当前用户可见的企业列表」接口

2026-12-05 补充：下表针对后端 `OrganizationQueryFacade`，不能据此推导前端无法选择企业。
现有 HTTP `GET /organizations` 提供当前会话租户内企业分页与名称 / 编码搜索，创建项目的企业选择已复用它；
项目写权限及企业可见范围仍由 `ProjectAccessGuard.requireCreatableOrganization` 最终检查。
此改动没有新增「按项目数据范围过滤的企业候选」接口，候选仍遵循企业列表自身的权限边界。

| 项 | 内容 |
|---|---|
| **编号** | Q9 |
| **问题** | M02 是否提供「当前用户可见的企业列表」接口（列表页的企业筛选值来源）？ |
| **查证来源** | `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/OrganizationQueryFacade.java`（方法全清单，同上） |
| **结论** | **`【现状】` 没有** |
| **依据** | `OrganizationQueryFacade` 的 7 个方法**全部需要显式传入 `organizationId` 或 `departmentId`**（`:28,61,71,83`），无法「反查当前用户可见哪些企业」。`listDepartments` 的签名 `(long tenantId, long organizationId)`（`:61`）本身说明它不做可见性推导。 |
| **建议** | 按设计 D107 **降级为「先不做」企业筛选**是正确的。<br>`【未规定】` 项目未规定「用户-企业可见性」的对外查询能力。**建议**：第一阶段不做该筛选（避免手输企业 id 这种不可用交互）；若产品坚持要，应向 M02 提需求 `listVisibleOrganizations(long tenantId, long userId)`——注意这会引入 M02 对 M03 数据范围的依赖，**需评审依赖方向**，代价远大于收益，不建议在第一阶段做。 |

### 2.11 Q10 — `GET /projects/{id}` 的响应是否包含 `limits`

| 项 | 内容 |
|---|---|
| **编号** | Q10 |
| **问题** | `GET /projects/{id}` 的响应是否包含 `limits`（成员/视图/文档链接上限）？ |
| **查证来源** | ① `docs/modules/Nexora_Project/04-api-contract.md:247-276`（§2.3 响应定义）<br>② `docs/modules/Nexora_Project/04-api-contract.md:831`（全文唯一出现 `limits` 的位置）<br>③ `docs/modules/Nexora_Project/03-database-design.md:756`（上限配置项） |
| **结论** | **设计稿 §2.3 未包含 `limits`** —— 这是**设计缺口**，不是外部事实问题 |
| **依据** | §2.3 的响应字段 = 列表项同构 + `customFields` / `members` / `docLinks` / `version`（`04-api-contract.md:253-268`），**无 `limits`**；全文搜索 `limits` **只命中 `:831` 的 Q10 行本身**。但设计**已有**对应的上限配置项：`project.member.max-count = 500`（`03-database-design.md:756`）。 |
| **建议** | `【未规定】`（本项目内部设计自决）。**建议在 §2.3 响应里补 `limits` 对象**，字段名与取值对齐 `03-database-design.md:756-758` 的三个配置键：<br>`"limits": { "memberMax": 500, "viewMax": 100, "docLinkMax": 50 }`<br>取值来源用 `SystemConfigFacade.findInt(tenantId, key)`（`backend/modules/Nexora_System/src/main/java/com/nexora/system/api/SystemConfigFacade.java:43`）——注意该 Facade 返回 `Optional<ResolvedConfig<Integer>>`，**读不到时应有显式默认值**（取设计稿的 500/100/50），否则会退化成「配置缺失 → 上限提示为空」。<br>理由：避免前端硬编码（D113 的诉求），且后端调整配置后提示自动同步。 |

### 2.12 Q11 — 前端是否已有「表格 + 筛选栏 + 分页」可复用组件

| 项 | 内容 |
|---|---|
| **编号** | Q11 |
| **问题** | 前端是否已有可复用的「表格 + 筛选栏 + 分页」组件？ |
| **查证来源** | ① `frontend/src/components/data-table.tsx:21-52`、`:34-39`<br>② `frontend/src/components/data-state.tsx:17`、`:36`<br>③ `frontend/src/modules/audit/components/AuditFilterBar.tsx`（筛选栏现状） |
| **结论** | **`【现状】` 部分有** —— 「表格 + 分页」有公共组件；「筛选栏」**无**公共组件 |
| **依据** | `data-table.tsx` 导出 `DataTable`（`:55`）与 `DataTableColumn`（`:21`）、`DataTablePagination`（`:34-39`，含 `page` / `pageSize` / `total` / `onPageChange`）与 `DataTableProps`（`:41`，`pagination?` 可选，`:52`），组件内已实现分页 UI（`:104-122`）。`data-state.tsx` 提供空/加载/错误态（`DataState`，`:36`）。**筛选栏**只有 `frontend/src/modules/audit/components/AuditFilterBar.tsx`（M05 模块内实现），**不在 `frontend/src/components/` 下**。 |
| **建议** | `【未规定】` 项目未规定公共组件的边界与归属。<br>**建议**：① M06 **直接复用** `DataTable` + `DataState`（零成本）；② 筛选栏**先抽公共组件**——但这是**跨模块改动**（会动到 `frontend/src/components/`，且 M05 的 `AuditFilterBar` 是否回迁需 M05 同意）。因此**建议在编码前与前端负责人确认归属**：若同意抽，M06 是第一个收益方；若不同意，M06 自建筛选栏会成为**第三份实现**（M05 一份、M06 一份、后续模块各一份），属技术债。**不要把「自建筛选栏」当作默认选项**。 |

### 2.13 Q12 — M05 的 `SensitiveValueRedactor` 在哪个包 / 可否跨模块复用

| 项 | 内容 |
|---|---|
| **编号** | Q12 |
| **问题** | `SensitiveValueRedactor` 在哪个包？是否可跨模块复用？ |
| **查证来源** | ① `backend/modules/Nexora_Audit/src/main/java/com/nexora/audit/domain/service/SensitiveValueRedactor.java`<br>② 模块边界规则：`backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/OrganizationQueryFacade.java:9-11`<br>③ `backend/modules/Nexora_Audit/src/main/java/com/nexora/audit/api/`（M05 的对外包清单） |
| **结论** | **`【现状】` 在 `com.nexora.audit.domain.service` 包，不可跨模块复用** |
| **依据** | 文件路径即包名：`.../audit/domain/service/SensitiveValueRedactor.java`。模块边界规则明文：其它模块「**只能**依赖本包（`com.nexora.<模块>.api`），不得引用 domain / application / adapter 下的任何类型——该约束由架构测试强制」（`OrganizationQueryFacade.java:9-11`），且仓库已有架构测试 `backend/Nexora_App/src/test/java/com/nexora/architecture/ModuleArchitectureTest.java`。M05 的对外包 `com.nexora.audit.api` 下**没有**脱敏相关类型。 |
| **建议** | M06 必须**自己实现**敏感值形态检测（设计已如此判断）。<br>`【未规定】` 项目未规定「跨模块共享的敏感值检测能力」应放在哪里。<br>**建议**：若要避免两份实现，应把该能力**上提到 `Nexora_Core`**——与 `CommandSupport` 的上提路径完全同构（`CommandSupport.java:31-33` 记录了 M02/M03/M04 三份 package-private 副本上提 Core 的先例）。这是 M05/M06 之外的改动，**需独立评审**（涉及 M05 改包名与架构测试基线）。第一阶段可接受「M06 自实现」，但应在 M06 文档里记为**已知重复**并指明回收路径。 |

### 2.14 Q13 — 前端 E2E 的现有选型

| 项 | 内容 |
|---|---|
| **编号** | Q13 |
| **问题** | 前端 E2E 的现有选型（Playwright / Cypress？） |
| **查证来源** | ① `frontend/package.json:7-17`（scripts）<br>② `frontend/package.json:38-40`、`:57`（devDependencies）<br>③ `frontend/vitest.config.ts`；无 `frontend/e2e/` 目录 |
| **结论** | **`【现状】` 项目未配置任何 E2E 框架** —— 只有单测/组件测试（vitest） |
| **依据** | scripts 只有 `vitest run`（`package.json:14`），无 `e2e` / `test:e2e`；devDependencies 含 `vitest ^5.0.0`（`:57`）、`@testing-library/react ^16.3.3`（`:40`）、`@testing-library/dom`（`:38`）、`@testing-library/jest-dom`（`:39`），**无 `playwright` / `@playwright/test` / `cypress`**；仓库无 `e2e/` 目录。 |
| **建议** | `09-test-plan.md:17` 的「E2E（Playwright / Cypress——需查证现有选型）」**前提不成立**（不存在该选型）。<br>两条路径：① **引入 Playwright**（跨模块基建改动：新增依赖、CI 步骤、`e2e/` 目录与配置，**需评审**）；② **本阶段降级**为「组件级集成测试（vitest + testing-library）」，并在 `09-test-plan.md` **显式记录该收缩**（不要写成「E2E 3 条」却无法执行）。<br>**建议选 ②**：M06 是第一个有复杂交互（成员选择器、视图配置、Tab 容器）的模块，但 E2E 基建应由平台统一引入，不应由 M06 顺手带入。 |

### 2.15 Q14 — 现有覆盖率门禁的具体数值与配置位置

| 项 | 内容 |
|---|---|
| **编号** | Q14 |
| **问题** | 现有覆盖率门禁的具体数值与配置位置（决策 D143 要「沿用 M03/M04 的现有配置」） |
| **查证来源** | ① `backend/pom.xml` 全文搜索 `jacoco` / `coverage` → **0 处**<br>② 各模块 `pom.xml`（`Nexora_IAM/pom.xml`、`Nexora_Organization/pom.xml` 等）→ 无覆盖率插件<br>③ `frontend/package.json` → 无 coverage 阈值配置<br>④ `.github/` 下的 CI 配置 |
| **结论** | **`【现状】` 项目未配置覆盖率门禁** —— 不存在「M03/M04 的现有配置」 |
| **依据** | `backend/pom.xml` 的 `<build><plugins>` 中无 JaCoCo（`grep -rn "jacoco" backend/ --include="pom.xml"` 无输出）；`frontend/package.json` 无 `coverage` 脚本与阈值；CI 配置（`.github/`）中也无覆盖率采集/门禁步骤。 |
| **建议** | D143「沿用 M03/M04 的现有配置（**需查证具体数值**）」**前提不成立**——该配置不存在。<br>**建议**：M06 不要引用一个不存在的配置，而是**显式提出门禁建议值交评审**，例如「后端新增/修改代码行覆盖 ≥ 70%、前端组件测试覆盖核心交互路径」，并**明确这是业界建议而非项目规定**。若评审同意，应作为**平台级基建**在 `backend/pom.xml` 统一引入 JaCoCo（而不是只给 M06 加），否则会形成「一个模块有门禁、其余没有」的不一致。 |

### 2.16 Q15 — `EmployeeDepartmentChangedEvent` 的 `SET_PRIMARY` 语义

| 项 | 内容 |
|---|---|
| **编号** | Q15 |
| **问题** | 一个员工能否属于多个部门？主部门如何确定？ |
| **查证来源** | ① `backend/modules/Nexora_Organization/src/main/resources/db/migration/organization/V200__organization_core_tables.sql:173-195`（表定义）、`:179`（`is_primary`）、`:192-193`（部分唯一索引）、`:195`（表注释）<br>② `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/domain/event/EmployeeDepartmentChangedEvent.java:9`<br>③ `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/EmployeeSnapshot.java:26`、`:43` |
| **结论** | **`【现状】` 一人可属多部门；主部门由 `is_primary` 保证「至多一个」** |
| **依据** | `core.employee_department` 表注释逐字写明「员工-部门关系（实施文档 §12）。**一人可属多部门**」（`V200:195`）；`is_primary boolean NOT NULL DEFAULT false`（`:179`）；部分唯一索引 `CREATE UNIQUE INDEX uk_emp_dept_primary ON core.employee_department (tenant_id, employee_id) WHERE is_primary`（`:192-193`）——**每个员工至多一个主部门**。`EmployeeDepartmentChangedEvent` 的 `action` 取值 `ADD / REMOVE / SET_PRIMARY`（`:9`），`SET_PRIMARY` 即切换主部门。`EmployeeSnapshot.primaryDepartmentId`（`EmployeeSnapshot.java:26,43`）对外暴露主部门。 |
| **建议** | **设计前提正确**：`09-test-plan.md:270` 用例 90 的期望应写「**按 `primaryDepartmentId` 判定**」。<br>**一个必须写清的边界**：`EmployeeSnapshot` **只给主部门**，不含全部部门集合（Javadoc `:9-11` 明示刻意不返回）。因此：<br>· 若产品语义是「按**主**部门判定可见性」→ 现有接口**够用**（本设计即如此）；<br>· 若产品语义是「员工**任一**部门命中即可见」→ M02 现有接口**做不到**，需提需求（同 Q8/Q16 的批量/扩展接口问题）。<br>**建议**在 `02-domain-model.md` 显式声明本模块采用「主部门」语义，避免评审时被误读为「漏了多部门」。 |

### 2.17 Q16 — M02 是否提供批量员工查询接口

| 项 | 内容 |
|---|---|
| **编号** | Q16 |
| **问题** | M02 是否提供批量员工查询接口？ |
| **查证来源** | `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/OrganizationQueryFacade.java:41`、`:52`、`:83` |
| **结论** | **`【现状】` 没有** |
| **依据** | 只有单个查询 `findEmployee(long tenantId, long employeeId)`（`:41`）与 `findEmployeeByUserId(long tenantId, String userId)`（`:52`）；`listEmployeeIdsByDepartment(long tenantId, long departmentId)`（`:83`）只返回 `List<Long>`（**仅 id，无员工详情**）。无任何接受 `Collection<Long>` 的批量方法。 |
| **建议** | 后果与设计预判一致：① 快照刷新只能**逐行调** `findEmployee`（N+1）；② `06-event-contract.md` D97 的「禁用期自动对账」**不可实现**（设计已按此收缩为「启用时 WARN + 运维手工对账」，`PROGRESS.md:860`，方向正确）。<br>**建议向 M02 提需求**（与 Q8 合并成一个需求包）：<br>· `findEmployees(long tenantId, Collection<Long> employeeIds)` → `List<EmployeeSnapshot>`（解决 N+1 与对账）<br>· `searchEmployees(...)`（解决成员选择器，见 Q8）<br>· `listEmployeeIdsByDepartment` 增加「返回快照」的重载（解决部门逐级选择的 N+1）<br>**优先级**：`findEmployees` 与 `searchEmployees` 为**编码阻塞**（分别在快照刷新与成员选择器上），建议在 M06 编码前与 M02 负责人对齐排期。 |

---

### 2.18 Q17 — 项目方是否计划做文档存储（决策 D6）

| 项 | 内容 |
|---|---|
| **编号** | Q17（`01-module-design.md:100`、`:778`、`:831`、`:854`） |
| **问题** | 实施文档是否规划了文档 / 知识库模块？ |
| **查证来源** | ① `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md:366-389`（模块清单 M00–M23）<br>② 全文搜索 `知识库` / `文档模块` / `文档存储` / `Wiki` → **0 处**<br>③ `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md:649`（§16 业务清单的「项目文档入口」） |
| **结论** | **`【项目规定】` 未规划文档 / 知识库模块** —— 决策 D6（只存外部链接）有据 |
| **依据** | 模块清单 M00–M23（`:366-389`）逐行核对：**无**文档/知识库模块（M19 是 Storage——对象存储，不是文档管理；M22 是 AI）。全文搜索 `知识库`/`文档模块`/`文档存储`/`Wiki` **0 命中**。§16 只列「项目文档入口」（`:649`），未要求文档正文存储。 |
| **建议** | **设计正确**（`project_doc_link` 只存外部链接）。<br>`【项目规定】` 结论明确：实施文档未规划，因此「做文档存储」缺乏依据。**建议保留**「若有文档模块规划后再评估」的恢复条件（`01-module-design.md:854` 已如此写）。 |

### 2.19 Q18 — M04 `sys_custom_status` 是否可复用（决策 D7）

| 项 | 内容 |
|---|---|
| **编号** | Q18（`01-module-design.md:359`） |
| **问题** | `sys_custom_status` 是否「只有定义、没有 Facade、没有取值存储」？ |
| **查证来源** | ① `backend/modules/Nexora_System/src/main/resources/db/migration/system/V403__system_custom_fields.sql:70-89`<br>② `backend/modules/Nexora_System/src/main/java/com/nexora/system/api/`（对外包清单）<br>③ `backend/modules/Nexora_System/src/main/java/com/nexora/system/adapter/input/web/CustomStatusController.java:39-40`、`:49-50` |
| **结论** | **`【现状】` 基本属实，但需补一条注记**：无 `api` Facade、无取值列/表；**但存在定义管理的 HTTP 接口** |
| **依据** | `core.sys_custom_status` 的列只有 `id/tenant_id/entity_type/code/label/color/is_initial/is_final/sort_order/审计列`（`V403:70-84`）——**无「取值」列**，也不存在 `sys_custom_status_value` 表；表注释写明「第一阶段**只存定义**，不做流转引擎（决策 D17）」（`V403:87-89`）。M04 的 `com.nexora.system.api` 包下只有 `CustomFieldFacade` / `DictionaryFacade` / `FeatureFlagFacade` / `MenuCatalogFacade` / `SystemConfigFacade`——**无 `CustomStatusFacade`**。但 `CustomStatusController` 提供 `@RequestMapping("/api/v1/system/custom-statuses")`（`:49-50`），且其类注释自陈「**没有** CustomStatus 的用例服务……本次交付的约束是不允许新增 `application/` 下的文件，因此本控制器直接调用领域仓储」（`:39-40`）。 |
| **建议** | **设计的收缩决策（不复用自定义状态）正确**。三条补充：<br>① 文档表述「**只有定义、没有 Facade、没有取值存储**」准确，建议保留；<br>② **补注**：「存在定义管理的 HTTP 接口，但**无 `api` Facade**；M06 **不得**通过 HTTP 跨模块调用（模块间通信只走 `api` 包或事件）」，避免后来者用「反正有接口」绕过边界；<br>③ M04 的 `CustomStatusController` 自陈的「应用层用例缺失 + 直接调仓储」是 M04 的**待补齐项**，M06 不必等待，但应在 `PROGRESS.md` 的「需要 M04 改动」里保留「补 `CustomStatusFacade`」这一项（若将来要恢复自定义状态）。 |

### 2.20 Q19 — 两套菜单源如何收敛

| 项 | 内容 |
|---|---|
| **编号** | Q19（`01-module-design.md:425`） |
| **问题** | 前端编译期注册表与后端 `sys_menu` 两套菜单源，实施文档是否规定了收敛方式？ |
| **查证来源** | ① `frontend/src/app/module-registry.ts:17`、`:28-39`、`:45-51`、`:72-82`<br>② `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/api/IamQueryFacade.java:80`<br>③ 全前端搜索 `visibleMenus` → **0 处** |
| **结论** | **「两套菜单源并存」属实（`【现状】`）；实施文档未规定收敛方式（`【未规定】`）** |
| **依据** | 前端侧：`REGISTERED_MODULES` 是**编译期数组**（`module-registry.ts:45-51`），`resolveNavItems` 只用后端返回的 `enabled` 做**过滤**（`:72-82`），导航项本身来自编译期 `navItems`（`:38`）；文件注释自陈「菜单数据源是后端 `GET /api/v1/platform/modules`」（`:17`）——但该接口只提供模块启停，不提供菜单结构。后端侧：M03 有 `IamQueryFacade.visibleMenus(long tenantId, long userId)`（`IamQueryFacade.java:80`，返回 `List<MenuSnapshot>`），**但全前端搜索 `visibleMenus` 0 命中** → 前端侧栏确实尚未消费它。实施文档中无任何关于两者收敛的条款。 |
| **建议** | 设计「两边都做」（前端登记模块 + 后端贡献菜单）是**当前唯一可行**的做法，**保留**。<br>`【未规定】` **建议**：把「统一为以后端 `sys_menu` 为唯一来源」列为**平台级待评审项**（应由 M04/M03 主导，而非 M06 决定）。M06 的具体动作：<br>① 按 `01-module-design.md` §4.5 的方案实现后端菜单贡献点；<br>② **注意** `07-ui-pages.md:175` 提出的 `FrontendModule.projectTabs` 是**新增字段**——当前 `FrontendModule`（`module-registry.ts:28-39`）**没有**该字段，故这是**改 M06 之外的共享前端文件**。建议把它列入「需要改动的外部文件清单」（与 `IamPermissionCatalog` 同级），并在评审时确认由谁改。 |

### 2.21 Q20 — 单项目成员上限（决策 D37）

| 项 | 内容 |
|---|---|
| **编号** | Q20（`02-domain-model.md:279`、`:840`；`03-database-design.md:756`） |
| **问题** | 实施文档是否规定单项目成员上限？ |
| **查证来源** | `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md` 全文搜索 `上限` / `容量` / `数据量` / `规模` → 仅命中 `:1778`「大规模审计检索」 |
| **结论** | **`【未规定】` 实施文档未规定任何成员上限** |
| **依据** | 全文搜索无任何数量上限条款（唯一的 `上限` 命中在审计检索语境，与成员无关）。故 `02-domain-model.md:840` 的「500」与 `03-database-design.md:756` 的 `project.member.max-count = 500` 都是**本稿建议值**，文档已如实标注。 |
| **建议** | `【未规定】` **建议**：① 保留 500 作为**可配置**值（走 `SystemConfigFacade`，而非硬编码常量），因为项目未规定意味着随时可能调整；② 该值同时是**性能护栏**（成员关系过滤的索引基数）与**产品约束**，建议在评审时让产品方确认，而不是由技术单方面定；③ 把「上限达到时的行为」（拒绝并返回哪个错误码）写进 `04-api-contract.md`——目前 `03-database-design.md:756` 只定义了值，未定义**超限时的契约**。 |

### 2.22 Q21 — M03 是否有账号删除场景

| 项 | 内容 |
|---|---|
| **编号** | Q21（`03-database-design.md:322`） |
| **问题** | M03 是否有账号删除场景（导致 `created_by` 需刷新为 `NULL`）？ |
| **查证来源** | ① `backend/modules/Nexora_IAM/src/main/resources/db/migration/iam/V300__iam_core_tables.sql:19`、`:29`<br>② `backend/modules/Nexora_IAM/src/main/java/`（搜索 `deleteUser` / `UserDeletedEvent` / `removeUser`）→ **0 处**<br>③ `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/domain/event/`（M03 事件清单） |
| **结论** | **`【现状】` M03 无账号删除场景** —— 只有「禁用/锁定」，无删除 |
| **依据** | `core.iam_user.status varchar(16) NOT NULL` 且 `ck_iam_user_status CHECK (status IN ('ACTIVE','DISABLED','LOCKED'))`（`V300:19,29`）——**没有 `DELETED` 状态**；代码中搜索 `deleteUser` / `UserDeletedEvent` / `removeUser` **0 命中**。M03 的既有事件里只有 `UserDisabledEvent`（与 M06 文档的判断一致）。 |
| **建议** | `【未规定】` 项目未规定账号删除语义。<br>**建议**：M06 **不需要**为「账号被删除」设计处理逻辑（该场景不存在）。`03-database-design.md:322` 的「需刷新为 `NULL`（需查证）」一行**应改写**为「**M03 无账号删除场景（`iam_user` 只有 ACTIVE/DISABLED/LOCKED，无删除接口与事件）→ 本模块不处理该场景**」，避免被实现成一段永不执行的防御代码（见 §3 E5）。<br>**注意**：`created_by` 本身是**可空**列（`varchar(64)` 无 NOT NULL），即使将来 M03 引入删除，M06 也只需保证查询不因 `NULL` 崩溃（`p.created_by = :selfUserId` 对 NULL 自然不匹配，语义正确）。 |

### 2.23 Q22 — 数据量与容量估算

| 项 | 内容 |
|---|---|
| **编号** | Q22（`03-database-design.md:775-778`） |
| **问题** | 实施文档是否给出租户规模假设（用于容量估算与分区决策）？ |
| **查证来源** | `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md` 全文搜索 `容量` / `数据量` / `规模` → 仅 `:1778`「大规模审计检索」 |
| **结论** | **`【未规定】` 实施文档未给任何租户规模假设** |
| **依据** | 全文无租户数/项目数/成员数的规模条款；`03-database-design.md:778` 已如实标注「**不得当作容量规划依据**」。 |
| **建议** | `【未规定】` **建议**：① 保留该章节并明确标注「**未经证实，不得作为容量规划依据**」（文档已如此写，正确）；② 容量假设应**由产品/运维给出**，建议在评审时作为一个**显式待办**指派责任人，而不是由 M06 单方面假设；③ 在假设缺失的前提下，M06 的设计应保持「**可加索引、可加分区**而不改表结构」的形态（本设计的索引已齐备，符合该要求）。 |

### 2.24 Q25 — 「项目时间线」的归属

| 项 | 内容 |
|---|---|
| **编号** | Q25（`07-ui-pages.md:228`、`:683`） |
| **问题** | §16 把「项目时间线」列在 M06 业务清单里，但它属于 M06 还是 M08？ |
| **查证来源** | `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md:634-691`（§16 M06 全文） |
| **结论** | **`【项目规定】` §16 只在「业务」清单里列了「项目时间线」，未列对应实体、未列前端页面** |
| **依据** | §16 的「业务」（`:638-650`）含「项目时间线」（`:648`）；「核心实体」（`:654-662`）**无时间线实体**；「前端页面」（`:666-674`）**无时间线路由**。即实施文档对时间线**只给了名字，没给数据模型与页面**。 |
| **建议** | 判给 M08（`07-ui-pages.md:683` 的 D105c）**合理**：时间线本质是跨模块活动的聚合（项目事件 + 任务/需求变更），M06 只有自己的数据（`01-module-design.md:96` 已确立「只统计 M06 自有数据」的原则）。<br>**建议**：① 保留「简化时间线」作为备选（用 M06 自有的迭代/里程碑/成员变更事件聚合）；② 在 `PROGRESS.md` 的「需要下游模块的动作」里**明确登记**「M08 负责『项目时间线』」，避免 M06 交付后无人认领。 |

---

### 2.25 P1–P6 — Plane 参考实现（`08-reference-projects.md` §3.2）

> **信源说明**：本仓库**无 Plane 源码**（全仓搜索 `*plane*` 无命中，`agent/` 目录为空）。
> 本节改用 **Plane 官方仓库源码**（一手来源，AGPL-3.0）核对。
> **注意**：核对当日（2026-09-18）Plane 的默认分支为 `preview`，且**后端已从 `apiserver/plane/db/models/` 迁移到 `apps/api/plane/db/models/`** ——
> `08-reference-projects.md` §3.2 给出的查证路径（`apiserver/plane/db/models/module.py` 等）**已失效**，需按新路径更新（见 §3 E6）。

| 编号 | 问题 | 查证来源 | 结论 | 依据 | 建议 |
|---|---|---|---|---|---|
| **P1** | Plane 的 Module 与 Roadmap 职责划分 | https://github.com/makeplane/plane/blob/preview/apps/api/plane/db/models/module.py | **Plane 的 Module 同时承载「分组」与「时间轴」；无独立 Roadmap 模型** | `Module` 含 `start_date`（DateField, null=True）、`target_date`（DateField, null=True）、`status`（6 态：`backlog`/`planned`/`in-progress`/`paused`/`completed`/`cancelled`，默认 `planned`）；`apps/api/plane/db/models/` 下 31 个文件**无 `roadmap.py`** → Roadmap 是前端对 Module 的**视图**，不是实体 | 设计 D124「Milestone = Module + Roadmap 的合并」**正确**。<br>**建议**：`project_milestone.status` 参考 Plane 的 6 态——若本稿只有「未完成/已完成」，会丢失 `paused`/`cancelled` 语义；至少应保留 `PLANNED`/`IN_PROGRESS`/`COMPLETED`/`CANCELLED`。 |
| **P2** | Plane 的 View 的 `layout` 取值集合与 `filters` 结构 | https://github.com/makeplane/plane/blob/preview/apps/api/plane/db/models/view.py | **Plane 的 `IssueView` 没有顶层 `layout` 列**；`layout` 在 `display_filters` JSON 内 | `IssueView(WorkspaceBaseModel)` 字段：`name`/`description`/`query`(JSONField，服务端由 filters 计算：`self.query = issue_filters(query_params, "POST")`)/`filters`(JSONField)/`display_filters`(JSONField，默认含 `"layout": "list"`)/`display_properties`/`rich_filters`/`access`/`sort_order`/`logo_props`/`owned_by`/`is_locked`/`archived_at`。**无 `layout` 顶层列**，**无 DB 级 layout 枚举**。`project` 可空（继承 `WorkspaceBaseModel`）→ 视图可跨项目 | 设计「只存 JSON、后端不解析」**与 Plane 一致**（Plane 唯一的服务端加工就是 `query = issue_filters(filters)`）；「不照搬 layout 取值集合」也**正确**（Plane 无 DB 枚举，取值集合由前端 `get_default_views` 定义：list/kanban/calendar/gantt/spreadsheet）。<br>**建议**：M06 若要更贴近 Plane，可把 `layout` 放进 `display_filters` JSON 而不是提为独立枚举列；但**本稿的独立枚举列更利于校验**，属合理改进，建议保留并在文档里说明差异。 |
| **P3** | Plane 的 Cycle 状态机（是否有自动关闭 / 自动开始） | ① https://github.com/makeplane/plane/blob/preview/apps/api/plane/db/models/cycle.py<br>② https://github.com/makeplane/plane/blob/preview/apps/api/plane/db/models/project.py<br>③ https://github.com/makeplane/plane/blob/preview/apps/api/plane/bgtasks/cleanup_task.py | **部分查实**：`Cycle` **无 `status` 字段**（状态由日期推导）；在 `cycle.py` 与 `cleanup_task.py` 中**未发现**自动迁移逻辑；**但** `Project` 存在 `close_in` / `archive_in` 配置项，**暗示**存在自动关闭/归档机制（未定位到实现） | `Cycle` 字段：`name`/`description`/`start_date`/`end_date`/`owned_by`/`view_props`/`sort_order`/`external_source`/`external_id`/`progress_snapshot`/`archived_at`/`logo_props`/`timezone`/`version` —— **无 `status`**。`Project` 有 `archive_in = IntegerField(default=0, validators=[MinValueValidator(0), MaxValueValidator(12)])` 与 `close_in = IntegerField(default=0, ...)`（单位疑似月）——**这是「自动归档/自动关闭」的配置项**。`bgtasks/cleanup_task.py` 只做日志/版本保留期清理（`APIActivityLog`/`EmailNotificationLog`/`PageVersion`/`IssueDescriptionVersion`/`WebhookLog`），**不含** cycle/module 自动关闭 | 设计「本稿假设没有自动迁移（只有人工 activate/close）」**未获证实**（`close_in`/`archive_in` 的存在指向相反方向）。<br>**建议**：① 第一阶段仍按「只有人工 activate/close」实现（与设计一致，范围可控）；② 但把该假设**写进文档的「已知偏离 Plane」清单**，并注明「Plane 有 `close_in`/`archive_in` 配置，其实现未定位，编码前需再核对」；③ **不要**把「Plane 没有自动迁移」写成结论性理由。 |
| **P4** | Plane 的 Label 是否跨项目 | ① https://github.com/makeplane/plane/blob/preview/apps/api/plane/db/models/label.py<br>② https://github.com/makeplane/plane/blob/preview/apps/api/plane/db/models/workspace.py | **Plane 支持跨项目（工作区级）标签** | `Label(WorkspaceBaseModel)`；`WorkspaceBaseModel` 定义 `workspace = ForeignKey(..., CASCADE)` 与 `project = ForeignKey("db.Project", CASCADE, null=True)` —— **`project` 可为 NULL**。`Label.Meta.constraints` 专门为两种情形各建唯一约束：`unique_name_when_project_null_and_not_deleted`（project 为 NULL 时 name 唯一）与 `unique_project_name_when_not_deleted`（project 非 NULL 时 (project,name) 唯一）→ **标签可以是工作区级（跨项目）或项目级** | 设计 D59「本项目标签**项目内私有**、不支持跨项目」**是与 Plane 的主动分歧**，不是「跟随 Plane」。<br>**建议**：把 `08-reference-projects.md:140` 的「Plane 是否支持跨项目标签**需查证**」改为**已查实**，并把 D59 的理由从「与 Plane 一致」改写为「**主动收缩**」——理由是「项目内私有让标签的唯一性约束与权限模型都更简单」，而**不是**「Plane 也这样做」。这个区分很重要：**若理由是错的，将来评审者会误以为可以放开**。 |
| **P5** | Plane 的 ProjectMember 角色枚举 | https://github.com/makeplane/plane/blob/preview/apps/api/plane/db/models/project.py | **Plane 只有三级：`Admin`(20) / `Member`(15) / `Guest`(5)**；**没有 `Viewer`**；`Guest` 有实质语义；**没有 `Owner`**（负责人是 `Project.project_lead` 外键） | `ROLE_CHOICES = ((20, "Admin"), (15, "Member"), (5, "Guest"))`，`class ROLE(Enum): ADMIN = 20; MEMBER = 15; GUEST = 5`；`ProjectMember.role = PositiveSmallIntegerField(choices=ROLE_CHOICES, default=5)`；`Project` 有 `project_lead` 外键与 `guest_view_all_features` 布尔位（控制 Guest 是否可见全部功能）→ Guest 语义实质存在 | **设计文档的 P5 前提是错的**：`08-reference-projects.md:156` 写「公开资料称 Admin / Member / Viewer / Guest」——这是**二手资料导致的错误前提**（见 §3 E3）。<br>**结论**：本稿的 `OWNER / MEMBER / VIEWER` 三级在**层级数**上与 Plane 一致（都是 3 级），**结论（三级足够）不受影响**；但映射关系应写清：`OWNER` ↔ Plane 的 `Admin`（负责人语义由 `project_lead` 承载）、`MEMBER` ↔ `Member`、`VIEWER` ↔ `Guest`。<br>**建议**：D125 的表述改为上述映射，并注明「Plane 无 Owner 角色，Owner 语义由 `project_lead` 承载」——这会影响「转移负责人」的设计（本稿用独立高危接口，Plane 用字段变更，属合理强化）。 |
| **P6** | Plane 的项目内导航是侧边二级菜单还是顶部标签？ | **未直接核对前端**（`apps/web`）。<br>间接证据：https://github.com/makeplane/plane/blob/preview/apps/api/plane/db/models/project.py | **`【查不到】`** —— 未核对前端实现；仅有一手**间接证据**指向顶部 Tab | `Project.get_default_preferences()` 返回 `{"pages": {"block_display": True}, "navigation": {"default_tab": "work_items", "hide_in_more_menu": []}}` —— `default_tab`（默认标签）与 `hide_in_more_menu`（在「更多」菜单中隐藏）两个键指向「**顶部 Tab 栏 + More 溢出菜单**」的形态 | **保持「需查证」状态**。间接证据**支持**设计 D106（顶部标签），但**未证实**。<br>**建议**：编码前核对 `apps/web` 的项目内布局文件（如 `apps/web/app/(all)/[workspaceSlug]/(projects)/projects/[projectId]/layout.tsx`），并回写核对日期。**注意**：D106 的理由是「本项目侧栏已被 6+ 个模块占满」，**与 Plane 的选择无关**（`08-reference-projects.md:187-188` 已如此说明，正确）——因此即使 Plane 用侧边菜单，本项目的决策也不受影响。 |

---

## 3. 设计文档基于错误前提之处（**优先报告**）

> 本节是本文档**最值得优先阅读**的部分。
> 判据：设计文档把某个**已被证伪**的事实（或**未验证即当作事实**的假设）当作推理起点。

### E1（**最严重**）— `CUSTOM` 数据范围的折叠方向已反转，`05-permission-matrix.md` 的 F1 结论失效

| 项 | 内容 |
|---|---|
| **位置** | `docs/modules/Nexora_Project/05-permission-matrix.md:1001`（§14.2 的 F1 行）、`:1004-1007`（其结论段） |
| **文档的表述** | 「`DataScopeResolver.resolve` 的 `case ALL, CUSTOM -> DataScope.all()` 把 `CUSTOM` **折叠成 `ALL`**」→ 后果「**更严重**：租户管理员若给某人配了 `CUSTOM` 数据范围……实际会得到**全租户可见**，属**权限放大**」→ 结论「**记为需反馈 M03 的缺陷**」 |
| **实际代码** | `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/domain/service/DataScopeResolver.java:66-71`：<br>```case ALL -> DataScope.all();```<br>```// CUSTOM 第一阶段不实现解析……这里折叠为「仅本人」```<br>```case CUSTOM -> DataScope.self(userId);```<br>即 **`CUSTOM` → `SELF`（fail-closed）**，代码注释逐字解释了「折叠为 ALL 会让角色拿到全租户数据：越权且静默……收紧成 SELF 的代价是『该角色看到的数据比预期少』，这是可接受的失败方向」 |
| **时序证据** | 该修复是**独立提交**：`7091bbe 【fix(Nexora_IAM)】CUSTOM 数据范围由 fail-open 改为 fail-closed`，提交时间 **2026-09-18 22:37:01 +0800**；而 `05-permission-matrix.md` 的文件修改时间为 **2026-09-18 22:24:50 +0800** —— **文档写完后 12 分钟**该修复才落地。属「文档基于旧代码」的**时序性错误前提**，不是笔误。 |
| **后果** | ① F1 的「**权限放大**」结论**已失效**——当前是**收窄**（安全方向）；② 据此提出的「需反馈 M03 的缺陷」「`CUSTOM` 要么实现取值语义、要么在授予时拒绝」**前提不成立**（M03 已自行修正）；③ **但 F1 的另一半仍然成立**：`PROJECT_DATA_SCOPE_UNSUPPORTED`（403）**依然不可达**——因为 `CUSTOM` 仍被折叠（折叠成 `SELF`），M06 永远看不到 `dataScopeType == "CUSTOM"`。 |
| **建议处理** | ① 把 `05-permission-matrix.md:1001` 的 F1 改写为：**事实**「`DataScopeResolver` 把 `CUSTOM` 折叠为 **`SELF`**（fail-closed，`DataScopeResolver.java:66-71`，修复提交 `7091bbe`，2026-09-18）」→ **后果**「`PROJECT_DATA_SCOPE_UNSUPPORTED`（403）**不可达**（M06 永远看不到 `CUSTOM`）；**无权限放大风险**（折叠方向为收窄）」→ **本稿处理**「保留错误码作为防御（若 M03 将来实现 CUSTOM 取值语义，M06 无需改动）」。<br>② **删除**「记为需反馈 M03 的缺陷」这一行动项。<br>③ **保留** `:1004-1007` 的「按实现，不按文档」原则——它依然正确（见 F2）。<br>④ 顺带核对 F2：`DataScopeSnapshot` 的 Javadoc「部门及子树时已展开」（`DataScopeSnapshot.java:15`）与实现（`DataScopeResolver.java:126-130` 对**租户级分配**返回未展开的声明值）**确实不一致** → **F2 成立，无需修改**。 |

### E2 — 「未引入 `spring-modulith-starter-core`」与事实相反

| 项 | 内容 |
|---|---|
| **位置** | `docs/modules/Nexora_Project/06-event-contract.md:630`（Q5 行）、`docs/PROGRESS.md:774` |
| **文档的表述** | 「仓库中**未找到 `@EnableAsync`**，**也未引入 `spring-modulith-starter-core`**」 |
| **实际事实** | `backend/Nexora_Core/pom.xml:47` **已引入** `spring-modulith-starter-core`（`<artifactId>spring-modulith-starter-core</artifactId>`）；另 `backend/pom.xml:278` 引入 `spring-modulith-events-api`，`backend/pom.xml:24` 定义 `<spring-modulith.version>2.0.8</spring-modulith.version>`。 |
| **后果** | **不影响 Q5 的结论**（`@EnableAsync` 确实全仓缺失，这才是 `@Async` 失效的充要条件），但**错误的事实描述会误导后续核对者**——他们可能据此认为「Modulith 的事件机制未启用」，从而误判事件订阅是否可用。 |
| **建议处理** | 把该句改为「仓库中**未找到 `@EnableAsync`**（`spring-modulith-starter-core` **已**在 `Nexora_Core/pom.xml:47` 引入，`spring-modulith-events-api` 在 `backend/pom.xml:278`）」。 |

### E3 — P5 的角色枚举前提来自二手资料且错误

| 项 | 内容 |
|---|---|
| **位置** | `docs/modules/Nexora_Project/08-reference-projects.md:156`（P5 行） |
| **文档的表述** | 「Plane 的 **ProjectMember 的角色枚举**（**公开资料称** Admin / Member / Viewer / Guest）」 |
| **实际事实** | Plane 源码 `ROLE_CHOICES = ((20, "Admin"), (15, "Member"), (5, "Guest"))` —— **只有三级，没有 Viewer**；`ROLE` 枚举同理（`ADMIN=20 / MEMBER=15 / GUEST=5`）。 |
| **后果** | ① 验证出发点偏离（在错的选项集合上讨论「是否需要第四个角色」）；② **但结论（三级足够）不受影响**，因为 Plane 实际就是三级；③ 属**基于二手资料**（「公开资料称」）而非一手源码的推理，正是 `AGENTS.md` 与本文档信源优先级要避免的。 |
| **建议处理** | ① 把 P5 的表述改为已查实的三级 `Admin/Member/Guest`（附源码链接）；② 把 D125 的理由从「验证三级是否足够」改为「Plane 为三级，本稿映射为 OWNER/MEMBER/VIEWER；Plane 无 Owner（由 `project_lead` 承载），本稿用独立 OWNER + 高危转移接口，属强化」；③ **教训**：`08-reference-projects.md` 全篇凡「公开资料称」的表述，都应在编码前用一手源码复核——**本次已证明其中至少一处是错的**。 |

### E4（半处）— `EmployeeSnapshot` 能提供 `department.path` 的假设不成立（**编码阻塞**）

| 项 | 内容 |
|---|---|
| **位置** | `docs/modules/Nexora_Project/06-event-contract.md:271`、`:282`（§4.2.2 部门快照刷新） |
| **文档的表述** | 「取 `EmployeeSnapshot` 里的部门归属（**需查证**：快照是否含部门 id 与 path）」 |
| **实际事实** | `EmployeeSnapshot` **含 `primaryDepartmentId`（部门 id）**，**不含 `path`**（`EmployeeSnapshot.java:9-11,26,43`）。`path` 只能经 `DepartmentSnapshot.path` 取（`DepartmentSnapshot.java:14,27`），需调 `OrganizationQueryFacade.listDepartments` / `listSubtree`（`OrganizationQueryFacade.java:61,71`）。 |
| **性质** | **不是「文档说错」，而是「假设未验证」**——文档已正确标注「需查证」（这正是纪律的体现）。但它是**编码阻塞**：若按原假设实现，`department_path` 列无法填充 → `DEPARTMENT_AND_SUB` 的 path 前缀匹配失效（可见性**收窄**，不越权但难排查）。 |
| **建议处理** | ① 在 §4.2.2 填入结论：「部门 id 取 `EmployeeSnapshot.primaryDepartmentId`；`path` 需经 `listDepartments` 建立 `departmentId → path` 映射（一次拉取 + 随 `DepartmentMovedEvent` 失效），**不得逐员工调用**」；② 该结论与 `03-database-design.md` 的 `department_path` 快照列设计**相互印证**，建议在文档里把两者的关联写明。 |

### E5（半处）— 「员工账号被删除」场景不存在，却被写成待办

| 项 | 内容 |
|---|---|
| **位置** | `docs/modules/Nexora_Project/03-database-design.md:322` |
| **文档的表述** | 「员工账号被删除 → 需刷新为 `NULL`（**需查证**：M03 是否有账号删除场景；M03 的事件里有 `UserDisabledEvent` 但没有 `UserDeletedEvent`）」 |
| **实际事实** | M03 **无账号删除场景**：`ck_iam_user_status CHECK (status IN ('ACTIVE','DISABLED','LOCKED'))`（`V300__iam_core_tables.sql:29`）——**无 `DELETED` 状态**；代码中搜索 `deleteUser` / `UserDeletedEvent` / `removeUser` **0 命中**。 |
| **后果** | 若照原样实现，会产生一段**永不执行的防御代码**（且「需刷新为 NULL」的语义本身可疑——`created_by` 是审计字段，历史事实不应被改写）。 |
| **建议处理** | 把该行改写为：「**M03 无账号删除场景**（`iam_user` 只有 ACTIVE/DISABLED/LOCKED，无删除接口与事件）→ **本模块不处理该场景**。`created_by` 为可空列，无需为 NULL 做特殊处理（`p.created_by = :selfUserId` 对 NULL 自然不匹配，语义正确）」。 |

### E6（半处）— Plane 核对路径已失效 + `projectTabs` 属跨模块改动

| 项 | 内容 |
|---|---|
| **位置** | ① `docs/modules/Nexora_Project/08-reference-projects.md:152-156`（§3.2 给出的查证路径）<br>② `docs/modules/Nexora_Project/07-ui-pages.md:175`（`projectTabs` 字段）、`docs/PROGRESS.md:778`、`:847` |
| **问题①** | §3.2 给出的查证路径是 `apiserver/plane/db/models/module.py` 等。核对当日（2026-09-18）Plane 的默认分支为 **`preview`**，后端已迁移到 **`apps/api/plane/db/models/`**（`apps/api/plane/db/models/` 下有 `module.py` / `cycle.py` / `label.py` / `project.py` / `view.py` 等 31 个文件）。**原路径 404**。 |
| **问题②** | `07-ui-pages.md:175` 提议「扩展 `FrontendModule`，增加可选的 `projectTabs` 字段」——当前 `FrontendModule` 接口（`frontend/src/app/module-registry.ts:28-39`）**只有 `name`/`artifact`/`displayName`/`order`/`navItems`，无 `projectTabs`**。因此这是**改 M06 之外的共享前端文件**（`frontend/src/app/module-registry.ts`），但 `PROGRESS.md:778`、`:847` 把它写成了既有事实的用法（「项目内 Tab 用 `FrontendModule.projectTabs` 贡献」）。 |
| **后果** | ① 按原路径无法完成 §3.2 的 5 处核对（本次已按新路径完成，见 §2.25）；② `projectTabs` 若未列入「需要改动的外部文件清单」，编码时会出现「M06 交付需要改一个别人拥有的文件」而未被评审的情况。 |
| **建议处理** | ① 更新 §3.2 的查证路径为 `apps/api/plane/db/models/*.py`（分支 `preview`），并**注明分支会变**（建议以 tag/commit 固定核对版本）；② 在 `07-ui-pages.md` 与 `PROGRESS.md` 明确标注 `projectTabs` 是**新增字段**，并把 `frontend/src/app/module-registry.ts` 列入「M06 需要改动的外部文件」（与 `IamPermissionCatalog` 同级）；③ 建议在 `PROGRESS.md` 的「需要其它模块的动作」里增加一行：**M07/M08 交付时需在自己的 `module.ts` 里登记 `projectTabs`**（否则 Tab 不会出现，且不报错）。 |

---

## 4. 与设计文档「需查证」标注的回写对照

本次查证后，M06 各文档的「需查证」标注已改为指向本文档（**仅改标注处，未改正文**）。对照表：

| 文档 | 标注处（行） | 回写方式 |
|---|---|---|
| `01-module-design.md` | `:100`、`:359`、`:425`、`:778`、`:831`、`:854` | 标注 → 指向本文档 Q17 / Q18 / Q19 / Q17 / Q17 / Q17 |
| `02-domain-model.md` | `:200`、`:279`、`:840` | 标注 → 指向 Q2 / Q20 / Q20 |
| `03-database-design.md` | `:322`、`:756`、`:775`、`:778` | 标注 → 指向 Q21 / Q20 / Q22 / Q22 |
| `04-api-contract.md` | `:828`、`:829`、`:830`、`:831` | Q1 / Q8 / Q9 / Q10 |
| `05-permission-matrix.md` | `:223`、`:253`、`:590`、`:993`、`:994`、`:995`、`:1001` | Q23 / Q24 / Q1 / Q1 / Q2 / Q3 / **E1（须改写）** |
| `06-event-contract.md` | `:26`、`:271`、`:282`、`:383`、`:394`、`:440`、`:446`、`:630` | Q5 / Q4 / Q4 / Q5 / Q5 / Q5 / Q5 / **E2（须改写）** |
| `07-ui-pages.md` | `:228`、`:285`、`:683`、`:685`、`:696`、`:708`、`:709`、`:710`、`:711` | Q25 / Q9 / Q25 / Q9 / Q8 / Q8 / Q9 / Q10 / Q11 |
| `08-reference-projects.md` | `:16`、`:138`、`:140`、`:143`、`:145`、`:148-156`、`:186` | §2.25（P1–P6）+ **E3 / E6** |
| `09-test-plan.md` | `:17`、`:124`、`:202`、`:270`、`:459`、`:473`、`:657`、`:740`、`:741`、`:742`、`:743`、`:744` | Q13 / Q4 / Q12 / Q15 / Q5 / Q8 / Q14 / Q12 / Q13 / Q14 / Q15 / Q16 |

> **未回写正文**：§3 各条（E1–E6）是**结论性修改建议**，是否改写正文由评审决定；
> 本次仅把标注处改为指向本文档，并在标注旁附**一句话结论**，便于就地阅读。

---

## 5. 历史编码前动作对账（2026-12-18）

> 本节保留历史清单，但 Q8/Q16/E1/E4 已逐项核实：不再阻塞当前 Project/Organization 实现。新增 API 或跨模块改造必须以当前公开 Facade/HTTP 契约为准，不按历史假设重复建设。

## 5. 编码前必须完成的动作（**按优先级**）

| 优先级 | 动作 | 依据 |
|---|---|---|
| ~~P0~~ **已核实** | Q8：M02 未提供同名 `searchEmployees(...)`；成员选择器已通过 Organization HTTP 员工列表接口按企业/部门/关键字查询，Project 不新增重复 Facade API。 | Q8 设计假设过时，现有实现可用 |
| ~~P0~~ **已核实** | Q16：M02 未提供同名 `findEmployees(Collection<Long>)`；现有公开 Facade 已提供 `findEmployeeNamesByIds(...)` 批量解析，当前 Project 用例不需要完整员工批量快照。 | Q16 设计假设过时，现有公开 API 足够 |
| ~~P0~~ **已解决** | E1：`CUSTOM` 数据范围已按 M03 现状收紧为 `SELF`（fail-closed），Project 的防御性 `PROJECT_DATA_SCOPE_UNSUPPORTED` 保留但当前不可达。 | `05-permission-matrix.md` §7.5 / 2026-09-18 修复 |
| ~~P0~~ **已解决** | E4：`EmployeeSnapshot` 已提供 `primaryDepartmentId` 与 `primaryDepartmentPath`；Project 成员写入和组织事件均使用快照字段，部门列表 API 仍用于名称映射。 | `EmployeeSnapshot.java`、`ProjectMemberCommandService`、`OrganizationEventListener` |
| **P1** | 评审裁决 D42（`project` vs `core` schema）——本文档 §2.25 之外的独立阻塞项，证据支持 `project` | `03-database-design.md:29,800` |
| **P1** | 修正 `06-event-contract.md:630` 与 `PROGRESS.md:774` 的「未引入 `spring-modulith-starter-core`」（E2） | E2 |
| **P1** | 在 M06 监听器代码注释写明「**不得**加 `@EnableAsync`」，并保留「订阅方只操作仓储」的约束（Q5） | Q5 |
| **P1** | 决定 E2E（Q13）与覆盖率门禁（Q14）的**收缩或引入**，并把结论写进 `09-test-plan.md`（**不要**引用不存在的配置） | Q13、Q14 |
| **P2** | 决定筛选栏是否抽公共组件（Q11），并与前端负责人确认归属 | Q11 |
| **P2** | 更新 `08-reference-projects.md` §3.2 的 Plane 查证路径（`apps/api/plane/db/models/`，分支 `preview`），并回写 P1–P6 的核对结论 | E6、§2.25 |
| **P2** | 在 §2.3 响应补 `limits`（Q10）；在文档里显式声明权限点命名的两段/三段规则（§2.26） | Q10、§2.26 |

---

## 6. 附：本文档未覆盖但需注意的一处（权限点命名粒度）

`【未规定】` **实施文档与 M03 代码对权限点命名粒度的规定不一致**：

| 来源 | 形态 | 示例 |
|---|---|---|
| 实施文档 §13「权限命名」（`企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md:542-555`） | **两段式** `模块:动作` | `project:view`、`project:create`、`project:update`、`project:delete`、`server:view`、`deployment:deploy` |
| M03 代码现状（`backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/IamPermissionCatalog.java:57-65`） | **三段式** `模块:实体:动作` | `iam:user:view`、`iam:user:manage`、`iam:role:assign` |
| M06 本稿（`05-permission-matrix.md:124-134`） | **混合** | 两段：`project:view`/`project:create`/`project:update`/`project:archive`；三段：`project:member:manage`/`project:cycle:manage`/`project:custom-field:manage` |

**结论**：`【未规定】` 项目未规定统一粒度；M03 的代码现状是事实基线，实施文档 §13 是**示例**（其 `project:delete` 在 M06 无对应接口，本稿已正确决定不定义，见 `05-permission-matrix.md:117,153`）。

**建议**：① 保留 M06 的混合形态（项目本体动作用两段、子资源动作用三段），但**在文档里显式声明这条规则**，避免评审时被当成笔误；② 建议把「权限点命名粒度」列为**平台级约定**由 M03 统一（当前每个模块各自解读 §13 的示例，长期会出现同层概念不同粒度）。

---

> **本文档的效力**：本文档只陈述**查证结论**，不改变任何设计决策的效力。
> 其中 §3 的 6 处「错误前提」建议按 §5 的优先级处理；其余结论供评审参考。
> **核对日期**：2026-09-18（仓库状态以该日为准；Plane 以 `preview` 分支为准）。
