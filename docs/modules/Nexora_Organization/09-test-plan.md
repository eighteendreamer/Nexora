# Nexora_Organization 测试计划

> 依据：实施文档 §49（测试策略）、§50（CI 质量门禁）、§52（Definition of Done）
> 状态：设计稿

---

## 1. 测试分层

| 层 | 目标 | 依赖 | 运行时机 |
|---|---|---|---|
| Unit | 领域规则、状态机、值对象、树算法 | 无 | 每次提交 |
| Integration | 仓储、树查询、API 层、事件发布 | 数据库 | 每次提交 |
| Architecture | 模块边界、依赖方向 | 无（静态分析） | 每次提交 |
| E2E | 组织结构搭建闭环 | 完整应用 | 合并前 |

---

## 2. 单元测试

### 2.1 企业聚合

| 用例 | 验证点 |
|---|---|
| `Organization_创建后状态为ACTIVE` | 初始状态 |
| `Organization_停用后可启用` | 双向流转 |
| `Organization_停用后isActive为false` | 状态判断 |
| `Organization_改名不影响编码` | 编码不可变 |

### 2.2 部门聚合与树算法（重点）

| 用例 | 验证点 |
|---|---|
| `Department_根部门path为斜杠加自身id` | 路径格式 |
| `Department_子部门path以父路径开头` | 路径拼接规则 |
| `Department_子部门level为父级加一` | 层级计算 |
| `Department_移动到自身之下应被拒绝` | 成环防护 |
| `Department_移动到自身后代之下应被拒绝` | 成环防护 |
| `Department_移动到新父节点后path与level正确` | 移动计算 |
| `Department_移动后整棵子树path同步更新` | 子树重建（关键） |
| `Department_父节点为空时视为根部门` | 边界 |

> **树算法的测试必须覆盖成环场景**。部门树成环不会立即报错，
> 而是在「查子树」时静默返回错误结果或陷入死循环，是典型的难排查问题。

### 2.3 员工聚合

| 用例 | 验证点 |
|---|---|
| `Employee_创建后状态为PENDING` | 初始状态 |
| `Employee_入职后状态为ACTIVE且记录入职日期` | 状态流转 |
| `Employee_离职后状态为RESIGNED且记录离职日期与原因` | 状态流转 |
| `Employee_离职后再变更状态应被拒绝` | 终态保护 |
| `Employee_离职后再调整部门应被拒绝` | 跨聚合约束 |
| `Employee_禁用后可启用` | 双向流转 |
| `Employee_离职时间早于入职时间应被拒绝` | 业务校验 |

### 2.4 值对象

| 用例 | 验证点 |
|---|---|
| `OrganizationCode_非法格式应拒绝` | 大写、下划线、超长 |
| `DepartmentPath_格式非法应拒绝` | 缺首尾斜杠、含非数字段 |
| `EmployeeNo_非法格式应拒绝` | 空格、特殊字符 |
| `Email_非法格式应拒绝` | 缺 @、缺域名 |

### 2.5 领域服务

| 用例 | 验证点 |
|---|---|
| `EmployeeNoUniquenessPolicy_工号已存在应拒绝` | 依赖仓储桩 |
| `PrimaryDepartmentPolicy_设置新主部门应清除旧主部门` | 唯一性保证 |
| `DepartmentCyclePolicy_新父节点为后代应拒绝` | 成环检测 |
| `EmployeeStatusGuard_离职员工不可变更归属` | 状态守卫 |

### 2.6 枚举 / 值对象与库层约束的一致性（`OrganizationEnumConsistencyTest`，10 项）

**为什么需要这一节**：6 个状态枚举与 2 条正则都在 `V200` 的 `CHECK` 里**又写了一遍**。
两边漂移的后果是「领域层放行、库层拒绝」→ 用户看到 **500** 而不是 400。

| # | 用例 | 比对的库层对象 |
|---|---|---|
| 1 | `企业状态与库层一致` | `ck_organization_status` |
| 2 | `部门状态与库层一致` | `ck_department_status` |
| 3 | `团队状态与库层一致` | `ck_team_status` |
| 4 | `岗位状态与库层一致` | `ck_position_status` |
| 5 | `员工状态与库层一致` | `ck_employee_status`（4 值） |
| 6 | `邀请状态与库层一致` | `ck_invitation_status` |
| 7 | **★ `离职日期双向条件与库层一致`** | `ck_employee_resigned_at` |
| 8 | `企业编码正则与库层一致` | `ck_organization_code_format` |
| 9 | **★ `部门路径与库层一致`** | `ck_department_path_format` + `varchar(512)` |
| 10 | **★ `部门层级下界与库层一致`** | `ck_department_level` 的 `>= 1` |

**第 7 条是本模块最重要的一条。** 库层的写法是
```sql
CHECK ((status = 'RESIGNED') = (resigned_at IS NOT NULL))
```
这是**双向等价**，不是「离职 ⇒ 有日期」的单向蕴含。反方向同样被强制：
**非离职状态不得带离职日期**。只按前一个方向理解会漏掉一类脏数据——员工复职
（状态改回 `ACTIVE`）时忘了清 `resigned_at`，报表里就出现「在职但有离职日期」的人，
而这种行不会报错，只会让统计口径悄悄错掉。

**这条用例首次运行是红的**，暴露出真缺口：`Employee` 的构造器只做 `Objects.requireNonNull`
赋值，**不校验**这个双向关系。`resign()` 覆盖了正向，但反向（复职 / 反序列化 /
将来可能的批量导入）都经过构造器却无人把关。已在构造器末尾补
`assertResignedAtMatchesStatus()`，抛 `EMPLOYEE_RESIGN_DATE_INVALID`（**400**）。
这与 M08 `estimated_hours` 的 `numeric(6,2)` 是同一族问题：**领域层允许、库层拒绝 = 500**。

**第 9 条比的是跨模块的同一条规则**：路径形状（正则、尾斜杠、`/0/` 中间态）的「家」
在 Core 的 `MaterializedPaths`（TD-1），本模块的 `DepartmentPath` 只保留领域名与错误码。
所以这条守卫实际盯的是「Core 的形状规则 == M02 迁移里的正则」，外加
`MaterializedPaths.MAX_LENGTH == department.path varchar(512)`。

**第 10 条盯的是一个偏移量，不是两个相等的量**：
```text
MaterializedPaths.depth("/1/") = 0   （0 基，数的是边的条数）
Department.level               = 1   （1 基，根部门是 1 级）
```
库层 `ck_department_level` 写 `level >= 1`，站的是 1 基那一侧。若有人把 `level`
改成直接取 `depth()`，根部门会变成 0 级 → 库层拒绝 → 建根部门 500。
用例断言的是 `depth("/1/") + 1 == 库层下界`，也就是**这个 1 的偏移必须存在**。
（首次写这条时我误以为两者相等，跑出来 `expected: 1 but was: 0` —— 是测试错了，不是代码错了。）

**变异验证（5 次，5 红）**：

| 变异 | 红项 |
|---|---|
| `assertResignedAtMatchesStatus` 里 `resigned = status == RESIGNED` 改成 `resignedAt != null` | 第 7 条（恒等式永真，永不抛） |
| `OrganizationCode` 正则 `{1,31}` → `{2,31}` | 第 8 条（探针 `ab`） |
| `V200` 的 `ck_employee_status` 删 `'PENDING'` | 第 5 条 |
| `V200` 的 `ck_department_level` `>= 1` → `>= 2` | 第 10 条 |
| `V200` 的 `ck_department_path_format` `^/(\d+/)+$` → `^/(\d+)+$` | 第 9 条 |

全部变异已定向还原，`git diff` 对 `src/main/resources` 为空（字节级）。
`Nexora_Organization` 单元 **155 条**全绿；相关集成组 **63 条**全绿
（`OrganizationApiIntegrationTest` 28 + 仓储 25 + 订阅 1 等）。

---

## 3. 集成测试

### 3.1 数据库策略

沿用 M01 方案：本地 `nexora_test` 库（日常开发）+ CI 用 Testcontainers。
每个用例在事务中执行并回滚。

### 3.2 仓储测试

| 用例 | 验证点 |
|---|---|
| `OrganizationRepository_保存后可按键与编码查询` | 基本 CRUD |
| `OrganizationRepository_编码在租户内唯一` | 唯一约束 |
| `OrganizationRepository_不同租户可用相同编码` | 租户隔离 |
| `DepartmentRepository_按path前缀查子树` | 物化路径查询（关键） |
| `DepartmentRepository_查直接下级` | 邻接表查询 |
| `EmployeeRepository_按工号唯一` | 唯一约束 |
| `EmployeeRepository_按userId查询` | 账号关联 |
| `EmployeeDepartmentRepository_同一对关系不可重复` | 唯一约束 |
| `EmployeeDepartmentRepository_主部门唯一索引生效` | 部分唯一索引（关键） |

> **重点用例说明**：`主部门唯一索引` 与 `path 前缀查子树` 是本模块最容易出问题
> 的两处。前者依赖 PostgreSQL 的部分唯一索引，后者依赖路径拼接的正确性——
> 两者都必须有真实的数据库集成测试，不能用内存桩替代。

### 3.3 跨租户与企业隔离测试

| 用例 | 验证点 |
|---|---|
| `租户A的部门不出现在租户B的查询结果` | 租户隔离 |
| `企业A的部门不出现在企业B的部门树` | 企业隔离（关键） |
| `企业A的员工不出现在企业B的员工列表` | 企业隔离 |
| `查询企业B的部门时传入企业A的id应返回空` | 越权防护 |

> 企业级隔离是本模块区别于 M01 的关键点。**每个仓储测试都应包含
> 一条「同租户跨企业不串数据」的断言。**

### 3.4 树操作集成测试

| 用例 | 验证点 |
|---|---|
| `移动部门后子树path在数据库中全部更新` | 事务一致性 |
| `移动部门时子树的level同步更新` | 层级一致性 |
| `移动失败时整棵树回滚` | 事务原子性 |

### 3.5 API 层测试

| 用例 | 验证点 |
|---|---|
| `POST_organizations_返回统一响应体` | §45 契约 |
| `POST_organizations_响应头含X-Trace-Id` | §44 |
| `GET_departments_tree_返回嵌套结构` | 树组装 |
| `POST_departments_move_未确认应返回CONFIRMATION_REQUIRED` | 高危管控 |
| `POST_departments_move_移动到自身应返回DEPARTMENT_CYCLE` | 成环防护 |
| `POST_employees_resign_缺日期应返回VALIDATION_ERROR` | 必填校验 |
| `POST_employees_resign_缺confirmed应返回VALIDATION_ERROR` | 装箱类型必填 |
| `GET_employees_无权限应返回FORBIDDEN` | 权限链路 |
| `模块禁用后写操作返回MODULE_DISABLED` | 模块启停守卫 |

### 3.6 事件测试

| 用例 | 验证点 |
|---|---|
| `创建企业应发布OrganizationCreatedEvent` | 事件发布 |
| `员工离职应发布EmployeeResignedEvent含原因与日期` | 载荷完整 |
| `移动部门应发布DepartmentMovedEvent含新旧父节点` | 载荷完整 |
| `接受邀请应发布InvitationAcceptedEvent` | 事件发布 |
| `事件在事务提交后才发布` | 事务边界 |

---

## 4. 架构测试

在 M00/M01 已有规则基础上，为本模块增加：

| 规则 | 验证点 |
|---|---|
| `其它模块只能依赖organization.api包` | 模块边界 |
| `领域层不得依赖Spring与MyBatis` | 领域层纯净 |
| `api包不得依赖领域实体` | 对外只暴露快照 |
| `领域层不得依赖适配层` | 依赖倒置 |
| `Organization模块只能通过Facade依赖Tenant` | 跨模块调用方式 |
| `Organization模块不得依赖IAM的Entity或Mapper` | §4.2 跨模块禁令 |

---

## 5. E2E 测试

工具：Playwright。

```text
平台管理员登录
 → 创建租户（自动创建同名企业）
 → 进入企业，创建部门树（技术中心 → 后端组 / 前端组）
 → 创建岗位与团队
 → 新增员工并入职
 → 把员工分配到后端组并设为主部门
 → 把员工加入基础设施团队
 → 移动「后端组」到另一个部门下，验证子树层级正确
 → 尝试把「技术中心」移动到「后端组」之下，验证被拒绝
 → 办理员工离职，验证状态变为已离职且归属操作被禁止
```

**关键断言**：移动部门后，部门树的层级展示必须正确——
这是物化路径最容易出错的地方。

---

## 6. 覆盖率与质量门禁（§50）

| 层 | 覆盖率目标 |
|---|---|
| Domain（`domain/model`、`domain/service`） | ≥ 90% |
| Application | ≥ 75% |
| Adapter | ≥ 60% |
| 整体 | ≥ 70% |

**树算法相关代码必须接近全覆盖**——它是本模块最复杂、最容易出静默错误的部分。

---

## 7. 明确不测试的内容

| 项 | 原因 |
|---|---|
| 第三方库自身行为 | 不是我们的代码 |
| 框架自动配置 | 由 Spring Boot 保证 |
| 前端视觉细节 | 由 UI 走查覆盖 |
| 数据库约束语法正确性 | 由 Flyway 迁移执行本身验证 |

---

## 8. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D44 | 集成测试数据库 | 本地 nexora_test + CI Testcontainers | 全用 Testcontainers |
| D45 | 是否测部门树拖拽 | 不测（功能不做） | — |
| D46 | 树算法覆盖率门禁 | 接近全覆盖 | 与整体一致 70% |
| D47 | 是否引入属性测试（property-based） | 不引入 | 对树算法引入 |
