# 「已知问题」核实报告

> **性质**：验证任务，**未改动任何代码**（含测试）。
> **日期**：2026-09-25
> **核实对象**：`docs/HANDOFF.md` 第三节「🔴 低可信」、第五节「已发现但未修」，
> 以及 `docs/OPEN-DECISIONS.md` 的 O-1 / O-2 / O-15 / O-19。
> **方法**：读源码与迁移脚本 + 起真实实例实测（`--server.port=8086`）+ 只读查询数据库。
> **环境**：租户 4 / 企业 3 / `gammaowner2`；实例已停，9080 未触碰。

---

## 结论总览

| # | 原说法 | 核实结论 |
|---|---|---|
| 1 | 端口 62478 来源未查明 | **不属实** —— 来源就是宿主注入的环境变量 `SERVER__PORT` |
| 2 | M05 的 116 项设计决策未逐条过 | **部分属实** —— 数字属实；但抽查的决策**均已实现**，不是「未实现」 |
| 3 | O-15：`CUSTOM` 已 fail-closed | **属实**（行为与代码一致）；但**该修复零测试覆盖**（见「新发现 A」） |
| 4 | O-19：租户 0 查需求返回 500 | **部分属实** —— 代码路径未修，但**实测得到的是 403**（权限门先拦） |
| 5 | O-2：Flyway `out-of-order` 会告警 | **属实** —— 告警原文已捕获，且**每次启动都打印** |
| 6 | 升级路径未验（V800/V801/V802 在已有数据上） | **就这三支迁移：低风险** —— 全是 `CREATE TABLE`，无 `ALTER TABLE` |

---

## 1. 「端口 62478 来源未查明」→ **不属实**

**原说法**（`HANDOFF.md:74`、`INTEGRATION-CHECK-2026-09-22.md:117-126`）：
> 不显式指定端口时，Tomcat 绑定到了 **62478** 并因该端口被占用而启动失败；
> 已排查：`SERVER_PORT` 环境变量未设置；**未查明来源**，疑似环境注入，但无证据。

**核实结论：不属实。来源是可确定的，而且证据就在环境变量里。**

**证据**

1. 环境里存在（`env` 实测）：
   ```
   SERVER__PORT=56935
   SERVER__HOST=127.0.0.1
   ```
   `SERVER__PORT`（**双下划线**）经 Spring Boot 的宽松绑定等价于属性 `server.port`，
   其优先级**高于** `application.yml` 的 `${NEXORA_SERVER_PORT:8086}`。
   当时的值是 62478，现在是 56935 —— **每次会话不同**，这正是「查了四次数字都不一样」的形态。
2. 56935 由谁监听（`netstat -ano` + 进程命令行）：
   ```
   TCP 127.0.0.1:56935  0.0.0.0:0  LISTENING  3296
   PID 3296 → WorkBuddyAI.exe  ... cli\bin\codebuddy --prewarm ...
   ```
   即**宿主进程自己**占着这个端口。
3. **决定性实测**：不带 `--server.port` 启动（与文档当年的操作一致）：
   ```
   INFO  o.s.boot.tomcat.TomcatWebServer - Tomcat initialized with port 56935 (http)
   ...
   Web server failed to start. Port 56935 was already in use.
   ```
   与文档描述的症状**逐字一致**，只是端口号变了。

**影响**：低（显式传端口即可绕过）。但两点值得记：
- 文档「已排查 `SERVER_PORT` 环境变量未设置」是**查错了变量名**（实际是 `SERVER__PORT`，双下划线），
  于是把「没查到」写成了「来源不明」——**这是文档污染本身**。
- 副作用：`application.yml` 里的 `server.port: ${NEXORA_SERVER_PORT:8086}` 在本环境**永远不生效**
  （被 `SERVER__PORT` 覆盖）。文档「默认值正确」的说法在本环境不成立。

---

## 2. 「M05 的 116 项设计决策未逐条过」→ **部分属实**

**原说法**（`HANDOFF.md:72`，列在 🔴 低可信）：
> **M05 的 116 项设计决策** | 未逐条过

**核实结论：数字属实；「未逐条过」属实；但由此暗示的「可能未实现」不成立 —— 抽查的决策均已实现。**

**证据**

*数字从哪来、是否属实*

- 出处：`docs/PROGRESS.md:610` ——「`docs/modules/Nexora_Audit/` 下 9 份，共 3765 行，
  标注 **116 项**待评审决策（D1–D116）」。
- 实测统计 `docs/modules/Nexora_Audit/*.md` 的**决策表行**（`^| D<n> |`）：
  **共 116 行、唯一编号 116 个、`D1`–`D116` 无缺号**。数字属实。

*是「已实现但未核对」还是「未实现」—— 抽查 10 条最有代表性的*

| 决策 | 内容 | 核实方式 | 结论 |
|---|---|---|---|
| D1 | 审计写入独立事务 `REQUIRES_NEW` | `AuditCommandService.java:68` 有 `@Transactional(propagation = Propagation.REQUIRES_NEW)` | ✅ 已实现 |
| D2 / D34 | 审计表 Schema = `core` | `V500__audit_log_partitioned.sql:16` `CREATE TABLE core.audit_log` | ✅ 已实现 |
| D11 / D53 | 查询强制时间窗口（上限 90 天） | `AuditQueryService` 调 `AuditQueryWindowPolicy.validateWindow(...)`；`AuditProperties.java:56 queryMaxDays = 90` | ✅ 已实现 |
| D54 | 统计窗口更严（≤ 31 天） | `AuditQueryService.java:206` 用 `statisticsMaxDays()`；`AuditProperties.java:59 = 31` | ✅ 已实现 |
| D55 | 平台级审计走**独立接口** | `AuditLogController.java:209-211` `@RequiresPermission("audit:platform:view") @GetMapping("/platform/logs")` | ✅ 已实现 |
| D57 | 导出流式 CSV 直出 | `AuditExportController.java:59` `produces = "text/csv;charset=UTF-8"`；`AuditExportService` 用 `OutputStreamWriter` 流式写 | ✅ 已实现 |
| D39 / D40 | 敏感值约束下到库层、正则锚定键值形态 | `V500:70-72` `CONSTRAINT ck_audit_log_detail_no_secret`（锚定 `[:=]`） | ✅ 已实现 |
| D42 | 不可变表**不带** `updated_*` | `V500:6` 注释 + 建表确无 `updated_*` 列 | ✅ 已实现 |
| D43 | `tenant_id` **不建**外键 | `V500` 全文无 `REFERENCES` | ✅ 已实现 |
| D14 / D48 | 第一阶段**不引入** Elasticsearch | `Nexora_Audit/pom.xml`、`Nexora_App/pom.xml` 无 ES 依赖 | ✅ 已实现（「不引入」即决策） |

- 全 116 条中标注「第二阶段 / 后续 / 暂不 / 不引入 / 未实现」的只有 **6 条**
  （D14 / D17 / D31 / D48 / D81 / D102），且**每一条的「不做」本身就是所选方案**，
  不是「该做没做」。
- 唯一一条「功能确实没建」的是 D4（「API 调用」审计默认关闭、由 Feature Flag 控制）：
  代码里没有任何 API 调用审计，也没有对应 Feature Flag —— 这与「第一阶段只审计写操作」
  的决策一致，属**按范围未实现**，不是漏做。

**影响**：低。**风险不在于「未实现」，而在于措辞** ——
把它列进 🔴「低可信（我没验过，**或有已知疑点**）」会让人以为存在未落地的设计。
建议改为「**已实现，未逐条复核**」。

---

## 3. 「O-15：`CUSTOM` 数据范围已 fail-closed」→ **属实**

**原说法**（`OPEN-DECISIONS.md:109-122`）：
> 已改为折叠为「仅本人」（fail-closed）……但语义本身仍待定：要么实现解析，要么在分配时就拒绝。

**核实结论：属实（两半都属实）。**

**证据**

1. 折叠行为（读代码）——`Nexora_IAM/.../domain/service/DataScopeResolver.java:71`：
   ```java
   case CUSTOM -> DataScope.self(userId);
   ```
   上方注释（:66-70）明确写了为什么不能折叠为 `ALL`（越权且静默）。
2. 「仍可被分配、未在分配时拒绝」——`RoleAssignmentCommandService.java:254-264`
   `parseDataScopeType` 只做 `DataScopeType.valueOf(...)`，**接受 `CUSTOM`**，不抛
   `IAM_DATA_SCOPE_INVALID`。即：**能分配、但效果收窄为「仅本人」**，与文档描述一致。
3. 消费侧防御——M06 `ProjectVisibilityResolver.java:37/65/102` 对 `CUSTOM` 抛
   `PROJECT_DATA_SCOPE_UNSUPPORTED`，并注释「按 M03 的实现，`CUSTOM` 已被折叠为 `SELF`，
   本分支当前不可达」；有测试 `ProjectVisibilityResolverTest`（:269-275）。
4. 未跑运行时用例：`DataScopeResolver` 的折叠**没有任何测试**（详见「新发现 A」）。

**影响**：行为正确（失败方向指向最小可见范围）。**但见新发现 A：这条安全行为没有守门。**

---

## 4. 「O-19：租户 0 查需求返回 500」→ **部分属实**

**原说法**（`OPEN-DECISIONS.md:286-317`）：
> `GET /api/v1/requirements?page=1&pageSize=5`（`X-Tenant-Id: 0`）
> → 500 `{"code":"PROJECT_API_DEPENDENCY_MISSING","message":"tenantId 必须为正数：0"}`

**核实结论：代码路径属实且未修；但文档未写明复现前提，实测用普通账号得到的是 403 而不是 500。**

**证据**

*代码层（未修）*

- `Nexora_Project/.../infrastructure/ProjectVisibilityFacadeImpl.java:62`：
  `requirePositive(tenantId, "tenantId")` —— 对 `tenantId <= 0` 抛
  `API_DEPENDENCY_MISSING`（:139-153）。**这段代码一字未动。**
- `ProjectApiErrorCode.java:29-31`：`API_DEPENDENCY_MISSING → HttpStatus.INTERNAL_SERVER_ERROR`（500）。
- O-26 只改了 M05 审计的 SQL（`AuditLogRepositoryImpl.count`），**与 M06 门面无关**，
  因此「修完 O-26 之后」这条缺陷**依旧存在**。

*实测（起真实实例，`--server.port=8086`）*

| 请求 | 结果 |
|---|---|
| `GET /api/v1/requirements?page=1&pageSize=5` + `X-Tenant-Id: 4` | **200** |
| `GET /api/v1/requirements?page=1&pageSize=5` + `X-Tenant-Id: 0` | **403** `{"code":"FORBIDDEN","message":"缺少权限 requirement:view"}` |

- 原因：`RequirementController.java:97` 的 `@RequiresPermission("requirement:view")`
  在进入控制器之前先拦。租户 4 的 owner 在租户 0 内没有任何角色 → 403。
- 即：**这条 500 只对「租户 0 内持有 `requirement:view` 的主体」可达**（`PLATFORM_ADMIN`）。
  库里确有该主体（`core.iam_user`：`tenant_id=0, id=1, username=admin`，ACTIVE），
  但**其密码未记录在仓库/环境里**（引导随机密码只打印一次），**本轮无法用它复现 500**。
- 因此：**「500」这条我未能亲手复现**，只能由「代码路径未变 + 错误码映射为 500」推定它仍在。

**影响**：中（平台管理员打开需求列表会 500）。**文档缺口**：未写明复现需要平台管理员 ——
按字面照做（随便拿个 token 加 `X-Tenant-Id: 0`）会得到 403，从而误判为「已修」。

---

## 5. 「O-2：Flyway `out-of-order` 会告警」→ **属实**

**原说法**（`HANDOFF.md:137`）：
> **O-2** | Flyway `out-of-order` 告警 | 需你定保留与否

**核实结论：属实。告警原文如下（实测启动日志）。**

**证据**

- 配置：`Nexora_App/src/main/resources/application.yml:40` → `out-of-order: true`。
- 启动日志原文：
  ```
  INFO  o.f.core.internal.command.DbValidate - Successfully validated 23 migrations
  INFO  o.f.core.internal.command.DbMigrate  - Current version of schema "public": 802
  WARN  o.f.core.internal.command.DbMigrate  - outOfOrder mode is active.
                                               Migration of schema "public" may not be reproducible.
  INFO  o.f.core.internal.command.DbMigrate  - Schema "public" is up to date. No migration necessary.
  ```
- **注意**：该 WARN 与「是否真有乱序迁移待应用」无关 —— 本次**没有任何待应用迁移**
  （`No migration necessary`），告警照样打印。即它是**每次启动都出现的固定噪音**，
  不是「检测到乱序」的提示。

**影响**：低（噪音）。但它会训练运维忽略 WARN —— 与 O-26 那类「真告警被淹没」是同一个方向。

---

## 6. 「升级路径未验」（V800/V801/V802 在已有 M01–M07 数据的库上）→ **低风险**

**原说法**（`HANDOFF.md:76`）：
> **升级路径**（已有数据时跑新迁移） | 没验过

**核实结论（按要求只读脚本判断，未真跑）：就 V800/V801/V802 而言，最危险的两类形态都不存在。**

**证据**

*逐份读三个迁移脚本*

- `V800__task_core_tables.sql`：`CREATE TABLE project.task` / `project.task_seq` + `CREATE INDEX`。
- `V801__task_collaboration.sql`：`CREATE TABLE project.task_comment` / `task_attachment` / `task_change_log` + 索引。
- `V802__task_link_and_worklog.sql`：`CREATE TABLE project.task_requirement_link` / `task_label` / `task_work_log` + 索引。

**三份脚本里没有一条 `ALTER TABLE`** —— 全部是新建表。因此：

| 风险形态 | 是否存在 |
|---|---|
| 给**已有表**加 `NOT NULL` 列（存量行无法满足） | **不存在** |
| 给**已有表**加约束（ADD CHECK 会校验存量行、可能失败） | **不存在** |
| 依赖已存在对象 | 只依赖 `project` schema（`V1__init_schemas.sql:11` 早已创建） |
| 跨模块外键 | 刻意不建（`requirement_id` / `label_id` 存裸 bigint，见 V802:9/49） |
| 同批内依赖顺序 | V800 建 `project.task` → V801/V802 的外键指向它，Flyway 按号序应用，成立 |

*佐证（只读查询，非重跑）*

- 当前库**已有 M01–M07 业务数据**：`project.project` 2 行、`project.requirement` 5 行、
  `project.task` 8 行；且 `flyway_schema_history` 里 V800/V801/V802 均 `success = t`，
  实例启动 `Successfully validated 23 migrations`。

*顺带扫了「全部 23 支迁移」里的 `ALTER TABLE`（这才是升级路径真正的风险面）*

只有 4 支动了已有表，逐支判断：

| 迁移 | 动作 | 风险判断 |
|---|---|---|
| `V502` | `audit_log` DROP + ADD `ck_audit_log_detail_no_secret` | **安全**：新约束**放宽**（放行掩码值），旧约束更严 → 存量行必过 |
| `V404` | `sys_config` DROP + ADD `ck_sys_config_key_format` | **安全**：新约束**放宽**（加连字符） |
| `V703` | `requirement_attachment` DROP + ADD 键格式约束 + **新增**长度 CHECK | **安全，但形态值得记**：ADD CHECK 会校验存量行；实测该表 **0 行**（旧 `{0,510}` 正则让所有写入必失败）→ 校验 0 行 |
| `V301` | `iam_role_menu` 加列 → 回填 → `SET NOT NULL` → 换唯一键 → `DROP TABLE iam_menu` | **本批唯一的高风险形态**（回填不全会 `SET NOT NULL` 失败）。脚本注释写明是**故意的**「快速失败」，不是缺陷 |

**影响**：就本项要核实的 M08 三支迁移 —— **无风险**。
「升级路径未验」整体上仍属未系统验证，但**最危险的形态（NOT NULL 加列 / 约束冲突）不在 V800–V802 里**。
真正需要盯的是 `V301` 那种「回填 + SET NOT NULL」的写法 —— 后续模块若沿用，必须保证回填覆盖全部行。

---

## 新发现（比原条目更值得处理）

### 新发现 A ★ —— O-15 的 fail-closed 修复**零测试覆盖**（安全边界无守门）

> ✅ **已解决（2026-10-24 复核）** —— 本文登记时（2026-09-25）属实，其后已补：
> `Nexora_IAM/src/test/.../DataScopeResolverTest.java`（8 条，含「CUSTOM 折叠为 SELF（不是 ALL）——
> O-39 的守门用例」+「六种类型映射**逐个钉住**」）。**红验证**：改 `ALL` → **2 条报红** ⇒ 守门有效。
>
> ⚠️⚠️ **但同轮发现另一条「假守卫」**：`Nexora_App` 的
> `DataScopeCustomContractTest#IAM侧折叠CUSTOM为SELF` —— 用例名看起来正是守这件事的，
> **实测改成 `ALL` 后它 3 条仍全绿**（**`install` 越权版 IAM 之后也全绿**）。
> 根因：它写 `DataScope.self(USER_ID)` 再断言 `type == SELF`，**自己构造 SELF 再断言是 SELF**
> —— 同义反复，**从不调用 `DataScopeResolver`**。
> **已补跨界源码守卫**（读 IAM 源码断言 `case CUSTOM` 后必须是 `DataScope.self(` 且无 `all()`），
> 改 `ALL` 即报红、且**不需要 `install`**（读源码不依赖 jar）。
> 详见 `PROGRESS.md` §三十四。

**事实**

- 全仓**没有任何测试**引用 `DataScopeResolver` 或 `DataScopeType.CUSTOM`
  （`find` + `grep` 全测试树均无命中；`DataScopeResolverTest` 不存在）。
- 而 `DataScopeResolver` **在生产链路里**：`IamQueryFacadeImpl.java:41/47` 注入并调用，
  是 M06/M07/M08 数据范围快照的唯一来源。
- 也就是说：**把 `DataScopeResolver.java:71` 的 `case CUSTOM -> DataScope.self(userId)`
  改回 `DataScope.all()`，现有 780 个后端测试全绿** —— 而这正是 O-15 描述的
  「越权且静默、配置者从界面上看不出自己给的权限比预期大」。

**为什么这是本报告最有价值的产出**：与上一轮的 P1 同形 ——
**安全边界上的行为改了，却没有一条测试钉住它**。O-15 修对了，但**没有任何东西阻止它被改回去**。
（M06 侧对 `CUSTOM` 的抛错分支**有**测试；**M03 侧真正生效的那条折叠反而没有**。）

**建议**（未改，供定夺）：为 `DataScopeResolver` 补一条断言 `CUSTOM → SELF`（且**不是** `ALL`）
的单测；这正是「同一事实只有一个可信实现」应有的守门。

### 新发现 B —— `server.port` 默认值在本环境恒被覆盖

见第 1 条：`SERVER__PORT`（宿主注入）优先级高于 `application.yml`，
项目文档「默认值正确」的结论在本环境不成立。属环境/文档问题，非项目缺陷。

### 新发现 C（次要）—— 任务树深度的「两份注释互相矛盾」

- `TaskHierarchyPolicy.java:83-84` 注释称：「生产装配走 `TaskHierarchyPolicy(int)` + M04 的两级配置」。
- 但生产 bean（`ModuleConfiguration.java:108-111`）实际是 `new TaskHierarchyPolicy()`（无参，`maxDepth = 2`），
  配置项 `nexora.task.tree.max-depth` **未被读取**（`Nexora_App` 与 `Nexora_Task` 的 yml 里都没有该项）。
- `ModuleConfiguration:92-104` 已**承认**这一点并给了待办；是 `TaskHierarchyPolicy` 的类注释过期。
- 当前 `2` 是唯一合法值（库层 `ck_task_depth_range` 钉死），**无实际后果**；但属本项目反复出现的
  「同一事实两份来源」形态，建议顺手对齐注释。

---

## 我没做到的 / 未核实的

1. **O-19 的 500 未能亲手复现**：库里的租户 0 平台管理员 `admin` 密码不在仓库与环境中
   （引导随机密码只打印一次），无法取得其 token。结论「代码路径未修」由读码 + 错误码映射推定，
   **非实测**。若能提供该账号密码，可补一次实测。
2. **O-15 未跑运行时用例**：只读代码核实了折叠行为，未构造真实角色分配去端到端跑一次
   （`DataScopeResolver` 无测试可用，构造真实分配会写库，故未做）。
3. **升级路径未真跑**（按要求）：仅读脚本判断，并以「当前库已含 M01–M07 数据且 V800–802 已应用」
   作为佐证；**未在一个「仅到 M07」的库上真跑 V800–802**。
4. **M05 的 116 条未逐条过**：抽查 10 条 + 统计「不做」类 6 条，**其余 ~100 条未逐条核对**。
   所以第 2 条的结论应读作「**抽查的**均已实现」，而非「116 条全部已实现」。

---

## 环境与清理

- 实例以 `--server.port=8086` 启动、实测后**按精确 PID（2312）停止**，8086 已释放。
- **未按进程名批量杀 java**；**未触碰 9080**（实测期间该端口无监听）。
- 数据库**只读查询**（`docker exec bigdata-major psql`），未写入。
- **未改动任何代码 / 测试 / 配置**。

---

## ⚠️⚠️ 新发现（2026-10-11）：**`mvn clean` 之后构建不可复现** —— 注释处理器不跑

> **性质**：构建缺陷（**P0 级：`mvn clean` 之后整个后端构建失败**）。
> **发现方式**：做 M12 的跨模块改动时对 `Nexora_Server` 跑了 `mvn clean`，此后**再也构建不起来**。
> **状态**：✅ **已修复（2026-10-11）—— 一行 pom**：`<proc>full</proc>`。
> ⚠️ 根因是**官方文档里的一句**：「`full` is the default. **Starting with JDK 21, this option must be set explicitly.**」

### 症状

`mvn clean compile` 报（**任何有实体的模块**）：

```
找不到符号: 类 ServerEntityTableDef
  位置: 程序包 com.nexora.server.adapter.output.persistence.entity.table
```

### 根因（逐条实测）

| # | 事实 | 证据 |
|---|---|---|
| 1 | 实体表定义（`*EntityTableDef`）由 **`mybatis-flex-processor`** 生成到 `target/generated-sources/annotations` | 别的模块该目录里有 `*TableDef.java`（全仓 **82 个**） |
| 2 | ⚠️⚠️ **Maven <u>从不</u>调用该处理器** | `-X` 的命令行里**没有** `-processorpath`；处理器自己的输出（`mybatis flex processor run start...`）在日志里**0 命中** |
| 3 | ✅ **处理器本身是好的** | **脱离 Maven**（`javac -proc:only` + 正确 processorpath）**立刻生成 8 个 TableDef** |
| 4 | ⚠️ 处理器**抛过异常**（缺 `org.apache.ibatis.type.JdbcType`） | 最小样本实测：缺 `mybatis` 时输出「**注释处理器抛出未捕获异常**」并**静默不生成**；加上 `mybatis` 后立刻生成 |
| 5 | ⚠️⚠️ **编译器插件每次编译都<u>清空</u> `generated-sources/annotations`** | 手工生成的 8 个文件，跑一次 `mvn install` 后**剩 0 个** |
| 6 | `build-helper` 注册该目录**是有效的** | 加了它之后日志出现「Source directory ... added.」—— ⚠️ **但因为第 5 条，目录里已经没有文件** |

### 试过且**没生效**的两种修法

| # | 修法 | 结果 |
|---|---|---|
| 1 | `annotationProcessorPaths`（显式声明处理器 + `mybatis`，显式版本） | ❌ 仍不生成 |
| 2 | `build-helper`（注册目录为源码根） | ✅ 注册成功，⚠️ 但目录被清空 → 仍失败 |
| 3 | 两者**同时**用 | ❌ 仍不生成 |
| 4 | `<proc>none</proc>`（指望它别清目录） | ❌ **照清** |

### ⚠️ 影响面

- **`mvn clean` 对任何有实体的模块都是破坏性的**（本次已破坏 `Nexora_Server`）；
- 由此推出：**从干净仓库克隆后，整个后端构建会失败**（生成物从未被提交，`git ls-files | grep generated-sources` = **0**）；
- ⚠️ 这也解释了「为什么此前一直没发现」：日常 `mvn install`（不带 `clean`）会**沿用** `target/` 里的旧生成物。

### ✅ 已验证有效的修复（2026-10-11，`backend/pom.xml`）

| # | 改动 | 为什么有效（实测） |
|---|---|---|
| 1 | `<useIncrementalCompilation>false</useIncrementalCompilation>` | **Maven 4 的增量编译助手**（`incrementalBuildHelper#beforeRebuildExecution`）会在**全量重建**时**清空** `generated-sources/annotations` —— 关掉它之后，手工生成的 8 个文件**构建后仍在** ✅ |
| 2 | `build-helper-maven-plugin` 的 `add-source`（注册 `target/generated-sources/annotations`） | Maven **只在「注解处理真的跑过」时才把该目录加进源码根**；不注册的话，**即使生成物就在磁盘上也不被编译** ✅ |

⚠️ 两者合起来 + **预生成的 TableDef 存在** → `mvn install` **BUILD SUCCESS**（全量 25 模块已实测）。

### ⭐⭐ 根因（**官方文档逐字**）

`maven-compiler-plugin` 的 `<proc>` 参数文档写着：

> `full` is the default. **Starting with JDK 21, this option must be set explicitly.**

⚠️ **本项目正是 JDK 21，而 `pom.xml` 从未设过 `<proc>`** ——
于是 **注解处理<u>根本不跑</u>**（`-X` 的命令行里没有 `-proc`，
处理器自己的输出 0 命中），而**生成物只可能来自历史遗留**。

### ✅ 修复：`backend/pom.xml` 加一行

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <release>${java.version}</release>
    <parameters>true</parameters>
    <proc>full</proc>   <!-- ⚠️ JDK 21 起必须显式设置 -->
  </configuration>
</plugin>
```

⚠️ **实测：只需要这一行。** 另外两种「看起来需要」的配置**都不必要**：

| 配置 | 结论 |
|---|---|
| `annotationProcessorPaths` | ❌ **不需要** —— 官方：「If omitted, **the default classpath is used to detect annotation processors**」 |
| `build-helper` 的 `add-source` | ❌ **不需要** —— 注解处理真的跑过时，插件**自己**会把 `generated-sources/annotations` 加进源码根 |

### ✅ 验证（**全量、从零**）

| 命令 | 结果 |
|---|---|
| `mvn clean install -DskipTests`（25 模块） | **BUILD SUCCESS**（3:21）—— 且**全仓 90 个 `*TableDef.java` 全部重新生成** |
| `mvn clean install`（**含全部测试**） | **BUILD SUCCESS**（5:40），**0 失败** |

⚠️ **`mvn clean` 现在安全了** —— 生成物会自己回来。

### ⚠️ 顺带发现（同一根因的第二个后果）

`<proc>` 不设时，**所有**注解处理器都不跑 —— 不只是 MyBatis-Flex：
`spring-modulith-apt`、`spring-boot-configuration-processor`、
`spring-boot-autoconfigure-processor` **也一直没跑**。
→ 修复后它们开始工作，**全量测试仍 0 失败**（已实测）。

### 建议的下一步（**已无阻塞**）

| 选项 | 内容 | 代价 |
|---|---|---|
| **A. 查清「为什么 Maven 不调用处理器」** | 怀疑与 **Maven 4.0.0-rc-5** 有关（本项目用的是 rc 版）—— 建议用 **Maven 3.9.x** 复现一次 | 需要装/切 Maven 版本 |
| **B. 把生成物**提交进 git + `build-helper` 注册（+ 一份生成脚本） | 与「不提交生成物」的惯例相悖，但**立刻可复现** | 每次改实体要重跑脚本 |
| **C. 换掉 MyBatis-Flex 的 APT 用法**（如手写 `TableDef` 或改用字符串列名） | 不依赖 APT | 改动面大 |

⚠️ **本次<u>没有</u>擅自选一个** —— A 是「查清」，B/C 是「绕过」，而它们影响**全仓构建**。
⚠️ **当前状态（2026-10-11 更新）**：**构建已恢复**（`Nexora_Server` 与全量 25 模块均 BUILD SUCCESS）——
但**靠的是「预生成 + 不跑 clean」**，⚠️ **根因（处理器不被调用）仍在**。
