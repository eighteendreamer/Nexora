# Nexora_Audit 权限矩阵

> 依据：实施文档 §15（M05 业务）、§13（M03 IAM 权限命名）、§57（Secrets）
> 状态：设计稿

---

## 1. 与 M03 的分工

| 职责 | 归属 |
|---|---|
| 声明本模块的权限点 | M05（在控制器上写 `@RequiresPermission`） |
| 注册权限点（落库） | M03（启动时扫描 `@RequiresPermission`，**本模块无需额外动作**） |
| 判定权限 | M03（`PermissionCheckerImpl` 唯一实现） |
| 内置角色的默认权限点 | M03 的 `IamPermissionCatalog`（**必须同步扩表，见 §4**） |
| 权限拒绝的审计 | M05（订阅 M03 的 `PermissionDeniedEvent`，见 `06-event-contract.md` §3.1） |

---

## 2. 权限点定义

| 权限点 | 说明 | 风险 |
|---|---|---|
| `audit:log:view` | 查看本租户的审计日志、登录日志、高危操作、统计 | 中（含操作人、IP、行为轨迹） |
| `audit:log:export` | 导出审计记录（CSV） | **高**（可离线分析的人员行为档案） |
| `audit:platform:view` | 查看平台级审计与跨租户审计 | **高**（可看全部租户） |
| `audit:archive:manage` | 管理归档批次（创建 / 校验 / detach / purge） | **极高**（唯一能删除审计的动作） |

### 2.1 高危说明

**`audit:log:view` 为什么是「中」而不是「低」**：

审计记录里有 `operator_id`（人员姓名）、`client_ip`（登录地点）、
`user_agent`（设备与浏览器）、`resource_id`（操作对象）、`detail`（做了什么）。
合起来是一份**内部人员行为档案**——这正是审计的价值，也是它的风险。

与 M04 的 `system:config:view`（低风险，看配置键值）相比，
「能看谁在什么时候从哪个 IP 做了什么事」对内部威胁（insider threat）而言是**侦察情报**。
因此它的授予范围应比普通只读权限更窄（见 §3）。

**`audit:log:export` 为什么比 `view` 高一个量级**：

| 维度 | `view` | `export` |
|---|---|---|
| 数据量 | 分页，一次 20 条 | 一次 10 万条 |
| 时间范围 | 需反复查询，受在线权限约束 | 一次拿到完整时间跨度 |
| 留存 | 不留存（在线看） | 文件可无限复制、可离线分析 |
| 可追溯 | 每次查询可审计 | **导出后如何流转无法追溯** |

因此 `export` 只给**租户所有者**与平台管理员，**不给租户管理员**。

**`audit:archive:manage` 为什么是「极高」**：

归档是本模块**唯一能删除审计的动作**（`DETACH PARTITION` + `DROP TABLE`）。
授予它等于授予「销毁证据」的能力。因此：

- 仅平台方持有（租户不可能有归档自己审计的需求与能力）
- 每次操作需二次确认
- 每一步产生审计记录（`03-database-design.md` §4）
- 状态机强制「先校验再删」（不允许跳步）

---

## 3. 权限矩阵

| 权限点 | PLATFORM_ADMIN | TENANT_OWNER | TENANT_ADMIN | TENANT_MEMBER | ORG_* |
|---|:---:|:---:|:---:|:---:|:---:|
| `audit:log:view` | ✅ | ✅ | ✅ | ❌ | ❌ |
| `audit:log:export` | ✅ | ✅ | ❌ | ❌ | ❌ |
| `audit:platform:view` | ✅ | ❌ | ❌ | ❌ | ❌ |
| `audit:archive:manage` | ✅ | ❌ | ❌ | ❌ | ❌ |

### 3.1 设计取舍

| 取舍 | 理由 |
|---|---|
| **`audit:log:view` 给租户 Owner 与 Admin** | 租户需要自查「谁改了我的配置」「谁停用了这个账号」。不给的话，租户遇到内部问题只能找平台方，而平台方看到的和租户看到的是同一份数据——徒增沟通成本 |
| **`audit:log:export` 只给 Owner** | 见 §2.1。Admin 是「日常管理者」，Owner 是「对租户负最终责任的人」。数据外带能力与责任层级对齐 |
| **`audit:platform:view` 只给平台方** | 平台级审计含「租户解析失败的登录失败」（可能是跨租户的扫描/爆破），以及平台管理员的运维动作。给租户会泄露其它租户的存在与平台运维细节 |
| **`audit:archive:manage` 只给平台方** | 归档是平台级运维动作，且是唯一能删审计的入口 |
| **`TENANT_MEMBER` 全不给** | 普通成员看同事的操作轨迹（含 IP、设备）没有业务理由 |
| **`ORG_*` 全不给** | 企业级角色管的是「本企业的人员与数据」，而**审计的隔离粒度是租户**（`01-module-design.md` §5.1）。企业管理员若能看到全租户的审计，就跨越了企业边界；若只能看本企业的，则需要按 `organization_id` 过滤——而审计表**没有 `organization_id` 列**（见 §5） |

> **`ORG_*` 全不给是本矩阵里最需要解释的一条**：它看起来像是「漏了」。
> 实际原因是**审计的隔离维度与企业的组织维度不重合**：
> `audit_log` 只有 `tenant_id`，没有 `organization_id`，因此无法表达「只看本企业的审计」。
> 要支持它，需要给审计表加 `organization_id` 列并保证每个调用点都传——
> 而现有 `AuditEvent` 根本没有这个字段（`01-module-design.md` §3.2）。
> **本稿选择：第一阶段不支持企业级审计视角**，在决策点 D64 明确标注。

---

## 4. 需要同步修改 M03 的一处（**必做**）

M03 的 `IamPermissionCatalog` 里，内置角色的默认权限点是按**跨模块前缀**授予的：

```java
// 当前代码（backend/modules/Nexora_IAM/.../IamPermissionCatalog.java）
private static final List<String> TENANT_LEVEL_CROSS =
        List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                "system:custom-field:", "system:menu:view");
private static final List<String> ORG_LEVEL_CROSS = List.of("organization:");

// PLATFORM_ADMIN
List.of("tenant:", "organization:", "iam:", "system:")
```

**当前不含 `audit:`**，因此 M05 交付后：

| 角色 | 后果 |
|---|---|
| `PLATFORM_ADMIN` | 拿不到任何 `audit:*` → **平台管理员进不去审计页**，也看不到平台级审计 |
| `TENANT_OWNER` / `TENANT_ADMIN` | 拿不到 `audit:log:view` → **租户查不了自己的审计** |

修复方式（属 M03 改动，M05 编码时一并做）：

| 位置 | 需补充 |
|---|---|
| `PLATFORM_ADMIN` 的 `crossModulePrefixes` | `"audit:"` |
| `TENANT_LEVEL_CROSS` | `"audit:log:view"`（**只给 view，不给 export**） |
| `TENANT_OWNER` 的 `crossModulePrefixes` | 单独追加 `"audit:log:export"`（Owner 与 Admin 的差异在这里体现） |

**注意 `TENANT_LEVEL_CROSS` 被 Owner 与 Admin 共用**，因此
「Owner 有 export、Admin 没有」这件事**不能只改这个常量**——
需要给 `BuiltInRoleDefinition` 增加一个「角色专属追加项」，或把 Owner 的
`crossModulePrefixes` 从共享常量改为独立列表。

| 方案 | 说明 |
|---|---|
| **A（本稿）**：把 `TENANT_OWNER` 的 `crossModulePrefixes` 从 `TENANT_LEVEL_CROSS` 改为独立列表 = `TENANT_LEVEL_CROSS + ["audit:log:export"]` | 改动小、语义直白 |
| B：给 `BuiltInRoleDefinition` 增加 `extraPermissions` 字段 | 更通用，但会改变已有 record 的形状与所有构造点 |

> **这是一类容易被漏掉的问题**：权限点由各模块声明、由 M03 统一注册，
> 但「哪些角色默认拿到它」是 M03 的事。新模块交付时如果只加了自己的
> `@RequiresPermission` 而没同步 M03 的角色默认值，就会出现
> 「权限点注册了、但没人有」——表现为「管理员也点不进去」，**且不报错**。
>
> M04 交付时已经踩过同类问题（`Nexora_System/05-permission-matrix.md` §4）。
> M03 的 `IamPermissionCatalogTest` 已有「每个已注册的权限点至少被一个内置角色持有」的测试，
> **M05 交付后这条测试应当立刻失败**——这正是它的价值：让遗漏在 CI 暴露。

### 4.1 一处需确认的粒度问题

`PLATFORM_ADMIN` 补 `"audit:"` 前缀后，会同时拿到 `audit:log:export` 与 `audit:archive:manage`。
这是**符合预期**的（平台管理员拥有全部权限），但需评审确认：

| 项 | 本稿 | 备选 |
|---|---|---|
| 平台管理员是否自动获得 `audit:archive:manage`（能删审计） | 是（前缀授予） | 否，改为逐个授予 `audit:log:view` + `audit:log:export` + `audit:platform:view`，归档权限需显式分配 |

**本稿选择前缀授予**（与 `tenant:` / `organization:` / `iam:` / `system:` 一致），
理由：平台管理员在其它模块已经拥有「删除租户」「停用模块」等更高危的能力，
单独把归档排除在外不构成实质保护，反而让「平台管理员少一个权限」显得像 bug。

---

## 5. 数据范围的适用性

本模块**不接入** M03 的数据范围（ALL / ORGANIZATION / DEPARTMENT / SELF）。

| 维度 | 是否适用 | 理由 |
|---|---|---|
| `ALL` | 不适用 | 租户管理员本来就只能看自己租户（由 `tenant_id` 隔离），没有「更大范围」可选 |
| `ORGANIZATION` | **不适用** | `audit_log` **没有 `organization_id` 列**，无法表达「只看本企业」 |
| `DEPARTMENT` | 不适用 | 审计记录里的 `operator_id` 是用户标识，与部门的关系是**当前**关系；而审计是**历史**记录——用今天的部门结构去过滤去年的记录，会得出错误的归属 |
| `SELF` | 不适用 | 「只看自己的审计」是一个可能的需求，但它更适合做成一个**查询参数**（`operatorId = 自己`）而不是数据范围——因为数据范围是「强制收窄」，而「看自己的操作记录」是用户主动选择的视图 |

### 5.1 `DEPARTMENT` 不适用这条值得展开

审计记录一旦落库就**冻结**。而「这个人属于哪个部门」是**会变的**：

```text
2026-03 张三在研发部，执行了 server.restart
2026-06 张三调到运维部

用「研发部的数据范围」查 2026-03 的审计：
  若按当前部门算 → 张三的记录归运维部，研发部查不到（错）
  若按当时部门算 → 需要审计表存「当时的部门」，而 AuditEvent 没有这个字段
```

**两种算法都会得出「看起来对、实际错」的结果**，且**不报错**。
因此本模块明确不提供部门维度的审计过滤。

> 若将来确实需要，正确做法是在**落库时冻结**组织归属（给 `audit_log` 加
> `organization_id` / `department_id` 快照列），而不是在查询时用当前结构反推。

---

## 6. 平台级权限的边界（**本模块特有的权限问题**）

### 6.1 三个层次

| 层次 | 权限 | 能看到 |
|---|---|---|
| 租户自查 | `audit:log:view` | 本租户（`tenant_id = 自己`） |
| 平台跨租户 | `audit:platform:view` | 全部租户 + 平台级 |
| 归档管理 | `audit:archive:manage` | 归档批次元数据（不含记录内容） |

### 6.2 为什么 `audit:platform:view` 不复用 `audit:log:view` + 参数

见 `04-api-contract.md` §5：**两个接口把「有权」与「无权」分开**，
比在一个接口里靠条件分支区分要安全得多。

### 6.3 平台级查询自身必须留痕

```
PLATFORM_ADMIN 调用 GET /api/v1/audit/platform/logs?tenantId=8
  → 返回租户 8 的审计记录
  → **同时写入一条审计记录**：
     tenantId = 0, actorType = USER, operatorId = <平台管理员>,
     action = "audit.platform.query", resourceType = "audit",
     resourceId = "tenant:8", result = SUCCEEDED, highRisk = true
```

**为什么这条留痕是必需的**：平台方看谁的审计，这件事本身是最敏感的操作之一——
它意味着「平台方在关注某个租户的内部行为」。没有这条记录，
平台方可以随意浏览所有租户的人员行为而**不留任何痕迹**。

**`highRisk = true` 是刻意的**：它会触发 `HighRiskOperationRecordedEvent`
（`06-event-contract.md` §2.1），进而可能触发告警。平台方查审计会被记录并可能被告警，
这是**设计意图**而不是副作用。

### 6.4 归档权限与查询权限的关系

| 场景 | 需要的权限 |
|---|---|
| 查看归档批次列表（哪个分区归档了、多少行） | `audit:archive:manage` |
| 查看归档批次对应的**审计记录内容** | 还需 `audit:platform:view`（或租户自己的 `audit:log:view`） |

**两个权限不能互相替代**：批次元数据（分区名、行数、校验和）不含记录内容；
而归档后的记录**仍在在线表中查不到**（已 detach），需要从归档文件恢复。
这个语义要在界面上说清楚，否则用户会以为「归档了就等于删了」（`07-ui-pages.md` §4.5）。

---

## 7. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D64 | 是否支持企业级（`ORG_*`）审计视角 | **不支持**（审计表无 `organization_id`，且当前组织关系会误导历史记录） | 支持（需加组织快照列 + 改 `AuditEvent`） |
| D65 | 是否支持部门级审计过滤 | **不支持**（历史记录的部门归属无法正确反推） | 支持（用当前部门结构反推，结果静默错误） |
| D66 | `audit:log:export` 是否给租户管理员 | **不给**（数据外带能力与责任层级对齐） | 给（Admin 是日常管理者） |
| D67 | `audit:log:view` 是否给租户 | **给**（租户需要自查内部操作） | 不给（只给平台方，租户排障成本上升） |
| D68 | 平台级审计是否单独权限点 | **单独**（`audit:platform:view`） | 复用 `audit:log:view` + 参数（权限判断易漏） |
| D69 | 平台级查询是否自身留痕并标 `highRisk` | **是**（平台方看谁的行为必须被记录） | 否（平台方可无痕浏览所有租户行为） |
| D70 | `PLATFORM_ADMIN` 是否自动获得归档权限 | 是（前缀授予，与其它模块一致） | 否，逐个授予 |
| D71 | `TENANT_OWNER` 与 `TENANT_ADMIN` 的 export 差异如何实现 | 把 Owner 的前缀列表从共享常量改为独立列表 + `audit:log:export` | 给 `BuiltInRoleDefinition` 加 `extraPermissions` 字段 |
| D72 | 是否接入 M03 数据范围 | **不接入**（§5：四个维度都不适用） | 接入（无适用维度，徒增复杂度） |
| D73 | 「只看自己的操作记录」如何提供 | 查询参数 `operatorId`（用户主动选择的视图） | 做成 `SELF` 数据范围（强制收窄语义不符） |
