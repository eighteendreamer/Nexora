# Nexora_Organization（M02）已知缺口核实 + 深联调报告

> **日期**：2026-09-25
> **范围**：① 核实「部门移动不刷新成员路径快照」；② 核实「部门事件有发布零订阅」；
> ③ 顺带走 M02 其它主链路（建企业 / 部门树 / 员工入职离职 / 岗位 / 按部门查成员），找接缝。
> **方式**：真实实例 + 真实 HTTP（curl）+ 直连 PostgreSQL 核对落库值。**每个新接口先读 DTO 字段再发请求**。
> **代码改动**：**无**。本报告只记录，不改代码。
> **环境**：本机 PostgreSQL（`nexora` 库）+ 端口 `8086`（用完已停，PID 26044 已按端口精确终止；9080 未触碰）。
> 租户 **4**（gamma-demo），企业 **3**，登录 `gammaowner2`。
> **前置已有数据**：项目 1、员工 1（张三，ACTIVE）。

---

## 一、结论摘要

| 项 | 结果 |
|---|---|
| 缺口① 「部门移动不刷新成员路径快照」 | **在 M02 内不成立**（前提有误）；**同类缺陷真实存在于 M06** |
| 缺口② 「部门事件有发布零订阅」 | **成立**（4 个部门事件全仓零订阅者）；但**只有 M06 一处是实际缺陷** |
| 走通的请求/路径 | **约 30 余条**（含重复核对） |
| **真问题（已核实根因）** | **2 个**（P1 / P2） |
| 疑似但未核实 | 3 个（S1–S3） |

**一句话**：你怀疑的「部门移动后按路径查成员返回旧结果」**是真的**——只是**不在 M02，而在 M06**：
M06 把部门物化路径**存成快照**，M02 移动部门后**没有任何订阅者去刷新它**，快照永久陈旧、静默出错。

---

## 二、缺口① 核实结论：M02 侧不成立（前提有误）

### 2.1 M02 成员侧**没有**任何部门路径快照

| 核查点 | 证据 | 结论 |
|---|---|---|
| 员工表是否有 path 列 | `V200__organization_core_tables.sql` 的 `core.employee` 建表段——无 path | 无快照 |
| 员工-部门关系表是否有 path 列 | 同文件 `core.employee_department`——仅 `employee_id` / `department_id` / `is_primary` / `joined_at` | 无快照 |
| 关系聚合字段 | `EmployeeDepartment.java:34` 仅 `departmentId` | 无快照 |
| 按部门查成员怎么查 | `EmployeeRepositoryImpl.java:167-179`：`employee_department.department_id = ?` | **按 id 精确匹配**，不用 path |

### 2.2 员工快照里的路径是**读时派生**的，天然不会陈旧

`OrganizationQueryFacadeImpl.toEmployeeSnapshot`（`OrganizationQueryFacadeImpl.java:149-153`）每次调用
都用 `departmentRepository.findByTenantAndId(...).getPath()` **现取**当前路径。
部门一移动，下一次读到的就是新路径——**没有可陈旧的载体**。

### 2.3 运行时验证（租户 4 / 企业 3）

| 步骤 | 操作 | 结果 |
|---|---|---|
| 1 | 建部门 A（id=1，path=`/1/`） | ✅ |
| 2 | 建子部门 B（id=2，path=`/1/2/`，parent=1） | ✅ |
| 3 | 建员工 X（李四，id=2）→ 入职 → 挂 B（主部门） | ✅ |
| 4 | 按 B 查成员 | ✅ 命中 X（total=1） |
| 5 | 按 A 查成员（B 的父） | ✅ **空**（total=0）→ 证明是**精确匹配，不含子树** |
| 6 | 建 C（id=3，根，A 的兄弟） | ✅ |
| 7 | 把 B 移到 C 下 | ✅ B.path → `/3/2/`，parent → 3 |
| 8 | 复查部门列表 | ✅ A=`/1/`、C=`/3/`、B=`/3/2/`（子树路径正确重建） |
| 9 | 再按 B / 按 A / 按 C 查成员 | ✅ 命中 X / 空 / 空 —— **结果与移动前一致且正确** |

**结论**：M02 的部门移动**不需要**刷新成员路径快照，因为 M02 根本不存。
「部门移动后按路径查成员返回旧结果」**在 M02 不存在**。

> **附带发现（S1，见 §5）**：M02 的「按部门查成员」是**精确匹配，不含子树**。
> 契约与 UI 文档都没写清语义，无法判定是缺陷还是设计——列为待澄清。

---

## 三、缺口② 核实结论：成立——4 个部门事件全仓零订阅者

### 3.1 M02 确实发布了部门事件

`Department.java` 收集事件，`DepartmentCommandService` 经 `CommandSupport.publish` →
`publisher.publishEvent`（`CommandSupport.java:86-87`）真实发布：

| 事件 | 触发点 | 设计文档声明的订阅方 |
|---|---|---|
| `DepartmentCreatedEvent` | `Department.java:136` | M05 Audit |
| `DepartmentMovedEvent` | `Department.java:295` | M05 Audit、M03 IAM（+ M06，M06 文档要求补） |
| `DepartmentDisabledEvent` | `Department.java:332` | M05 Audit、M03 IAM |
| `DepartmentLeaderChangedEvent` | `Department.java:245` | M05 Audit、M20 Notification |

### 3.2 全仓订阅者盘点：**零**

全仓仅 **3 处** `@ApplicationModuleListener`：

| 位置 | 订阅的事件 |
|---|---|
| `Nexora_IAM/.../EmployeeResignedListener.java:58` | `EmployeeResignedEvent` |
| `Nexora_IAM/.../TenantCreatedListener.java:46` | `TenantCreatedEvent` |
| `Nexora_Organization/.../TenantCreatedEventListener.java:40` | `TenantCreatedEvent` |

**没有任何一处订阅部门事件**。逐一 grep 4 个事件名，命中全部落在：事件定义、发布点、单元测试、Javadoc 注释——无订阅代码。

### 3.3 分模块判定影响（不搞「一处推广到多处」）

| 声明订阅方 | 实际 | 判定 |
|---|---|---|
| **M05 Audit** | 不订阅 | **不是缺陷**——审计实际走 `CommandSupport.audit` 端口直推。已核对 `core.audit_log` 有 `organization.department.create/move` 记录。M02 文档「M05 订阅全部事件」是**文档表述错误**（M06 文档 §8.2 已自述需修正） |
| **M03 IAM** | 不订阅 | **无实际影响**——IAM 无任何缓存（grep `@Cacheable`/`CacheManager`/Caffeine 全空），部门子树是**同步端口**实时查 M02（`OrganizationDepartmentSubtreeAdapter`）。`DepartmentSubtreePort` 的 Javadoc 仍写「需失效相关缓存」，属**过期注释** |
| **M06 Project** | 不订阅 | **真实缺陷 P1**（见下） |
| M20 Notification | 模块未交付 | 不判定 |

### 3.4 事件机制本身是好的（排除基础设施嫌疑）

运行时验证：把员工 X 离职 → 日志出现
`c.n.i.i.EmployeeResignedListener - 员工 2 未绑定账号，离职事件不触发账号停用（租户 4）`。
**唯一的订阅链路端到端可用**，所以部门事件零订阅是**接线缺失**，不是投递故障。

---

## 四、真问题

### P1（高）部门移动后，M06 的项目成员部门路径快照永久陈旧——静默可见性错位

**现象**：M02 移动部门后，M06 `project.project_member.department_path` 仍是移动前的旧路径，
而该列正是项目可见性「部门子树」过滤的判据 → 过滤结果错误且**无任何报错**。

**已核实的根因链**：

1. M06 **存了**部门物化路径快照：`DepartmentRef(departmentId, path)`（`DepartmentRef.java:40`），
   落库列 `project_member.department_id` / `department_path`。
2. 快照**只在加入成员时**写入：`ProjectMemberRepositoryImpl.toEntity`（`:277-278`）→ `save`。
3. M06 **已备好刷新机制，但零调用方**（逐一 grep 调用点，全部为空）：

   | 方法 | 用途 | 调用点 |
   |---|---|---|
   | `refreshDepartmentPathByPrefix`（`:220`） | 部门移动，按前缀刷整棵子树 | **0** |
   | `refreshDepartmentSnapshotByEmployee`（`:201`） | 员工换部门 | **0** |
   | `refreshDepartmentSnapshot`（`:180`） | 按（项目,员工）刷 | **0** |
   | `deactivateByEmployee`（`:163`） | 离职回收项目成员 | **0** |

4. 驱动器（订阅方）不存在：M06 **无任何事件监听器**、**无 `@Scheduled`**。
   M06 自己的事件契约 §4 要求建 `OrganizationEventListener`（`adapter/input/event/`）订阅 M02 的 4 个事件
   （`EmployeeResignedEvent` / `EmployeeDepartmentChangedEvent` / `DepartmentMovedEvent` / `OrganizationDisabledEvent`），
   **该类不存在**；其文档 §6 亦自述「M06 的 OrganizationEventListener Bean 不存在」。
5. 消费点真实生效：`ProjectRepositoryImpl.java:248` 用 `DEPARTMENT_PATH.likeLeft(prefix)`
   生成 `LIKE '前缀%'` 做项目可见性过滤（`DEPARTMENT_PATH` / `DEPARTMENT_AND_SUB` 模式）。

**复现步骤（真实实例，已执行）**：

| # | 操作 | M02 侧 | M06 侧 `department_path` |
|---|---|---|---|
| 1 | 张三（员工 1）主部门设为 B（id=2，当时 B.path=`/3/2/`） | ✅ | 仍为 `NULL`（**已陈旧**：换部门未刷新） |
| 2 | 把张三移出项目 1 再加回（让 add 时快照生效） | ✅ | `2` / `/3/2/`（正确） |
| 3 | 把部门 B 移到 A 下 → B.path 变 `/1/2/`（已核对 `core.department`） | ✅ `/1/2/` | **仍为 `/3/2/`（陈旧）** |

第 1 步与第 3 步分别证明 `EmployeeDepartmentChangedEvent` 与 `DepartmentMovedEvent` **均未接线**。

**影响**：
- 把成员所在部门移出某人的可见子树后，该人**仍能看到**这个成员（**越权可见**）；
  反向移动则**漏见**。两个方向都**静默**。
- 同根因的连带后果：员工换部门后快照不刷新；员工离职后项目成员身份**不回收**（`deactivateByEmployee` 零调用）。
- 与 O-17 同类：**有设计、有机制、没接线**。

**建议方向（不在本任务实施）**：建 `OrganizationEventListener` 订阅 M02 的 4 个事件并调用上述 4 个方法。
注意 `DepartmentMovedEvent` 载荷只有 `oldParentId`/`newParentId`（无 path），订阅方需经
`OrganizationQueryFacade.findDepartment` 反推 old/new 前缀——M06 文档 D92 已记录此取舍。

---

### P2（中）M02 审计覆盖严重不对称：多数写接口无审计

**契约要求**：`04-api-contract.md:33`「**写接口全部审计**」；
`01-module-design.md:219`「企业/部门/团队的增删改、员工入职离职、邀请均发审计事件」。

**实际**：M02 全模块仅 **7 处** `CommandSupport.audit`，且**无全局审计拦截器**（已核实 M05/Core 无请求级审计 Filter/Interceptor）。

| 动作 | 是否审计 | 依据 |
|---|---|---|
| `organization.create` | ✅ | `OrganizationCommandService.java:118` |
| `organization.update/disable/enable` | ✅ | 同上 `:200`（按 command.action()） |
| `organization.team.disable` | ✅ | 同上 `:295` |
| `organization.position.disable` | ✅ | 同上 `:397` |
| `organization.department.create/move/disable` | ✅ | `DepartmentCommandService.java:119/197/245` |
| **`organization.team.create` / `.update`** | ❌ | `createTeam:219` / `updateTeam:253` 方法体内无 audit |
| **`organization.position.create` / `.update`** | ❌ | `createPosition:314` / `updatePosition:352` 无 audit |
| **`organization.department.update`** | ❌ | `updateDepartment:137-160` 无 audit |
| **员工全部写操作**（create/update/onboard/resign/disable/enable） | ❌ | `EmployeeCommandService` audit 调用数 = 0 |
| **归属全部写操作**（部门/团队 增删改主） | ❌ | `EmployeeAffiliationCommandService` = 0 |
| **邀请全部写操作**（send/accept/revoke） | ❌ | `InvitationCommandService` = 0 |

**运行时核对**（`core.audit_log`，租户 4）：执行了建员工 / 入职 / 离职 / 加部门归属 / 建岗位 / 建团队 /
改部门名之后，审计表中**只有** `organization.department.create`(3) 与 `organization.department.move`(2)，
**不存在** `organization.employee.*` / `organization.position.create` / `organization.team.create` /
`organization.department.update`。

**根因（已核实）**：审计是**显式调用式**，上述命令服务根本没有调用 `CommandSupport.audit`。
「disable 有审计、create 无审计」这种不对称更像是**漏实现**，而非有意策略。

**影响**：HR 侧最关键的动作（入职/离职/调岗/邀请）**无审计留痕**，与契约直接冲突。

---

## 五、疑似但未核实（**不要当成结论**）

| # | 事项 | 已核实的部分 | 未核实的部分 |
|---|---|---|---|
| S1 | 按部门查成员**不含子树** | 运行时已证实为精确匹配（按 A 查不到 B 的员工） | 契约/UI 文档均未写明语义，**无法判定是否缺陷**；前端员工列表是否会传 departmentId 也未逐一确认 |
| S2 | 部门树节点**无员工数**字段 | `DepartmentTreeResponse` 字段清单确认无 employeeCount | UI 文档 D40 要求「部门树显示员工数徽标」——前端是否自行拼装（可能 N+1）**未核实** |
| S3 | M06 `ProjectVisibilityResolver` 的 `DEPARTMENT_AND_SUB` 降级路径 | 已读代码：路径拿不到时降级为按 department id | 未构造真实数据验证降级行为 |

---

## 六、走通的路径与结果

图例：✅ 成功且符合预期 · ❌ 成功但**不符预期** · ⛔ 被正确拒绝

### 6.1 企业（3 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `POST /organizations`（建 m02-check） | ✅ id=4 |
| 2 | `GET /organizations` | ✅ 列表含新建企业 |
| 3 | `GET /organizations/4/departments/tree`（新企业） | ✅ 空数组 |

### 6.2 部门树（11 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `POST /organizations/3/departments`（A，根） | ✅ id=1 path=`/1/` |
| 2 | `POST /organizations/3/departments`（B，挂 A） | ✅ id=2 path=`/1/2/` |
| 3 | `POST /organizations/3/departments`（C，根） | ✅ id=3 path=`/3/` |
| 4 | `GET /organizations/3/departments` | ✅ 三部门 path/level/parent 均正确 |
| 5 | `POST /departments/2/move` → C 下 | ✅ path→`/3/2/`，子树路径重建正确 |
| 6 | `POST /departments/2/move` → A 下 | ✅ path→`/1/2/` |
| 7 | `POST /departments/1/move` → 其子部门 2 下（成环） | ⛔ `DEPARTMENT_CYCLE` |
| 8 | `PATCH /departments/1`（改名 + 排序） | ✅ 落库成功（**但无审计，见 P2**） |
| 9 | `POST /departments/1/disable`（有下级） | ⛔ `DEPARTMENT_HAS_CHILDREN` |
| 10 | `POST /departments/2/disable`（有在职员工） | ⛔ `DEPARTMENT_NOT_EMPTY` |
| 11 | `POST /departments/2/move`（缺 `confirmed`） | ⬜ **未跑**；仅代码核实（`CommandSupport.requireConfirmed`），不据此下结论 |

### 6.3 员工与归属（9 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `POST /employees`（李四，E002） | ✅ id=2 status=PENDING |
| 2 | `POST /employees/2/onboard` | ✅ status=ACTIVE，hiredAt=当天 |
| 3 | `POST /employees/2/departments`（挂 B，主部门） | ✅ |
| 4 | `POST /employees/1/departments`（张三挂 B，主部门） | ✅ |
| 5 | `GET /employees/2/departments` | ✅ 归属视图含部门名 |
| 6 | `POST /employees/2/resign` | ✅ status=RESIGNED（**触发 IAM 监听器，日志已确认**） |
| 7 | `POST /employees/2/resign`（重复） | ⛔ `EMPLOYEE_RESIGNED` |
| 8 | `POST /employees/2/onboard`（已离职） | ⛔ `EMPLOYEE_RESIGNED` |
| 9 | `GET /employees?departmentId=…` | ✅ 精确匹配，行为稳定 |

> 落库核对：`core.employee_department` 每员工主部门数 ≤ 1（部分唯一索引生效）。

### 6.4 岗位 / 团队（5 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `POST /positions` | ✅ id=1 |
| 2 | `GET /positions` | ✅ |
| 3 | `POST /teams` | ✅ id=1 |
| 4 | `GET /teams` | ✅ |
| 5 | 审计核对 | ❌ `organization.position.create` / `.team.create` **均未落审计**（P2） |

### 6.5 跨模块接缝（3 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | 员工离职 → M02 发 `EmployeeResignedEvent` → IAM 监听器 | ✅ 日志确认订阅方被调用（唯一接通的订阅链路） |
| 2 | 部门移动 → M02 发 `DepartmentMovedEvent` → M06 | ❌ **无订阅方**，M06 快照不刷新（P1） |
| 3 | 员工换部门 → M02 发 `EmployeeDepartmentChangedEvent` → M06 | ❌ **无订阅方**，M06 快照不刷新（P1） |

---

## 七、环境与收尾

- 服务：`mvn -pl Nexora_App spring-boot:run --server.port=8086`，PID 26044。
- 收尾：按 **PID 精确终止**（先核对命令行确为本次 Nexora 进程），确认 `8086` 已释放。
- **9080 全程未触碰**；未按进程名批量杀 java。
- 本轮写入的联调数据（租户 4 / 企业 3）：部门 A/B/C、员工 E002、岗位 P-BE-SR、团队 T-CORE、企业 m02-check。

---

## 八、2026-10-31 复验（真实 HTTP，`nexora_e2e` 库）

> **为什么复验**：本报告写于 2026-09-25，之后 **P1 / P2 都已结案**（O-37 / O-38），
> 且 `HANDOFF.md` §二 的深度表仍把 M02 标成「部门移动与事件订阅**未走**」——
> 而 `.workbuddy-ai/e2e/` 下已有两支专门的脚本。**脚本存在 ≠ 结果已回写**，本次补上结果。

### 8.1 环境与方式

| 项 | 内容 |
|---|---|
| 构建 | `mvnw -DskipTests install` → **26 项目 SUCCESS，2m35s**（此前 `Nexora_App` 的 jar 时间戳被规范化成 1980，**无法判断新旧**，故重建） |
| 库 | **`nexora_e2e`**（bigdata-major 的 PG 5432）—— **未拉镜像、未起新容器**，复用既有环境 |
| 端口 | 8086；就绪判据 `GET /api/v1/actuator/health` → **401**（认证生效即说明端口通了，`/actuator` 不在白名单） |
| 密钥 | `NEXORA_SECRET_MASTER_KEY` 运行时随机生成，**不落盘、不写日志** |
| 方式 | `python .workbuddy-ai/e2e/organization_deep_smoke.py` 与 `organization_event_smoke.py`（脚本自带 `ProxyHandler({})`，绕开本机 HTTP 代理） |

⚠️ **踩到一个环境坑（与项目代码无关）**：本机 shell 里被注入了 **`SERVER__PORT=57409`**，
Spring 的宽松绑定把它当成 `server.port` ⇒ 首次启动绑 57409 并因端口占用失败。
**必须 `env -u SERVER__PORT` 再启动**，否则永远起不到 8086。
（另一个旁证：`curl` 不加 `--noproxy '*'` 会拿到代理返回的 **502**，看起来像「后端挂了」，其实是没连上。）

⚠️ **Flyway 行为**：`nexora_e2e` 原在 `V2300`，启动时**以 out-of-order 方式应用了 `V803`**
（`task estimated hours precision`）—— 1 个迁移，成功。`outOfOrder` 是 O-2 的既定配置。

### 8.2 `organization_deep_smoke.py`：**18 / 18 通过**

| 段 | 断言 | 结果 |
|---|---|---|
| D0 | 登录 + 建企业 | ✅ 200 / 201 |
| D1 | 三级部门树 A→B→C，子树传递正确 | ✅ A 含 A/B/C、B 含 B/C 不含 A、C 只有自己 |
| D2 | **移动 B 到根 → 子树整体重建** | ✅ A 子树不再含 B/C；**B 仍含 C**（C 不在请求里，靠重建跟着走） |
| D3 | **子树查询是实时的（无陈旧缓存）** | ✅ 再把 B 挂回 A → A **立刻**又含 B/C |
| D4 | 成环 / 自移动被拒 | ✅ 两种都 4xx |
| D5 | 员工归属不因部门移动而变 | ✅ 仍在 B |

**D3 是本轮最有价值的一条**：它把「M03/M02 侧**没有缓存**、每次都实时查」从「读代码的推断」
变成了**实测结论** —— 这正是 **O-7 推荐方案③（不做缓存 ⇒ 不需要订阅部门事件）**的依据。

### 8.3 `organization_event_smoke.py`：**12 / 12 通过 + 1 条已登记缺口**

| 段 | 断言 | 结果 |
|---|---|---|
| E0 | 登录 + 夹具（企业 / 员工入职 / 项目） | ✅ |
| E1 | **停用前**项目可读 **且可写**（基线） | ✅ 两条都 2xx（否则停用后的拒绝无法归因） |
| E2 | 停用企业 → 其下项目应不可用 | ⚠️ **GAP**：读 200 / 写 200，**完全没有影响** → 已登记 **O-60** |
| E3 | 重新启用 → 项目恢复 | ✅ 可读 |
| E4 | 对照：停用**部门**不影响项目可读 | ✅ 影响面限于该部门 |

### 8.4 与 2026-09-25 那份报告的差异（**那份的两条「真问题」都已结案**）

| 原结论 | 现在 |
|---|---|
| **P1**（高）部门移动后 M06 的项目成员部门路径快照永久陈旧 | ✅ **已解决（O-37，2026-10-20）**：`Nexora_Project/infrastructure/OrganizationEventListener.java` 已订阅 `DepartmentMovedEvent`（:94）与 `EmployeeDepartmentChangedEvent`（:166） |
| **P2**（中）M02 审计覆盖严重不对称 | ✅ **已解决（O-38，2026-10-21）** |

⚠️ **所以本报告 §四「真问题」与 §6.5「跨模块接缝」的结论已经过期**，读的时候要看上面这张表。
本次**没有**重跑 P1 的 M06 侧验证（那属于 M06 的联调范围），只核了「订阅方存在且指向正确事件」。

### 8.5 本次新增的结论

1. **M02 主链路在真实库上仍然全通**（18 项 + 12 项），包括 2026-09-25 时未走的
   「部门移动子树重建」「成环拒绝」「员工归属不变」。
2. **「部门移动 / 事件订阅未走」这个缺口可以关闭** —— 不是「补了脚本」，
   而是**脚本跑了、18/18 通过、结果已回写**（本节）。`HANDOFF.md` §二 的那句可以改。
3. **O-60 在真实环境复现**（停用企业 → 项目读写都 200），与登记一致；
   本轮对它的建议见 `DECISION-RECOMMENDATIONS.md`（推荐②写明「停用不冻结存量数据」）。
4. **O-7 的推荐依据从「读代码」升级为「实测」**：无缓存 ⇒ 订阅是空转 ⇒ 应结案而非补缓存。

### 8.6 未做 / 边界

- **未重跑 M02 的岗位 / 团队 / 邀请**（2026-09-25 那份走过 5 条，本次没覆盖）。
- **未验前端**（本次只打 HTTP，没起 Vite、没开浏览器）。
- **未清理本轮写入的联调数据**：`nexora_e2e` 里新增的企业 / 部门 / 员工 / 项目若干
  （该库本身就是联调库，`organization_deep_smoke.py` 每次运行都会新建一套，符合它的设计）。
- 服务在验证后**按端口精确终止**，未按进程名批量杀 java。
