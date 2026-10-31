# Nexora_IAM 测试计划

> 依据：实施文档 §49（测试策略）、§50（CI 质量门禁）、§52（Definition of Done）
> 状态：设计稿

---

## 1. 测试分层

| 层 | 目标 | 依赖 | 运行时机 |
|---|---|---|---|
| Unit | 领域规则、状态机、值对象、权限展开、数据范围解析 | 无 | 每次提交 |
| Integration | 仓储、权限判定热路径、API 层、事件发布 | 数据库 + Redis | 每次提交 |
| Architecture | 模块边界、依赖方向、安全禁令 | 无（静态分析） | 每次提交 |
| E2E | 登录 → 建角色 → 授权 → 建用户 → 验证可见性 | 完整应用 | 合并前 |

---

## 2. 单元测试

### 2.1 用户聚合

| 用例 | 验证点 |
|---|---|
| `User_创建后状态为ACTIVE` | 初始状态 |
| `User_禁用后可启用` | 状态流转 |
| `User_连续失败达阈值应锁定` | 安全策略 |
| `User_锁定到期后canLogin为true` | **自动解除，不依赖定时任务** |
| `User_禁用状态下不因锁定变ACTIVE` | 状态优先级 |
| `User_禁用状态下锁定应被拒绝` | 非法流转 |
| `User_改密后lastLoginAt不受影响` | 字段独立 |
| `User_任何getter都不返回明文密码` | 安全断言 |

### 2.2 角色聚合与继承（重点）

| 用例 | 验证点 |
|---|---|
| `Role_内置角色不可删除` | 不变式 |
| `Role_内置角色不可改编码与作用域` | 不变式 |
| `Role_删除前有用户引用应被拒绝` | 引用完整性 |
| `RoleInheritance_自己继承自己应被拒绝` | 自环防护 |
| `RoleInheritance_间接成环应被拒绝` | **成环防护（关键）** |
| `RoleInheritance_企业角色继承平台角色应被拒绝` | 作用域越级 |
| `RoleInheritance_多层继承应正确展开` | 继承展开 |

> **成环必须显式测试**。角色继承成环不会立即报错，而是让权限展开陷入死循环或
> 静默返回错误集合——与 M02 部门树成环同类问题，是本模块最容易出静默错误的地方。

### 2.3 有效权限展开（核心读逻辑）

| 用例 | 验证点 |
|---|---|
| `EffectivePermissionResolver_无角色返回空集` | 边界 |
| `EffectivePermissionResolver_单角色取到其权限点` | 基本路径 |
| `EffectivePermissionResolver_继承链权限取并集` | 继承 |
| `EffectivePermissionResolver_按企业作用域过滤` | **企业隔离（关键）** |
| `EffectivePermissionResolver_不同企业角色不互相污染` | 企业隔离 |
| `EffectivePermissionResolver_已禁用角色不参与展开` | 状态过滤 |
| `EffectivePermissionResolver_已禁用用户返回空集` | 状态过滤 |

### 2.4 数据范围解析

| 用例 | 验证点 |
|---|---|
| `DataScopeResolver_ALL不附加条件` | 全量范围 |
| `DataScopeResolver_ORGANIZATION解析出企业列表` | 企业范围 |
| `DataScopeResolver_DEPARTMENT_AND_SUB解析出部门子树` | 部门子树 |
| `DataScopeResolver_SELF解析出当前用户` | 本人范围 |
| `DataScopeResolver_类型与值不匹配应拒绝` | 契约校验 |

### 2.5 领域服务与策略

| 用例 | 验证点 |
|---|---|
| `PermissionGrantPolicy_未注册权限点应拒绝` | 注册表校验 |
| `PermissionGrantPolicy_作用域越权应拒绝` | 作用域约束 |
| `PermissionGrantPolicy_不能授出自己没有的权限点` | **授权上限（关键）** |
| `LoginAttemptPolicy_达到阈值应锁定且保留配置时长` | `shouldLock` 返回布尔值，`lockDuration` 单独返回时长；不负责计数与状态 |
| `PasswordPolicy_过短应拒绝` | 强度校验 |
| `PasswordPolicy_纯数字应拒绝` | 强度校验 |

2026-10-27 实现对照：`LoginAttemptPolicyTest` 覆盖非正阈值、空/非正时长、配置精度、
阈值前/恰好阈值/超过阈值及无状态判定。生产 `AuthCommandService` 当前仅读取策略的
`maxAttempts()` 和 `lockDuration()`，真正计数和状态跃迁由 `User.recordLoginFailure` 承担；
增强的 `UserTest` 逐次验证阈值前不锁、恰好阈值才锁、成功/手动解锁清零，
并用 `rehydrate` 的固定到期状态验证允许登录与查询不修改状态，无需 `Thread.sleep`。
上述单元测试不证明跨 HTTP 请求的失败计数已提交，后者须用无外层测试事务的持久化集成测试验证。

### 2.6 值对象

| 用例 | 验证点 |
|---|---|
| `Username_非法格式应拒绝` | 长度、首字符、非法字符 |
| `RoleCode_小写应拒绝` | 大写约束 |
| `PermissionCode_缺少动作段应拒绝` | 三级结构 |
| `PermissionCode_超过三段应拒绝` | 三级上限 |
| `PasswordHash_不含算法标识应拒绝` | 散列格式 |

### 2.7 枚举 / 值对象与库层约束的一致性（`IamEnumConsistencyTest`，10 项）

**为什么需要这一节**：本节之前，`Username` / `RoleCode` / `PermissionCode` 的正则、
`DataScopeType.requiresValue()` 的集合，都与 `V300` 的 `CHECK` 约束**各写了一遍**。
两边漂移的后果是「领域层放行、库层拒绝」——用户拿到 **500** 而不是 400，
日志里只有一句 `violates check constraint`。这类漂移**不会让任何编译或单测失败**。

| # | 用例 | 比对的库层对象 | 落点 |
|---|---|---|---|
| 1 | `用户状态与库层一致` | `ck_iam_user_status` | `UserStatus`（含 `LOCKED`） |
| 2 | `角色作用域与库层一致` | `ck_iam_role_scope` | `RoleScope` |
| 3 | `角色状态与库层一致` | `ck_iam_role_status` | `RoleStatus` |
| 4 | `分配作用域与库层一致` | `ck_iam_user_role_scope_type` | `RoleScope`（**第二处落列**） |
| 5 | `数据范围类型与库层一致` | `ck_iam_user_role_data_scope` | `DataScopeType`（6 值） |
| 6 | **★ `数据范围必须给参数与库层一致`** | `ck_iam_user_role_scope_value` 的 `NOT IN` | `DataScopeType.requiresValue()` |
| 7 | `登录名正则与库层一致` | `ck_iam_user_username_format` | `Username` 的 `Pattern` |
| 8 | `角色编码正则与库层一致` | `ck_iam_role_code_format` | `RoleCode` 的 `Pattern` |
| 9 | `权限点编码正则与库层一致` | `ck_iam_permission_code_format` | `PermissionCode` 的 `Pattern` |
| 10 | **⚠️ `菜单约束已随表迁走`** | `ck_iam_menu_type` + `V301` 的 `DROP TABLE` | 防假守卫（见下） |

**第 6 条是本节的核心**：`ck_iam_user_role_scope_value` 规定
`data_scope_type IN (ORGANIZATION, DEPARTMENT, DEPARTMENT_AND_SUB)` 时
`data_scope_value` 必须非空。领域层用 `requiresValue()` 表达同一条规则，
再由 `DataScope#validateValue` 消费。库层多一个类型而枚举没跟 → 该类型可以
**不带范围参数入库**，直到读取时 `parseDataScope` 才抛异常（历史脏数据）；
枚举多一个类型而库层没跟 → 某条写路径漏填就进库了。两种都不报错。

**第 7–9 条用「探针等价」而不是比对正则字面量**：值对象把 `Pattern` 声明成
`private`，且比字面量更该测的是「同一个字符串两边判定是否相同」。探针覆盖每条正则的
上下界与每类非法字符（如 `{3,31}` 的 `abc`/`abcd`/32 位/33 位、`{1,2}` 段的
`a`/`a:b`/`a:b:c`/`a:b:c:d`、每段的首字符与 `_ . - / @ 空格`）。
任何一侧漂移都会让某个探针分歧，失败信息里会同时打印探针、库层正则与方向。

**第 10 条不是比对，是拦住一条会被写出来的假守卫**：`V300` 里确实有
`ck_iam_menu_type ('DIRECTORY','MENU','BUTTON')`，看起来正好对应 M04 的 `MenuType`。
但它所在的 `core.iam_menu` 已被 `V301` `DROP TABLE` 删除，菜单权威来源迁到了
M04 的 `core.sys_menu`（`ck_sys_menu_type`）。照着 `V300` 写一条 `MenuType` 比对会得到
**永远绿的空转守卫**。该用例断言 `V301` 确实删了表，把这件事钉在测试里。
`VisibleMenuAssembler` 里的 `"DIRECTORY"` 字面量是**刻意**的——IAM 不能引用
`com.nexora.system.domain.model.MenuType`（跨模块只能走 Public API / Facade），
`MenuType` 与 `ck_sys_menu_type` 的一致性由 M04 侧的 `SystemEnumConsistencyTest` 守卫。

**变异验证（6 次，共 6 红）**：

| 变异 | 红项 |
|---|---|
| `requiresValue()` 去掉 `DEPARTMENT` | 第 6 条 |
| `Username` 正则 `{3,31}` → `{2,31}` | 第 7 条（探针 `abc`） |
| `RoleCode` 正则 `{1,31}` → `{2,31}` | 第 8 条（探针 `AB`） |
| `PermissionCode` 正则 `{1,2}` → `{1,3}` | 第 9 条（探针 `a:b:c:d`） |
| `V300` 删 `'LOCKED'` | 第 1 条 |
| `V300` 的 `ck_iam_role_scope` 删 `'PLATFORM'` | 第 2 条（**第 4 条不红**——它读的是另一个约束） |

最后一行是这套守卫的**独立性证据**：同一个 `RoleScope` 枚举落在两个列上，
改一处只红一处。若两条都红，说明两条守卫读的是同一个文件位置，其中一条是假的。

---

## 3. 集成测试

### 3.1 数据库策略

沿用 M01/M02 方案：本地 `nexora_test` 库（日常开发）+ CI 用 Testcontainers。
普通仓储用例可在测试事务中执行并回滚；验证最终提交或回滚的用例不得使用外层测试事务，
须在请求/服务事务结束后独立回读数据库，并在前后清理本类专用租户夹具。

### 3.2 仓储测试

| 用例 | 验证点 |
|---|---|
| `UserRepository_按登录名唯一` | 唯一约束 |
| `UserRepository_不同租户可同名` | 租户隔离 |
| `UserRepository_按租户与状态分页` | 查询 |
| `RoleRepository_按编码唯一` | 唯一约束 |
| `UserRoleRepository_同三元组不可重复` | 唯一约束 |
| `UserRoleRepository_按用户与作用域查询` | 权限判定热路径索引 |
| `RolePermissionRepository_全量替换语义` | 替换而非追加 |
| `RoleInheritanceRepository_自环被数据库拒绝` | CHECK 约束 |
| `PermissionRepository_编码作主键可幂等注册` | upsert |

### 3.3 跨租户隔离测试

| 用例 | 验证点 |
|---|---|
| `租户A的用户不出现在租户B的查询结果` | 租户隔离 |
| `租户A的角色不出现在租户B的角色列表` | 租户隔离 |
| `用租户B的id查询租户A的用户应返回空` | 越权防护 |
| `权限展开不会跨租户串角色` | **租户隔离（关键）** |

### 3.4 权限判定热路径

| 用例 | 验证点 |
|---|---|
| `PermissionChecker_有权限返回true` | 基本路径 |
| `PermissionChecker_无权限抛FORBIDDEN` | 拒绝路径 |
| `PermissionChecker_拒绝时发布PermissionDeniedEvent` | **审计埋点唯一性** |
| `PermissionChecker_带企业上下文的判定隔离` | 企业隔离 |
| `EffectivePermissionResolver_命中Redis缓存` | 缓存生效 |
| `角色变更后缓存被失效` | 缓存一致性 |

### 3.5 API 层测试

| 用例 | 验证点 |
|---|---|
| `POST_auth_login_成功返回令牌与权限` | 契约 |
| `POST_auth_login_响应不含passwordHash` | **安全断言（关键）** |
| `POST_auth_login_失败返回统一401` | 不泄露账号存在性 |
| `POST_auth_login_锁定账号返回423` | 锁定语义 |
| `GET_auth_me_返回身份权限菜单` | 引导接口 |
| `POST_auth_password_旧密码错误返回400` | 自助改密 |
| `POST_users_未登录返回UNAUTHORIZED` | 认证链路 |
| `GET_users_无权限返回FORBIDDEN` | 权限链路 |
| `POST_users_reset_password_未确认返回CONFIRMATION_REQUIRED` | 高危管控 |
| `PUT_roles_permissions_全量替换生效` | 替换语义 |
| `PUT_roles_menus_按编码全量替换生效` | 替换语义 + **关联键是编码**（M04 决策 D1） |
| `PUT_roles_menus_编码不存在返回IAM_MENU_NOT_FOUND` | 无外键后的一致性由写入校验保证 |
| `POST_roles_inherit_成环返回ROLE_INHERITANCE_CYCLE` | 成环防护 |
| `DELETE_roles_built_in返回ROLE_BUILT_IN_IMMUTABLE` | 内置保护 |
| `模块禁用后写操作返回MODULE_DISABLED` | 模块启停守卫 |

#### 3.5.1 错误登录计数的提交与回滚（2026-10-27 已实测）

实现：`Nexora_App/src/test/java/com/nexora/iam/AuthLoginFailurePersistenceIntegrationTest.java`，
继承无测试事务的 `AbstractIntegrationTest`，复用本地 `nexora_test`。测试配置阈值3次、锁定7分钟，
不改变生产默认配置；以仓储建立已提交用户，前后仅清理本类专用租户。

| 实际用例 | 入口与最终持久化断言 |
|---|---|
| 密码错误返回401后计数仍已提交 | MockMvc请求结束后独立JDBC回读计数1、ACTIVE、无锁定时间 |
| 独立请求达到阈值返回423且锁定已提交 | 前两次401逐次计数，第3次423、计数3、LOCKED及7分钟期限；锁定期再请求不累加或延长 |
| 普通业务异常即使同错误码也仍回滚 | 服务事务代理，save后同步事件探针抛普通NexoraException；独立回读计数0、ACTIVE |
| 保存后未预期运行时异常仍回滚 | 同一save后探针抛IllegalStateException；原异常传播且计数回滚 |
| 已禁用账号不因登录失败改变计数或状态 | MockMvc返回403，回读仍为DISABLED、计数0、无锁定时间 |

修复前，前两条计数用例实际失败：期望1、实际0；修复后5条全部通过。
`AuthCommandService.login` 仅对私有 `LoginRejectedException` 配置精确类型 `noRollbackFor`，
错误密码和锁定正常拒绝使用该类型，其他业务或运行时异常仍按默认规则回滚；HTTP契约不变。
不对全部 `NexoraException` 豁免回滚。该设置仍是REQUIRED，不保证外层事务回滚、rollback-only、
数据库提交失败或并发计数的正确处理；IllegalStateException注入也不是数据库断连专项测试。
默认测试排除integration，本类须显式运行，不能算进默认回归通过数。

### 3.6 事件测试

| 用例 | 验证点 |
|---|---|
| `登录成功发布UserLoggedInEvent` | 事件发布 |
| `登录失败发布UserLoginFailedEvent含username` | 载荷完整 |
| `改密发布UserPasswordChangedEvent且不含密码材料` | **凭据禁令（关键）** |
| `权限拒绝发布PermissionDeniedEvent` | 审计链路 |
| `订阅TenantCreatedEvent建立租户管理员分配` | 跨模块订阅 |
| `订阅EmployeeResignedEvent停用账号且幂等` | 跨模块订阅 + 幂等 |
| `事件在事务提交后才发布` | 事务边界 |

---

## 4. 架构测试

在 M00/M01/M02 已有规则基础上，为本模块增加：

| 规则 | 验证点 |
|---|---|
| `其它模块只能依赖iam.api包` | 模块边界 |
| `领域层不得依赖Spring与MyBatis` | 领域层纯净 |
| `api包不得依赖领域实体` | 对外只暴露快照 |
| `领域层不得依赖适配层` | 依赖倒置 |
| `IAM模块只能通过Facade依赖Tenant与Organization` | 跨模块调用方式 |
| `IAM模块不得依赖Tenant/Organization的Entity与Mapper` | §4.2 跨模块禁令 |
| `IAM模块不得依赖其它模块的内部实现` | 命名接口边界 |
| **`快照类不得包含密码相关字段`** | **安全静态约束** |
| **`任何类不得在日志语句中引用密码变量`** | **安全静态约束** |
| **`缓存与部门事件订阅必须同向`**（`DepartmentScopeCacheGuardTest`，3 项） | **O-7 的结论钉子**：无缓存 ⇒ 不订阅（当前）；有缓存 ⇒ 必须订阅。⚠️ 只加缓存不加订阅 = 权限按旧子树静默生效；只加订阅不加缓存 = 死订阅 |

> 最后两条是本模块特有的**安全架构规则**：把「密码不进日志、不进快照」
> 从评审约定变成可执行约束。这类问题一旦漏掉，代价是凭据泄露。

> **`DepartmentScopeCacheGuardTest` 为什么也算安全规则**：权限解析一旦有缓存却没有失效通道，
> **用户被移出部门后仍按旧子树可见** —— 是越权，且**静默无报错**。
> 它守着的是一个**前提**（「本模块无缓存」），而前提失效时不会有任何别的测试变红。
> ⚠️ **不覆盖**：手写的 `HashMap` 缓存（只认显式缓存设施）；订阅处理器是否真的清了缓存（属联调）。

---

## 5. E2E 测试

工具：Playwright。

```text
平台管理员登录
 → 新建角色「项目负责人」（企业作用域）
 → 为该角色勾选权限点（含一个高危权限点，验证确认框）
 → 新建用户
 → 给用户授予该角色（企业作用域 + 部门及子树数据范围）
 → 用该用户登录，验证菜单可见性与按钮显隐
 → 访问未授权页面，验证 403
 → 修改角色权限点，验证该用户权限随之变化
 → 尝试让角色继承自身，验证被拒绝
 → 重置该用户密码，验证其会话失效并被强制重新登录
```

**关键断言**：改角色权限点后，**已持有该角色的用户**权限立即变化——
这是角色与权限解耦模型最容易出错的地方。

---

## 6. 覆盖率与质量门禁（§50）

| 层 | 覆盖率目标 |
|---|---|
| Domain（`domain/model`、`domain/service`） | ≥ 90% |
| Application | ≥ 75% |
| Adapter | ≥ 60% |
| 整体 | ≥ 70% |

**权限展开与数据范围解析相关代码必须接近全覆盖**——它们最复杂，且出错时
表现为「越权」而非「报错」，属静默错误。

---

## 7. 明确不测试的内容

| 项 | 原因 |
|---|---|
| 第三方库自身行为 | 不是我们的代码 |
| Sa-Token 的会话实现 | 由框架保证 |
| 框架自动配置 | 由 Spring Boot 保证 |
| 前端视觉细节 | 由 UI 走查覆盖 |
| 密码散列算法强度 | 由 BCrypt 实现保证 |

---

## 8. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D51 | 集成测试数据库 | 本地 nexora_test + CI Testcontainers | 全用 Testcontainers |
| D52 | 是否做权限矩阵的穷举测试 | 做（角色 × 权限点全组合） | 抽样 |
| D53 | 是否引入属性测试（property-based） | 不引入 | 对继承展开引入 |
| D54 | 安全静态约束是否进 CI 门禁 | 进（ArchUnit 规则） | 只做代码评审 |
