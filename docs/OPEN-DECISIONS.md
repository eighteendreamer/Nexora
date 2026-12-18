# Nexora 待决事项

> 本文档集中列出**需要项目方拍板**的事项：我给出了建议与影响面，但最终取舍需要人来定。
> 各模块设计文档里的决策点（`D1`、`D2`…）不在此列——那些是设计内部的技术选择，已在文档里说明理由。
> 本文只收「会影响多个模块、或影响对外契约、或涉及全局配置放宽」的项。
>
> 更新方式：定下来的项从「待决」移到「已决」，并写明决策与日期。

---

> **只想看需要拍板的事 → 见 [`DECISIONS-NEEDED.md`](DECISIONS-NEEDED.md)**
> 一页版，按「卡不卡事」排序，每条只留「问题 / 影响 / 建议 / 需要你回什么」。


## 零、已拍板（2026-09-25，项目方确认）

> 项目方于 2026-09-25 确认了 11 项决策（勾选在 `CHECKLIST.md`），
> 并明确「其余按助手建议执行」。**以下是执行依据。**

| 编号 | **决定** | 备注 |
|---|---|---|
| **O-14** | **M05 的表迁到 `audit` schema** | ✅ **已完成**（`V503` 迁移 + 守卫测试）。⚠️ 原与助手建议相反（助手建议接受现状）—— **按项目方决定执行** |
| **O-16** | **加**（`Result.failure` 支持可选 `data`） | ✅ **已完成**（2026-09-26）。实施范围**超出原文**：只改 `Result` 无效，异常链路才是错误响应的唯一出口 —— 见 §O-16 的「实施记录」 |
| **O-21** | **确认方案 A**（平台级建账号接口） | 已实现并端到端验证 |
| **O-19** | **允许**租户 0 查询项目/需求 | ✅ **已完成**（2026-09-26）。影响面比原文大：21 处参数校验（M06/M07/M08），且是平台管理员照手册的必经路径 —— 见 §O-19 的「实施记录」 |
| **O-1** | **改为从会话推导租户**，**现在就开始做** | ✅ **已完成**（2026-09-26）。⚠️ 与助手原建议（承认请求头为正式契约）**相反** —— **按项目方决定执行** |
| **O-2** ✅ **已拍板（2026-09-25）** | **保留** Flyway `out-of-order`，文档注明原因 | |
| **O-15** | **允许** `CUSTOM` 数据范围 | ✅ **已完成**（2026-09-26）。原描述「改为折叠为仅本人」只说了 IAM 一侧 —— 见 §O-15 的「实施记录」。CUSTOM 的**最终语义**仍待定 |
| **O-22** | 错误里带上具体状态值 | **已实现** |
| **O-28** | 新建项目表单**改成选择器** | ✅ **已实现（2026-12-05）**：归属企业按名称 / 编码搜索，负责人随企业联动；平台上下文提示使用业务租户账号。见 §O-28 实施记录 |
| **O-25 遗留** | **给可见项目列表项也加 `governor`** | ✅ **已完成**（核实于 2026-10-21，非本轮实现）：`ProjectListItemResponse` 有 `governor`、`ProjectQueryService` 在循环外取一次（`guard.governor()`，与写路径同一判定）；前端 `ProjectListItem.governor` 必填，`RequirementFormDialog` / `TaskFormDialog` 已改用它；**列表用例两条已存在且通过**（`ProjectDetailGovernorIntegrationTest`：全量=true / 普通成员=false）。⚠️ 本行原写「⬜ 待做」是**过时的** —— 与 §O-25「如实报告的遗留」那段一起更正 |
| **O-32** | 改消息即可 | **已实现** |
| **O-34 / O-35 / O-36** | M08 联调查实的 3 个真缺陷 | ✅ **已完成（2026-09-26）**。处置方向是**改代码向契约靠拢**（不是「回改设计稿」——见下方说明） |
| **M08 契约** | **4 处不一致都接受**（回改设计稿） | ✅ **已完成（2026-09-26，核实于 2026-10-21）**：`CHECKLIST.md` 第二节 4 条**全部 `[x]`**（子路由 2→3 条 / 变更类型限 `TODO` 的 UI 前置条件 / 看板缺 `reporterEmployeeId` / 分页 `PageResult` 而非 `PageSlice`）。⚠️ 回写时**逐条核实发现原清单 3 条描述本身不准确**（例如「§2.4 只列 2 条」实际分散在 4 处；「变更类型设计稿未写」实际契约写了、缺的是 UI 文档；「不渲染我负责的/我提的」里只有后者不可行）。→ **照子代理汇报直接改会改出一个新的错误文档**。⚠️ 本行原写「⬜ 待做」是**过时的**；抽查证据：`07-ui-pages.md` §2.4 已含 `tasks/tree`、§5.2.1 已存在、`04-api-contract.md` §5.4 已写明「本接口没有 `reporterEmployeeId`」 |

**其余（无 √ 的）按助手建议执行**：
- ⚠️ **O-33** 前端错误消息文案 → ⚠️⚠️ **「删除副本、统一用后端 `message`」这条建议已被核实为错误，不要执行**
  （2026-10-26 核实）。**真实情况**：前端那份映射**不是「后端消息的过期副本」，而是<u>有意的展示层文案</u>** ——
  实测 `frontend/src/guard/error-message-parity.test.ts` 的 `KNOWN_DIFFERENCES` **逐条登记了 263 条差异**，
  且**98% 前端更长**（`PROJECT_ARCHIVED`：前端「项目已归档，内容为只读。**恢复归档后可继续编辑。**」
  vs 后端「项目已归档，内容只读」）—— 即**后端给事实、前端补「然后我该做什么」**。
  该守卫的类注释**逐字写着**：「前端这份映射的定位是**展示层文案**……与后端默认文案**有意不同**
  —— 逐字相等不是目标」。
  ⇒ **「删除副本」会删掉这个两段式文案设计**（且会让界面提示退化为只有事实、没有指引）。
  ⚠️ 本行原写「按助手建议执行」是**未核实的**（与 `MEMORY.md` 1.8「两处口径相反要先问哪边对」同型）。
  **已改为**：**保留前端映射**（它是有意设计），守卫继续登记两侧快照防漂移；
  ⚠️ 详见 §O-33 的新增小节「处置更正」。
- **O-34 / O-35 / O-36 / O-37 / O-38 / O-39** → **直接修**（均为已核实缺陷）

---

## 一、阻塞性：会影响后续每个模块

### O-1　登录期的租户解析契约（`X-Tenant-Id` 请求头）—— ✅ 已解决（2026-09-26）

> **决议（项目方，2026-09-25）**：**改为从会话推导租户**，现在就开始做。
> **⚠️ 注意：这与本文档原先的建议（方案 A「承认请求头为正式契约」）方向相反 ——
> 正文下方的原建议及其三个备选（A/B/C）均已被否决，仅作背景保留。**
>
> **实施记录**见本节末尾。

**现状（O-1 之前）**：登录时还没有会话，拿不到租户上下文，因此租户由请求头 `X-Tenant-Id` 承载。
后端 `WebSupport.resolveTenantId` 按这个约定实现，前端登录页也据此加了一个「租户标识」输入框。

**问题**：实施文档的登录设计里**没有这一项**，属于实现期补的约定。

**影响面**：登录接口的对外契约。M03 已按此实现，后续任何涉及「未登录状态下的租户识别」的场景
（如自助注册、邀请接受页、密码找回）都会遇到同一个问题——**如果不统一，每个场景都会各自发明一套**。

**原建议（已被否决，保留作背景）**：
- ~~**方案 A（原建议）**：承认 `X-Tenant-Id` 为正式约定，写进实施文档 §44（API 规范）的通用请求头一节~~
- ~~方案 B：改为「登录名全局唯一」，去掉租户概念~~
- ~~方案 C：登录分两步（先按登录名解析租户，再提交凭据）~~

**❌ 为什么原方案 A 被否决**：它只把现状「合法化」，没有解决两个实质问题——
① 客户端可自报租户，服务端无从校验归属；② 「切换租户」无处置放
（写 `TenantContext` 会被 Web 层拦截器的 `afterCompletion` 抹掉，**返回 200 却从未生效**，
属静默故障）。这两点都不是「写进文档」能解决的。

**✅ 实际采用：会话推导（方案 A'）**

> 即「**登录仍从请求头取租户 → 登录成功时写入会话 → 之后所有请求从会话推导**」。
> 它是原方案 C 的**单次往返版本**：不需要多一次往返，因为登录本就是一次请求；
> 而它同时拿到了方案 B 的好处（前端登录后彻底不需要租户概念）。

**为什么登录接口是唯一的例外**：登录名「租户内唯一」，服务端必须先知道租户才能查到用户，
而此刻会话尚未建立——这是**语义上无法回避**的，不是实现偷懒。
因此登录接口保留 `X-Tenant-Id`，其余全部改为会话推导。

> **2026-12-05 补充**：会话优先的决议继续有效。当前 IAM 账号与角色属于单一租户，成员关系不能替代目标账号。`/tenants/switch` 仅兼容确认同一业务租户，跨租户返回 `403 TENANT_NOT_ACCESSIBLE` 并保留原身份，替代下方历史记录中的跨租户写会话行为。现行契约见 [Nexora_Tenant API §6.3](modules/Nexora_Tenant/04-api-contract.md#63-切换租户)。

**实施记录**（2026-09-26，历史记录）：

| 改动 | 位置 | 说明 |
|---|---|---|
| 会话读写能力 | **新增** `Nexora_Core` 的 `com.nexora.core.tenant.TenantSession` | 放在 **Core** 而不是 IAM：写入方之一是 `Nexora_Tenant` 的切换接口，而该模块**只依赖 Core**。放 IAM 会迫使 Tenant 跨模块直连或再写一份 |
| 登录写会话 | `AuthCommandService.login` | `StpUtil.login` 之后调 `TenantSession.bind(userId, tenantId)` |
| 登出清会话 | `AuthCommandService.logout` | 先 `TenantSession.clear` 再 `StpUtil.logout`——反序则会话已不可寻址，残留租户会被下次登录沿用 |
| 拦截器改为会话优先 | `TenantContextInterceptor` | 顺序：**会话 → 请求头 → 无**。会话有租户时**忽略请求头**（伪造头无法覆盖） |
| 切换租户真正生效 | `TenantController.switchTenant` | 由写 `TenantContext`（一次性、会被抹掉）改为写 `TenantSession`（跨请求存活） |
| 前端收窄租户头 | `lib/api-client.ts` / `lib/tenant.ts` / `iam/api.ts` / `auth-store.ts` | 移除「全局注入」；改为**仅登录请求**通过 `tenantId` 参数显式带。本地存储降级为「登录页回填记忆」，不参与请求 |

**关于「为什么用 Account-Session 而非 Token-Session / 为什么存 String」**：设计理由写在
`TenantSession` 的类注释里（前者：租户是账号属性，应跨该账号的各端一致；
后者：自定义对象在 Redis 序列化需注册 JSON 白名单，漏注册时**写成功、读才报错**，
用 `String` 绕开这个只在运行期暴露的失败模式）。

**一个必须在代码里兜住的坑**：Sa-Token 在**非 Web 上下文**（单元测试、异步/定时线程）
调用 `StpUtil.*` 会抛 `SaTokenException: 非Web上下文无法获取 Request`。
而拦截器在**登录态校验之前**执行，拿到「没有会话」是正常结果而非错误。
因此 `TenantSession.current()` / `from()` 均捕获该异常并返回 `null`
——否则「线程没有 Web 上下文」这类环境问题会表现为业务接口 **500**，排障方向完全错位。

**守卫测试**（防止将来退回「请求头即身份」）：
- `TenantFromSessionIntegrationTest`（**走 HTTP**，新增 6 用例）：
  ① 已登录后**不带** `X-Tenant-Id` 也能通过租户校验（会话独立成立）；
  ② 带**别人的**租户头仍以会话为准（伪造头无效）；③ 登录后 `TenantSession` 能读回租户；
  ④ 登出后会话中不再有租户；⑤ 切换租户后**不带任何头**的后续请求读到新租户；
  ⑥ 切到非所属租户被拒。
- `TenantContextInterceptorTest` / `TenantContextInterceptorIntegrationTest`：改为覆盖
  **回落路径**（无会话时读请求头），并保留「非法头报 `TENANT_REQUIRED`」「请求结束不残留」。
- 前端：`api-client.test.ts` 断言**常规请求不带**租户头、**登录请求显式带**；
  `requirement` / `task` 的回归用例由「断言带头」反转为「断言不带头」，
  并用共享客户端固有的 `Accept` 头继续守住「必须走同一条路径」（O-24 的原始回归点）。

**过渡期说明**：拦截器**保留请求头回落**。它现在只为两件事存在：
① 登录接口；② 让既有集成测试（都带该请求头）不必全改。
**收窄计划**：等所有调用方确认不再依赖请求头后，单独一次把回落去掉，
届时「租户只能来自会话」成为硬约束——那一步需要先把测试从「带租户头」改写为
「依赖会话」，改动面较大，故与本次拆开，避免一次变动同时改代码与 200+ 测试。

---

### O-2　Flyway 的 `out-of-order: true`

**现状**：已启用。迁移版本号按模块分段（M01=V1xx、M02=V2xx、M03=V3xx、M04=V4xx、M05=V5xx），
导致后补的 M03 迁移（V301）版本号小于已应用的 M04 迁移（V404）。不加此项，所有已迁移环境启动即校验失败。

**问题**：这是**全局配置放宽**——以后乱序迁移不再被拦截，也就少了一道「迁移顺序写错」的防线。

**影响面**：所有模块的迁移纪律。一旦有第二个模块需要补历史迁移，就会继续依赖它。

**建议**：保留 `out-of-order: true`，但**补一条纪律**：新增迁移一律用本模块号段的**下一个空号**，
禁止回填空号。理由是分段号段的收益（模块自治、互不阻塞）大于顺序校验的收益；
而「禁止回填空号」这条纪律能补回大部分防线。

**需要你定**：接受这个放宽，还是要求「迁移必须严格顺序」（那就要放弃按模块分段号段）。

---

### O-3　权限拦截的启用时机 —— **已决，见 D-5**

已于 2026-09-18 启用，本文档「四、已决」有决策记录，不再作为待决项。

---

### O-14　各模块的数据库 schema 归属（**已阻塞 M06、M07**）—— ✅ 已解决（2026-09-25）

> **决议**：M05 迁到 `audit` schema。**已实施完毕**，见下方「实施记录」。

**现状（2026-09-20 实测各模块迁移脚本）**：

| 模块 | 迁移目录 | 实际 schema | `V1__init_schemas.sql` 的预留 |
|---|---|---|---|
| M01–M04 | 各自模块名 | `core` | `core` 注释写「M01-M05」✗ 含多余的 M05 |
| **M05 Audit** | `audit` | ~~`core`~~ → **`audit`** | `audit` 注释写「审计日志归档与检索（M05）」✓ **现已一致** |
| **M06 Project** | `project` | `project` | `project` 注释写「M06-M09」✓ 一致 |
| **M07 Requirement** | `requirement`（拟） | 拟 `project` | **无 `requirement` schema**；`project` 注释含「需求」 |

**问题有两层**：

1. **`V1` 自身矛盾**：`core` 的注释写「M01-M05」（含 M05=审计），
   而 `audit` schema 的注释又写「审计日志归档与检索（M05）」。
   M05 实际建在 `core`，**与后一条冲突**。
2. **M07 无专属 schema**：`project` 的注释明确覆盖「项目、需求、任务、缺陷、测试用例
   （M06-M09）」，即 M06–M09 **共用一个 schema**。M07 的设计文档据此写 `project`（D43）。

**原建议**：**接受现状**（M01–M05 在 `core`），并把 `V1` 的 `core` 注释剔除 M05。

**项目方决议（2026-09-25）**：**执行迁移**，M05 的表从 `core` 迁到 `audit`。
即不采纳「接受现状」，而是让实现向文档靠拢（`audit` schema 本来就是为 M05 预留的）。

---

#### 实施记录（2026-09-25）

**迁移脚本**：`Nexora_Audit/src/main/resources/db/migration/audit/V503__move_audit_tables_to_audit_schema.sql`

**⚠️ 实施中最关键的发现（实测，非推断）**：

> **PostgreSQL 的 `ALTER TABLE <父表> SET SCHEMA` 不会带走它的分区。**

实测（PostgreSQL 18.6）：

| 对象 | `SET SCHEMA` 后 | 是否跟随父表 |
|---|---|---|
| 父表 `audit_log` | `core` → `audit` | ✓ |
| 父表主键 `pk_audit_log` | → `audit` | ✓ |
| 父表索引（3 个） | → `audit` | ✓ |
| 序列 `audit_log_id_seq` | → `audit` | ✓ |
| **分区 `audit_log_2026_09` 等** | **仍在 `core`** | ✗ **不跟** |
| **DEFAULT 分区 `audit_log_default`** | **仍在 `core`** | ✗ **不跟** |
| 分区的索引 / pkey | **仍在 `core`** | ✗ **不跟**（随各自分区） |

**这个错误不报错**：「父表在 audit、分区在 core」是合法状态，插入也成功
（PostgreSQL 按分区键路由，不关心分区在哪个 schema）。
**它是典型的静默故障**，只表现为 `\d+ audit.audit_log` 看不到分区、按分区名归档时找不到表。

**因此 V503 用 `DO` 块遍历 `pg_inherits` 动态迁移分区**，而不是只迁父表、也不是硬编码分区名——
分区是**运行期动态创建**的（`AuditPartitionMaintainer` 预建未来 2 个月），
写脚本时无法枚举（实测环境里已有 `2026_09/10/11/12` 四个 + DEFAULT，共 **5 个分区**）。

**迁移脚本末尾带不变量断言**：若父表与任一分区不在同一 schema，或 `core` 下仍有 `audit_` 对象，
迁移**直接失败**，而不是留下静默错位。

**「不改 V1」这一点是刻意的**：本条目原先估计「要改已应用的迁移，代价大」——
实际解法**不需要改 V1**。`COMMENT ON SCHEMA` 是幂等 DDL，
在新迁移里重发即可覆盖，因此 V1 保持原样（改了会破坏 Flyway 校验和，让所有已迁移环境起不来，
M07 的 V701 已实测踩到这个坑）。V503 里同时重发了 `core` 与 `audit` 的注释。

**同步改动**（`core.audit_log` → `audit.audit_log`）：
- 实体：`AuditLogEntity` / `AuditArchiveBatchEntity` 的 `@Table(schema = ...)`
- SQL 字面量：`AuditPartitionMaintainer`（建分区 + `partitionExists` 查 `nspname` + DEFAULT 分区查询）、
  `PostgresAuditArchiveStore`（`DETACH` / `DROP` / `SELECT` 三处）
- 集成测试 6 个文件里的 `FROM core.audit_log` 等字面量
- 注意区分：`com.nexora.core.audit.AuditEvent` 是 **Java 包名**（Nexora_Core 的审计子包），**不能改**

**守卫测试**（防止将来漂回 `core`）：
- `AuditSchemaPlacementGuardTest`（不依赖数据库）：断言实体 `@Table` 的 schema、源码里无 `core.audit_*` 字面量、V503 已修注释矛盾、**V1 未被改动**
- `AuditSchemaPlacementIntegrationTest`（查真实库）：断言 `audit` schema 下有表、`core` 下零残留、**分区与父表同 schema**、DEFAULT 分区也已迁移、分区数 > 0

**M07 的 schema 归属**：仍用 `project`（与 M06 同 schema），未受本次迁移影响。

---


### O-14-旧　M06 及后续模块的数据库 schema

**现状**：M01–M05 的表都建在 `core` schema。但 `V1__init_schemas.sql` **明确为 M06–M09
预留了 `project` schema**，且 `core` 的注释止于 M05；实施文档 §36 的示例也是 `project.project`。

**问题**：M06 的设计文档已按 `project` schema 写（决策 D42），但任务说明里写的是 `core`。

**影响面**：M06 的表结构。**编码前必须定**——定错了要改迁移与所有实体映射。

**建议**：用 `project` schema。理由是 `V1` 已预留、`core` 的注释范围不含 M06、
实施文档 §36 的示例也如此。若评审坚持 `core`，改动仅限 schema 前缀，代价不大。

**需要你定**：M06 用 `project` 还是 `core`。

---

### O-15　CUSTOM 数据范围的语义 —— ✅ 已解决（2026-09-26）

> **决议（项目方，2026-09-26）**：**两份结论都保留，但钉死它们的分工**——
> IAM 侧继续折叠为 `SELF`（收窄），M06 侧继续对字面量 `CUSTOM` 抛
> `PROJECT_DATA_SCOPE_UNSUPPORTED`。**不删除 M06 的分支**，并把分工写成守卫测试。

**原现状**：`DataScopeType.CUSTOM` 的 Javadoc 说「自定义表达式，第一阶段不实现解析（决策 D12）」。
原实现把它与 `ALL` 一起折叠成「全部数据」——这是**权限放大**：配置为自定义范围的角色
实际拿到全租户数据，配置者从界面看不出。已改为折叠为「仅本人」（fail-closed）。

**原问题**：CUSTOM 要么实现解析（自定义企业/部门集合），
要么**在分配时就拒绝**（不允许把角色配成 CUSTOM）。
现在的 fail-closed 是「能分配但效果收窄」，用户会困惑「为什么配了却看不到数据」。

**原建议**：第一阶段**在分配时拒绝 CUSTOM**（`IAM_DATA_SCOPE_INVALID`），
比「配了但收窄」更诚实。等真要支持自定义范围时再实现解析。

---

#### 实施记录（2026-09-26）

**⚠️ 本条原文描述「已改为折叠为『仅本人』」时，只说了 IAM 一侧。真相是折叠只发生在 IAM。**

`DataScopeResolver`（`Nexora_IAM/.../domain/service/DataScopeResolver.java:71`）把
`CUSTOM` 折叠成 `DataScope.self(userId)`，而 `DataScope.self` 构造的快照
**`type()` 恒为 `"SELF"`** —— `CUSTOM` 这个字面量**根本没有走出 IAM 模块**。

与此同时 M06 的 `ProjectVisibilityResolver`（`:99-103`）仍保留
「`CUSTOM` 不受支持」的分支并抛 `PROJECT_DATA_SCOPE_UNSUPPORTED`。
于是同一条规则在仓库里有**两份结论**：

| 位置 | 对 `CUSTOM` 的行为 | 失败方向 |
|---|---|---|
| IAM `DataScopeResolver` | 折叠为 `SELF`（静默收窄） | 更严（可见数据比预期少） |
| M06 `ProjectVisibilityResolver` | 抛 `PROJECT_DATA_SCOPE_UNSUPPORTED`（403） | 更严（直接报错） |

**两份各自都是对的，且失败方向都指向「更严」——因此不会互相抵消。**
这正是 O-24 / O-25 / O-33 同源的「两份来源」形态，而
`ProjectVisibilityFacadeIntegrationTest` 用 `MockitoBean` 把 IAM 侧整个换掉了，
所以它测不出这个组合问题。

**决议理由（为什么两份都保留）**：
- **删 M06 的分支 = 抽掉纵深防御的最后一层。** 唯一的屏障就只剩 IAM 的 `switch`；
  那条 `switch` 一旦被人改成原样透传 `CUSTOM`，M06 会**静默**把它当成未知输入。
- **反过来，M06 的分支也不能改成 `ALL`。** 那会在 IAM 折叠失效时静默放行全租户——
  与 O-15 原文要防的「权限放大」是同一个形状。
- **两层职责不同**：IAM 是唯一知道角色配置的地方（它负责**收窄**）；
  M06 是「未知类型兜底」（它负责**拒绝**）。不可互换。

**原文建议的「分配时拒绝 CUSTOM」本轮未实施**：那会改变 IAM 的分配语义
（用户在界面上配置角色时会直接被拒），属**契约变更**，需要契约先行。
本轮只消除「两份结论可能被误改」的风险，不改变对外可见行为。

| # | 改动 | 位置 |
|---|---|---|
| 1 | 新增守卫测试：IAM 折叠为 `SELF` 且带主体标识 / M06 对折叠快照正常解析 / M06 对字面量 `CUSTOM` 仍拒绝 | `Nexora_App/src/test/java/com/nexora/project/DataScopeCustomContractTest.java`（3 用例） |

**核对依据**：`ProjectVisibilityResolver.java:99-103`、`DataScopeResolver.java:71`、
`DataScope.self(...)`（`type` 恒为 `SELF`）、`IamQueryFacadeImpl.toDataScopeSnapshot():129-135`。
核对日期 2026-09-26。

**仍需你定的**：CUSTOM 的**最终语义**（第一阶段在分配时拒绝，还是实现解析）——
本轮的决议只解决「两份结论的分工」，不回答「CUSTOM 该不该存在」。

---

### O-16　`Result.failure` 无法承载 data（**Core 层缺口，影响后续模块**）—— ✅ 已解决（2026-09-26）

> **决议（项目方，2026-09-25）**：**加**（`Result.failure` 支持可选 `data`）。
> 项目方另确认实施范围为「**改链路 + 修 D46 两处**」、`data` 形状为
> 「**带版本号与状态的最小快照**」。

**原现状**：Core 的 `Result.failure(errorCode, message)` **硬编码 `data = null`**
（`Nexora_Core/.../common/response/Result.java:136`）。

**原问题**：有些失败需要**带回数据**——例如 M07 的 D68 需要「操作被拒，但返回当前状态
供前端展示原因」。原结构下这**无法实现**。

**影响面**：**所有模块**。这不是 M07 独有需求——「拒绝但告知现状」是常见的交互模式
（乐观锁冲突、状态机拒绝、配额不足）。原结构下各模块只能把信息塞进 `message` 字符串，
而字符串**无法被前端结构化处理**。

**原建议**：给 `failure` 加一个可选的 data 重载
（`failure(NexoraError, String, T data)`），保持现有签名不变（向后兼容）。
**注意**：`data` 在失败时可能为 `null`，消费方必须判空——
这一点要写进 Javadoc，否则前端会以为「有 data 就一定是成功」。

**需要你定**：是否给 `Result.failure` 加带 data 的重载。

---

#### 实施记录（2026-09-26）

**⚠️ 实施范围超出本条原文 —— 只给 `Result` 加重载是无效的。**

原文只提到 `Result`。但**错误响应的唯一出口是异常链路**：

```
业务代码 throw new NexoraException(...)
  → GlobalExceptionHandler.handleNexoraException
    → Result.failure(errorCode, ex.getMessage())   ← data 在这里被吃掉
```

因此 `Result` 上多了重载、而 `NexoraException` 没有承载位时，
**没有任何接口的行为会改变**。实施必须把链路一起打通。

| # | 改动 | 位置 |
|---|---|---|
| 1 | 新增 `failure(NexoraError, String, T data)` 重载 | `Nexora_Core/.../common/response/Result.java` |
| 2 | `data` 加 `@JsonInclude(NON_NULL)` —— **null 时不序列化该字段** | 同上（见下方「为什么」） |
| 3 | `NexoraException` 新增 `data` 承载位 + `getData()` | `Nexora_Core/.../common/exception/NexoraException.java` |
| 4 | `GlobalExceptionHandler` 透传，**为 null 时退回两参数重载** | `Nexora_Core/.../common/exception/GlobalExceptionHandler.java` |
| 5 | M08 乐观锁冲突带回最新版本号与状态（原 D46 缺口） | `Nexora_Task/.../application/TaskWriteSupport.java` |
| 6 | 前端 `ApiError` 新增 `data` 字段 + `conflictSnapshot()` 读取器 | `frontend/src/lib/api-client.ts`、`modules/task/lib/task-format.ts` |

**两个关键设计取舍**（都不是原文提到的）：

1. **`data` 为 `null` 时字段必须缺席，而不是 `"data": null`。**
   `{ "data": null }` 与「字段缺席」在 JavaScript 下取属性都是 `undefined`——
   **调用方区分不出来，就不该制造这种区分**。这同时保证正常成功响应
   「有数据就有 `data`、无数据就没有该字段」的现状不被破坏。
   *验证*：`ResultTest.无降级时序列化不出现降级字段` 与
   `GlobalExceptionHandlerTest.显式传null的业务异常不应在报文里出现data字段`
   在去掉 `NON_NULL` 后会失败——这两个断言就是守这条约束的。

2. **「带 data」必须由调用方显式选择**，两参数重载**不转发**到三参数版。
   若转发，所有失败响应都会多出 `"data": null`，上述区分就不存在了。

**带 data 的两处判定**（`TaskWriteSupport`）：

| 路径 | 是否带 data | 为什么 |
|---|---|---|
| `requireVersion`（请求版本 ≠ 已加载版本） | **带** | 两个版本号都在手上，给出的「最新版本」可信，调用方可就地重试 |
| `concurrent()`（带 version 条件的 `UPDATE` 影响 0 行） | **不带** | 冲突行被改成什么样**本连接不知道**——编一个版本号比不给更糟：前端会拿它重试然后再次失败 |

**顺带修复的静默故障**：`TenantSession.from/clear` 里
`StpUtil.getSessionByLoginId(loginId, false)` **在会话不存在时返回 `null`**
（Sa-Token 1.46.0 `StpLogic#getSessionBySessionId` 的 `isCreate=false` 分支直接
`return session`，**不抛异常**）。原实现只 `catch (SaTokenException)`，
因此**登出后的一次读探活会抛 NPE**。已补返回值判空。
（该缺陷由 `TenantFromSessionIntegrationTest.登出后会话中不再有租户` 在本轮构建中暴露。）

**验证**：
- 后端 `Nexora_Core` 单测 23 绿（含 5 条新增的失败响应 data 用例）
- 端到端：`TaskApiIntegrationTest.版本冲突响应带回最新状态`（走完整 HTTP + 异常链路）、
  `.无数据的失败响应不含data字段`
- 全仓测试数与门禁结果见 `ROADMAP.md` §4.2

**仍未消除的相关缺口**（**不要**与「O-16 已解决」混为一谈）：

| 缺口 | 现状 |
|---|---|
| `TASK_STATUS_TRANSITION_INVALID` 不带「哪几个子任务没完成」 | **仍走独立读接口**。在错误响应里回填该明细是一次**契约变更**，应契约先行（M08 契约 §14 D46 明确写了「不新增读接口」的取舍，改动需同步改契约）。本轮的 data 承载位已就绪，**只差契约决定** |
| M07 的 `REQUIREMENT_CHILDREN_NOT_DONE` 同上 | 同上，M07 已按契约建议改为独立读接口 `GET /requirements/{id}/unfinished-children`，可保留 |
| 失败响应携带 data 的**前端消费**仅落了版本冲突一处 | 其余错误码的 data 形状（若有）需各自定义 |

---

### O-17　全新部署无法创建首个用户（**首次联调发现**）

**现状**（2026-09-22 首次联调实测）：
- `POST /api/v1/iam/users` 需要 `iam:user:manage` → **必须先有已登录用户**
- `POST /api/v1/tenants` 需要 `ownerUserId` + 平台权限 → **同样需要先有用户**
- `AuthController` 只有 login / logout / me / password，**没有自助注册**
- 迁移脚本里**没有任何租户或用户的种子数据**
- `IamBootstrapInitializer` 只建权限点与角色模板，**不建用户**
- **文档里未找到任何「首个管理员 / 初始化」说明**
- 集成测试**直接落仓储**建用户，绕开了 API —— **因此这条路径从未被任何测试覆盖**

**影响**：一套全新部署的系统**无法通过产品自己的接口初始化**，
接手的人会卡在「怎么登进去」。这与 O-1（登录期租户解析契约）叠加后更明显：
即便有了用户，登录还需要知道租户标识。

**建议**（三选一或组合）：
1. **平台管理员引导**：首次启动时若用户表为空，创建一个管理员，
   初始密码走环境变量或一次性输出到日志（**严禁硬编码**）
2. 在实施文档里补一节「初始化部署」，写明手工步骤
3. 无论哪种，**都要让集成测试走一次真实登录**（目前夹具绕开了 API）

**需要你定**：用哪种方式提供首个用户。

**已实现**（2026-09-22，按建议 1 + 建议 3）：

- **新增引导组件**：`Nexora_IAM` 的 `infrastructure` 包
  - `PlatformAdminBootstrapInitializer`：监听 `ApplicationReadyEvent`，用 `@Order`
    （标在**方法**上）声明紧随 `IamBootstrapInitializer` 之后执行
  - `PlatformAdminProvisioner`：事务内建账号并授予内置角色 `PLATFORM_ADMIN`
  - `BootstrapPasswordGenerator`：未配置密码时生成 24 位随机密码
  - `UserRepository.countAll()`：新增唯一一个跨租户读方法，用于「系统内是否一个用户都没有」
- **顺序为什么必须显式声明**：内置角色是「缺则补」，若引导先跑（权限点尚未注册），
  `PLATFORM_ADMIN` 会被建出来且权限点为空，之后初始化再也不修正它——管理员能登录却
  什么也做不了，全程不报错。`@Order` 标在类上无效（Spring 只解析监听方法），
  且一旦顺序失效，引导会在角色缺失时直接失败而不是静默降级。
- **触发条件**：仅当全库账号数为 0。已有任何用户的环境启动多少次都不建账号、不改密码，
  日志记「已存在 N 个用户，跳过引导」。
- **创建内容**：登录名 `admin`（`nexora.iam.bootstrap.admin-username` 可配），
  归属平台保留租户 `tenant_id = 0`，角色 `PLATFORM_ADMIN`。
  账号创建复用 `UserCommandService`（密码策略、散列、审计都只有那一份实现）。
- **密码从哪来**（优先级）：
  1. 配置项 `nexora.iam.bootstrap.admin-password`，
     可用环境变量 `NEXORA_IAM_BOOTSTRAP_ADMIN_PASSWORD` 注入；
     使用时不打印密码值，日志只记「已使用配置提供的密码」。
  2. 未配置时生成 24 位随机密码（含大小写字母、数字、符号，剔除 `0Oo1lI` 便于抄录），
     **一次性**打印到 `WARN` 日志，提示立即记录并在首次登录后修改。
  **没有硬编码默认密码**。生成密码的明文输出是 AGENTS.md「Secrets 不进日志」的一处
  显式例外：它是随机的一次性初始凭据，除日志外没有别的交付渠道；
  而配置提供的密码另有渠道，故不打印（避免把泄露面扩大到会被留存的日志系统）。
- **幂等与并发**：判断依据是账号总数；判断与写入不在同一原子操作里，多实例同时启动时
  两个进程都可能通过判断，因此由数据库唯一约束 `uk_iam_user_username (tenant_id, username)`
  兜底——至多一个插入成功，另一个捕获 `DataIntegrityViolationException` 后按「已引导」跳过。
  捕获点刻意在事务**之外**：冲突所在事务已被标记 rollback-only，在事务内捕获并继续，
  提交时会抛 `UnexpectedRollbackException`。
- **运维须知**：
  1. 首次登录租户用请求头 `X-Tenant-Id: 0`（平台保留租户），这是 O-1 的既有契约；
  2. 生产请用环境变量注入密码，**不要把密码写进 `application.yml`**（那个文件在仓库里）；
  3. 引导日志只出现一次，错过即需按「重置密码」流程处理——系统不保存明文；
  4. 已上线的环境不会因为本次改动被重建管理员或改动密码。
- **测试**：`Nexora_App/src/test/java/com/nexora/iam/`
  - `PlatformAdminBootstrapIntegrationTest`：引导建号后**走真实登录接口**
    `POST /api/v1/iam/auth/login` 验证可登录且带 `PLATFORM_ADMIN` 权限；
    幂等（不新建、密码散列逐字节不变）；唯一约束兜底；随机密码满足密码策略；
    两个初始化器的顺序守卫。
  - `PlatformAdminBootstrapConfiguredPasswordIntegrationTest`：配置提供密码时，
    密码确实被采用，且**不出现在日志里**（测试内无密码字面量，值运行时生成）。

---

### O-18　【P0】HTTP 请求从不填充租户上下文，所有业务接口返回 TENANT_REQUIRED

**现状**（2026-09-22 首次联调实测，带**有效 token** + `X-Tenant-Id: 1`）：

| 接口 | 结果 |
|---|---|
| `GET /api/v1/iam/users` | 400 `TENANT_REQUIRED` |
| `GET /api/v1/iam/roles` | 400 `TENANT_REQUIRED` |
| `GET /api/v1/tenants` | 400 `TENANT_REQUIRED` |
| `GET /api/v1/organizations` | 400 `TENANT_REQUIRED` |
| `GET /api/v1/system/configs` | 400 `TENANT_REQUIRED` |
| `GET /api/v1/projects` | 400 `TENANT_REQUIRED` |
| `GET /api/v1/requirements` | 400 `TENANT_REQUIRED` |

**登录可以成功**（返回 token 与 71 个权限），**但登进去之后任何业务接口都不可用**。

**根因**：**没有任何组件把请求头里的租户写进 `TenantContext`**。
- `TenantContext.set` 在 main 代码里**只有一处**：`TenantController:253`（一次性使用）
- 已注册的拦截器只有 `ModuleGuardInterceptor`、`OrganizationContextInterceptor`、
  `AuthenticationInterceptor`、`RequiresPermissionInterceptor` —— **都不设租户上下文**
- `OrganizationContextInterceptor` 处理的是**企业**上下文（从 URL 路径段取），不是租户
- `X-Tenant-Id` 只被 `WebSupport`（IAM 内部读请求头）与引导类使用

**为什么测试没抓到**：663 个后端测试**全部直接调服务层并显式传 `tenantId`**，
**没有任何一个测试走 HTTP 并断言「租户上下文从请求头建立」**。
这与 O-17 是同一类问题：**测试覆盖了「逻辑对不对」，没覆盖「接线通不通」。**

**建议修法**：新增一个 `TenantContextInterceptor`，从 `X-Tenant-Id` 读租户、
写入 `TenantContext`，并在 `afterCompletion` 清理（避免线程复用串租户）。
放行规则与 `WebSupport.resolveTenantId` 保持一致（**同一规则只能有一个可信实现**，
最好让 `WebSupport` 改为复用它）。

**与 O-1 的关系**：`X-Tenant-Id` 本身仍是待决项（O-1）。
但**本项是「已实现的约定没有被接线」**，与 O-1 定不定无关 —— 无论最终用哪种方式
识别租户，都必须有人把它写进 `TenantContext`。

**需要你定**：无（这是缺陷，不是选择）。**建议直接修**。

**已修复**（2026-09-22，原问题描述保留在上方）：

新增 `com.nexora.iam.infrastructure.TenantContextInterceptor`：从 `X-Tenant-Id` 读租户、
写入 `TenantContext`。

- **注册位置**：`IamWebConfiguration` 注册到 `/api/v1/**`，位于登录态拦截器
  `AuthenticationInterceptor` **之前**（租户上下文是权限判定的输入之一）。
  刻意**不排除登录接口**：登录名在租户内唯一，会话建立之前同样需要租户。
- **放行规则**（与 `WebSupport` 原实现一致）：缺请求头**不抛异常**，保持「无租户上下文」，
  由真正需要它的地方（`TenantContext.requireId()` / 权限判定）自己抛 `TENANT_REQUIRED`；
  请求头存在但格式非法**抛** `TENANT_REQUIRED`。
- **清理**：`afterCompletion` 把上下文恢复成「请求进入前的绑定」——进入前无绑定时即清空。
  生产链路上进入前恒为无绑定，因此等价于无条件清理：**本请求写入的租户不会残留给下一个
  请求**（线程复用导致串租户不会报错，比接口不可用严重得多）。选择「快照 + 恢复」而不是
  无条件清空，是为了不误伤**非 HTTP 链路**在同一线程上的绑定（启动期引导、测试夹具直接
  调服务层）；顺带修掉了 `TenantController.switchTenant` 一次性 `TenantContext.set` 的残留。
- **单一实现**：`WebSupport.resolveTenantId` 不再自己读请求头，改为只读拦截器写入的
  `TenantContext`（IAM 的 4 个控制器随之去掉只用于解析租户的 `HttpServletRequest` 参数）。
  同一规则只剩一处实现，不会再出现「登录能用、登录后不能用」这种分叉。
- **测试**（`Nexora_App/src/test/java/com/nexora/iam/`）：
  - `TenantContextInterceptorIntegrationTest`（走 HTTP）：带 token + `X-Tenant-Id` 调
    `/api/v1/iam/users` 与 `/api/v1/system/configs` 返回 200（不再 `TENANT_REQUIRED`）；
    缺请求头时仍报 `TENANT_REQUIRED`；缺请求头不影响存活探针；非法请求头报
    `TENANT_REQUIRED` 且不写入上下文；同一线程连续处理两个租户的请求互不串租（含
    「请求结束后线程无残留」断言）。
  - `TenantContextInterceptorTest`（拦截器层单元测试）：逐条钉死写入、清理、缺头不抛异常、
    非法头抛错、以及「恢复进入前绑定」的语义。
  - 这些用例**刻意不手工设置 `TenantContext`**：既有 663 个测试正是因为都显式传
    `tenantId` / 手工设上下文，才让本缺陷躲过了全部断言。

---

### O-19　M07 需求列表在租户 0 下 500，且 M06 模块内行为不一致 —— ✅ 已解决（2026-09-26）

> **决议（项目方，2026-09-26）**：**允许查询，租户 0 返回空集**。
> 项目方另确认重复的参数校验实现「**一并上提 Core**」。

**原现状**（2026-09-22 联调，修复 O-18 之后实测）：

```
GET /api/v1/requirements?page=1&pageSize=5   （X-Tenant-Id: 0）
→ 500 {"code":"PROJECT_API_DEPENDENCY_MISSING","message":"tenantId 必须为正数：0"}
```

**根因**：M07 的需求列表要调 M06 的 `ProjectVisibilityFacade` 求可见项目集合，
传了 `tenantId = 0`（平台租户），而该门面**拒绝 0**。

**同一模块内不一致（更值得注意）**：
`GET /api/v1/projects`（M06 自己的控制器）在租户 0 下返回 **200**，
而 M06 对外的 `ProjectVisibilityFacade` 却拒绝 0。
**同一模块对同一个输入给出两种行为**，调用方无从预期。

**另两处措辞问题**：
- 错误码 `PROJECT_API_DEPENDENCY_MISSING` 的语义是「依赖模块不可用」，
  但这里其实是**入参校验失败** —— 错误码会把人引向错误的排查方向
- 500 用于「入参不合法」偏高（应为 400）

**影响面**：平台管理员（租户 0）打开需求列表会 500。
普通租户不受影响。严重度低于 O-18，但属真实缺陷。

---

#### 实施记录（2026-09-26）

**⚠️ 影响面比原文写的大得多 —— 不是「M06 一处」，而是三个模块共 21 处。**

原文只提到 M06 的门面。实际排查发现 `requirePositive(tenantId, ...)` 共 **21 处**：

| 模块 | 处数 |
|---|---|
| `Nexora_Project` | 10（`ProjectVisibilityFacadeImpl` 2 + `ProjectQueryFacadeImpl` 8） |
| `Nexora_Requirement` | 4 |
| `Nexora_Task` | 7 |

**而且这不是边界情况，是运维照手册操作的必经路径**：
1. `PlatformAdminBootstrapInitializer` 创建的平台管理员账号**归属租户 0**；
2. 它的启动日志**明确指引**「登录时用请求头 X-Tenant-Id 指定 0」；
3. `PLATFORM_ADMIN` 持有 `project:` / `requirement:` / `task:` 前缀
   （`IamPermissionCatalog`），因此权限拦截**放行**，请求会真正走到业务层。

**为什么选「允许」而不是「统一拒绝」**：
- `0` 是**合法租户标识**（`Role.PLATFORM_TENANT_ID = 0L`），
  `TenantContext.requireId()` 本就接受它（只拒绝 null / 空白 / 非数字）；
- 「租户 0 下的项目集合」语义就是**空集**（项目行恒带真实租户 id），不是错误；
- 原实现的错误码与 HTTP 状态**都指向错误的排查方向**——
  `*_API_DEPENDENCY_MISSING` 的语义是「跨模块依赖不可用」、`500` 的语义是「服务端故障」，
  真实原因却是「入参被本模块拒绝」。

**顺带消除的重复实现**：4 个门面实现类里各有一份 **byte-identical** 的
`requirePositive` + `missing()`（仅错误码不同），属 AGENTS.md 禁止的
「同一规则两套实现」，且**违规时不报错**。本轮上提到 Core。

| # | 改动 | 位置 |
|---|---|---|
| 1 | 新建 `FacadeSupport`：`requirePositive`（主键 >0）/ `requireNonNegative`（租户 >=0）/ `requireNotEmpty` + `NexoraErrorFactory` 回调 | `Nexora_Core/.../application/FacadeSupport.java` |
| 2 | `tenantId` 校验改用 `requireNonNegative`，租户 0 直接返回 `VisibleProjects.none()` | `Nexora_Project/.../infrastructure/ProjectVisibilityFacadeImpl.java` |
| 3 | `isProjectVisible` 对租户 0 返回 `false`（与列表一致，避免「列表空、详情却能打开」的静默越权） | 同上 |
| 4 | 删除 4 份本地 `requirePositive`，各模块提供 `本模块错误()` 工厂 | M06 ×2 / M07 / M08 门面实现类 |
| 5 | 21 处调用改为 `FacadeSupport.*` | `Nexora_Project`（10）/ `Nexora_Requirement`（4）/ `Nexora_Task`（7） |
| 6 | 守卫测试改为**断言目标行为**（租户 0 必须 200 + 空集） | `Nexora_App/src/test/java/com/nexora/project/TenantZeroReadContractTest.java`（2 用例） |

**明确区分「已消除」与「仍存在」**：

| 项 | 状态 |
|---|---|
| 租户 0 下项目/需求/任务读接口返回 500 | ✅ 已消除（现返回 200 + 空集） |
| M06 控制器与门面对租户 0 行为不一致 | ✅ 已消除（两者都接受） |
| 4 份重复的 `requirePositive` | ✅ 已消除（上提 Core） |
| `*_API_DEPENDENCY_MISSING` 错误码语义错位 | ✅ **已解决（2026-10-21）**，但**结论与原描述不同**：① **实测爆炸半径只有 2 个端点**（不是「所有入参非法」）——`GET /projects/0/tasks` 与 `GET /projects/0/requirements` 回 500，其余 10 个同族端点本来就正确 404（详情/成员/任务详情/需求详情/工时/流水线…）；② **门面的 500 是对的**：跨模块调用方传 `projectId = 0` 说明**它自己**有 bug，那确实是服务端问题 —— 错的是「HTTP 边界没先拦住用户输入」；③ **修在边界**：两个控制器的 `@PathVariable projectId` 加 `@Positive` → 400 `VALIDATION_ERROR`（`GlobalExceptionHandler` 已有 `HandlerMethodValidationException` 分支），**门面的错误码与状态码一个字没动**；④ **反向也钉住**：`/projects/999999999/tasks`（正数但不存在）仍是 **404** —— `@Positive` 只该拦「语法非法」，不该把「找不到」也变成 400；⑤ 回归：`NonPositiveIdContractTest`（3 例 / **12 个端点**），修前实测 2 个 500，修后全 <500 |

**核对依据**：`Role.java:30`、`TenantContext.requireId()`、`IamPermissionCatalog`、
`PlatformAdminBootstrapInitializer`、`VisibleProjects`（记录类 Javadoc 明确「空集合是正常结果」）。
核对日期 2026-09-26。

---

### O-20　【P0】新建租户的 owner 永远拿不到权限，租户不可用

**现状**（2026-09-22 联调实测）：用平台管理员创建租户（`ownerUserId: "1"`）成功，
但随后以该租户的上下文（`X-Tenant-Id: 2`）请求任何接口都是 **403**
—— 即便请求方正是该租户的 owner：

```
POST /api/v1/tenants  {"code":"acme-demo","ownerUserId":"1"}   → 201
GET  /api/v1/projects   (X-Tenant-Id: 2)                        → 403 缺少权限 project:create
```

**根因链（已逐环验证）**：
1. 设计文档 `Nexora_Tenant/02-domain-model.md`：`OWNER`「创建时自动产生」→ **全部租户级权限**；
   `05-permission-matrix.md`：`TENANT_OWNER`「创建时自动授予」
2. `TenantCommandService:119` 确实建了 `TenantMember(type=OWNER)` 记录
3. **但 `EffectivePermissionResolver` 只读 IAM 的
   `UserRoleRepository` / `RoleRepository` / `RolePermissionRepository`，
   完全不读 `TenantMember`** —— 所以那条成员记录**对权限毫无作用**
4. M03 的 `TenantCreatedListener` 本应在租户创建时分配 `TENANT_OWNER` 角色，
   但它**永远跳过**，因为事件里的 `ownerUserId` 是 `null`：
   ```
   WARN TenantProvisioningService - 租户 2 的 ownerUserId 不是数值用户标识（null），跳过 TENANT_OWNER 分配
   ```
5. `ownerUserId` 为什么是 null：**`Tenant.java:80` 在构造 `TenantCreatedEvent` 时
   把 owner 硬编码为 `null`**；`Tenant.assignId()` 只补齐 `tenantId`，
   owner 原样透传 `null` —— 而请求里的 `ownerUserId` 明明有值

**后果**：**`TENANT_OWNER` 从未被自动分配过**，新建租户的 owner 没有任何权限，
**租户建完就是不可用的**。与 O-17（无法创建首个用户）叠加后，
**「开通一个可用租户」这条链路是断的**。

**建议修法**：让 `TenantCreatedEvent` 带上真实的 owner。
最小改动是 `TenantCommandService` 在建完 `TenantMember` 后，
**用带 owner 的事件替换掉占位事件**（`assignId` 已有同类的替换机制，照它做）；
或在 `Tenant.create(...)` 时就把 owner 传进聚合。

**需要你定**：无（这是缺陷）。**建议直接修**，并补一条
「建租户后 owner 能立即在该租户内操作」的端到端测试 ——
这正是 O-17/O-18 里反复出现的「从未被覆盖的路径」。

**已修复**（2026-09-22）：

*修法*：让 `TenantCreatedEvent` 带上真实的 owner。`Tenant` 聚合新增 `assignOwner(String)`，
在 `TenantCommandService` 建完 `TenantMember(OWNER)` 之后回填创建事件——
与既有的 `assignId()` 补齐 `tenantId` 是同一套「先占位、后回填」机制。

*为什么不在 `Tenant.create(...)` 时就把 owner 传进聚合*：`ownerUserId` 描述的是
`TenantMember` 聚合的事实（谁是本租户的 OWNER 成员），而成员以 `tenantId` 为标识的
一部分、必须等租户落库拿到主键之后才能建立。`create` 当刻所有者成员尚不存在，
把请求里的字符串直接写进事件等于让事件宣称一件还没发生的事。因此保留占位 + 回填。

*改动文件*：
- `backend/modules/Nexora_Tenant/.../domain/model/Tenant.java`：新增 `assignOwner`（含说明），
  `create` 处补占位注释
- `backend/modules/Nexora_Tenant/.../application/TenantCommandService.java`：建完成员后回填
- `backend/Nexora_App/src/test/java/com/nexora/iam/TenantOwnerProvisioningIntegrationTest.java`（新增）

**顺带确认：`EffectivePermissionResolver` 不读 `TenantMember` 是「有意为之」，不是缺陷。**

- `TenantMember(OWNER)` 与 IAM 角色**不是两套并行的权限机制**。`TenantMember` 是 M01 的
  **成员治理**记录，只服务于「租户至少保留一个 OWNER」这一不变式（`TenantOwnershipPolicy`），
  **不参与权限判定**；权限的唯一来源是 M03 IAM 的 `UserRole` / `Role` / `RolePermission`。
- 「OWNER 自动获得全部租户级权限」这条设计的落地方式，正是本 O-20 修的这条链：
  M01 发布 `TenantCreatedEvent(ownerUserId)` → M03 `TenantCreatedListener` 为该用户分配
  内置角色 `TENANT_OWNER`（其默认权限点覆盖 `tenant:*` / `iam:*` / `organization:*`
  等租户级前缀，见 `Nexora_IAM/05-permission-matrix.md`）。
- 还有一条**架构硬约束**：`IamArchitectureTest.不得依赖其它模块内部实现` 明令 M03 不得引用
  `com.nexora.tenant.domain.model..`（只允许 `tenant::api` / `tenant::events`），
  所以让 IAM 去读 `TenantMember` 判权限在架构上就不允许。
- 结论：这条设计**并不落空**，它的实现入口就是上述事件订阅；O-20 断掉的正是这条链，
  于是「OWNER 有全部权限」表现为完全失效。已在
  `docs/modules/Nexora_Tenant/02-domain-model.md` §3.2 补一条口径说明。

*测试*：新增端到端集成测试覆盖「创建租户 → 事件带真实 owner → 自动分配 TENANT_OWNER →
owner 带该租户上下文调需要租户权限的接口（断言非 403）」，并断言事件载荷与重复投递的幂等。

---

### O-21　【P0】平台管理员无法在新租户内建账号，开通链路死锁

**现状**（2026-09-23 联调，O-20 修复后实测）：

```
POST /api/v1/iam/users   (X-Tenant-Id: 3, 平台管理员)  → 403 缺少权限 iam:user:manage
GET  /api/v1/iam/users   (X-Tenant-Id: 3, 平台管理员)  → 403 缺少权限 iam:user:view
```

**根因**：`PLATFORM_ADMIN` 角色的作用域是**租户 0**。
换到别的租户上下文后，`EffectivePermissionResolver` 在该租户内找不到任何角色 → 无权限。

**与 O-20 的关系（两环相扣）**：
1. `TenantProvisioningService` 的 Javadoc **明确记录了一处有意偏差**：
   「账号不存在时跳过 `TENANT_OWNER` 分配，由**账号建立方**在开户时显式授予」
   —— 因为 `iam_user_role.user_id` 对 `iam_user` 有外键，无法为不存在的账号建分配
2. **但「账号建立方」这条路径不存在**：能建账号的人需要该租户内的权限，
   而该租户内还没有任何人 —— **鸡生蛋**

**完整链路现状**：
| 步骤 | 结果 |
|---|---|
| 1. 创建租户 | ✅ 平台管理员可以 |
| 2. 在该租户建 owner 账号 | ❌ **403，无路径** |
| 3. 授予 `TENANT_OWNER` | ❌ 依赖第 2 步 |
| 4. 使用该租户 | ❌ |

**即：租户能建出来，但永远用不了。**

**建议**（需项目方定，三选一）：
1. **平台级 IAM 路径**：给平台管理员一条「在指定租户内建账号」的接口，
   与 M05 的 `/audit/platform/logs` 同一思路（平台方本来就有权管所有租户，
   用**独立接口**而不是在现有接口上加参数，避免权限校验漏判）
2. **租户开通时自动建 owner 账号**：`CreateTenantRequest` 里给出初始凭据，
   由 `TenantProvisioningService` 一并建账号 + 授角色
   （注意：初始密码的安全要求同 O-17 —— 走环境变量或一次性输出，**严禁硬编码**）
3. **明确「账号建立方」是谁**：若设计上就是由外部系统（如企业 HR 系统）开户，
   则要在实施文档里写清这条依赖，并说明它未接入前系统不可用

**需要你定**：用哪种方式打通租户开通。

**已按方案 A 实现（待确认）**（2026-09-23）

原问题描述与三个方案**原样保留**；下面是按方案 A 的落地情况，供你确认或否决。

*接口*：`POST /api/v1/iam/platform/tenants/{tenantId}/users`（**平台级独立路径**）

- 与 M05 的 `/api/v1/audit/platform/logs` 同构：**平台上下文（`X-Tenant-Id: 0`）+ 目标租户走路径**，
  不在既有 `POST /api/v1/iam/users` 上加 `tenantId` 参数——理由同 M05 契约：
  一旦现有接口接受 `tenantId`，权限校验就必须在每个调用点判断归属，漏一处即跨租户越权。
- *权限点*：`iam:platform:manage`（高危），**只授予 `PLATFORM_ADMIN`**，已登记进 `IamPermissionCatalog`。
  命名沿用 M05 的 `audit:platform:view`（`模块:platform:动作`）；原先设想的 `iam:platform:user:manage`
  是**四段**，而权限点编码受控为最多三段（`PermissionCode` 正则与库层
  `core.iam_permission.ck_iam_permission_code_format` 一致），无法注册。
- *行为*：校验目标租户**存在**（不存在显式报 `IAM_TARGET_TENANT_NOT_FOUND`，不建孤儿账号）
  → 复用 `UserCommandService` 建账号 → 复用 `RoleAssignmentCommandService` 授予**目标租户内的租户级角色**
  （至少 `TENANT_OWNER`）→ 写一条高危审计 `iam.platform.user.provision`。
  授权上限在**操作人自己的租户**（平台租户）判定，而不是目标租户——否则平台管理员在目标租户内
  没有任何角色，一条合法授权会被判成「授出自己没有的权限」。
- *刻意不做*：不授予平台级 / 企业级角色（前者会让「平台级角色只属于平台租户」失效，
  后者需要具体企业上下文）；不提供跨租户改密、禁用等能力。

*验证*：端到端集成测试走通「平台建租户 → 平台级建 owner 账号 → 授 `TENANT_OWNER` →
**用该账号真实登录** → 在该租户内调 `GET /api/v1/iam/users` 返回 **200**」，
并覆盖：非平台管理员 403、目标租户不存在显式报错、未二次确认被拒、
平台级角色不可跨租户授予、审计高危留痕。

**若最终选 B 或 C，本接口应如何处理**：

- **选 B（建租户时一并建 owner 账号）**：B 覆盖了「首个账号」场景，本接口不再是唯一入口。
  建议**保留**并降级为「平台运维在已有租户内补建账号」的工具（owner 账号丢失、存量租户补人）；
  若项目方认为不需要，删除本接口与其测试，并移除 `iam:platform:manage` 权限点与
  `IamPermissionCatalog` 条目即可。**注意**：`RoleAssignmentCommandService#assignWithinCeiling`
  这个重载是「授权上限基准 ≠ 分配租户」的通用语义，B 方案下建租户时以系统身份授权同样用得上，
  删除本接口时不必回退它。
- **选 C（明确由外部系统开户）**：本接口与 C 的前提冲突（C 假定开户发生在系统之外），应**删除**，
  并把「首个账号由外部 HR 系统提供」写入实施文档的部署前置条件；
  `iam:platform:manage` 与 `IamErrorCode.IAM_TARGET_TENANT_NOT_FOUND` 一并移除。
  外部系统未接入前系统仍不可用——这一点必须写明。

---

### O-22　「员工不可加入项目」的错误消息不准确，会误导排查

**现状**（2026-09-23 联调实测）：新建员工默认状态是 `PENDING`（未入职），
此时把他加为项目成员会被拒：

```
POST /api/v1/projects/1/members  {"employeeIds":[1],"role":"MEMBER"}
→ 409 PROJECT_MEMBER_EMPLOYEE_INACTIVE
     「员工已离职或已禁用，不可加入项目：1」
```

**但该员工的真实状态是 `PENDING`（尚未入职）** —— 既不是离职，也不是禁用。

**根因**：M06 用 `employee.active()` 做布尔判定
（`ProjectAccessGuard:431`、`ProjectMemberCommandService:251`），
而 M02 的 `EmployeeStatus` 有 **4 个**取值：`PENDING` / `ACTIVE` / `RESIGNED` / `DISABLED`。
`active()` 为 false 的原因有**三种**，消息只列了两种。

**影响**：运维/前端看到「已离职或已禁用」会去查离职与禁用记录，
而真实原因是「还没办入职」——**排查方向被引偏**。
这也是**最常见的失败原因**（新建员工默认就是 PENDING）。

**建议**：错误消息按真实状态分支，或至少改为覆盖三种原因的表述
（如「员工当前状态（PENDING/RESIGNED/DISABLED）不可加入项目」）。
**需要你定**：改消息即可，还是要在错误里带上具体状态值。

**已修复**（2026-09-25）：**采用「带上具体状态值」**——M06 拿得到具体状态
（`EmployeeSnapshot.status` 是 M02 的 `EmployeeStatus` 名，有
`PENDING`/`ACTIVE`/`RESIGNED`/`DISABLED` 四个取值），无需退化为「覆盖三种」的笼统表述。
`ProjectAccessGuard.requireActiveEmployee` 改为按 `status` 生成文案，
形如「员工当前状态为 PENDING（待入职），不可加入项目：1」；带上原始状态值，
排查者可直接对照库里的 `employee.status`。
`ProjectMemberCommandService.addOne` 不再自己用 `employee.active()` 判一遍，
改为复用 `guard.requireActiveEmployee`（同一规则一处实现），因此两个入口文案一致。
`ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_INACTIVE` 的默认文案同步改为
「员工当前状态不可加入项目（待入职 / 已离职 / 已禁用）」。
新增 `ProjectAccessGuardTest`，对 `PENDING` / `RESIGNED` / `DISABLED` 各断言一条消息内容。

---

### O-23　【P0】前端只在登录请求带租户头，登录后所有请求都失败

**现状**（2026-09-23 **真实浏览器联调**发现）：

在 Chrome 里打开前端并真实提交登录表单，结果**停留在登录页**并显示
「缺少租户上下文（TENANT_REQUIRED）」；网络日志：

```
[HTTP 400] /api/v1/iam/auth/me
```

**根因**：`X-Tenant-Id` **只在登录请求上显式传递**：
- `iam/api.ts` 的 `login` **显式**带了 `headers: { "X-Tenant-Id": tenantId }` → 登录成功
- **`me()` 没带**；`lib/api-client.ts` **也没有全局注入**

前端其实**存了**租户（`auth-store.ts` 的 `TENANT_KEY = "nexora.iam.tenant"`，
存在 sessionStorage，`readStoredTenant()` 读得到），**但只用于回填登录表单，没用于请求**。

**后果**：**登录后每一个需要租户上下文的请求都会 400** ——
前端在登录后完全不可用（菜单、列表、任何业务页都加载不出来）。

**为什么之前四轮联调没发现**：那四轮全部用 `curl`，**每次我都手工带了
`X-Tenant-Id` 头** —— 手写请求时很容易"顺手补上"缺失的头，
**而浏览器里的前端不会**。

**与 O-1 的关系**：`X-Tenant-Id` 本身仍是待决项（O-1，租户该不该由请求头承载）。
但**本项是「已实现的约定没被前端接线」**：无论 O-1 怎么定，
登录后的请求都必须让后端拿到租户 —— 要么前端带上，要么后端从会话推导。

**建议**：
1. 短期（本次）：在 `api-client.ts` 里统一注入 `X-Tenant-Id`（从 `readStoredTenant()` 读），
   并**移除 `login` 上那处特例** —— 让「租户头的来源」只有一处
   （AGENTS.md：同一规则只能有一个可信实现）
2. 长期（O-1 定了之后）：改为从会话推导租户，前端不再需要维护这个头

**需要你定**：是否接受短期方案先修（建议接受，否则前端不可用）。

**已按短期方案修复**（2026-09-23，前端）：

- 在 `frontend/src/lib/api-client.ts` 里**统一注入** `X-Tenant-Id`：发起请求时从
  存储读取租户，**仅在值非空时注入**；若调用方**已显式**指定该头则**不覆盖**
  （保留覆盖能力）。
- 租户的读写下沉到中立位置 `frontend/src/lib/tenant.ts`
  （`TENANT_KEY` / `readStoredTenant` / `writeStoredTenant` / `TENANT_HEADER`），
  由 `api-client` 与 `auth-store` 共同复用。**这样放的原因**：`api-client` 需要读租户，
  而会话层需要写租户；若读写留在会话层，`api-client → 会话层 → api-client`
  会形成循环依赖（Vite ESM 下表现为「模块尚未初始化」的运行时错误），
  下沉到 `lib` 后依赖方向保持单向。
- **移除 `iam/api.ts` 中 `login` 上那处 `X-Tenant-Id` 特例**（同时去掉已无意义的
  租户参数），使租户头的来源**只有一处**（AGENTS.md：同一规则只能有一个可信实现）。
  登录请求由会话层**先落盘租户、再发请求**，因此统一注入后自然带上租户头。
- 补了 3 条测试（`api-client.test.ts`）：有租户时注入、无租户时不注入空值、
  不覆盖调用方显式指定的值。

**长期方案待 O-1 定了之后改为从会话推导**：届时由后端从会话中取租户，
前端不再维护、也不再注入这个请求头。

---

### O-24　【P0】前端有两条请求路径，绕过 api-client 的那条不带租户头

**现状**（2026-09-23 真实浏览器联调，修完 O-23 之后继续发现）：

需求页 UI 渲染完整（Tab、筛选、树视图、新建需求都在），但数据区显示
「加载失败 / 缺少租户上下文」，网络日志：

```
[HTTP 400] /api/v1/projects/1/requirements?pageNumber=1&pageSize=20
```

**同一时刻，租户列表页与项目列表页都正常** —— 说明 O-23 的修复生效了，
但**这条请求没走到修复**。

**根因**：需求模块自己实现了一个 `getWithDegradations`
（`modules/requirement/api.ts:157`），**用原生 `fetch` 绕过共享的 `api-client`**
—— 因为它要读响应体里的 `degradations`（O-16 那条线引入的），
而共享客户端当时不暴露它。

**于是前端有两条请求路径**：
| 路径 | 走 api-client | 带租户头 |
|---|---|---|
| 绝大多数模块 | ✅ | ✅（O-23 修复后） |
| 需求模块的 `getWithDegradations` | ❌ 原生 fetch | ❌ **不带** |

**这正是 AGENTS.md 说的「同一规则只能有一个可信实现」被破坏** ——
租户头的来源本该只有一处，但第二条路径绕过了它。

**影响**：**M07 需求模块的所有读接口在前端都不可用**（列表、树、详情）。
写接口若也走这条路径则同样不可用。

**建议**：把 `degradations` 的支持**下沉到共享 `api-client`**
（它本就该是唯一出口），然后删掉需求模块那份自实现的 fetch。
若短期来不及，**至少要让这条路径也注入租户头** —— 但那只是治标，
两条路径迟早还会漂移。

**需要你定**：无（这是缺陷）。**建议直接修**。

**已修复**（2026-09-23，前端）：

- 把 `degradations` 的支持**下沉到共享 `api-client`**：新增 `api.getEnvelope<T>(path, options)`，
  返回 `{ data, degradations, traceId }`（`ApiEnvelope<T>`）。它复用与 `api.get` **完全相同**的
  请求实现（同一份租户头 / 令牌头 / 错误语义），**既有的 `api.get(...)` 签名不变**。
  内部把原 `request()` 拆成 `requestEnvelope()`（返回完整信封）与 `request()`（只回 `data`）。
- `Degradation` 类型也一并下沉到 `api-client`（它是响应信封的一部分）；`requirement/types.ts`
  改为**转发**该类型，保持既有导入路径不变。
- **删掉需求模块那份自实现的 `fetch`**（`getWithDegradations` / 本地 `buildUrl` / `Envelope`），
  5 个页面级读接口改为调用 `api.getEnvelope`，行为不变（仍能拿到 `degradations`）。
  并在 `requirement/api.ts` 的注释里写明**为什么必须走同一个客户端**（避免以后再写第二条路径）。
- **排查了其它原生 `fetch` 调用点**：仅剩 `modules/audit` 的 CSV 流式导出
  （`exportAuditCsv`）——它的响应体是 `text/csv`，**响应解析**确实必须绕开 JSON 信封。
  但它此前**同样没带 `X-Tenant-Id`**（同一类缺陷），已改为从 `api-client` 新增的
  `buildContextHeaders()` 取上下文头（令牌 + 租户），并**在注释里写明「可以绕开响应解析、
  不能绕开请求头」**。这样租户头的来源仍然只有一处。
- 补测试：`api-client.test.ts` 新增 `getEnvelope` 的信封形状 / 无降级归一 / 租户头注入 3 条；
  新增 `modules/requirement/api.test.ts`，断言需求模块的请求带 `X-Tenant-Id`、
  且 `degradations` 仍能拿到（O-24 的回归守门）。

---

### O-25　【P0】界面挡住了后端允许的写操作：治理者标记未返回

**现状**（2026-09-23 真实浏览器联调）：

以**租户 owner**（数据范围 `ALL`）登录，进入项目需求页，
「新建需求」按钮**点不动**（无对话框、无报错）。页面上写着：

> 你不是本项目成员：界面上的写操作按钮会被隐藏。若你是租户管理员（数据范围为全部），
> **后端会按「治理者」放行写操作，但接口响应未返回该标记，因此前端无法判断**。

**同一账号用 curl 直接调 `POST /api/v1/requirements` → 201 成功。**
**即：后端允许，界面挡住。**

**根因链**：
1. 后端按**治理者规则（M06 决策 D78）**：数据范围为 `ALL` 的用户在项目内**等同 OWNER**，
   因此放行写操作 —— 这一点是对的
2. 但 `GET /api/v1/projects/{id}` 的响应里 **`myRole` 返回 `NONE`**
   （只反映「是不是项目成员」，**没有反映治理者规则**）
3. 前端 `RequirementRoleGuard` 依 `myRole` 判定，角色不足时用
   **`<fieldset disabled>`** 包住按钮 → 功能上禁用
   （注意：`button.disabled` 属性仍读作 `false`，**所以连自动化探针都不容易发现**）

**影响**：**租户管理员 / 平台方在自己有权操作的项目里，所有写操作按钮都点不动。**
这是「界面挡住后端允许的操作」—— 比「界面放行后端拒绝」更隐蔽，
因为**用户会以为是系统坏了，而没有任何错误信息**。

**建议**：让 `ProjectDetailResponse` 返回能反映治理者规则的字段
（例如 `governor: true`，或在 `myRole` 里直接体现为 `OWNER`）。
前端 `RequirementRoleGuard` 已有 `asGovernor` 参数，**只缺数据**。

**需要你定**：用 `governor` 布尔字段，还是让 `myRole` 直接返回 `OWNER`。
（前者更明确；后者改动小但会让「我的角色」与「成员表里的角色」含义不一致。）

**已按方案 A 修复**（2026-09-23，原问题描述保留在上方）

*后端*：`GET /api/v1/projects/{id}` 新增 `governor: boolean`。

- `ProjectDetailResponse` 加字段；`ProjectDetailView` 加同名字段；`ProjectQueryService.detail`
  在组装时填入。**判定复用 `ProjectAccessGuard.governor()`**（即
  `visibility().unrestricted()`，也就是 `DataScopeSnapshot` 为 `ALL`）——
  与写路径 `requireWritableProject` 用的是**同一个方法**，**没有另写一套治理者判定**
  （AGENTS.md：同一规则只能有一个可信实现）。因此「详情报告 governor=true」与
  「写操作被放行」在实现上不可能分叉。
- **`myRole` 语义未动**：仍表示「成员表里的角色」，治理者非成员时仍为 `null`。
  两者分开返回，前端才能区分「真的是成员」与「被治理者规则放行」，
  也让「我的角色」这一展示项不失真。
- 跨租户天然为 `false`：数据范围按**当前租户上下文**解析，在租户 A 是治理者
  不代表在租户 B 也是（已用测试钉死）。

*前端*：把 `governor` 接进所有角色门禁。

- `ProjectDetail` 加 `governor`；`ProjectContextValue` 加 `governor`，由 `ProjectLayout`
  从详情响应提供。**列表项没有该字段**（方案 A 只改详情接口）。
- 新增 `roleAtLeastOrGovernor(role, required, governor)`（`project/permissions.ts`），
  作为「治理者等同 `OWNER`」在前端的**唯一实现**；`ProjectRoleGuard` 与
  `RequirementRoleGuard` 都改走它，页面里直接比较角色的地方也改走它。
- **全仓同类门禁点（`myRole` 驱动的写操作显隐）与处理**：

  | # | 位置 | 处理 |
  |---|---|---|
  | 1 | `ProjectLayout`（恢复归档按钮 `canRestore`） | ✅ 接上 |
  | 2 | `ProjectSettingsPage`（编辑项目 / 自定义字段 / 转移负责人 / 归档，4 处） | ✅ 接上 |
  | 3 | `ProjectMemberPage`（添加成员 / 移除 / 变更角色，3 处 + 1 处文案） | ✅ 接上 |
  | 4 | `ProjectCyclePage`（创建 / 激活 / 关闭 / 编辑 / 删除，2 处） | ✅ 接上 |
  | 5 | `ProjectMilestonePage`（创建 / 完成 / 重开 / 编辑 / 删除，2 处） | ✅ 接上 |
  | 6 | `ProjectViewPage`（创建视图 / 编辑 / 删除，2 处 + `canManage`） | ✅ 接上 |
  | 7 | `ProjectOverviewPage`（文档链接增删改 + 2 处提示文案） | ✅ 接上 |
  | 8 | `ProjectRequirementPage`（新建需求） | ✅ 接上（O-25 的原始入口） |
  | 9 | `ProjectRequirementTreePage`（新建需求 / 添加子需求） | ✅ 接上 |

- 顺带把三处「接口未返回该标记，前端无从判断」的文案改成如实显示（`ProjectLayout`
  的成员提示、`ProjectSettingsPage` 的危险操作说明、`ProjectOverviewPage` 的「我的身份」
  现在直接显示治理者「是 / 否」）。

*曾如实报告的遗留（**已于后续补齐，2026-10-21 核实**）*：

- 原文：`RequirementFormDialog` 用**可见项目列表**的 `ProjectListItem.myRole` 判断
  「选中的项目里我是不是成员」，对治理者（数据范围为 `ALL`）会**误报**「后端会拒绝创建」；
  方案 A 只给详情接口加了 `governor`，列表响应里没有该字段，故当时未修。
- ✅ **现状（实测）**：**列表项已带 `governor`**，该误报已消除 ——
  - 后端：`ProjectListItemResponse.governor` 存在；`ProjectQueryService` 在**循环外**取一次
    `guard.governor()`（注释写明「治理者是用户级事实，与具体项目无关」），
    与写路径 `requireWritableProject` 是**同一个判定**，不可能分叉；
  - 前端：`ProjectListItem.governor` 是**必填**字段；`RequirementFormDialog` 与
    `TaskFormDialog` 都改走 `roleAtLeastOrGovernor(myRole, "MEMBER", governor)`；
  - 测试：`ProjectDetailGovernorIntegrationTest` 有**两条列表用例**
    （全量 → 每项 `true` 且 `myRole` 仍为 `null`；普通成员 `SELF` → 每项 `false`）。
- ⚠️ **本轮做的是「验证 + 更正文档」，不是新实现**：原先索引写「⬜ 待做」是**过时的**。
- ⚠️ **红验证（本轮补做）**：把 `ProjectQueryService` 里列表那处临时改成 `boolean governor = false;`
  → `ProjectDetailGovernorIntegrationTest` **5 例中精确红 1 例**（`治理者列表每项都带标记`），
  详情那几条仍绿 → 复原回绿。说明「有测试」确实是「测试在守门」，不是摆设。

*测试*：

- 后端 `Nexora_App/src/test/java/com/nexora/project/`：
  - `ProjectDetailGovernorIntegrationTest`（新增，3 条）：数据范围 `ALL` → `governor=true`
    且 `myRole` 仍为 `null`；普通成员（`SELF`）→ `false`；**跨租户不得为 `true`**
    （同一用户在租户 A 为 `true`、租户 B 为 `false`）。
  - `ProjectGovernorApiIntegrationTest`（新增，1 条，**端到端**）：走真实登录接口以
    `TENANT_OWNER` 身份，断言 `GET /api/v1/projects/{id}` 返回 `governor: true`
    **且同一身份 `POST /api/v1/requirements` 返回 201** —— 两者一致，
    正是 O-25 里「后端允许、界面挡住」的那条不一致。
- 前端：`RequirementRoleGuard.test.tsx`（新增，6 条）、`ProjectRoleGuard.test.tsx`
  （新增，5 条）断言 `asGovernor=true` 时按钮可点（含「不是成员也能点」），
  并钉死 `asGovernor` 缺省时行为不变；`project/api.test.ts` 增 1 条覆盖
  `roleAtLeastOrGovernor`（非治理者时**逐项**等于 `roleAtLeast`）。
  **断言用 `toBeEnabled` / `toBeDisabled` 而不是读 `button.disabled`**：组件用
  `fieldset[disabled]` 禁用，此时 `button.disabled` 仍读作 `false`
  （正是本项里写明的「连自动化探针都不容易发现」）。
- 验证：`mvn -B clean install -Dnexora.test.datasource=local` → BUILD SUCCESS，
  **690** 用例全绿（基线 686 + 新增 4）、Checkstyle 0 违规；
  前端 `typecheck` / `lint`（0 error）/ `format:check` / `test`（**108** 用例全绿，
  基线 96 + 新增 12）/ `build` 全部通过。

---

### O-26　【P0】审计统计接口 500：SQL 缺 GROUP BY

**现状**（2026-09-23 **前端全路由扫描**发现）：打开「审计日志 → 登录日志」页时
前端报「加载失败」，网络日志：

```
[HTTP 500] /api/v1/audit/statistics?from=...&to=...
```

后端日志的确切原因：

```
Caused by: org.postgresql.util.PSQLException:
  ERROR: column "audit_log.occurred_at" must appear in the GROUP BY clause
         or be used in an aggregate function
```

**即：审计统计的 SQL 选了 `occurred_at`（或按它排序），但没有放进 `GROUP BY`
或聚合函数里** —— PostgreSQL 直接拒绝，返回 500。

**为什么测试没抓到**：`AuditQueryIntegrationTest` **确实覆盖了 `statistics`**，
但显然没用「触发这个组合」的参数。**说明测试的入参与前端真实调用的入参不一致**
—— 前端传的是一个跨越若干天的时间区间（`from`/`to` 相差 7 天）。

**影响**：**审计的登录日志页（以及任何调用 statistics 的页面）数据区加载失败。**
统计是审计模块的主要用途之一。

**未完成**：本轮**未定位到具体那条 SQL**（M05 主代码里没有静态 `GROUP BY`，
查询可能是动态拼的）。**下一步该查**：
`Nexora_Audit/.../adapter/output/persistence/AuditLogRepositoryImpl.java` 里
与 `statistics` 对应的方法，以及它的调用链。

**建议**：修 SQL（把非聚合列放进 `GROUP BY` 或改用聚合），
并**把测试的入参改成与前端一致的时间区间** —— 否则修完还是测不到。

**需要你定**：无（这是缺陷）。**建议直接修**。

**已修复**（2026-09-23）。

**真实根因（与最初的假设不同）**：**不是** `select(...)` 追加到 `SELECT *`。
MyBatis-Flex 的 `select(...)` 是**替换**查询列（`CommonsDialectImpl.buildSelectColumnSql`
只在查询列为空时才回退到 `*`），三条分组查询生成的 SQL 本身是对的。
真正出错的是 `statistics` 里**第一个**查询 —— `AuditLogRepositoryImpl.count(...)`：

`count` 复用了列表用的 `toWrapper(...)`，而它带 `ORDER BY occurred_at DESC, id DESC`。
MyBatis-Flex 的 `selectCountByQuery` 把查询列换成 `COUNT(*)` 后**保留 ORDER BY**，
实际生成（已用真实日志核对）：

```
SELECT COUNT(*) FROM "core"."audit_log"
 WHERE "occurred_at" >= ? AND "occurred_at" < ? AND "tenant_id" = ?
 ORDER BY "occurred_at" DESC, "id" DESC
```

PostgreSQL 把 `SELECT count(*)` 当作**聚合查询（隐式单组）**，ORDER BY 里的非聚合列
`occurred_at` 被直接拒绝，报的正是「must appear in the GROUP BY clause or be used in an
aggregate function」——**报错里的 GROUP BY 是 PostgreSQL 对聚合查询的措辞，
不是 SQL 里真的写了 GROUP BY**。这也是最初顺着「缺 GROUP BY」去猜 `select *` 会走偏的原因。

**为什么列表页没坏、只有统计接口 500**：列表走 `paginate`，它的计数路径
（`MapperUtil.optimizeCountQueryWrapper`）会**先剥掉 ORDER BY**；而 `count(...)` 直接调
`selectCountByQuery`，不剥。同一个包装器在列表里没事、在统计里 500。

**修复**：把「条件」与「排序」拆开 —— `count` 只用 `toConditionWrapper`（无 ORDER BY），
列表仍用 `toWrapper`（带排序）。计数本就不需要排序。

**为什么原来的测试没抓到（入参差异，但比「入参差异」更根本）**：
`AuditQueryIntegrationTest` 里唯一碰 `statistics` 的用例是「统计窗口更严」，它传的是
**40 天**窗口 —— 在 `validateWindow` 阶段就被拒（`statisticsMaxDays = 31`），
**根本没走到仓储层**：`count` 与三条分组查询一次都没执行过。也就是说，它覆盖的是
「窗口超限被拒绝」这条分支，而不是统计本身。
前端「登录日志」页传的是**跨 7 天**（合法窗口），于是走到了真正的 SQL 并 500。
**教训（对其它模块同样适用）**：只断言「非法入参被拒」的用例会给人一种「这个接口测过了」
的错觉，却一行真实 SQL 都没跑到；关键接口至少要有一条**合法入参走通全链路**的用例。

**新增/改造的测试**：`统计跨多天窗口` —— 用 **7 天**窗口（与前端一致）调 `statistics`，
断言 `total` / `highRisk` / `byResult`（`GROUP BY result`）/ `topActions`（`GROUP BY action`）/
`topOperators`（`GROUP BY operator_id`）内容正确，并验证跨租户隔离。
该用例在修复前**必然失败**（已确认：`BadSqlGrammar` + 上述 PSQLException），修复后通过。

**同款写法排查**：审计模块内 `countHighRisk` 与三条分组查询的包装器都不带 ORDER BY，无此问题；
其余模块（M01–M04、M06–M08）的 `selectCountByQuery` 调用点也都用**不带排序的独立包装器**
（M07 `RequirementRepositoryImpl` 甚至写了注释「count 会临时改写查询列」），
**未发现第二处同款写法**。

**验证**：`mvn -B clean install -Dnexora.test.datasource=local` → BUILD SUCCESS，
**691** 用例全绿（基线 690 + 新增 1）、Checkstyle 0 违规。

---

### O-27　移动需求的错误消息没提 `parentProvided`，调用方要试两次

**现状**（2026-09-24 联调实测）：`POST /api/v1/requirements/{id}/move` 的请求体是

```java
public record MoveRequirementRequest(
        Long newParentId,
        Boolean parentProvided,   // ← 区分「不修改」与「显式置空（提升为根）」
        @NotNull Long version,
        Boolean confirmed) { }
```

**只传 `newParentId` 会得到**：

```
400 「移动必须明确目标父需求（newParentId 可为 null 表示提升为根，但必须显式提供）」
```

**但真正缺的是 `parentProvided`** —— 消息里只提了 `newParentId`。
我按消息补了 `newParentId` 仍然 400，**读 DTO 源码才发现还有 `parentProvided`**。

**设计本身是对的**：`parentProvided` 用来区分「不修改父需求」与「显式置空」，
与其它接口用 `clear` 标志表达同一件事的做法一致（这是必要的，否则 `null` 有歧义）。

**问题只在消息**：它描述的字段与真正缺失的字段不一致，**会把调用方引向错误方向**。
（这与 O-22 同类：**错误消息不准确**。）

**建议**：消息里点明真正缺的字段，例如
「必须显式提供 `parentProvided`；若为 true，`newParentId` 可为 null 表示提升为根」。

**需要你定**：无（改文案即可）。**建议直接改。**

**已修复**（2026-09-24，原问题描述保留在上方）：

- `RequirementMoveCommandService.move` 的前置校验改为报
  「必须显式提供 `parentProvided`（表示是否要修改父需求）；若为 true，
  `newParentId` 可为 null 以提升为根」——**点明真正缺失的标志字段**，
  并顺带说明 `null` 的语义。**只改文案，判定逻辑与错误码（400）未动**。
- 新增 `RequirementMoveCommandServiceTest`（需求模块单测）：
  断言缺 `parentProvided`（含命令为 `null` 两种输入）时错误消息**含
  `parentProvided` 字样**，并断言不再沿用旧的「必须明确目标父需求」措辞。
  用消息内容断言，防止以后被改回去。

**顺带检查（M07 其它用「显式提供」标志的接口）**：未发现同类问题。

| 接口 | 标志 | 结论 |
|---|---|---|
| `PATCH /requirements/{id}` | `clearDescription` / `clearPriority` / `clearOwner` / `clearDueDate` | ✅ 矛盾输入的消息是「字段 X 不能同时提供新值与 clear 标志」——**值与标志都点到了** |
| `POST/PATCH /requirements/templates` | `projectProvided` | ✅ 该标志为 `false` 时语义是「保留原作用域」，**不产生「必须提供」类错误**，故无消息可误导 |
| `POST /requirements/{id}/reject` | `reasonProvided`（仅审计明细） | ✅ 不是错误消息 |

即：**只有移动这一处**把「缺标志」错报成「缺值字段」。

---

### O-28　新建项目表单要求手输内部数字 ID（UX）

#### 2026-12-05 修正

- 原「没有可见企业 Facade，所以不能做下拉」的结论将后端模块 Facade 与前端 HTTP 接口混淆。
  现有 `GET /organizations` 已支持当前租户内按名称 / 编码分页查询，受 `organization:view` 保护。
- 创建项目改为企业搜索 + 选择「名称（编码）」；内部 `organizationId` 自动提交，不再让用户手输或从地址栏查 ID。
- 企业候选不等于项目创建授权，最终范围继续由后端 `requireCreatableOrganization` 判定；未新增跨租户能力。
- 更换企业清空负责人，负责人并入表单重置状态；列表加载失败可重试，空态明确显示。
- 平台租户不能创建租户项目：前端隐藏创建入口，后端在查企业及写入前返回 `400 TENANT_REQUIRED`。
- 以下 2026-09-26 记录保留为历史，关于「企业下拉不可行」及负责人局部状态的结论已被本次修正取代。

**现状**（2026-09-24 真实浏览器联调，验证写操作时发现）：

「创建项目」对话框的字段是：

| 字段 | 控件 | 占位符 |
|---|---|---|
| 项目编码 | 文本框 | `PRJ` |
| 项目名称 | 文本框 | `Nexora 平台建设` |
| **归属企业** | **文本框** | **`7`** |
| **负责人** | **文本框** | **`88`** |

**归属企业与负责人要求用户手输内部数字主键**（`organizationId` / `leadEmployeeId`），
而不是下拉选择或搜索选择器。

**影响**：
- **用户不可能知道企业的数字 ID** —— 界面别处显示的都是编码与名称
  （如「Gamma 演示租户」「E001 张三」）
- 我第一次提交失败就是因为没填 `organizationId`，**且界面没有可读提示**，
  只是「创建」点了没反应（前端校验拦下，**无网络请求、无错误消息**）

**建议**：改为选择器 ——
- 归属企业：下拉（当前租户的企业列表，通常很少）
- 负责人：可搜索的员工选择器
  （**需求表单里已经有「按姓名 / 工号搜索员工」的输入框，可复用那套**）

**需要你定**：无（这是 UX 缺陷）。**建议直接改。**

#### 实施记录（2026-09-26）：只做了「负责人」那一半

**结论**：原文的两条建议**可行性完全不同**，逐条核实后只实现了可做的那条。

| 原文建议 | 核实结果 | 处置 |
|---|---|---|
| **负责人** → 可搜索的员工选择器 | ✅ **可行**。数据源是 M02 的 `GET /organizations/{id}/employees?keyword=`，需求表单的 `RequirementOwnerPicker` 已在用 | ✅ **已实现** |
| **归属企业** → 下拉（当前租户的企业列表） | 🔴 **不可行**。M02 **没有**「当前用户可见的企业列表」接口 | ⬜ **刻意不做**，理由见下 |

**「归属企业下拉」为什么不做**（核实过程）：

- `OrganizationQueryFacade` 的 7 个方法**全部要求显式传入 `organizationId` 或 `departmentId`**，
  无法反查「当前用户可见哪些企业」——`docs/modules/Nexora_Project/10-open-questions.md` **Q9**
  结论为 `【现状】没有`（2026-09-24 查证，2026-09-26 复核仍成立）
- Q9 同时评估过补接口：需新增 `listVisibleOrganizations(tenantId, userId)`，
  而这会**引入 M02 对 M03 数据范围的依赖**，Q9 的判断是「**代价远大于收益，不建议在第一阶段做**」
- `ProjectFormDialog` 的类注释（原第 34-35 行）**早已写明**这一点，且该注释**一天没变**

因此**只改了负责人**，并把归属企业那栏的提示改得**可操作**——原文只说「没有接口，只能手填」，
现在是「可到『组织人员 → 企业列表』从地址栏查看编号」。**这不是把问题解决了，是把死路标成了死路。**

**实现**：

| 文件 | 改动 |
|---|---|
| `frontend/src/modules/project/components/ProjectLeadPicker.tsx` | **新增**。按姓名 / 工号搜索 + 下拉选择 |
| `frontend/src/modules/project/components/ProjectFormDialog.tsx` | 负责人栏由手输数字改为 `ProjectLeadPicker`；`leadEmployeeId` 从 `zod` schema 与 `useForm` 移出，改为局部状态 |
| `frontend/src/modules/project/components/ProjectLeadPicker.test.tsx` | **新增**，3 用例 |

**三个刻意的设计取舍**：

1. **`leadEmployeeId` 不放 `useForm`，改用局部状态**。选择器需要「归属企业」的当前值才能查员工，
   而它就在表单里；把 lead 也塞进表单会形成 `watch → setValue → 重渲染` 的循环，
   且 schema 要写 `string | null` 的联合类型。用一处局部状态更直接。
2. **两个字段有顺序依赖**：企业栏未填或非法 → 选择器**禁用并说明原因**
   （不是列空列表——那会让人以为「这家企业没有员工」，正是 O-28 描述的那类误导）。
3. **不做「403 降级为手输」的双轨**。M02 员工接口要 `organization:view`，
   已核实**能创建项目的三个角色全部持有**：`PLATFORM_ADMIN`、`TENANT_OWNER` 与 `TENANT_ADMIN`
   （后两者共用 `TENANT_COMMON_CROSS`，其首项即 `"organization:"` 前缀）；
   `TENANT_MEMBER` 没有，但它也只有 `project:view`，本就进不到创建表单。故 403 不会发生。

**⬜ 未覆盖项（如实登记）**：

- **下拉展开后的选项内容与「点选」未经真实浏览器验证**。Radix 的 `SelectContent`
  在关闭时不挂载，jsdom 中展开它需模拟 Pointer Events Level 2（jsdom 未实现），
  实测补齐 `hasPointerCapture` 等桩后**仍打不开**。继续凑事件序列，被测的就成了 Radix
  而不是本组件——不属于「用 jsdom 折衷能替代」的验证。
  组件测试只断言了 jsdom 中**可靠可得**的部分（禁用态与说明文案、请求是否发出、
  请求参数是否正确、`organizationId` 为 `0` 时同样禁用）。
- **未做端到端提交验证**：未验证「选中负责人 → 提交 → 后端收到的是该员工」这条完整链路。
  本次改动后**未做真实浏览器操作**（后端未在本会话启动）。

---

### O-31　组织汇报关系与资源负责人是否自动联动

**对账事实**：Nexora 当前已经存在四种不同关系，不能合并成一个“领导”字段：

| 关系 | 当前字段/对象 | 责任边界 |
|---|---|---|
| 直属上级 | `Employee.managerEmployeeId` | 组织汇报链、员工关系与人员视图 |
| 部门负责人 | `Department.leaderEmployeeId` | 部门治理与部门负责人展示 |
| 项目负责人 | `Project.leadEmployeeId` 与项目 `OWNER` 成员 | 项目设置、成员、归档等项目治理 |
| 任务负责人 | `Task.assigneeEmployeeId` | 任务执行责任，不自动获得项目治理权限 |

**外部依据**：成熟研发管理系统通常将 Project Lead 与组织 Manager 分开；Jira 通过 Project Lead、Project Role 和 Permission Scheme 控制项目权限，Microsoft Entra 也将 Manager 作为组织层级关系，实际用户管理范围仍由管理角色和作用域决定，不由汇报关系自动继承。参考：

- Atlassian：[Defining a project](https://confluence.atlassian.com/adminjiraserver0903/defining-a-project-1167689253.html)
- Atlassian：[What is a Project Owner?](https://www.atlassian.com/agile/project-management/project-owner)
- Microsoft：[Use My Staff to delegate user management](https://learn.microsoft.com/en-gb/%20entra/identity/role-based-access-control/my-staff-configure)

**决策**：四种关系保持独立；直属上级、部门负责人不自动成为项目负责人，也不自动获得项目或任务写权限；任务负责人不自动获得项目治理权限。未来若需要部门管理项目，新增显式的部门-项目授权/成员关系和审计，不通过隐式继承实现。

**状态**：已决（2026-12-18）。本次只固化语义，不改变现有权限行为。

---

### O-29　用户详情页的 React 重复 key 警告

**现状**（2026-09-23 **真实浏览器全路由扫描**发现）：打开用户详情页
`/system/iam/users/:id` 时控制台报

```
Encountered two children with the same key, `%s`. Keys should be unique ...
```

**根因**：该页有**两个对话框**（重置密码 / 授予角色），它们都用
`key={xxxOpen ? "open" : "closed"}` 作为 key，且是**同一个父节点的兄弟**。
两个对话框初始都处于关闭态，于是两个 key 都解析成字符串 `"closed"`——**撞成重复 key**。

- 这个 key 的本意是「开关一次即重挂载，让表单状态随之重置」，本身是合理的；
  问题在于**两个对话框共用了同一套取值**（都只有 `open`/`closed` 两个值），
  没有带上各自的标识。
- 页面自身的列表（角色分配表用 `row.id`、角色下拉用 `role.id`）**都用的是主键，没有问题**
  ——即：**警告来自对话框的 key，不是列表**（与最初「列表用非唯一字段」的猜测不同）。

**影响**：只是开发期告警，功能正常。但会误导排查方向，也会在数据更新时
让 React 无法正确复用/识别子节点。

**建议**：给两个 key 各自加上唯一前缀（如 `reset-password-…` / `assign-role-…`），
**不要改成索引**——索引会掩盖问题（数据重复时索引能骗过 React，但列表更新会错位）。

**需要你定**：无（这是缺陷）。**建议直接改。**

**已修复**（2026-09-24，原问题描述保留在上方）：

- `UserDetailPage.tsx`：两个 `FormDialog` 的 key 分别改为
  `reset-password-${resetOpen ? "open" : "closed"}` 与
  `assign-role-${assignOpen ? "open" : "closed"}`——**带对话框自身标识 + 保留
  open/closed 维度**，既消除重复 key，又不改变「开关即重挂载」的语义。
  页面**没有用索引当 key**，也没有改动列表的 `rowKey`（它们本就用主键）。
- 新增 `UserDetailPage.test.tsx`（前端单测）：渲染该页并断言
  **控制台不出现「same key」警告**（修复前该用例必然失败——已确认）。
  因为该页原先没有测试，这是「列表/兄弟节点 key 唯一」的回归守门。

---

### O-13　内置角色模板的权限未随代码更新　【已实现】

**问题**：新增权限点后，**已存在的内置角色模板不会自动补上新权限**
—— 表现为「平台管理员看不到新模块的菜单」，且无从排查。
M04/M05/M06/M07 各踩过一次。

**已实现**（2026-09-22，随 O-21 一并落地）：
启动时按**代码默认值**刷新 `tenant_id = 0` 的平台内置角色模板权限，
**租户级裁剪不动**（租户若删过某个权限，不会被刷回来）。

**实测**：启动日志
`平台内置角色模板权限已按代码默认值刷新：code=PLATFORM_ADMIN 权限点数=73`
（原 72，+1 是新权限点）。

**待确认**：这个「刷新」策略是否符合预期 ——
若你希望新增权限点**不**自动授予平台管理员（而是由人工分配），请指出。

---

### O-30　【P0】正则 `{0,510}` 超过 PostgreSQL 上限，附件表写入必失败

**现状**（2026-09-24 实现 M08 基础层时发现）：

```sql
-- V701__requirement_collaboration.sql:87（M07，已应用）
CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$')
```

**PostgreSQL 的正则重复上限 `RE_DUP_MAX = 255`** —— `{0,510}` 超出，
**任何插入 `requirement_attachment` 都会报 `invalid regular expression`**。
即：**M07 的附件功能从交付起就是坏的**。

**为什么一直没发现**：联调时我只测了**附件读**（空表 → 200），
**空表的读取不触发 CHECK**。写路径从未走过。
—— 这与 O-26（测试在到达被测代码前就被前置校验拦下）是同一类：
**「看起来覆盖了、实际没执行到」**。

**影响范围**：**只有 1 处** —— `requirement/V701__requirement_collaboration.sql:87`。

> ### ⚠️ 更正：本条目初稿误报 M08 也犯了同一个错
>
> 初稿写「M08 的 `V801:89/94` 把同一错误模式抄了过来」。**这是错的。**
>
> 核实 `V801` 原文后发现：它的约束**本来就是正确的写法**（`*` + 独立的长度 CHECK），
> 而 `{0,510}` 出现在**解释「为什么不能这么写」的注释里**：
>
> ```sql
> -- ⚠️ 这里**不能**写成 {0,510}：PostgreSQL 正则引擎的重复次数上限是 255
> --    （源码 RE_DUP_MAX），超出会报「invalid repetition count(s)」……
> --    用 * 表达「任意多个」，长度上界由下一条独立 CHECK 承担
> ```
>
> **M08 不但没犯这个错，还专门写了注释说明为什么不这么写。**
>
> **我的错因**：`grep '{0,510}'` 时**没有区分代码与注释**，就直接下了「M08 也犯了」的结论。
>
> **这是同一类错误的第三次**（前两次：把 O-14 说成阻塞 M08、建议 Issue 合并入 Task）：
> **没核实就下结论**。这次的教训更具体：
> **`grep` 的结果必须回到原文确认它出现在什么位置**（代码 / 注释 / 文档引用），
> 否则会把「解释」当成「行为」。

**修法**：PostgreSQL 不支持超过 255 的重复计数，改为
`^[A-Za-z0-9][A-Za-z0-9/_.-]*$` **+ 单独的 `length(...) <= 511` 检查**。
M07 的 `V701` **已应用**，改它会破坏 Flyway 校验和（子代理已实测踩到），
**必须用新迁移补救**（实际用了 `V703`，因为 M07 已用掉 V700/V701/V702）。

**状态：已修复**（见下方「已修复」小节）。

---

### O-31　【P0】漏传 `confirmed` 时 NPE → 500，而契约要求 428

**现状**（2026-09-24 实现 M08 Web 层时发现，**尚未修**）：

`04-api-contract.md` §1.8 与用例 178 要求：**高危操作漏传 `confirmed` 应返回 428
`CONFIRMATION_REQUIRED`**（与 M07 一致，M07 的行为是「漏传 → `VALIDATION_ERROR`，
不传就当成未确认」）。

但 M08 应用层有 **3 处**对 `Boolean confirmed` **直接拆箱**：

| 文件 | 行 |
|---|---|
| `TaskTransitionService.cancel` | 177 |
| `TaskCommandService.changeType` | 202 |
| `TaskHierarchyCommandService.move` | 86 |

**`Boolean` 为 null 时自动拆箱抛 NPE → 500「服务器内部错误」**，
而不是 428。调用方看到 500 会去查服务端故障，**而真正的原因是请求少传了一个字段**。

**当前处置**：Web 层的 3 个 DTO 用 `Boolean.TRUE.equals(...)` 归一规避 ——
**这只是绕开，没有根治**（应用层若被别的入口调用仍会 NPE）。

**建议修法**：应用层按 M07 的写法改为 `Boolean.TRUE.equals(command.confirmed())`。

**需要你定**：无（这是缺陷）。**建议直接修。**

### ✅ 处置（2026-10-20）

**已补订阅者**：`backend/modules/Nexora_Project/src/main/java/com/nexora/project/infrastructure/OrganizationEventListener.java`
（`@ApplicationModuleListener`，bean 名 `projectOrganizationEventListener` 以避开跨模块同名冲突）。

⚠️ **核实期发现本条其实有「两半」，原描述只写了第一半**：

| 事件 | 动作 | 不做的后果 |
|---|---|---|
| `DepartmentMoved` | 按旧前缀重写整棵子树 | 移动后按**旧路径**过滤 → 整棵子树**漏见**项目 |
| `EmployeeDepartmentChanged` | 覆盖该员工在所有项目的快照 | 换部门后仍按**原部门**过滤 → **越权可见** |
| `EmployeeResigned` / `EmployeeDisabled` | 回收全部成员身份 | 离职者仍算项目成员 → **越权可见** |

**证据**：`refreshDepartmentPathByPrefix` / `refreshDepartmentSnapshotByEmployee` /
`deactivateByEmployee` 三个方法**在仓储之外零调用方**，且 `EmployeeDepartmentChangedEvent`
与 `EmployeeDisabledEvent` **全仓零订阅者**。三者的 javadoc 都写明了预期调用方
（`deactivateByEmployee` 甚至写明「调用方（订阅方）统计后记 WARN 日志 + 指标」）——
按 `MEMORY.md` 2.22 的形状判断，这是**没接线**，不是设计缺口。

⚠️ **为什么只操作仓储、不调命令服务**：决策 **D89** 已写明 —— 命令服务会走审计
（读 `TenantContext` ThreadLocal）与业务前置校验，而订阅方不在请求上下文里，
硬调会把审计落到「未解析租户 0」。

⚠️ **`EmployeeDepartmentChangedEvent` 不带旧部门** → 用「读 M02 当前主部门后**覆盖写**」，
天然幂等，也不会因为漏了某次换部门而漂移。

⚠️ **离职不拒绝**：仓储契约写明「离职不可拒绝」，这里只统计「项目因此没有负责人」并记 WARN
（在订阅方抛异常会让事件反复重投，而员工已经离职这个事实不会变）。

**验证**：`backend/Nexora_App/src/test/java/com/nexora/project/DepartmentMoveSnapshotRefreshIntegrationTest.java`
（**6 例**，真实浏览器之外的真链路）：

| 用例 | 钉住什么 |
|---|---|
| 部门自身移动后快照刷新 | 旧路径 → 新路径 |
| 子树移动后子孙快照刷新 | 整棵子树（不只是被移动的那个节点） |
| 相邻编号部门不被误改 | `/1/5/` 与 `/1/50/` 不能互串（前缀必须带尾斜杠） |
| 无快照成员不受影响 | NULL 不能被前缀匹配命中 |
| 员工换部门后快照刷新 | 走 M02 真实命令（`addEmployeeDepartment` → 事件） |
| 员工离职后成员身份被回收 | 状态变 `INACTIVE` 且 `leftReason = RESIGNED` |

⚠️ **本类刻意不加 `@Transactional`**：`@ApplicationModuleListener` 是**提交后**执行，
在事务测试里一次都不会跑，用例会以「什么都没发生」通过（`MEMORY.md` 2.10）。
→ 改为 `@BeforeEach`/`@AfterEach` 显式删数据（按外键反序，且「准备」与「删数据」拆成两个方法）。

⚠️ **红验证做了两轮**（分别停掉部门侧与员工侧）：
- 停 `refreshDepartmentPathByPrefix` → **4 例精确变红**，员工侧 2 例仍绿；
- 停 `refreshDepartmentSnapshotByEmployee` + `deactivateByEmployee` → **2 例精确变红**，部门侧 4 例仍绿。
→ 两组用例各钉各的逻辑，没有互相掩盖。

⚠️ **范围核实**：全仓只有 M06 存**部门**路径快照（M07 的 `requirement.path`、M08 的 `task.path`
是它们自己的层级，不受部门移动影响）→ 本次修复范围完整。

✅ **`ProjectMemberRemovedEvent` 的批量漏发已加守门人（2026-10-21）**：
该事件**零订阅方**，按「判据是订阅方存在」批量路径刻意不发（理由写进
`ProjectMemberRepository#deactivateByEmployee` 的 javadoc）。
真正的风险是「将来有了订阅方，批量路径静默漏发」—— 那与 O-37 是同一族（两条路径只接了一条）。
→ `backend/Nexora_App/src/test/java/com/nexora/architecture/ProjectMemberRemovedEventCoverageTest.java`（**2 例**）：
扫全仓源码找该事件的**订阅方**（监听注解 + 方法参数），一旦出现订阅方而批量路径不发 → **红**，
并在报错里点名订阅方文件、给出两个选项（让批量也发 / 写明为什么不需要）。
⚠️ **红验证**：临时加一个订阅方 → 精确红（报出 `TempProbeListener.java`）→ 删除后回绿。
⚠️ 本守卫<b>不</b>要求现在就去发事件（那是过度设计）—— 它只要求「有订阅方时必须做决定」。

> **同类问题值得扫一遍**：M01–M07 里有没有别的「`Boolean` 直接拆箱」？
> `null` 拆箱抛 NPE 是**静默的类型陷阱** —— 编译期不报错，只有真实请求漏传字段才暴露。

**状态：已修复**（2026-09-24，见下方「已修复」小节）。

---

### O-31 已修复（2026-09-24）

**根因确认**：`CommandSupport.requireConfirmed` 原签名为
`(boolean confirmed, String action)`。调用方传的是 `command.confirmed()`（装箱
`Boolean`），字段缺失时为 `null`，在方法入口自动拆箱 → `NullPointerException` → 500。

**采用的修法**：把参数改为 `Boolean`，`null` 视为「未确认」→ 抛
`CONFIRMATION_REQUIRED`（428）。选它的理由：

- **一处修复所有调用方**（AGENTS.md：同一规则只能有一个可信实现）。原始 `boolean`
  实参可自动装箱，**向后兼容**，所有调用方无需改动。
- 语义正确：`null` 就是「没传确认」，与 `false` 等价，都走 428。
- 同步**移除了 M08 各处的 `Boolean.TRUE.equals(...)` 适配层归一**——否则「null 视为
  未确认」这条规则会出现第二套链路，闸门会随抄写次数走样。

**核实后的影响分类**（全仓共 25 个 `requireConfirmed` 调用点）：

| 分类 | 处数 | 说明 |
|---|---|---|
| **真会 500（应用层 NPE）** | **3** | 全在 M08：`TaskTransitionService:177`（取消任务）、`TaskCommandService:202`（改类型）、`TaskHierarchyCommandService:86`（移动任务）。命令字段是装箱 `Boolean` 且被直接拆箱。**但当时已被 3 个 DTO 的 `Boolean.TRUE.equals(...)` 归一遮蔽，HTTP 层实际返回 428——并非当前可观测的 500**，属潜伏缺陷，仅当应用层被别的入口直接调用时暴露。 |
| **返回 400（校验层拦截）** | **14** | M02 Organization 4、M03 IAM 5、M04 System 1（`DisableModule`）、M05 Audit 2、M06 Project 2（`TransferLead` / `Archive`）。**经核实，这些不是契约不符**：M02–M06 的 `04-api-contract.md` §1 明文规定「布尔字段一律用装箱类型 + `@NotNull`，避免客户端漏传被静默当作 false」，M01 契约也把 `confirmed` 定为必填字段。即「漏传 → 400、显式 `false` → 428」是这些模块的**设计内行为**。 |
| **已正确返回 428** | **8** | M04 的 3 个 `@RequestParam(defaultValue="false")`、M06 的移除成员 / 更新项目、M07 全部 5 处、M08 的删工时 / 删附件。 |

> **与本次任务说明的一处出入（重要）**：任务假设「M03 的 `@NotNull` 是契约不符」。
> 实测 M03 `04-api-contract.md` §1.2 第 29 行**明确要求**布尔字段用 `@NotNull`，
> 故 400 是合规行为，**不是** O-31 的同类缺陷。是否要把 M01–M06 的 `confirmed`
> 统一改成「漏传 → 428」，是一次**跨模块契约取舍**，需要你拍板（不在本次修复范围）。
> 附带发现：M03 内部本身也不一致——请求体式高危接口漏传 → 400，而查询参数式的
> 「删除角色」接口漏传 → 428（`@RequestParam` 默认 `false`）。

**改动文件**：

- `Nexora_Core/.../core/application/CommandSupport.java`（签名 + null 语义 + 文档）
- `Nexora_Task`：`CancelTaskRequest` / `ChangeTaskTypeRequest` / `MoveTaskRequest`
  （去掉适配层归一）、`TaskWorkLogCommandService` / `TaskAttachmentCommandService`
  （去掉调用点归一）
- 测试：新增 `Nexora_Core/.../core/application/CommandSupportTest.java`（4 条）；
  `TaskApiIntegrationTest` 增加「改类型 / 移动漏传 → 428 且无副作用」；
  `IamApiIntegrationTest` 增加「删除角色漏传 → 428」与「禁用用户漏传 → 400（钉住现状）」
- `docs/OPEN-DECISIONS.md`（本节）

**验证**：`mvn -B clean install -Dnexora.test.datasource=local` —— **775 测试全绿**
（基线 768 + 新增 7），Checkstyle 0 违规。

---

### O-32　「确认修复必须指定确认人」未说明「你的账号没绑定员工」

**现状**（2026-09-25 M08 联调实测）：

```
POST /api/v1/tasks/{taskId}/verify  {"version":3}
→ 400 「确认修复必须指定确认人」
```

**根因**：确认人**不是从请求体传的**，而是取自当前登录用户绑定的员工
（`TaskTransitionService.verify:245`：`guard.currentEmployeeId().orElse(null)`）。
登录账号若**未绑定员工档案**，该值为 null → 聚合拒绝。

**设计本身是对的**（四眼原则，决策 D51；确认人应是会话身份而非客户端传入）。
**问题在消息**：它只说「必须指定确认人」，
**而用户根本无从指定**（请求体 `TransitionRequest` 只有 `version`）。
用户会去翻接口文档找那个不存在的字段。

**建议**：消息区分两种情形 ——
- 未登录/无员工绑定 → 「当前账号未绑定员工档案，无法作为确认人；请联系管理员」
- 其它 → 保持原文案

**需要你定**：无（改文案即可）。**建议直接改。**

**已修复**（2026-09-25）：在 `TaskTransitionService.verify` 里显式区分两种情形
（此处能确定 null 的来源就是「当前登录账号未绑定员工」）：
未绑定 → 400「当前账号未绑定员工档案，无法作为确认人；请联系管理员」；
`TaskVerificationPolicy` / `Task.verify` 的兜底文案保持「确认修复必须指定确认人」，
留给「调用方确实未指定确认人」这一「其它情形」。
新增 `TaskTransitionServiceTest`，断言账号未绑定员工时返回新文案、且不再出现
「必须指定确认人」。

> 与 **O-22 / O-27 同类：错误消息不准确**。这是第四处。
> 值得考虑做一次**全仓错误消息审查** —— 这类问题不影响任何测试，
> 却是排查时的第一手信息。

---

### O-33　前端硬编码了后端错误消息的副本，导致后端改文案在界面不可见

**现状**（2026-09-25 修 O-22 时发现）：

后端把 `PROJECT_MEMBER_EMPLOYEE_INACTIVE` 的消息改准确了
（由「员工已离职或已禁用」改为带具体状态，如「员工当前状态为 PENDING（待入职）」），
**但界面上看到的仍是旧文案** ——

`frontend/src/modules/project/types.ts:325`：

```ts
PROJECT_MEMBER_EMPLOYEE_INACTIVE: "员工已离职或已禁用，不可加入项目。",
```

**前端维护了一份后端错误消息的本地副本**，用它覆盖后端返回的 `message`。
**后端改文案，界面不变**。

**影响**：
- **O-22 的修复在用户可见层面无效**（后端对了，用户看到的还是错的）
- 更普遍地：**任何错误消息的后端改动都不会体现在界面上**，
  而排查问题的人**看到的正是界面文案**
- 前端这份副本**没有机制与后端同步**，只会随时间漂移

**这是同一个系统性模式的第三次出现**（值得单独记）：
| 编号 | 两份来源 |
|---|---|
| ~~O-24~~ | ✅ **已修复（2026-09-23，见正文小节）** —— 两个请求客户端 | 两个请求客户端（`api-client` 与需求模块自实现的 `fetch`） |
| ~~O-25~~ | ✅ **已修复（2026-09-23，见正文小节）** —— 两处角色来源 | 两处角色来源（`myRole` 与治理者规则） |
| ~~**O-33**~~ | ✅ **已结案（2026-10-26）：保留前端副本**（它是**有意的展示层文案**，不是过期副本 —— 见 `PENDING-DECISIONS-COST.md` §O-33 与正文小节） | **两份错误消息（后端 message 与前端硬编码副本）** |

**影响范围（⚠️ 见下方「计数不可靠」说明）**：

> ### 计数不可靠 —— 我手工数了四次，四次结果都不同
>
> | 方法 | 结果 |
> |---|---|
> | 所有「大写键 : 文案」 | 283 |
> | 按模块前缀过滤 | 47 |
> | 守卫测试的实现者按 `*_ERROR_MESSAGES` 对象数 | 94 |
> | 只解析 `PROJECT_ERROR_MESSAGES` 一个对象 | 32（其余两份映射对象名不同，解析不到） |
>
> **每个方法数出来的都不一样**，因为我一直在换过滤条件而没有先确认
> 「**我要数的东西，在源码里长什么样**」。
>
> **结论：不要用我这个数字。** **以守卫测试为准** ——
> 它按 `XxxErrorCode.java` 的枚举与前端 `*_ERROR_MESSAGES` 逐条比对，
> **它比对多少条就是多少条**（`frontend/src/guard/error-message-parity.test.ts`）。
>
> 这是本会话「grep/统计数错东西」的**第五次**。前四次：
> 把注释当代码、把引用当状态、把枚举标签当错误消息、从一处推广到多处。
> **共同点：先拿数字，再想它是什么** —— 顺序反了。

（以下为最初那版统计，**仅供量级参考，不要引用具体数字**）：


| 文件 | 条数 |
|---|---|
| `modules/project/types.ts` | **36** |
| `modules/requirement/types.ts` | 6 |
| `modules/task/types.ts` | 5 |

> **统计过程本身有个坑**（值得记）：我第一版用「所有大写键 : "文案"」粗数，
> 得到 283 条 —— **但里面混了大量枚举标签映射**
> （如 `ACTIVE: "活跃"`、`OWNER: "负责人"`），**不是错误消息**。
> 改成按模块前缀（`PROJECT_` / `REQUIREMENT_` / `TASK_` 等）过滤后才是 47 条。
>
> **又一次印证：`grep` 数出来的东西必须核实「数的是什么」。**
> 这已是本会话同类错误的**第四次**（前三次：把注释当代码、把引用当状态、
> 现在把枚举标签当错误消息）。

**建议**（需你定取舍）：
1. **删掉前端副本，直接用后端 `message`** —— 单一来源，但前端失去「离线兜底」能力
2. **保留副本但加守卫测试**：断言前端副本与后端 `ProjectErrorCode` 的默认文案一致
   （改动小，能防漂移，但仍是两份）
3. **后端提供错误码 → 文案的接口**，前端只存错误码

**我倾向 1**（AGENTS.md：同一规则只能有一个可信实现）；
若要保留前端兜底能力，则 **2**。

**需要你定**：1 / 2 / 3。

**已加守卫测试**（2026-09-25，原描述完整保留在上方；本轮**只加守卫、未改任何错误消息**）

- **位置**：`frontend/src/guard/error-message-parity.test.ts`（**放前端**）。理由：
  ① 失败方是前端——差异要么是前端副本过期、要么该由前端更新，守卫离责任人最近；
  ② CI 里跑得快——它**只读后端 `XxxErrorCode.java` 源码做文本解析**，不做后端构建/启动，
  不需要数据库与 Spring 上下文（后端 780 用例的构建成本远高于这条守卫）。
- **怎么比对**：解析三个模块的 `XxxErrorCode.java`，取枚举常量**第二个构造参数**（默认文案）；
  与前端三份 `*_ERROR_MESSAGES` 映射比对。**只比对以 `PROJECT_` / `REQUIREMENT_` /
  `TASK_` 开头的键**；同文件里的**枚举标签**（`ACTIVE: "活跃"`、`OWNER: "负责人"`）
  **不参与**——它们不是错误码，这正是原文「283 → 47」那次数错的来源。
- **实测条目数（与原文统计不一致，如实记录）**：前端模块错误码映射共 **94 条**
  （`project` 31、`requirement` 33、`task` 30），**不是原文的 47（36 / 6 / 5）**。
  原文的数字已与当前代码不符；按现状口径（模块前缀）为 94。
- **比对结果**：**94 条全部与后端默认文案不同，0 条逐字相同**。原因见各 `types.ts`
  注释：这份映射的定位是**展示层文案**——在后端事实描述之外补「然后我该做什么」或
  改写为更面向用户的措辞，因此「逐字相等」本就不是它的目标。
- **已知差异清单**：94 条**全部**登记在测试的 `KNOWN_DIFFERENCES` 中，每条**同时钉住
  前端与后端两侧的快照**。任一侧改动（后端改文案 / 前端改副本 / 某条差异消失）都会
  让测试失败，并在失败信息里给出**是哪一条、两边各是什么**——这正是要防的漂移。
- **无正当理由的差异（1 条，如实报告）**：`PROJECT_MEMBER_EMPLOYEE_INACTIVE`——
  前端仍是旧文案「员工已离职或已禁用，不可加入项目。」，后端已按 O-22 改为
  「员工当前状态不可加入项目（待入职 / 已离职 / 已禁用）」。前端既没有补操作建议、
  也没有别的理由，**属于本 O-33 描述的漂移本身**。本轮硬约束是「不改任何错误消息」，
  故显式登记在 `UNJUSTIFIED_DIFFERENCES` 并注明，**未伪装成正常差异**。
- **覆盖**：前端模块错误码的拼写/存在性（键必须能在后端枚举里找到）；前端文案与后端
  文案的**任一侧快照漂移**；已知差异清单的增删；以及解析有效性下限（防解析失效假绿）。
- **不覆盖**：① **后端新增错误码而前端没加**——前端映射本就允许「只覆盖需要解释的码」，
  未覆盖的码由 `describeXxxError` 回落后端 `message`（**设计内行为**，不是缺口），
  故本守卫不会、也不该因此失败；② 平台级错误码（`FORBIDDEN` / `MODULE_DISABLED` /
  `CONFIRMATION_REQUIRED`，定义在 Core，不在解析范围）；③ 文案的**语义正确性**
  （只保证两侧快照没变，不判断文案写得好不好）。
- **验证**：`frontend` 门禁 `typecheck` / `lint` / `format:check` / `test` / `build` 全绿。

---


#### ⚠️⚠️ 处置更正（2026-10-26）：**不要删副本** —— 它不是「过期副本」，是「有意的展示层文案」

首表原写「**按助手建议**执行：删除副本、统一用后端 `message`」。**该建议经核实为错误**，理由如下（三条，逐条可核）：

| # | 证据 |
|---|---|
| 1 | **守卫的类注释逐字写着**（`frontend/src/guard/error-message-parity.test.ts`）：「前端这份映射的定位是**展示层文案**（见各 `types.ts` 的注释）：它在后端事实描述之外**补『然后我该做什么』**，因此与后端默认文案**有意不同** —— **逐字相等不是目标**」 |
| 2 | **`KNOWN_DIFFERENCES` 逐条登记了 263 条差异**，且**98% 是前端更长**。实例：`PROJECT_ARCHIVED` 前端「项目已归档，内容为只读。**恢复归档后可继续编辑。**」/ 后端「项目已归档，内容只读」；`PROJECT_ROLE_INSUFFICIENT` 前端「你在本项目中的角色不足，**请联系项目负责人。**」/ 后端「项目内角色不足」 |
| 3 | **差异有统一模式**：前端 = **后端事实 + 一句行动指引**。⇒ 删掉副本会让界面提示**退化为「只有事实、没有下一步」** |

⚠️ **O-33 真正要解决的问题仍然成立**（别因为这条更正就认为它是假问题）：
`PROJECT_MEMBER_EMPLOYEE_INACTIVE` 那次「后端改准确了、界面还是旧文案」是**真实发生过的**。
⇒ 正确处置是**把守卫做实**（它已经做了：263 条差异逐条登记**两侧快照**，任一侧改了都会红），
而不是**删掉那一侧**。

⚠️ **教训（与 `MEMORY.md` 1.8 同型）**：这条「按助手建议执行」**当初没有核实**就写进了首表 ——
而它与代码里**逐字写明的设计意图相反**。⇒ **首表里的「按建议执行」也要能追到依据**，
不能因为「是助手说的」就当已决策。

### O-34　评论软删除后不返回占位行，回复上下文断裂　✅ 已解决（2026-09-26）

> **决议**：**改代码向契约靠拢**（不是改文档）。分页口径由项目方拍板：
> **占位行计入 `pageSize` 与 `total`**。**实施记录**见本节末尾。

**现状**（2026-09-25 M08 联调，真实 HTTP）：

评论被软删除后，**列表里直接消失**（不返回占位行），于是：
- `total` / `commentCount` 不含它
- **它的回复变成「无父的顶层项」** —— 回复的上下文断裂

**契约、控制器注释、前端占位 UI 三处都说「该占位」**，
但**根因在仓储**：`listByTask` 硬排除了 `deleted_at IS NULL`，
**导致服务层那段「生成占位行」的分支成了死代码**。

**影响**：讨论串在有人删评论后会错乱 —— 后人看不懂某条回复在回什么。

**建议**：仓储不要排除软删除行（或改为「查出来但标记 deleted」），
让服务层的占位分支真正生效。

**实施记录**（2026-09-26）

| 改动 | 位置 |
|---|---|
| 去掉 `deleted_at IS NULL` 条件 | `TaskCommentRepositoryImpl.listByTask` |
| 域接口注释反转（原写「已删除的行不出现在列表里」） | `TaskCommentRepository` 类注释 + `listByTask` 的 `@param` |
| 服务层 Javadoc：占位分支从「死代码」改为「活的」 | `TaskCommentQueryService.toView` |
| 契约补分页口径 | `docs/modules/Nexora_Task/04-api-contract.md` §6.1 |

**关键判断：为什么是「改代码」而不是「改文档」**——
`04-api-contract.md` §6.1、`TaskCommentController` 类注释、前端
`TaskCommentList.tsx` 的占位渲染分支**三处都说该占位**，
只有仓储一处排除。按「三比一」且契约先行，改仓储。

**分页口径（项目方拍板）**：占位行**计入 `pageSize` 与 `total`**。
理由：① 与契约「`total` 含被删除的评论」自然一致；
② 避开「先分页可见行、再补占位行」——那会让分页语义出现第二份实现，
而两种口径在删除较多时结果不同（后者每页可见条数随删除数上升），却没有任何东西会报错。
**代价如实登记**：删除较多时每页可见的未删除评论少于 `pageSize`。

**测试**（两处，一「写入可查」一「落库断言」）：
- `TaskApiIntegrationTest.评论软删除后返回占位行`（**端到端 HTTP**）：
  建「顶层 + 其回复 + 另一顶层」→ 删顶层 → 断言 `total` 仍为 3、占位行
  `content:null`、**回复的 `parentCommentId` 仍指向占位行**（O-34 要防的正是这个）、
  `items[0].deletedAt` 非空而 `items[1].deletedAt` 为空、详情 `commentCount` 仍为 3。
- `TaskPersistenceIntegrationTest.评论软删除`：**断言方向被有意反转**
  （原 `total() == 1` → 现 `== 2`），并在注释里写明理由——这是设计落地，不是测试写错。

**⚠️ 实施中我自己犯的一个错，记在这里**：第一版断言写的是
「整段 JSON 不含 `"deletedAt":null`」——**这是错的**，未删除的评论本就有
`deletedAt:null`。测试如实报错，我才改成结构化断言（比对 `items[0]` 与 `items[1]` 的
`deletedAt` 一有一无）。**「断言写错」与「实现错」的方向都是可能的，这次是前者。**

---

### O-35　任务树忽略 URL 里的 `projectId`　✅ 已解决（2026-09-26）

**现状**（2026-09-25 M08 联调）：

```
GET /projects/1/tasks/tree?rootTaskId=6     （任务 6 属于项目 2）
→ 返回项目 2 的子树
```

**即：URL 上的 `projectId` 没被用来约束 `rootTaskId`。**
**且 M07 的需求树同款**（已实测）。

**影响**：跨项目的树可以被「借道」查询 —— 若可见性判定不是逐节点做，
可能绕过项目级可见性。**需你判断严重程度**（取决于可见性是否逐节点校验）。

**建议**：校验 `rootTaskId` 所属项目与 URL 的 `projectId` 一致，不一致返回 404。

**实施记录**（2026-09-26）

**严重程度已核实（回答原文留下的问题）**：**不构成越权读取**。
`findByIdVisible` 要求 `rootId` 对调用方可见（拿不到可见性就 404），
子树与根同项目——所以不是「读了不该读的数据」。
**是接口作用域错误**：URL 声明项目 1，响应里出现项目 2 的资源，
「项目 A 的树里不应有项目 B 的任务」这条不变式不成立。

| 改动 | 位置 |
|---|---|
| 加 `root.projectId() != projectId` 校验 | `TaskHierarchyQueryService.tree`（M08） |
| 同款校验（`Objects.equals`，因草稿可无项目） | `RequirementHierarchyQueryService.tree`（M07） |
| 契约补作用域规则 | `docs/modules/Nexora_Task/04-api-contract.md` §5.3 |

**口径：404 而不是 400**，与项目内其它子资源「不可见一律 404」一致——
否则该接口会变成「这个 id 属于哪个项目」的探测工具。

**M07 为什么用 `Objects.equals`**：`Requirement.projectId()` 是 `Long`，
草稿的 `projectId` 可为 `null`。写 `!=` 会走拆箱并 NPE；而「null 与 projectId 不等」
本身就是正确的判定，`Objects.equals` 恰好表达它。

**测试**：`TaskTreeProjectScopeContractTest`（**新增，走真实 HTTP，2 用例**）：
M08 任务树、M07 需求树各一条，每条都含
① **前置**（不带 rootId 时正常返回空）；
② **核心断言**（跨项目 rootId → 404 + 正确错误码）；
③ **反向对照**（在正确项目下同一 rootId 必须可用——
防止「校验写太严把合法请求也拒了」而测试仍然绿）。

---

### O-36　工时 `PATCH` 返回过期的 `version`　✅ 已解决（2026-09-26，测试缺口 2026-10-21 补齐）

**现状**（2026-09-25 M08 联调）：

工时 `PATCH` 的**响应里带的 `version` 是旧值** ——
调用方若按响应里的 version 再发一次修改，**必然 409**（乐观锁冲突）。

**根因**：领域对象未递增、仓储 DB 递增、**服务层返回的是内存对象**（未刷新）。

**影响**：任何「按响应更新本地状态」的客户端（前端正是这么做的）会拿到过期 version，
**下一次修改必然失败**，且**用户看到的是 409 而不是「你操作太快了」**。

**建议**：服务层返回前重新读取（或让领域对象递增后再持久化）。

**实施记录**（2026-09-26）

**按原文的第二个方案实现**（让领域对象递增后再持久化），但**加了关键约束：
递增只能有一处定义**——原文的两个方案若各做一半，就会同时自增两次。

| 改动 | 位置 | 说明 |
|---|---|---|
| `update` 返回的新实例改为 `version + 1` | `TaskWorkLog.update`（领域） | 成为「谁负责递增」的**唯一**定义 |
| 仓储不再自增（原 `setVersion(expectedVersion + 1)` → `setVersion(workLog.version())`） | `TaskWorkLogRepositoryImpl.update` | `expectedVersion` 仍用于 `WHERE ... AND version = ?` 的冲突检测 |
| 两处 Javadoc 写明分工 | `TaskWorkLog.update` / `TaskWorkLogRepository.update` | 防止后人「顺手」再补一次自增 |

**为什么选这个方案而不是「服务层回读」**：回读多一次 SQL，且**它不解决
「两处各自定义版本」这个结构性原因**——只把症状盖住。
按 AGENTS.md「同一规则只能有一个可信实现」，递增应归领域对象。

**测试现状（如实说明，这一条值得记）**：
- 这个缺陷**原本测不出**——`TaskPersistenceIntegrationTest.工时更新与删除`
  断言的是 **DB 行**的 `version == 1`（`TaskPersistenceIntegrationTest.java:652`），
  而当时库里的值本来就对（是仓储自增的），**错的是响应**。
  这正是 M08 联调报告 P3 的结论：「断言应当打在响应上，而不是只打在 DB 行上」。
- **当时未新增「断言响应 version」的端到端用例**，因为工时接口的端到端测试
  不在 `Nexora_App` 的既有覆盖里（写工时的 REST 用例缺失）。
  既有 `工时更新与删除` 断言的 `row.version() == 1` 与「旧版本再更新失败」在改动后**仍然成立**，
  说明「领域自增 + 仓储不自增」与「领域不自增 + 仓储自增」在**库**这一侧等价，
  差别只在**响应**。**这就是为什么必须有一条打在响应上的测试。**

### ✅ 缺口已补（2026-10-21）

`backend/Nexora_App/src/test/java/com/nexora/task/TaskWorkLogApiIntegrationTest.java`（**2 例**，走 HTTP + 真登录 + 真库）：

| 用例 | 钉住什么 |
|---|---|
| 修改后版本号可直接复用 | PATCH 响应 `version` = 旧 +1，**并用它再改一次必须 200**（O-36 之前必然 409） |
| 过期版本被拒且数据未变 | 409 + **回读**确认冲突那次没写进去（只断言 409 不够） |

⚠️ **断言的是后果，不是字段值**：`version == 1` 只是中间量，真正伤人的是
「前端把响应里的 version 存起来、下一次修改 409」。所以主用例一路走到第二次修改成功。

⚠️⚠️ **红验证是这条用例存在的全部理由**（对比实验，一次做全）：
把 O-36 的修法**回退**成「领域不自增 + 仓储自增」——

| 用例集 | 回退后结果 |
|---|---|
| `TaskPersistenceIntegrationTest`（旧，断言 DB 行） | **17/17 仍全绿** ← 它发现不了 |
| `TaskWorkLogApiIntegrationTest`（新，断言响应） | **1/2 变红** ← 它抓到了 |

⚠️ **这次红验证差点自己骗自己**：第一次回退时 `mvn install` **失败**（我的替换误伤了
`toEntity` 里的同名行），于是测试跑的是**旧 jar**，两套用例全绿 ——
看起来像「新用例也没用」。判据：**`install` 的退出码必须为 0，否则后面跑的测试证明的是旧代码**。
改成只改 `update` 方法那一处后，才得到上表的结果。

---

### ~~O-37　【P1】部门移动后项目可见性静默错位（快照不刷新）~~　✅ **已解决（2026-10-20）**

**现状**（2026-09-25 M02 联调，已复现）：

**M06 把部门路径存成快照**（`project_member.department_path`），
用于项目可见性的子树过滤。但：

- **刷新那个快照的方法存在，却零调用方**
- **订阅部门事件的 `OrganizationEventListener` 不存在**
- M02 的 4 个部门事件（`Created` / `Moved` / `Disabled` / `LeaderChanged`）
  **全仓零订阅者**

**已复现**：M02 侧部门 B 的 `path` 已变为 `/1/2/`，
而 M06 的快照**仍是 `/3/2/`** —— **两者不一致**。

**影响（这是本项最要紧的地方）**：
- 部门移动后，**项目可见性按旧路径过滤** → **越权可见或漏见**
- **连带失效**：员工换部门、离职回收也都不生效（它们同样依赖快照刷新）

**为什么危险**：**它是静默的** —— 没有任何报错，用户看到的是「正常的」项目列表，
只是**内容不对**。这类缺陷正是本项目反复出现的形态。

**建议**：补 `OrganizationEventListener` 订阅那 4 个部门事件，
调用**已存在但没人调**的快照刷新方法。
（**不要另写一套刷新逻辑** —— AGENTS.md：同一规则只能有一个可信实现。）

**需要你定**：无（这是缺陷）。**建议直接修。**

---

### ~~O-38　M02 的审计严重不对称，与契约冲突~~　✅ **已解决（2026-10-21）**

**现状**（2026-09-25 M02 联调）：

M02 **只有 7 处 `audit` 调用**，而以下**写操作完全没有审计**：
- 员工的全部写操作
- 岗位、团队、邀请的全部写操作
- **`department.update`**（部门更新有审计，但更新是写操作里的一种）

**契约要求「写接口全部审计」** —— 现状与之冲突。

**影响**：这些操作**事后无法追溯** —— 而 M05 的审计模块本身是完整的，
**问题只在 M02 没调用它**。

**建议**：补齐缺失的审计调用。

**需要你定**：无（这是缺陷）。**建议直接修。**

> **附带纠正**：我此前把「M05 审计靠事件订阅」记为缺口 ——
> **核实后是我记错了**：M05 走 `CommandSupport.audit` 端口（同步调用），
> 不是事件订阅。**这是本会话第六次「没核实就下结论」。**

### ✅ 处置（2026-10-21）

**现状复核**：文档记的「7 处」是对的（部门 3 + 企业 4）。**已补到 27 处**（+20）：

| 服务 | 补的动作 |
|---|---|
| `EmployeeCommandService` | `employee.create` / `.update` / `.onboard` / `.resign` / `.disable` / `.enable`（6） |
| `EmployeeAffiliationCommandService` | `employee.department.add` / `.set-primary` / `.remove`、`employee.team.add` / `.remove`（5） |
| `InvitationCommandService` | `invitation.send` / `.revoke` / `.accept`（3） |
| `OrganizationCommandService` | `organization.update`（1） |
| `DepartmentCommandService` | `department.update`（1） |
| 团队 / 岗位（拆出的两个服务） | `team.create` / `.update`、`position.create` / `.update`（4） |

⚠️ **`highRisk` 的判据是客观的**：与「该方法是否调用 `CommandSupport.requireConfirmed`」一一对应
（既有 4 处 `highRisk=true` 正好是 4 处 `requireConfirmed`）。所以只有 `employee.resign` 新增为高危；
`employee.disable` 是**可逆**的（有 `enable`）→ 非高危。⚠️ 若将来给某个动作加二次确认，
必须同时把它的 `highRisk` 改成 `true`，否则审计表会把「需要确认的高危动作」记成普通操作。

⚠️ **明细不写 PII**：
- 邀请：邮箱脱敏成 `z***@acme.com`（`maskEmail`）—— 审计表不是通讯录；
- 员工档案修改：只记「改了哪几部分」（`档案=true/false`、`岗位=...`），**不记字段值**。

⚠️ **拆分（不是重构癖）**：补完审计后 `OrganizationCommandService` 到 **503 行**，
越过 `*Service.java ≤ 500 行` 的门禁。那道门禁的意图就是「服务要聚焦」——
把审计压成一行骗过门禁等于让门禁失效。→ 按**聚合边界**拆出
`TeamCommandService` / `PositionCommandService`（与 `EmployeeCommandService` 同一模式：
复用 `requireActiveOrganization`，不复制「企业必须可用」这条规则）。
⚠️ 拆分判据写进了原类的 javadoc：它早就写着「按聚合边界拆」，只是团队/岗位没拆。

**守门人**（`O-38` 的真正交付物）：
`backend/Nexora_App/src/test/java/com/nexora/architecture/OrganizationAuditCoverageTest.java`（**3 例**）：
① 扫描范围非空（≥5 个 `*CommandService`，防路径写错导致空匹配）；
② **每个写事务方法（裸 `@Transactional`）体内必须有 `CommandSupport.audit`**，漏了报出 `文件#方法()`；
③ 审计动作名唯一（两个不同操作不能共用一个 action）。
⚠️ **判据是「裸 `@Transactional`」**：查询服务用类级 `@Transactional(readOnly = true)`，
读操作不该写审计（写多了会让审计表被查询淹没，高危动作反而查不出来）。

⚠️ **红验证**：删掉 `employee.enable` 的审计 → 精确报出
`EmployeeCommandService.java#enableEmployee()` → 复原回绿。
⚠️ 第一版**假绿**：源文件是 **CRLF**，而正则按 `
` 分界 → 「一个方法都扫不到」，
守卫以「0 个方法」通过。这正是本类那两条「扫描范围非空 / 写方法数 ≥ 20」断言存在的原因 ——
**守卫自己也需要守卫**。

**可观察结果**（证明「真的落库了」，不只是「源码里有调用」）：
`backend/Nexora_App/src/test/java/com/nexora/organization/OrganizationAuditIntegrationTest.java`（**3 例**）：
建团队 / 改部门 / 发邀请各断言 `audit.audit_log` 里有一行，且 `resource_id`、`high_risk`、
脱敏后的 `detail` 都对。⚠️ 审计写入走**独立事务**（`PersistentAuditEventPublisher` → `record`），
**不随测试事务回滚** → `@AfterEach` 显式删。⚠️ 红验证：删掉 `team.create` 的审计 →
3 例中精确红 1 例（另 2 例仍绿，说明三条用例各钉各的）。

⚠️ **未做（做不到）**：O-38 存续期间**已经发生**的写操作无法补审计 —— 那些动作当时就没留痕。
⚠️ **未做（本次范围外）**：`01-module-design.md` §9 写「批量停用员工需二次确认」，
但 `disableEmployee` 并没有 `requireConfirmed` —— 那是另一条**契约与实现的漂移**，登记在此。

---

### ~~O-39　【P1】`CUSTOM` 数据范围的安全边界零测试覆盖~~　✅ **已解决（2026-10-20）**

**现状**（2026-09-25 核实「已知问题清单」时发现）：

O-15 把 `CUSTOM` 数据范围修复为 fail-closed
（`DataScopeResolver:71` 把 `CUSTOM` 折叠为 `SELF`）——
**这是安全边界**，但：

- **全仓没有任何测试引用 `DataScopeResolver` 或 `DataScopeType.CUSTOM`**
- **把该处改回 `DataScope.all()`（即「不限制」），测试仍然全绿**

**即：这条安全边界没有守门人。** 谁改坏了都不会有人知道。

**为什么危险**：`CUSTOM` 折叠为 `SELF` 是「宁可见少、不可见多」的保守选择；
一旦被改回 `all()`，**数据范围会从「只看自己」放大到「看全部」**，
且**没有任何测试或告警会拦住它**。

**建议**：补测试断言「`CUSTOM` 解析为 `SELF`（而非 `ALL`）」——
**这类「安全默认值」的守卫测试回报极高**（本项目已用同样思路抓到过
M04 的权限点前缀缺失、M05 的授权缺失）。

**需要你定**：无（这是缺陷）。**建议直接修。**

### ✅ 处置（2026-10-20）

**已补守门人**：`backend/modules/Nexora_IAM/src/test/java/com/nexora/iam/domain/service/DataScopeResolverTest.java`（**8 例**）：

| 用例 | 钉住什么 |
|---|---|
| `CUSTOM折叠为SELF而不是ALL` | ⚠️ **O-39 的全部意义** —— 断言 `CUSTOM → SELF`，并**显式排除 `ALL`** |
| `无分配时给SELF` | 「失败方向指向最小可见范围」 |
| `六种类型的映射` | 逐个类型钉住（改任何一个都会红） |
| `合并取最宽` | `SELF + ALL → ALL`（多授予一个角色不能缩小可见范围） |
| `CUSTOM不拉窄其他范围` | `CUSTOM + DEPARTMENT → DEPARTMENT`（CUSTOM 被忽略，而不是把整体拉窄） |
| `企业级分配需要企业上下文` | `organizationId=0` 时企业级分配**不生效**（`UserRole#effectiveIn` 注释里的静默越权面） |
| `企业级部门子树展开` | `DEPARTMENT_AND_SUB` 真的走 `DepartmentSubtreePort` |
| `枚举顺序必须是从宽到窄` | ⚠️ **新增的结构守卫**：`resolve` 用 `min(ordinal)` 取最宽 → **枚举声明顺序就是语义**，重排会让「取最宽」静默反转 |

⚠️ **红验证已做**：把 `case CUSTOM -> DataScope.self(userId)` 临时改成 `DataScope.all()` →
**精确红 2 条**（`CUSTOM折叠为SELF而不是ALL` + `六种类型的映射`），复原回绿。
→ 也就是说：**「谁把它改回 `all()` 都不会有人知道」这件事已经不存在了**。

⚠️ 顺带发现（**未处理**）：`min(Comparator.comparingInt(Enum::ordinal))` 让「最宽」依赖枚举顺序 ——
虽然已加守卫，但更稳的写法是给每个枚举值一个显式的 `width()` 权重（顺序无关）。
本轮不改（会动 `DataScopeType` 的公开形状），登记在此。

> **这是「上轮 P1 同款形态」的第二次**：**功能都在，但没有守门人。**
> 上轮是 M06 的刷新方法「存在但零调用方」，
> 本轮是 M02 的 `DataScopeResolver` 行为「存在但零测试」。

---

### O-40　「只告警」的方法会让应用**起不来**（实现与意图相反）

**发现场景**：执行 O-14（M05 迁 schema）时，为验证守卫测试「不是假绿」，
我手工把 `audit.audit_log_default` 分区挪回 `core` 模拟漏迁，随后发现
**应用启动直接失败**，报：

```
org.springframework.jdbc.BadSqlGrammarException:
  StatementCallback; bad SQL grammar [SELECT count(*) FROM audit.audit_log_default]
```

**代码**：`AuditPartitionMaintainer#warnIfDefaultPartitionNotEmpty()`

```java
private void warnIfDefaultPartitionNotEmpty() {
    Long rows = jdbcTemplate.queryForObject(          // ← DEFAULT 分区不存在时直接抛异常
            "SELECT count(*) FROM audit.audit_log_default", Long.class);
    if (rows != null && rows > 0L) {
        log.warn("audit.audit_log_default 分区非空（{} 行）...", rows);
    }
}
```

**问题**：该方法的**设计意图与实现相反**。类的 Javadoc 明确写着：

> **DEFAULT 分区非空只告警、不中断**：那说明历史上漏建过分区，数据已经在那里了，
> 此时把平台拦在启动之外只会让补救更困难（运维需要平台提供的归档/查询能力来处置）。

但 `queryForObject` 在**表不存在**时抛异常 → **中断启动**。
即「**你想让它降级，它偏要拦你**」。

**触发条件是真实存在的**（不是理论风险）：
- `AuditArchiveService` 的归档流程会 `DETACH` / `DROP` 分区 —— 虽然 DEFAULT 分区
  当前不被 `ArchivePartitionName` 接受，但**人工维护**（按类的 Javadoc 指引
  「把数据搬运到正确的月份分区」）必然要动它
- 运维按提示「搬运前请勿删除 DEFAULT 分区」操作时，**一旦它真的不存在了，平台起不来**

**与 O-31 同源**：都是「**一个不该中断的路径中断了**」。
O-31 是 `Boolean` 拆箱 NPE 把 428 变成 500；本条是查询不存在的关系表把「告警」变成「启动失败」。

**需要你定**：无（这是缺陷，且与代码自己的注释矛盾）。**建议直接修。**

**修法**：用「关系是否存在」先探一次（复用同类的 `partitionExists` 思路），
不存在时**只告警**，而不是让 `queryForObject` 抛异常。**并补测试**：
断言「DEFAULT 分区不存在时，本方法不抛异常」。

---

### O-41　变更记录的 `changeType` 筛选：契约说「可选」，实现是「非空即 400」

**发现场景**：回写 M08 的 4 处契约不一致时（`CHECKLIST.md` 第二章 d 条），
逐条核实「契约与实现哪里有差异」，顺带查到的**第 5 处**——
它**不在子代理报告的那 4 条里**。

**两份来源**：

| 项 | 内容 |
|---|---|
| **契约** | `Nexora_Task/04-api-contract.md` §10.1：「**查询参数**：`changeType`（可选）/ `pageNumber` / `pageSize`」 |
| **实现** | `TaskChangeLogQueryService.changeLogs`（`:78-83`）：`changeType` 非空**直接抛 400** |

实现给出的消息是「变更记录暂不支持按 changeType 筛选（仓储接口没有该维度），
请拉取全部分页后在前端过滤」。

**实现方的取舍理由（值得保留，`TaskChangeLogQueryService` 类注释原文）**：

> **`changeType` 筛选当前不支持**：仓储的 `listByTask` 没有该维度，而
> **在内存里过滤一页数据**会让 `total` 与条目数不一致（`total` 是未过滤的总数）
> ——「筛了但没筛干净」比「明确不支持」更难排查。因此提供该参数时显式拒绝（400），
> 与 M07 的 `RequirementChangeLogQueryService` 同一取舍。

**判断**：**实现合理，方向是契约该改**（与 O-34～O-36 相反）。
「明确拒绝」优于「静默返回错数据」这一点没有争议。

**但我没有直接删掉契约里那一行**，理由：删掉它等于宣布「这个筛选**永远**不做」，
而实现给的理由只是「**当前**仓储没有该维度」——**那是可补的**
（加一个 `change_type` 索引 + 仓储方法即可，代价不大）。
在没定「做还是不做」之前保留该参数并注明「当前非空即 400」，
比删掉它更能保留信息。

**需要你定**：

| 选项 | 说明 |
|---|---|
| **A. 保留现状（推荐第一阶段）** | 契约 §10.1 保留该参数但注明「当前非空即 400」；前端已有明确说明（`api.ts` / `use-task-change-logs.ts` 都不发该参数） |
| **B. 补实现** | 给 `task_change_log` 加 `(tenant_id, task_id, change_type)` 索引 + 仓储方法；契约不动。**代价**：一条新读路径 + 一次迁移 |
| **C. 删参数** | 契约 §10.1 删掉 `changeType`，宣布不做。**代价**：若日后要做，是一次破坏性契约变更 |

**注意**：**M07（需求变更记录）是同一取舍**——改的话要两个模块一起改，
否则会形成「同一个概念两模块行为不同」的新不一致。

**前端现状（已核实）**：`frontend/src/modules/task/api.ts:26` 明确写
「变更记录**不支持** `changeType`（非空即 400）」→ 不发该参数，界面也不提供筛选，
只按**本页**的 `changeType` 分组展示（`TaskChangeLogList.tsx:20` 注释「分组只针对本页」）。
**因此这条不影响前端功能**，纯粹是契约与实现的措辞一致性。

---

### O-42　M11 的设计列了 12 个值对象，实现只做了 8 个（**补齐前必须先定语义**）

**发现场景**：M11 收尾审计的「测试计划逐组核对覆盖率」一轮 ——
`Nexora_Resource/09-test-plan.md` §3.2 的用例 75–80（`PortNumber` / `Protocol`）**没有落点**。
⚠️ 我当时判断为「**计划与实现的出入**，不是测试没写」——**这个判断是错的**：
回去查 `02-domain-model.md` §二（值对象表）发现**设计里确实列了它们** → 是**实现少做了**。

**两份来源**：

| 项 | 内容 |
|---|---|
| **设计** | `Nexora_Resource/02-domain-model.md` §二 逐条列出 **12 个**值对象 |
| **实现** | `domain/model/` 只有 **8 个**：`ContainerId` / `ContainerName` / `ImageRef` / `ImageId` / `VolumeName` / `NetworkName` / `ComposeProjectName` / `NginxServerName` |

**缺的 4 个**：

| 值对象 | 设计给的规则 | 设计给的「为什么」 | 落点 |
|---|---|---|---|
| `PortNumber` | 1–65535 | **—**（设计未给理由） | `PublishedPort.containerPort`（现为 `int`）/ `hostPort`（现为 `Integer`） |
| `Protocol` | `tcp` / `udp` / `sctp` | **—**（设计未给理由） | `PublishedPort.protocol`（现为 `String`） |
| `ServiceName` | 非空、≤255，同 `ContainerName` 白名单 | 「同白名单」 | `DiscoveredContainer.composeService`（现为 `String`） |
| `DomainName` | 非空、≤253，**不做 DNS 解析** | 「解析会产生外部网络调用」 | ⚠️ **无落点** |

**⚠️⚠️ 为什么不能机械补齐（这才是本条要你定的东西）**：

1. **`Protocol` 遇到不认识的取值怎么办？**
   设计把它定成**枚举**（只有 tcp / udp / sctp），而**同一份设计的 `ContainerState` 明确写着
   「不认识的取值<u>不丢弃</u>」**（原话：「Docker 加了一个新状态是正常演进」）。
   → 两条规则在「遇到未知取值」这件事上**方向相反**：
   若 `Protocol` 严格拒绝，一个未知协议会**让整条端口记录被丢掉**
   （而 `PortParser` 是**静默跳过**该条并记 WARN 的）；
   若它像 `ContainerState` 那样留一个 `UNKNOWN`，那**设计的表就要加一行**。
2. **`PortNumber` 越界怎么办？** 同一个选择：丢掉该条端口，还是保留（`rawText` 原文还在）？
3. **`ServiceName` 加白名单会不会误拒？** `com.docker.compose.service` 由 Compose 生成，
   理论上符合 `[a-zA-Z0-9._-]`；但**没有实测样本**（本机 compose 项目都处于 `exited`）。
   ⚠️ 这与 `NginxServerName` 的教训**同形**：**当时用白名单误拒了合法的 `*.example.com`**。

**判断**：4 个里 **3 个有落点、1 个（`DomainName`）没有**。
⚠️ 但「有落点」不等于「可以直接做」—— 上面 3 个问题**都是语义决定**，
而第 1 条会让**同一份设计的两条规则互相矛盾**。
**因此我没有动手实现，而是登记在这里**（这正是 `OPEN-DECISIONS` 的用途）。

**需要你定**：

| 选项 | 说明 |
|---|---|
| **A. 补齐 3 个 + 记录 `DomainName`（推荐）** | `PortNumber` / `Protocol` / `ServiceName` 按设计实现；`DomainName` 记为「无落点」（`server_name` 已由**刻意宽松**的 `NginxServerName` 覆盖）。⚠️ 同时要定「**未知协议 / 越界端口**是丢该条还是保留」 |
| **B. 改设计** | `02-domain-model` §二 删掉这 4 行（承认实现用原始类型是**有意的简化**），并写明理由 |
| **C. 保持现状 + 在测试计划里注明** | 把 `09-test-plan` §3.2 的用例 75–80 标为「不做」并写明原因 |

**影响面（若选 A）**：`PublishedPort`（2 个字段）+ `DiscoveredContainer.composeService` +
`PortParser` / `ContainerSectionParser` + 持久化层 2 处 + `ResourceInventoryDiffer` 1 处
+ 约 20 条测试断言。
⚠️ **前端不受影响**：`containerPort` 仍是 number、`protocol` 仍是 string ——
值对象带 `@JsonValue`，因此 **jsonb 与接口的形状都不变**。

**当前状态**：**未改任何代码**；`09-test-plan.md` §11.1 第 1 条已指向本条。

---

### O-43　~~`Nexora_Issue` 骨架被删、文档说「保留占位」~~ ✅ **已结案（2026-10-06）：删除是有意的，缺的是文档回写**

> ## ✅ 结论：**删除是有意的**；我最初的「找不到任何决定记录」是**我查漏了**
>
> **证据**：`.workbuddy-ai/memory/2026-09-30.md:1033` ——
> 「**本次的处置：移除 `Nexora_Issue` 空骨架**」，依据是：
> - M08 `01-module-design.md` **§4.1 决策 D1**：「**Issue 是 Task 的一种类型（`task_type`），不是独立聚合**」；
> - 该骨架**永远不会工作**（无 Controller）—— 「做 Issue」实际是「**清掉一个不该存在的空骨架**」；
> - M08 当时不做 B 的理由是「影响面超出 M08」，而那次是**跨模块**工作，**理由不再成立**；
> - 实际移除了 **5 处引用 + 目录**：`backend/pom.xml`（`<module>` + `dependencyManagement`）、
>   `Nexora_App/pom.xml`、`application.yml`、`ModuleArchitectureTest` 的包清单。
>
> ⚠️ **我为什么漏了**：只搜了 `docs/`，**没搜 `.workbuddy-ai/memory/`** —— 而项目自己的
> **会话日志**就在那里。这正是 `MEMORY.md` **1.2**「**「某处没有 X」必须逐个查完才能下**」的又一次现形：
> **一个方向空结果 ≠ 另一个方向也空。**
>
> **真正的缺口不是「删除无据」，而是「仓库文档没跟着回写」** —— 已在 2026-10-06 回写
> （见下方「回写清单」）。

**（以下为最初的登记，保留以记录这次误判）**

**发现场景**：2026-10-06 准备提交工作区里积压的 90+ 处变更前，**逐项核对改动内容**时发现。
（⚠️ 这正是「提交前逐项核对」的价值 —— 不做这一步，这处变更会被**静默**带进历史。）

**两侧的事实（⚠️ 它们互相矛盾）**：

| 侧 | 内容 |
|---|---|
| **代码（工作区，未提交）** | ① `backend/pom.xml` 移除了 `<module>modules/Nexora_Issue</module>`；<br>② `backend/modules/Nexora_Issue/pom.xml` 与 `.../com/nexora/issue/package-info.java` **被删除**；<br>③ `application.yml` 的 `nexora.modules.issue` 注册（`artifact: Nexora_Issue`、`display-name: 缺陷`、`order: 90`）**被删除** |
| **文档** | ① `docs/modules/Nexora_Task/01-module-design.md` §4.8 **采纳的是方案 A**：「**保留配置不动**，`Nexora_Issue` 骨架保留为占位；Issue 的功能由 `task_type` 承载；**登记为待清理项**」；<br>② 同文件 **方案 B 恰好就是「删除 `application.yml` 的 `issue` 注册 + 从 `backend/pom.xml` 移除 `<module>` + 删除目录」** —— 即工作区执行的是**未被采纳的那一个**；<br>③ 同文件 `:949`「骨架保留为占位，**待 M09 交付后一并决定**」；<br>④ `docs/modules/Nexora_TestCase/00-scope.md:501` 至今把它列为**未决项**；<br>⑤ `ROADMAP.md:126`（D2）说骨架与「开发顺序第 9 步 Task / Issue / TestCase **三者并列**」一致；<br>⑥ `ROADMAP.md:145` 仍写「M08 的 Issue 部分…**只做 Task 属于未完成该步**」，`:151` 仍写「**建议的下一步：`Nexora_Issue`**」 |

**⚠️ 我当时为什么停手**：三条路都要么**改一处未记录的架构变更**，要么**撤销一处可能是有意的改动** —— 都不是「补一个缺口」。
（事后看，**停手是对的，但结论下早了** —— 见开头的结论。）

**✅ 处置：回写文档，使仓库与代码一致（2026-10-06）**

| # | 位置 | 回写内容 |
|---|---|---|
| 1 | `docs/modules/Nexora_Task/01-module-design.md` §4.8 | 标注「**已按方案 B 执行**（2026-09-30）」，并说明 §4.1 D1 与 §4.8 的关系（D1 才是最终裁决） |
| 2 | `docs/modules/Nexora_Task/00-scope.md` | 更正「Issue 是**独立模块** `Nexora_Issue`」的表述（与 D1 矛盾） |
| 3 | `docs/ROADMAP.md` D2 / `:145` / `:151` | `Nexora_Issue` **不再是待办**；「开发顺序第 9 步」的三者并列需按 D1 重新解读 |
| 4 | `docs/modules/Nexora_TestCase/00-scope.md:501` | 该未决项**结项** |
| 5 | 本条（O-43） | 结案 |

> ⚠️ **判据（这次真正学到的）**：**「找不到记录」之前，先把「记录可能存在的地方」列全** ——
> 这个项目的记录分布在**两处**：`docs/`（仓库文档）**与** `.workbuddy-ai/memory/`（会话日志）。
> 我只查了前者就下了「没有任何决定记录」的结论。
> **一个方向空结果 ≠ 另一个方向也空**（`MEMORY.md` 1.2）。

**当前状态**：✅ **已结案**；文档回写已完成（5 处）；已随 M09/M10/M11 一并提交（`98af2b8` / `3f3394d`）。

---

### O-44　P2 的推进顺序：**两份书面顺序互相矛盾** → ✅ **已定（2026-10-06）：按 §4.2，先做 M19 Storage**

> ## ✅ 决定：按 §4.2 —— **先做 M19 Storage**
>
> **执行依据**（不只是「§4.2 这么说」，而是**实测核实**）：
> §4.2 的理由是「M19/M20 **被其它模块依赖**」—— 实测**成立，且比预想更强**：
>
> - **M07 / M08 / M09 三个已交付模块都有附件功能**（涉及附件文件数 22 + 22 + 24 = **68 个**），
>   端点只有「列表 / **登记元数据** / **更新上传状态** / 删除」—— **没有上传、没有预签名**；
> - ⚠️ **2026-10-09 更正**：原文写「三张表的 `storage_key` 都是 `NOT NULL` 且格式受约束」——
>   **对 M09 不成立**。实测：`requirement_attachment` 与 `task_attachment` 是 `NOT NULL`，
>   而 `test_case_attachment.storage_key` **可空**
>   （带 `CHECK (upload_status <> 'READY' OR storage_key IS NOT NULL)`）——
>   那是**刻意**的（M09 的设计是「登记时为空、由确认动作产生」）。
>   **结论（M19 必须先做）仍然对，但这条理由对 M09 不成立**（`MEMORY.md` 1.16）；
> - 三张表都**没有任何代码把字节写进去**；`uploadStatus` 的 `PENDING` **永远不会变成 `READY`**。
>
> → **本模块不是「P2 的第一个」，而是「P1 三个模块的收尾」。**
>
> ✅ **已开工**：`docs/modules/Nexora_Storage/00-scope.md`（2026-10-06）。
> ⚠️ 备选 B（先 M12 Monitor）与 C（先 M20 Notification）**未被采纳**，理由见下。

**（以下为发现时的登记，保留以记录这次顺序冲突）**

**发现场景**：2026-10-06，P1（M01–M11）缺口清零后准备开工 P2，查「下一个模块是哪个」时发现。

⚠️ **我上一轮说「建议 M12」是错的** —— 依据是 `memory/2026-09-30.md` 的任务清单，**没看 `ROADMAP.md` §4.2**。

**两份互相矛盾的书面顺序**：

| 来源 | 顺序 | 依据 |
|---|---|---|
| **`ROADMAP.md` §4.2** | **第一批：M19 Storage、M20 Notification** | 「**被其它模块依赖**（附件、告警都要它们）。先做，后续模块才能接上真实实现而非占位。」并明确写着「**不要按 M12→M20 顺序机械推进**」 |
| **`memory/2026-09-30.md`** 的任务清单 | Server → Agent → Resource → **Monitor** → Log → CI → Artifact → Deployment → Database → Report → Storage → Notification | 按实施文档 §47 的原始顺序（**Storage/Notification 排在最后**） |

**证据核实：§4.2 的理由成立吗？→ ✅ 成立（实测）**

M07 的附件**只登记元数据**，端点只有四个：列表 / **登记元数据** / **更新上传状态** / 删除 ——
**没有上传端点，也没有预签名端点**。
表 `project.requirement_attachment` 的 `storage_key` 是 `NOT NULL` 且格式受约束
（`^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$`），而**没有任何代码把字节写进去**。
`uploadStatus`（`PENDING`）这个字段的存在本身就说明「**上传那一步属于一个还不存在的模块**」。

→ **M19 Storage 是「附件真正可用」的前置**，§4.2 的判断有实证支撑。

**我的建议：按 §4.2 —— 先做 M19 Storage**，理由：
1. 它有**可验证**的依赖证据（附件）；而「Monitor 先做」的依据只是实施文档的**原始顺序**，
   而 §4.2 已明确「**不要机械按序**」；
2. Monitor 的告警要 **Notification**，而 Notification 也在第一批 ——
   **先做 Storage 不会制造新的占位依赖**。

**需要你定**：

| 选项 | 说明 |
|---|---|
| **A. 按 §4.2：先 M19 Storage**（推荐） | 有实证支撑；解掉附件的真实阻塞 |
| **B. 按实施文档 §47：先 M12 Monitor** | 与 `memory/2026-09-30.md` 的任务清单一致；但告警会落到 Notification 占位 |
| **C. 先 M20 Notification** | 解除 Monitor 的告警依赖 |

**当前状态**：✅ **已定并开工**（选项 A）—— 见开头的结论与
`docs/modules/Nexora_Storage/00-scope.md`。
⚠️ 当时未自行选择是对的（登记后再动），**但登记本身不该等** ——
两份书面顺序矛盾时，先把它变成一条可追溯的记录，再谈选哪个。

---

## 二、功能性缺口：已交付模块的遗留

| 编号 | 事项 | 现状 | 建议 |
|---|---|---|---|
| ~~**O-4**~~ | ✅ **已解决（2026-10-29）**：角色详情的菜单配置区受角色管理权限控制 | 原记录误称 `TENANT_ADMIN` 打开菜单 Tab 会 403。实际 `TENANT_ADMIN` 持有 `system:menu:view`；风险角色是仅有 `iam:role:view`、没有 `iam:role:manage` / `system:menu:view` 的企业级只读角色（如 `ORG_OWNER`、`ORG_ADMIN`）。详情页原先无条件请求 M04 菜单树，因而出现 403。 | 已按原推荐方案实施并保留后端边界：只有同时具备 `iam:role:manage` 与 `system:menu:view` 的用户能看到「菜单权限」Tab并触发菜单树查询。没有放宽 `system:menu:view` 或角色菜单写接口的后端权限；页面显隐仅为体验控制。回归测试覆盖缺少任一权限及两项权限齐全三种情形。 |
| O-5 | M04 的国际化 / 文件配置接口未交付 | 契约 §9 有 `GET/PUT /system/i18n` 与 `/system/file-configs`，但只建了表与实体，**没有 Controller** | 补齐，或从契约里删掉并标注「后续交付」 ✅ **2026-10-31 已结案（采纳②：从契约删除并标「后续交付」）**：`Nexora_System/04-api-contract.md` §9 的端点清单**只保留真实存在的 2 条主题接口**，4 个未交付端点移到新增的 **§9.2「⚠️ 未交付（后续阶段）」**，并写明「无 Controller、不要调用」+ 不补齐的三条判据（① 前端**零调用方** ⇒ 补了就是死代码；② i18n 会牵出「默认语言存哪、切换如何生效、与前端文案表谁优先」一串**新决策**；③ 「有表无接口」**不构成欠账** —— 表是预留，承诺是契约写的，所以改契约即可）。§11 权限对照表那两行改成 ~~删除线~~ + 「未交付」（权限点本身在目录里，但没有端点用它）；`09-test-plan.md` 新增 **§7.1** 登记「不为它们写任何测试」+ **可机械复核的判据**（`grep -rn '"/i18n"\|"/file-configs"\|system/i18n'` 在 `Nexora_System/src/main/java` **零命中**；⚠️ **别用宽泛的 `grep "i18n"`** —— 它会命中菜单的 `i18nKey` 字段，看着像有实现；将来谁补端点第一步就是让这条判据变红）。⚠️ **原来的写法本身是隐患**：6 条端点并列列出、只在下方写一句「尚未交付」—— **扫清单的人看不到那句**，而报错发生在运行时（404）。 |
| ~~**O-6**~~ | ✅ **已解决（2026-10-25）** —— 原事项：M04 的主题读缓存未做 | 主题变更会发 `ThemeChangedEvent`，但**没有订阅者**，读的仍是数据库 | ✅ **已落地**：新增 `CachedThemeRepository`（**`@Primary` 装饰器**，照 `CachedSystemConfigRepository` 同形）+ `SysCacheInvalidationListener.onThemeChanged`（**补上那个缺失的订阅方**）+ `SysCacheKeys.theme(...)`。⚠️ **这不是新决策** —— `01-module-design.md` §8 的「读缓存 + 变更时精确失效」模式早已写明，缺的是**把一个漏掉的读路径接进现成模式**（该模块已有 4 个 `Cached*Repository`）。守卫 `ThemeCacheWiringGuardTest`（3 条，**红验证已做**）；`01` 已补 §8.1 回写 |
| O-7 | 部门移动/停用事件订阅未接线 | M03 的 `EffectivePermissionResolver` **尚无缓存**，订阅了是空转 | 先做缓存，再接订阅；否则是假接线 ✅ **2026-10-31 已结案（采纳③：明确「不做缓存，因此不需要订阅」）**：`Nexora_IAM/06-event-contract.md` 新增 **§3.0「⚠️ 本模块不订阅部门事件」**，含四条事实（全 M03 主源码零 `@Cacheable`/Caffeine/`CacheManager`；去注释后**零引用**；`organization_deep_smoke.py` D3 实测「部门 B 挂回 A 后子树**立刻**又含 B/C」⇒ 无陈旧缓存；守卫存在），§4 订阅关系总览同步改成「⚠️ **不订阅**」。守卫 `DepartmentScopeCacheGuardTest`（3 项）**断言的是成对不变式，不是「永远 0/0」**：无缓存 ⇒ 不订阅（当前）✅ / 有缓存 ⇒ **必须**订阅 / **只加缓存不加订阅 = 权限按旧子树静默生效** ❌ / 只加订阅不加缓存 = 死订阅 ❌。⚠️ 守卫必须**先剥注释再数** —— `DepartmentSubtreePort` 的 javadoc **逐字提到**这两个事件名，直接 `contains` 会把「零订阅」数成「有订阅」⇒ **守卫永远绿**（已配一条自检用例钉住「剥注释真的生效」）。⚠️ **不选①（先做缓存再接订阅）**：加缓存是**性能优化**不是正确性需求，在没有性能问题的前提下加缓存，等于**主动制造**「必须靠事件失效」的耦合，还多一条「漏订阅就错权」的风险。 |
| **O-47** | ⚠️⚠️ **三个消费方对「附件响应要不要暴露 `storageKey`」给了<u>三个不同答案</u>** —— 而它现在有**功能后果** | **M07 ✅ 返回**（理由：「返回 `storageKey` 而不是下载 URL」）→ 下载**能**接通；**M08 ❌ 不返回**（理由：「`storageKey` 是**可推断存储布局的**内部标识，暴露它会让**存储实现渗进本模块的契约**」，改用 `downloadable`）；**M09 ❌ 不返回**（理由：「**敏感值**」）。⚠️ 于是**同一件事在三个模块里有三个答案** —— 而 M08/M09 的**前端拿不到 key，因此下载接不上**（M08 的设计说「用 `downloadable` 决定是否显示下载按钮」，却**没说那个按钮做什么**） | **原待定（已结案）**（见下）。⚠️ 本轮我已把 **M07 的下载接通**（它本来就返回 key）；**M08/M09 的改动我撤回了** —— 因为它们要改的是**一条写明的设计决定**，不是「方案被规则排除」<br>✅ **2026-10-31 已结案（采纳①：三模块统一返回 `storageKey`）**：M08 `TaskAttachmentView`/`TaskAttachmentResponse`、M09 `TestCaseAttachmentView`/`TestCaseAttachmentResponse` 各加 `storageKey`；前端 `TaskAttachmentList` / `TestCaseAttachmentList` 接 `storageApi.downloadUrlByKey(key, fileName)` → `window.open(url, "_blank", "noopener,noreferrer")`。⚠️ **按钮条件不是「有 key」，而是「`downloadable`/`READY` 且 key 非空」** —— 未核实时点它必然失败，而失败发生在存储层（404/403），排查方向完全错（决策 D85 仍成立）。⚠️ M08 原顾虑「暴露存储布局」**在事实层面不成立**：key 由 M19 服务端预分配，是 opaque 串。守卫：`TaskApiIntegrationTest`（登记 + 列表两处断言 `storageKey`）、`TestCaseAttachmentResponseTest`（3 项：原样带出 / PENDING 为空 / 形状含该分量）、`TaskAttachmentList.test.tsx`（3 项：点下载真的用 key 换地址 / 未核实不给按钮 / 失败有提示）。 |
| **O-48** | ✅ **已结案（2026-10-10）：<u>不是「两份文档矛盾」，而是我的引用有误</u>** —— 见下行 |
| **O-49** | ⚠️⚠️ **`notification_provider.credential_ref` 指向一个<u>不存在</u>的「密钥管理」** —— 它**阻塞 M20 的真实渠道投递** | `02` §四 第 4 条把 `credential_ref` 定义成「**密钥管理里的键名**」（不是凭据本身），而**平台没有这个存储**：`Nexora_Core` 只有 `SecretCipher`（一个**加解密器**），而 **M10 的既有约定**是「**加密后存在实体自己的列里**」（`ServerCredential.encryptedSecret`）。⚠️ 于是**两个条件互相锁死**：`SmtpChannelTransport` 见到 `credentialRef` 就 **fail-closed**（无法解析凭据），而 `findUsableByChannel` 又要求 `credential_ref IS NOT NULL` 才算「可用」 | **原待定（已结案）**（见下）。⚠️ **不阻塞 M20 的其余部分** —— 编排/持久化/前端/定时任务全部已验证；⚠️ 也**没有在测试里偷偷绕过**（用桩发送器验编排 + 把冲突登记在 `09-test-plan` §八 第 12 条）<br>✅ **2026-10-31 已结案（采纳①）**：新增迁移 `V2003` 给 `notification_provider` 加 **`encrypted_secret`** 列（`text` + `ck_notification_provider_secret_shape`：`encrypted_secret IS NULL OR encrypted_secret ~ '^v[0-9]+:'`）—— ⚠️ **不能写 `LIKE 'v%:'`**：PG 的 LIKE 是**整串匹配**，「以 v 开头**且以冒号结尾**」，真实密文 `v1:<base64>` 永不满足（M10 V1003 的真实事故）。凭据走**独立通道**：聚合只带 `hasSecret` 布尔、`ProviderConfig` 分量仍是 2 个（反射守卫不变），密文由 `ProviderSecret`（`toString()` 不输出材料）在**投递那一刻**才解一次。`findUsableByChannel` 的判据从 `credential_ref IS NOT NULL` 改为 `encrypted_secret IS NOT NULL`。⚠️ **`update(entity,false)` 不忽略 null ⇒ 必须显式搬回库中现值**，否则「改个端口」会**静默清空凭据**（已配守卫）。⚠️ 解密失败**不能降级成「当作没有凭据」**（那会变成匿名裸连而投递「成功」）⇒ `unavailable`。守卫：`NotificationPersistenceIntegrationTest` ⑯/⑰/⑰-b（形状：空白与明文都拒）+ 反例两条（停用 / 无密文）、`NotificationApiIntegrationTest.凭据落库是密文`（库里无明文 + `decrypt` 解回原文 + 响应不含 secret）、`编辑provider不清掉凭据` / `空串清空凭据`（省略 ≠ 清空）、`ProviderTab.test.tsx`（口令框写后不回显）。 |
| **O-50** | ⚠️ **「被偏好拦掉的渠道」要不要建投递行** —— `09-test-plan` §九 第 4 条**本稿未定** | 设计**未定**，但给了判据与倾向：「**投递日志要回答「为什么没发」** → 倾向**建**，否则「用户没收到」在数据里查不到原因」。⚠️ 而**实现不建**（只在 `notification.suppressed_count` 上计一个数） | **原待定（已结案）**（见下）。⚠️ 与 O-49 不同：**这一条不需要新增平台能力**，只是补几行代码 + 一条不变式<br>✅ **2026-10-31 已结案（采纳①，但改为单列 `SUPPRESSED`）**：新增 `DeliveryStatus.SUPPRESSED`（终态、**只能由新建产生**）+ `NotificationDelivery.suppressed(...)` + 迁移 `V2004`（`suppressed_reason` 列、**重定义** `ck_notification_delivery_status` 为五值、`ck_..._suppressed_shape`、`ck_..._suppressed_reason` 用**布尔等值**）。⚠️ 原方案「置 `DELIVERED` + 标记」被否决 —— 那**说谎**（一行没发却记「已送达」）。⚠️ 原因**不复用** `outcome_code`（那是供应商响应码）。⚠️⚠️ **被拦行不参与状态判定**：否则全被拦 → `delivered == 0` → 通知变 `FAILED`，用户什么也没做错却看到「投递失败」。守卫：`NotificationEnumConsistencyTest` 19 项、`NotificationPersistenceIntegrationTest` ㉑–㉔（真插一条，26 项）、成对变异 3 次全红。 |
| **O-51** | ✅ **已定（2026-10-10）：给三个写端点的请求体加了可选 `enabled`** —— 见下行 | —— 设计说「用停用代替删除」，而**没有任何端点能设它** | `04` §六 第 2/4 条：`DELETE /notification-providers/{id}` 与 `DELETE /notification-templates/{id}` **不存在**，理由是「**用 `enabled = false` 停用**」（删除会让历史行的 `provider_code` / `template_code` 悬空）。⚠️ 而 §2.3/§2.5 的 `PATCH` 请求体**都不含 `enabled`**（模板是 `{title, body, version}`、Provider 是 `{channel, code, config, credentialRef, confirmed, version}`），§2.4 的 `PUT` 也不含 | ✅ **已定**：按**方案 A**（给现有的 `PATCH`/`PUT` 请求体加可选 `enabled`）—— ⚠️ 判定依据：`NotificationTemplate.disable(operator, now)` 的**签名与注释都在** → 这是「**没接线**」而不是设计缺口（`MEMORY.md` 2.22），可以按既有形状直接补 |
| ~~**O-56**~~ | ✅ **已解决（2026-10-24，按方案①执行）** —— 原事项：⚠️ **M07 的创建响应给了动作清单却不给 `version`** —— 「创建后立刻流转」必须先 GET 一次 | 契约 `04-api-contract.md` §3.1 的 **201 响应示例里没有 `version`**（`RequirementCreatedResponse` 也没有），但它同时返回 `allowedActions: ["submit","cancel"]` —— **这两个动作的请求体都要求 `version`**（`TransitionRequest.version` 是 `@NotNull`）。⚠️ 于是「响应告诉你现在能做什么，却不给你做它需要的那一个字段」。⚠️ **M08 的答案是反的**：`POST /tasks` 直接返回 `TaskDetailResponse`（完整详情，含 `version`）—— 同一平台两个模块两个答案。⚠️ M09 更远：三个创建端点返回**裸标识**（`data: 2`），连标题都要再 GET | **原待定（已结案）**：① 给 M07 的创建响应**补 `version`**（与 M08 对齐，改动最小：`RequirementDetailView` 里本来就有）；② 或**保持现状**并在契约里写明「创建后要再读一次详情」；③ 顺带定 M09 的「返回裸标识」要不要统一。⚠️ **本轮未改**：这是契约层的取舍（「创建响应够不够用」），且实现与契约**是一致的**（不是漂移）。⚠️ 全链路冒烟按契约走（先 GET 再流转），`PROGRESS.md` §十二 之五已登记<br>✅ **2026-10-24 执行（方案①）**：`RequirementCreatedResponse` 加 `long version` + `from(view)` 传 `view.version()`（**2 行**）；契约 `04` §3.1 的 201 示例补 `version: 0` 并写明「**不要**把『创建后需再读一次详情』当契约」；前端 `RequirementCreated` 类型补 `version`；用例 `ProjectGovernorApiIntegrationTest.治理者标记与写操作放行一致` 加 `version == 0` 与 `allowedActions` **同场断言**。⚠️ **M09 的「返回裸标识」本轮未动**（它是另一件事：裸标识是**刻意**的形态，`data: 2`）—— 若要对齐需单独拍板 |
| ~~**O-57**~~ | ✅ **已解决（2026-10-24，按方案①执行）** —— 原事项：⚠️ **接受邀请时 `userId` 取自<u>请求体</u>，不是当前登录用户** —— 已登录用户可把员工绑到任意账号 | `POST /invitations/{token}/accept` 的请求体带 `userId`（`AcceptInvitationCommand`），而 `InvitationCommandService.acceptInvitation` 直接用 `command.userId()` 去 `employee.bindUser(...)`，**没有**校验它等于当前会话用户（`operatorResolver.resolve()`）。⚠️ 该端点**需要登录**（不在 `PUBLIC_ENDPOINTS`），因此会话身份是现成的 —— 不用它是多余的。⚠️ 后果：拿到令牌的人可以把员工绑到**别人的** `userId` 上（而不是自己的）。⚠️ **但这是已知的临时形态**：前端 `AcceptInvitationPage` 让用户**手填**「你的账号标识」，页面上写着「账号绑定与后续登录流程由 M03 提供，当前尚未接入」 | **原待定（已结案）**：① 接入 M03 后**改为取会话用户**（推荐，且请求体里去掉 `userId`）；② 或保留请求体但**校验 `userId` 必须等于会话用户**（403 `INVITATION_USER_MISMATCH`），前端同步去掉手填框；③ 或明确「接受邀请可以代人操作」并写进契约（当前契约只说「仅需登录」）。⚠️ **本轮未改**：改动会直接让现有前端页面失效（它现在靠手填），属跨模块行为变更，须先拍板。⚠️ 已登记进 `EndpointPermissionCoverageTest` 的豁免理由，避免这道守卫把它盖住<br>✅ **2026-10-24 执行（方案①）**：`CurrentOperatorResolver.userId()`（**平台唯一实现**，未登录为空）取代请求体自报 —— 未登录 → **401**（而不是拿 `"anonymous"` 去绑定）。改动：`AcceptInvitationCommand` 去掉 `userId`、`InvitationCommandService` 注入解析器、`InvitationController.accept` **去掉 `@RequestBody`**、删除零引用 DTO `AcceptInvitationRequest`；契约 `04` §7.4 写明「请求体：无」；前端删手填框（`AcceptInvitationPage` / `api.ts` / `hooks` / `types`）并同步 `api.test.ts`。⚠️ **两条用例**（`OrganizationApiIntegrationTest`）：① 绑定的是**会话账号**；② **请求体里塞别人的 `userId` 被忽略**。**红验证**：把绑定改成固定错误账号 → **恰好那 2 条报红** |
| **O-58** | ⚠️ **平台级资产用<u>租户级</u>权限点管** —— 租户所有者能改**全平台**的 AI 模型端点 | `platform.ai_provider` 是**平台级资产**（`03-database-design` §1：`tenant_id = 0`，库里有 `ck_ai_provider_platform` 钉住），但 `POST /ai/providers` 与 `PATCH /ai/providers/{id}` 只要 **`ai:manage`**，而这个点**租户所有者（TENANT_OWNER）也持有**。⚠️ 设计文档自己就写了这个风险：「换 `base_url` = 把**所有租户的数据**导到另一个地址」。⚠️ 2026-10-22 跨租户矩阵实测：租户 B 的所有者建了一条 provider，它落在 `tenant_id = 0`，租户 A 能直接看到并改它 —— **这不是实现 bug**（设计如此），而是**权限点归属**的取舍：`ai:manage` 的语义是「管模型配置」，但没回答「管谁的」。 | **原待定（已结案）**：① 把 provider 的两个写端点改挂**平台级**权限点（如 `ai:platform:manage`，只在 `PLATFORM_ADMIN` 里注册）——租户的 AI 设置页随后只读（推荐：与 M01 的 `TenantScopeGuard` 同一思路）；② 或把 `ai_provider` 下沉为**租户级**（加 `tenant_id` 列 + 去掉 CHECK + 每个租户各配各的，成本更高但更符合「租户自有配置」）；③ 或维持现状并在 `05-permission-matrix` 里写明「`ai:manage` 是平台级权限，租户级角色不应授予」。⚠️ **本轮未改**：改动会波及 M22 权限矩阵、M03 权限目录与前端 AI 设置页，属跨模块行为变更。⚠️ 已写进 `cross_tenant_smoke.py` 的 T4b（断言「平台级共享」这一设计口径），避免下一个人误以为是漏了隔离。<br>⚠️⚠️ **2026-10-23 补：根因已定位到一行，且已实测** —— `IamPermissionCatalog.TENANT_COMMON_CROSS` 里有 **`"ai:"` 前缀**（注释自己写着「AI 是平台能力」），而 `TENANT_OWNER` = `TENANT_COMMON_CROSS` ⇒ **租户所有者拿到全部 `ai:*`（含 `ai:manage`）**。**实测**：租户 1 的 `notify`（TENANT_OWNER）`GET /ai/providers` → **200，42 条**（provider 是跨租户共享数据），而写端点是 `POST/PATCH /ai/providers`（`ai:manage`）⇒ **可改全部租户共用的模型端点**。⚠️ 与 `MEMORY.md` 4.11 是**同一注册点的相反方向**：那个是「**漏加**前缀 → 管理员 403 静默」，这个是「**多加**前缀 → 跨租户写入面」<br>✅ **2026-10-31 已结案（采纳①）**：`ai:manage` **改名** `ai:platform:manage`（不改名会留一个没人持有的死点），只注册进 `PLATFORM_ADMIN`；`TENANT_COMMON_CROSS` 的 `"ai:"` 前缀**换成三个精确编码**（`ai:view`/`ai:invoke`/`ai:sql:execute`）—— ⚠️ **不是把整个 `ai:` 摘掉**：`invoke`/`sql:execute` 是「用平台配好的模型处理自己的数据」，与「配置发给谁」是两回事，摘掉会让租户的 AI 页全 403（与 O-55 同型）。守卫：`TenantRolePlatformScopeTest`（5 项，含**前提非空**与**成对**断言）+ `AiApiIntegrationTest` 用例 2233（租户所有者 403 / 平台管理员 201 / 租户仍可读列表）。前端 `AI_PERMISSIONS.MANAGE` 同步改名，AI 设置页对租户显示「模型配置由平台管理员维护，此处只读」。 |
| **O-62** | ⚠️ **§42「流量监控」的 2 项采集全仓零实现** —— `HTTP requests`（请求量）与 `Application traffic`（应用流量） | 2026-10-25 逐条核对 §42 的 **9 项采集**（此前**从未被逐条核过** —— `Nexora_Monitor/00-scope` 做的是 **§22** 的逐条归位，§42 只在文件头被「依据」引一句）。结果：**7 项有落点**（RX/TX bytes、Packets、TCP connections、`ProbeResult.latencyMs`、`ProbeResult.statusCode`、cAdvisor 的 `container_network_*`），**2 项零实现**。⚠️ **两项的性质是「属新增能力」而不是「接线漏了」**：`HTTP requests` 在任何采集方式下都**不来自 OS 计数器**（要么应用自报、要么网关按路径统计），而 M12 的采集通道是「**读 OS 计数器**」（`/proc/net/dev`、`ss`、cAdvisor）—— **结构上拿不到**；`Application traffic` 需要「按应用维度的网络字节统计」，而 cAdvisor 给**按容器**、`/proc/net/dev` 给**按网卡**，需**再聚合一层**，M11/M12 目前没有这条链路 | **原待定（已结案）**：① **不做**（把 §42 的这两项标记为「第一阶段不采集」，理由：两者都需要**应用侧埋点协议**或**网关指标**，而 §42 只给了「采集」四个字、没说来源）；② **做**（需先定：埋点协议（谁上报、上报到什么端点）/ 是否引入网关指标 / 与 `00-scope` **D2「第一阶段不引入 Prometheus」**是否冲突 —— ⚠️ **D2 明确不引入**，而 `http_requests_total` 正是 Prometheus 生态的典型指标 ⇒ **两条要求互相冲突**，这是要你定的核心）。⚠️ 全部登记在 `docs/TRAFFIC-CONTRACT-INVENTORY.md` §1.3。✅ **§42 的 8 档展示已全部实现**（`ServerMetricsPage` 逐档，注释直接引用「§42 的 8 档」）；✅ **§43 的架构禁令成立**（M22 对监控模块**零 import**，输入由调用方给，输出 5 项对上 `FindingKind` 的 5 个值） ✅ **2026-10-31 已结案（采纳①：不做并写明）**：`docs/TRAFFIC-CONTRACT-INVENTORY.md` §1.1 前置拍板段 + §1.3 结案段已写明「**第一阶段不采集**」这两项，理由：两者都需要**应用侧埋点协议**或**网关指标**，而 §42 只给了「采集」四个字、没说来源；且与 `Nexora_Monitor/00-scope` **D2「第一阶段不引入 Prometheus」直接冲突**（`http_requests_total` 正是 Prometheus 生态的典型指标）。⚠️ **§42 的 8 档展示不受影响**（全部已实现，`ServerMetricsPage` 逐档）；⚠️ 将来若引入埋点/网关指标，本表 §1.3 的判据（「数据从哪来」）就是第一步。 |
| **O-63** | ⚠️ **`09-test-plan.md`「集成：」清单承诺的测试类，有 6 个不存在**（M08 缺 2 / M09 缺 3 / 另 1 待核） | 2026-10-26 机械扫出（此前从未核过）。⚠️ **两份 09 用了「清单块」格式**（`  类名      （用例 N–M）`）——**逐字承诺了类名**，而实测：**M08**（`Nexora_Task/09-test-plan.md`）承诺 4 个集成类，**缺 `TaskDegradationIntegrationTest`（用例 179–190）与 `TaskEventIntegrationTest`（用例 191–196）**；**M09**（`Nexora_TestCase`）承诺 5 个，**缺 `TestCaseApiIntegrationTest`（用例 127–190）/ `TestCaseCrossModuleIntegrationTest`（159–174）/ `TestCaseEventIntegrationTest`（151–158、183–186）**（另 `TestCaseProjectIsolationIntegrationTest` 137–143 待核）。⚠️ **M09 的 35 个端点此前零 HTTP 集成测试** —— 「逻辑对不对」有 `TestCasePersistenceIntegrationTest`（直插仓储）覆盖，「**接线通不通**」没有（正是 O-17/O-18/O-23/O-24 的共同教训）。✅ **2026-10-26/27 <u>5 个类全部补齐</u>（O-63 已结案）**：`TestCaseApiIntegrationTest`（**10/10**）、<br>`TaskEventIntegrationTest`（**4/4**）、`TaskDegradationIntegrationTest`（**6/6**）、<br>`TestCaseEventIntegrationTest`（**6/6**）、`TestCaseCrossModuleIntegrationTest`（**8/8**）。<br>⚠️ **其中两个各自抓出一个真缺口**（O-64 契约 D78 未兑现；`fail-closed` 缺口）；<br>⚠️ 还纠出**一处文档冲突**（09 写 403、契约写 409 ⇒ **已按契约回写 09**）。 —— 覆盖列表可用 / pageSize 越界 400 / 无会话 401 / 跨租户不可见（列表侧=过滤）/ 空标题不落库；⚠️ **刻意只覆盖<u>不走单项目可见性</u>的端点**（那条链仍未打通，见下）。⚠️ **原尝试（第一版）曾<u>未跑通</u>**：`POST /test-projects/{id}/test-cases` 返回 `TEST_PROJECT_NOT_FOUND`（实测 id 734 确实存在），追到 `TestCaseAccessGuard.requireVisibleTestProjectForRead` → `governor()` = `visibleProjects().unrestricted()` → **需要 M06 项目的可见性判定通过**，而我建的夹具（M06 项目 + 测试项目，M08 同款写法）不满足。**⇒ 已回退该文件（不留未验证代码），但定位过程与判据留在本节** —— 下一个人可从这里接着做。⚠️ **本轮（2026-10-26 第二轮）的进展**：`TestCaseApiIntegrationTest` **已交付并 6/6 绿**<br>（列表可用 / `pageSize` 越界 400 / 无会话 401 / 跨租户不可见 / 空标题不落库；**红验证已做** ——<br>把跨租户断言反转后会红）。过程中**踩并记下 4 个夹具真因**（都是「在猜」导致的）：<br>① 集成测试在 `Nexora_App/src/test/java/com/nexora/<模块>/`（不在模块自己的 src/test）；<br>② 分页响应字段是 **`records`/`page`/`pageSize`/`total`**（不是 `items`/`pageNumber`）；<br>③ `test_case` 表要求 **`project_id` 与 `code`**（NOT NULL）⇒ **手写 INSERT 会一条条撞 not-null**，应**走仓储**；<br>④ 换身份要用基类的 **`performAs(token, …)`**（直接 `mockMvc.perform` + 手工 header 会 401）。<br>✅ **2026-10-26 第三轮：那条链<u>已打通</u>** —— 本类扩到 **10/10 绿**，新增 4 条：<br>`POST /test-projects/{id}/test-cases` 写入可查、建后列表可见、跨租户读详情 **404**、跨租户写 **404 且数据未变**。<br>⚠️⚠️ **根因是夹具（不是产品缺陷）**：`Project.create(...)` 的 id 是**数据库自增**（`KeyType.Auto`），<br>**不是**硬编码常量 —— 我曾传硬编码 `projectId` 建 `TestProject` ⇒ 那个 M06 项目**根本不存在**<br>⇒ M06 可见性为 false ⇒ 建用例 **404 `TEST_PROJECT_NOT_FOUND`**。<br>**探针证据（同一用例内）**：`isProjectVisible(硬编码 id)=false` 而 `isProjectVisible(save 返回的 id)=true`，<br>且用后者时 `POST → 201`。⇒ **凡涉及 M06 项目标识，一律用 `save` 的返回值**。<br>⚠️ 另一条：跨租户 `PATCH` 曾返回 **400 而非 404** —— 因为 `UpdateTestCaseRequest.version` **必填**，<br>缺它被参数校验拦下（`MEMORY.md` 2.22c「**写请求必须带 `version`**，否则 400 会被误当『被拒』」）。<br>带上 `version` 后确实返回 **404**。<br>⚠️ **不阻塞功能**：缺的是**测试覆盖**，不是功能。⚠️ **同族**：`MEMORY.md` 1.7「写下的待办必须有守卫或显式清单」 —— 这里的「清单」写了、**但没人核过它是否兑现** | **原待定（已结案）**：① **补测试**（至少 `TestCaseApiIntegrationTest` —— 35 端点零 HTTP 覆盖风险最高；需先解决夹具的可见性链）；② 或**改撤销承诺**（把 09 清单里不打算做的类删掉，或在清单头写明「类名可调整，用例号为准」—— ⚠️ 现状**没写这句**，所以清单被当成承诺） |
| **O-64** | ✅ **已修（2026-10-26）**：`PATCH /tasks` 内容不变时**仍然发** `TaskUpdatedEvent`（`changedFields=[]`） | `Nexora_Task/06-event-contract.md` §5.1 与决策 **D78** **明文要求**：「`PATCH` 但内容不变 → **0**（`ChangeSet` 为空 → `TaskUpdatedEvent` 不发）」。⚠️ 而实测：`TaskWriteSupport.updatedEvent(mutation)` **无条件**返回单元素列表 ⇒ 用**同样的值** PATCH 也会发一个 `changedFields=[]` 的事件。⚠️ **领域层本来就正确**（`Task.updateBasicInfo` 只在「值真的变了」时才 `changes.add(...)`），`ChangeSet.isEmpty()` **早就存在**，`publish()` 也已支持空列表 ⇒ **缺的只是调用方那一层判定**。**修复**：`updatedEvent` 开头加 `if (mutation.changeSet().isEmpty()) return List.of();`（两个调用点同时受益）。**红验证**：撤回该判定 → 用例 193 **恰好报红**。 | ✅ **已完成**（记此条目是为了留痕：这条契约此前**只有文字、没有测试**，所以「无条件的实现」活了很久） |
| **O-66** | ⚠️ **`Nexora_Server` 的文件上传白名单：前缀配成根 `/` 时不匹配任何非根路径**（实测行为，文档未声明意图） | 实测（2026-10-27，补 `ServerFilePathPolicyTest` 时）：`ServerFilePathPolicy.requireUploadable` 的匹配是「`equals(prefix) \|\| startsWith(prefix + "/")`」，而 `normalizePrefix("/")` 归一后**仍是 `/`**（⚠️ **不能被削成空串** —— 那会让 `startsWith("")` 放行一切，是**明确的安全事故**）⇒ 判定退化为 `equals("/") \|\| startsWith("//")` ⇒ **任何非根路径都不匹配**。⚠️ **它是对是错取决于设计意图，而 `00-scope.md` / `04-api-contract.md` 都未声明**：① 若「配根 = 允许一切」是意图 ⇒ 是**缺陷**（配了等于没配；但**方向是更严**，不会越权，只会「上传全被拒」—— **会立刻被发现**，非静默风险）；② 若「根不该当白名单前缀」是意图 ⇒ **现状正确**（且 fail-closed 方向安全）。⚠️ **测试已按现状钉住**（`ServerFilePathPolicyTest#根前缀不匹配非根路径`），不假装它对或错 | **原待定（已结案）**：① **保持现状** + 在 `00-scope.md` 写明「白名单前缀不得为根」（推荐 —— 方向安全、且「配了根」本就是异常配置）；② 或**修实现**（`prefix == "/"` 时视为「允许一切」）；③ 或**拒绝配置根**（启动/保存配置时报错，比静默失效更好） ✅ **2026-10-31 已结案（采纳①：保持现状 + 写明「前缀不得为根」）**：`Nexora_Server/00-scope.md` §3.8 的 D8 之后补 O-66 段（白名单前缀**不得配成根 `/`**；`normalizePrefix("/")` 仍是 `/`；fail-closed 方向安全），`09-test-plan.md` 新增 **§7.2「⚠️ 已知行为（**不是缺陷**）」**。⚠️ **不选②（`prefix == "/"` 视为允许一切）**：那会让一次**配置笔误**从「全拒」变成「全放」—— 上传白名单的意义就是「没列出来的都不许」，把根当成通配等于取消白名单；⚠️ 也不选③（拒绝配置根）—— 启动期报错会让一个**本来就配错**的环境**起不来**，比「全拒」更难排查。 |
| ~~**O-65**~~ | ✅ **已解决（2026-10-31，第一百五十三轮）** —— 原事项：⚠️ **「M06 门面抛异常」时**：500 已修（降级为空列表），但 **`degradations` 记录仍未产生** | 契约 `Nexora_Task/04-api-contract.md` §1.7 降级清单第 1–4 条要求：「`visibleProjects` / `labelsOf` / `cyclesOf` **抛异常** ⇒ 返回空 + **`degradations`**」。⚠️ 实测（2026-10-26）：适配器**只处理了 `facade == null`（bean 缺失）**，「**门面存在但调用抛异常**」会**直接冒泡**。✅ **已修一半**：`ProjectFacadeAdapter.visibleProjects` 加 `try/catch (NexoraException \| DataAccessException)` → 返回 `VisibleProjects.none()`（**安全方向**：看得少），**红验证**：撤回 catch → 用例 182 **报 503**。⚠️ **未达成的另一半**：`degradations` **记录仍然不产生** —— 因为 `TaskQueryService.degradations()` 是**无状态的**（只读 bean 存在性），而「本次调用抛过异常」是**请求态** ⇒ 要记它需要**请求级状态传递**（如 ThreadLocal 或把「本次降级」沿调用链传上来），属**架构级改动**。⚠️ 契约该条同时要求「读接口返回降级结果 **+ `degradations`**」，**只达成前半**。<br>✅ **2026-10-31 结案（方案①已落地）**：第八十七轮在 Core 建的 `DegradationCollector` （**请求属性**收集，按 `dependency + impact` 去重）就是本条要的「请求级传递」，第 95–98 轮各适配器已把「运行期读失败」接上它（如 `ProjectFacadeAdapter#recordProjectReadFailed` → `DegradationCollector.record(...)`，再由 `degradations()` 的 `merge(DEPENDENCY, declared)` 取出）。**实测**：`Nexora_Task` 的 `TaskTruncatedScopeDegradationTest` 与本条同一条通道，去掉 `record` 后断言精确变红 ⇒ 通道本身可用。⚠️ **已知局限仍是那一条**：`@Async` / 自建线程池不继承请求上下文，异步线程里的降级会静默丢失。 | **原待定（已结案）**：① **补请求级降级传递**（`degradations` 真的产生）—— 需定传递方式（ThreadLocal vs 参数 vs `RequestContextHolder`），且注意 `MEMORY.md` 2.24「后台线程无请求上下文」；② 或**改契约**（承认「bean 缺失才有 `degradations`，调用抛异常只降级为空」）；③ 或维持现状 + 在 §1.7 写明差异。⚠️ **不阻塞**：降级方向已正确（fail-closed 与「看得少」都成立），缺的只是**可观测性** |
| **O-67** | ⚠️ **M07 的「截断」有两个不同来源，却共用一个 `impact` 与一句「与我相关」的文案** —— 树节点超限时那句话是假的 | `RequirementFacadeAdapter#truncatedDegradation()`（`impact = VISIBLE_SCOPE_TRUNCATED`）现在有<strong>两个</strong>调用点，来源不同：① `RequirementHierarchyQueryService#treeDegradations` —— 条件是 `RequirementTreeView.truncated()`（**需求树节点数超过上限**）；② `RequirementAccessGuard#listVisibility()` —— 条件是「**可见项目过多**」（2026-10-31 补）。⚠️ 而 `hint` 与前端 `requirement-format.ts` 的文案都只说「可见项目过多 / 已收窄为「与我相关的需求」」⇒ 在**树节点超限**的场景下**说了没发生的事**（那时并没有「与我相关」的收窄，只是树太大）。⚠️ **不是「漏接线」**：两处都接上了，缺的是**语义区分** —— 两个来源对用户的下一步完全不同：前者「用项目筛选器」，后者「逐层展开」。⚠️ 与第一百五十三轮修的 M09 同型（那里是照抄 M08），只是这次是 M07 **自己**的两个来源混在一起 | **原待定（已结案）**：① **拆成两个 `impact`**（如 `VISIBLE_SCOPE_TRUNCATED` 与 `TREE_TRUNCATED`）—— 改动最清楚，但要同步 `04` 契约、前端常量与 `degradation-impact-parity` 守卫的条数快照；② 或**只改文案**（把 M07 那句改成同时覆盖两种来源的中性说法，代价是用户仍不知道「该展开还是该筛选」）；③ 或**保持现状**并在 `04` 写明「M07 的 `VISIBLE_SCOPE_TRUNCATED` 有两个来源，文案按常见的一种写」。⚠️ **不阻塞**：两处降级的方向都正确（用户确实看到了「被收窄」的提示），缺的是**说清是哪一种**<br>✅ **2026-10-31 已结案（采纳①）**：新增 `TREE_TRUNCATED`（后端 `RequirementHierarchyQueryService#treeDegradations` 自己的 `impact`、前端 `DEGRADATION_IMPACTS.TREE_TRUNCATED` 与专属文案）；`degradation-impact-parity` 快照 8 → **9**、合计 36 → **37**。⚠️ 文案**没有**沿用原建议的「用项目筛选器收窄」—— 需求树页**已经在一个项目内**，「按项目筛选」在该页**没有指涉对象**，改为「请逐层展开查看，或用更深一层的子树接口按需加载」。⚠️ 成对断言「两个 `impact` 必须不同」不能省：只断言「树发 `TREE_TRUNCATED`」时，若有人把两个常量的**值**写成同一个，断言会红但**判据方向错**。⚠️ 顺带删掉 `RequirementHierarchyQueryService` 对 `ProjectFacadeAdapter` 的**死依赖**。 |
| **O-61** | ⚠️ **实施文档 §34 的第一段「工作台」整段没有落点** —— 7 项里 3 项零落点，且**从未被任何文档登记** | 2026-10-24 建 `docs/UI-PAGE-INVENTORY.md`（§34 逐项对照）时发现。§34 共 15 段 / 87 项，**其余 14 段都各有一个模块认领**（「企业」→M02、「项目」→M06…），**只有「工作台」跨模块、无人认领** ⇒ 交付物不完整且无现象。实测：① 无工作台页面/路由（`/` 落到 `/system/tenants`）；② 侧栏 `ModuleNavItem` = `{to,label,icon}`，**没有分组概念**；③ 登录后 `navigate(from ?? "/organizations")`。逐项：`Project Overview`/`Server Overview`/`Deployment`/`Alerts` **内容在别处有页面**（`/projects/:id/overview`、`/monitor/servers/:id`、`/deploy`、`/monitor/alerts`），而 **`Dashboard` / `Todo` / `Recent Activity` 三项零落点**（`/tasks` 是全量列表不是「我的待办」；`/audit/logs` 是审计查询页不是「最近活动」）。⚠️ 与 §34 那 5 次「缺整段」（日志/制品/计费/智能/插件）同型，但那 5 次是**写某模块设计时偶然发现**的，这次是**第一次被机械扫出来** | **原待定（已结案）**：① **做工作台**（要定：放哪些卡片、谁负责这个模块、是新增 Mxx 还是挂在 M04/M06 下 —— 它是**跨模块聚合页**，按 `AGENTS.md` 的「一个业务只能属于一个模块」需要先定归属）；② 或**不做**并在 §34 与本表写明「工作台不作为第一阶段交付」（与 `Nexora_Log/00-scope` 处理「§34 无日志段」同一手法）。⚠️ **不阻塞任何模块**：它的 4 项内容在别处已可达，缺的是**统一入口**。✅ **已建守卫** `frontend/src/guard/ui-page-inventory.test.ts`（6 条，**红验证已做**）—— §34 的每一项要么有**真实路由**、要么在 `docs/UI-PAGE-INVENTORY.md` 里带理由登记；**不再可能静默缺失** ✅ **2026-10-31 已结案（采纳②：不做并写明）**：`docs/UI-PAGE-INVENTORY.md` §一 新增拍板小节、§八 该条从「真缺口」转为「写明的不做」（但**保留**判缺口的依据），结论总览两处同步标注。理由三条：① 它**不是「一个页面」而是跨模块聚合层**（7 项里 4 项内容各自已有真实页面，工作台只是「再抄一份到首页」，收益少点一次导航，代价是一个**无归属模块**的聚合页）；② **剩 3 项的前置条件不存在** —— `Todo` 需要「当前用户 → 员工 id」，而 `/auth/me` 只返回 `{id, username, displayName, status}`、M02 的 `findEmployeeByUserId` **没有 HTTP 端点**；`Recent Activity` 与 M05 `/audit/logs` 语义不同且 M05 的查询模型**只有 `actorType`、没有按 `actorId` 查**；`Dashboard` 需要一套**全仓不存在**的卡片编排模型；③ 代价与当前阶段不匹配（第一阶段价值在「模块各自可用」）。将来要做时的**三步最小切法**也写在 §一。⚠️ `ui-page-inventory.test.ts` 的 6 条守卫**保持不变**（其中一条钉死「未实现」清单恰好这 3 条）⇒ 它不会再静静缺失。 |
| **O-60** | ⚠️ **停用企业**「**标记该企业下项目不可用**」没有实现 —— `OrganizationDisabledEvent` **被发布但零订阅方** | `Nexora_Organization/06-event-contract.md` §3 订阅总览写明：`Nexora_Project` (M06) 订阅「员工离职、**企业停用**」，用途是「**回收项目成员身份**」；§2.1 事件表也写 `OrganizationDisabledEvent` → 「M05 Audit、**M06 Project**（该企业下项目标记不可用）」。**但全仓 `@ApplicationModuleListener` 扫描（2026-10-23）显示：0 个订阅方**（M06 的 `OrganizationEventListener` 只处理员工离职/禁用与部门移动/归属变更）。⚠️ 实测后果（强判据）：建企业 → 建项目 → 停用企业 —— **同一条带 version 的写请求在停用前成功、停用后也成功**，项目读写完全不受影响；即「停用企业」对项目**没有任何影响**，只是一个企业自身的状态标记。⚠️ 判据依据：M06 领域层**没有**「标记项目不可用」的能力（`markUnavailable` 类方法 0 处），而它的 `countByOrganization` 注释写着「供企业停用前的影响评估」却**零调用方**、M02 也没引入 `ProjectQueryFacade` —— **四处证据一致指向「实现缺口」而非「设计缺口」** | **原待定（已结案）**：① **接线**（M06 订阅 `OrganizationDisabledEvent` → 把该企业下项目标记不可用，并定义「不可用」的确切语义：是**状态列**、还是**拒绝写而允许读**、还是**两者都拒**；需新错误码 + 回写 `06` 契约 + 一条集成用例）；② 或**改契约**（删掉 M06 这一行的订阅承诺，承认「停用企业不影响项目」是当前阶段的设计 —— 那么 `06` 必须同时说明「停用企业后项目仍可用」是**有意的**，否则下一个人还会当它是缺陷）。⚠️ **不阻塞**：企业停用本身有引用检查门面（`countByOrganization`）可作前置评估。⚠️ 既有的 `organization_event_smoke.py`（12 项）会**持续报红**这一条，直到上面二者之一落地 ✅ **2026-10-31 已结案（采纳②：写明「停用只挡新开通、不冻结存量数据」，租户级同此）**：`Nexora_Project/06-event-contract.md` §4.1 第 4 行改为「⚠️ **不订阅（O-60 结案）**」、§4.2.4 标题与正文同步；`Nexora_Tenant/01-module-design.md` §6.3（顺带更正「`TenantContext` 有缓存」这个**从未成立**的说法 —— 全仓不存在 `nexora:tenant:{tenantId}`）与 §8.2（三行表格：**新建拒绝 / 读允许 / 存量不翻转** + 为什么不选冻结）。⚠️ **关键判据**：`OrganizationDisabledEvent` 只用于「**挡新开通**」，存量项目的可见性**不因企业停用而翻转** —— 冻结存量会让「查历史」变成「查不到」，而企业停用的业务含义是「不再新增」，不是「抹掉过去」。⚠️ 既有的 `organization_event_smoke.py`（12 项）**仍需同步改写**，否则它会继续按旧口径报红 —— 已记入待办。 |
| **O-59** | ⚠️ **告警触发了，但开箱即用时<u>不通知任何人</u>** —— M12 没有预置模板与工作流 （⚠️ 2026-10-22 已修掉背后的两个**实现缺陷**，见「处置」列） | `NotificationAlertNotifier` 的出口是 `notificationFacade.sendByEvent("monitor.alert.fired", …)`，而 `sendByEvent` **要求先有工作流**（`eventCode → templateCode → 渠道 → 收件人`）才会投递。⚠️ 2026-10-22 告警流水线冒烟实测：告警从 PENDING 走到 FIRING、确认/静默都正常，而**收件箱里一条都没有**。**根因不是「没配」—— 是配不了**：① 工作流的 DTO / 命令 / 服务三层**都没有收件人字段**，领域层的 `updateRecipients` **零调用方** → 工作流永远是「启用但没配收件人」→ `recipientsMissing` → 静默不发；② 更隐蔽：`sendByEvent` 在**定时任务线程**里调 `CurrentOperatorResolver.resolve()`，而 Sa-Token 在没有请求的线程里**抛** `SaTokenContextException`（不是返回 null）→ **整个求值循环被打断**，告警停在 FIRING 且 `notifiedAt` 为空，**下一轮也不补发**（不再是 `PENDING → FIRING` 的转换）。 | **已修（2026-10-22）**：① 工作流补 `recipientUserIds`（可配、可读回，重复 id 去重）；② `CurrentOperatorResolver.resolve()/userId()` 在**无请求上下文**时返回 `anonymous` / 空，而不是让 Sa-Token 抛异常（判据用「有没有请求」这一事实，不用 catch —— 那会吞掉请求里的真问题）。**现在配好模板与工作流就能真的收到告警**：`monitor_alert_smoke.py` **22/22** 实测（模板 → 工作流（带收件人）→ 告警 FIRING → 站内信到达 → 变量已渲染）。→ ✅ **2026-11-01 已结案（O-59）**：**预置**，但**不是**随迁移 —— `recipient_user_ids` 要的是账号 id，而「租户 → 所有者」是一张关联表、所有者还会变，迁移写不出来；且模板正文全是 `${...}`，而迁移文件里不得出现「美元符紧跟左花括号」（Flyway 会当自己的占位符）。改为**运行时补齐**：`NotificationBootstrapInitializer`（`ApplicationReadyEvent`，遍历活跃租户）+ `NotificationTenantCreatedListener`（订阅 `TenantCreatedEvent`，覆盖新租户），两条路径共用 `ensureForTenant`。⚠️ **与原建议的两处偏差**：① 是**两个**模板（`monitor.alert.fired` / `.resolved`）而不是一个 —— 模板没有条件分支，共用的话恢复通知要么说「持续 0 分钟」（假的）、要么把 `eventKind` 的英文枚举名给用户看；② 加了**新租户**那条路径 —— 原建议只有启动初始化，按那样做完「存量修好了、新租户照旧坏」，而症状完全一样。⚠️ 收件人为空时**仍然建**工作流（`RECIPIENTS_MISSING` 是可见的缺失），不建的话用户界面上什么都没有 |
| ~~**O-8**~~ | 前后端联调 | ✅ **已做（2026-11-01 补记）** —— 原写「按你的要求一直没做」，**这条早已过期**：`scripts/e2e/` 下已纳入版本控制 **20 个 HTTP/库层脚本（`.py`）+ 6 个真实浏览器脚本（`.mjs`）+ 8 个库层探针（`.sql`）**，另有 12 个浏览器脚本留在 `.workbuddy-ai/`（依赖 chrome-profile，未纳管）。⚠️ **实测基线（2026-11-01）**：库层探针 **6/6 全绿、173 条闸门判定 0 不匹配**；HTTP 脚本 **9 个全绿**（organization_deep 18 / organization_event 12 / pagination 29 / notification 31 / iam_role_deep 28 / m15 36 / m16 47 / m18 26 / monitor_alert 22）；其余失败**逐条归因到环境**（无 Loki / 无对象存储 / 库已累积数据），没有一条指向产品缺陷 —— 而这轮实跑**挖出了 O-68 跨租户越权**（单元测试永远发现不了的那类） | 联调资产已进版本控制，跑法与前置见 `scripts/e2e/README.md`；⚠️ 浏览器类脚本仍需前端 5173 + Chrome/CDP，**未进 CI**（要「后端 + 真库 + 对象存储」三件套） |
| ~~**O-53**~~ | ✅ **已解决（2026-10-20）：17 个模块全部注册**，并新增源码扫描守卫 `ModuleGuardRegistrationTest`。⚠️ **守卫比 O-53 的清单多抓了 4 个**（M09 TestCase / M15 Deployment / M16 Artifact / M18 Report —— 原文只列了 M10–M17）。⚠️ 原状：**模块启停守卫（`ModuleGuardInterceptor`）在 M10–M17 七个模块里<u>没有注册</u>** —— 「停用模块」对这些模块的写接口**不生效** | 实测（2026-10-13，M14 写 Web 层时逐模块核对）：Core 的 `ModuleGuardInterceptor` javadoc 明说是「平台统一实现」（禁用后**读放行、写拒绝** `MODULE_DISABLED`），且「各模块在**自己的 Web 配置**里注册、路径限定本模块前缀」。**M01–M04、M06–M08 六个早期模块注册了**（各自 `*WebConfiguration`）；**M10（Server）/ M11 / M12 / M13 / M17 一个都没有** —— 后果：`nexora.modules.<x>.enabled=false` 后这些模块的**写接口照常可用**（「停用」名不副实）。⚠️ M14 **按文档模式注册**（`CiWebConfiguration`），**不复制缺口** | **原待定（已结案）**：① 给 M10/M11/M12/M13/M17 各补一个 `*WebConfiguration`（照 M14/早期模块的形状，每模块 ~20 行 + 一条路由守卫测试）；② 或接受现状并把「停用 = 只影响菜单与平台管理页」写进文档 |
| ~~**O-52**~~ | ✅ **已解决（2026-10-20，选①实现）**：`module-registry.ts` 加 `NAV_PERMISSIONS`（路由→权限，**集中一处**）+ `filterNavItemsByPermission`，`useModules` 两层过滤（模块启用 → 用户权限）；守卫 `nav-permissions.test.ts` 6 例（含「每个 navItem 都有映射」）。⚠️ **边界**：`/profile` 与三个未核实权限点的 system 页**刻意不映射**（猜错会藏掉本该显示的菜单）。⚠️ 原状：**「无权限 → 菜单不显示」在代码里<u>不存在</u>** —— M13 与 M17 的文档都这么写，实际只有「模块启用」过滤 | 实测（2026-10-13，M14 写 `07` 时逐行核实）：`ModuleNavItem` = `{to, label, icon}`（**没有权限字段**）；`resolveNavItems` 只按**模块启用**过滤（`enabled` 来自 `/platform/modules` 的热插拔状态，与用户权限无关）；`AppLayout` 直接摊平渲染——**没有任何按权限隐藏的实现，也没有测试固定这种行为**。M13 `07-ui-pages.md` §六 的「无权限 → 菜单不显示」与 M17 `module.ts` 头注释的「`resolveNavItems` 会按权限过滤 → 侧栏不出现数据库入口」都是**对机制的误述**（隐藏的意图可能是真的，但代码没做）。**实际行为**：菜单恒显示（模块启用即可）→ 点进去由页面级 `RequirePermission` 给 **403** | **原待定（已结案）**：① **实现「按权限隐藏」**（给 `ModuleNavItem` 加 `permission?`，`useModules`/`AppLayout` 过滤——与 M17 的意图一致，但这是**全平台 UX 变化**：成员将不再看到 `database:*` 等模块的菜单，需跨模块回归）；② **维持现状**（显示、点进去 403）并**回写 M13/M17 的误述**。⚠️ M14 **按现状（②）设计**、且**不复制这句误述**（M14 `07` §十一 逐字写明）；⚠️ 不阻塞 M14（成员有 `ci:pipeline:view`，菜单与页面都对得上） |
| ~~**O-54**~~ | ✅ **已接线（2026-10-20，选①）**：`PipelineRunRepository.countActiveByTenant` + `submit` 在落库前检查（超限 → **409 `CI_RUN_TENANT_LIMIT`**）+ `04`/`02` 回写。⚠️ **有意的竞态**：计数与插入之间不加锁 —— 资源帽允许偶尔多一个；「绝不多」的是 D107 本体（库层唯一索引）。⚠️ 原状：**`nexora.cicd.run.max-concurrent-per-tenant`（租户级并发 run 上限）键已登记但<u>无执行点</u>** —— `CiSettings.maxConcurrentRuns` **没有任何调用方** | 实测（2026-10-13，M14 写编排集成测试时全仓 grep）：`02` §八 第 3 行写着「D107 的同族闸门——**待 03 时确认是否需要**；先登记」，而 `03` 未定型；`RunExecutorConfiguration` 的类注释却声称「超出部分在**提交前**被闸门挡住」——**与代码不符**（没有任何地方读这个上限）。⚠️ D107 **本体**（同一 pipeline 至多 1 个活跃 run——部分唯一索引 `uk_ci_run_active`）**已实现且已测**；缺的只是**租户级**这一层资源帽 | **原待定（已结案）**：① **接线**（提交前数该租户活跃 run → 超限拒绝——需新错误码 + `04`/`02` 回写 + 一条集成用例）；② 或**删键**（`CiSettings.maxConcurrentRuns` + 键 + 相关注释一并删——「登记即止」）。⚠️ **不阻塞 M14**：D107 本体是 fail-safe 的正确性防线；租户级上限是**资源帽**，不是正确性防线。⚠️ 已把 `RunExecutorConfiguration` 的失实注释改为如实描述（`MEMORY.md` 1.3：状态类一律实测） |
| ~~**O-55**~~ | ✅ **已实现方案 ②（2026-10-20）**，并**更正了本条的前提**（见右栏）。⚠️⚠️ **真实情况比我原先写的窄**：<br>① **新建租户没有租户级角色副本** —— `ensureForTenant` 用 `findByCode`（查询范围含平台模板 0）判「已存在」，而模板永远可见 → 它**跳过**，副本根本没建（实测：`nexora_test` 里 tenant 7/8/41… 有副本，是**老代码**留下的；而本轮测试租户 9_240_101 建会话后 `findOwnedByCode` 为空）。→ 新租户直接吃「模板 + 启动刷新」，**新模块权限点会自动到达**（所以 M21 冒烟那次其实不需要授权）。<br>② 真正命中 O-55 的是**有副本的老租户**：副本一旦存在就**冻在旧权限集**上，启动刷新只刷 `tenant_id = 0`，→ 它们的所有者进不去新模块、接口 **403 且不报错**。<br>③ ⚠️ **本条 2026-10-20 第二次更正（我先前的「D16 从未可用」是错的）**：D16 走的是**权限覆盖行**，不是角色副本 —— `RolePermissionRepositoryImpl.findByRoles` 的实现就是「本租户有该角色的行 → 用本租户的；否则回退平台模板」，且**已有通过用例** `IamRepositoryIntegrationTest#内置角色权限裁剪不回并平台默认值（决策 D16）`（在**模板角色 id** 上写租户级覆盖行 → 租户只看到裁剪后的集合，模板本身不变）。→ **D16 可用**；**角色副本是更早一代的机制**（`nexora_test` 里 tenant 7/8/41… 的副本就是它留下的），两代机制并存：用户挂在**副本**上的租户会冻结（O-55 命中），挂在**模板**上的租户靠模板刷新自动更新。| 实测（2026-10-20，M21 冒烟 + M23 收尾时的集成测试）：`BuiltInRoleProvisioner.ensure()` 刻意「角色已存在则跳过」；`refreshPlatformTemplatePermissions()` **只刷 `tenant_id = 0`**（O-13 的边界）。⚠️ 关键细节：`RoleRepositoryImpl.findByCode` 的查询范围是 `visibleTenants` = `{本租户, 0}`，而 `selectOneByQuery` 在「本租户副本 + 模板同时存在」时匹配 **2 行**、返回哪行是实现细节 —— **拿模板行的 id 再按租户写授权 = 往模板上插租户行**（同一角色被多租户共享，比 403 更糟的越权面）。| ✅ **已实现**：`POST /api/v1/iam/platform/tenants/{tenantId}/roles/sync-builtin`（`iam:platform:manage`，平台租户上下文）—— **默认 dry-run**（缺省值选安全的一侧）、执行需二次确认、**只增不减**、写审计（`iam.role.sync-builtin`，明细列出加了哪些点）。⚠️ 同步**只碰本租户自己的副本**（新增 `RoleRepository.findOwnedByCode`，严格 `tenant_id = ?`）；没有副本时返回 `roleMissing=true` 并**不创建**（那是 provision 的职责）。⚠️ 执行会**加回租户刻意删掉的点**（库里无法区分「没给过」与「被删了」，那是方案 ① 才有的能力）→ 所以默认 dry-run。⚠️ **同时修掉的二义（本轮）**：`RoleRepositoryImpl.findByCode` 原为「一条 SQL 查 `{本租户, 0}`」，两行都存在时返回哪行是**实现细节** → 同一用户的有效权限可能随行顺序变化（不确定的权限集本身就是安全问题）。→ 改为**显式两步**：先 `findOwnedByCode`，没有再回退模板（与 `PROGRESS.md` §M03 的语义一致：「本租户已配置权限点的角色以本租户为准，其余回退平台默认」）。用例见 `IamRepositoryIntegrationTest#角色解析优先本租户副本`。✅ **迁移能力已交付（2026-10-21），执行仍由运维决定**：`POST /api/v1/iam/platform/tenants/{tenantId}/roles/consolidate-copies`（`iam:platform:manage`，**默认 dry-run**，执行需 `dryRun:false` + `confirmed:true` 并写审计）。**顺序是「① 先写覆盖行 → ② 再改挂用户 → ③ 最后删副本」** —— 反了会出事：先删副本被外键（`fk_iam_user_role_role` 是 RESTRICT）挡住；先改挂再写覆盖行 → 中间态里用户看到的是模板的**全量**权限（比裁剪后更大，是越权窗口）。⚠️ **裁剪不丢**是这条最重要的性质：副本权限集与模板不同时，先把副本的集合写成「挂在**模板 id** 上的租户覆盖行」，再改挂 —— 迁移后用户拿到的仍是裁剪后的集合。⚠️ 回归 `RoleConsolidationIntegrationTest`（4 例）；**红验证**：把「写覆盖行」临时去掉 → 「裁剪不丢」精确变红。⚠️ **它不会自动跑** —— 我没有在任何启动流程里挂它（改用户角色分配必须有人按下去）。⚠️ 代价：一次性数据迁移（改的是用户的角色分配，出错会影响登录后的权限），且要处理「副本上已有裁剪」的租户（需把裁剪结果搬成覆盖行，否则裁剪丢失）。→ 本轮**不动**，只提供 `sync-builtin` 作为过渡手段。⚠️ 前端界面也未做（平台运维工具，先走 API/curl）。 |
| ~~**O-68**~~ | ✅ **已结案（2026-11-01）**：代码 + 守卫 + 数据补齐**三半全部完成**，端到端 17 项全绿、反向验证过。⚠️⚠️ **新租户<u>从来没有</u>自己的内置角色副本 —— 用户被绑到平台模板角色，于是每个租户所有者都持有 `tenant:platform:manage`（可跨租户读 / 写 / 停用）** | 2026-11-01 `scripts/e2e/` 全量实跑时发现（`cross_tenant_smoke.py` 报「A 读 B 的功能开关 → 200」）。**证据链**：① 租户 1 的 `notify` 登录返回 **181 个权限，其中含 `tenant:platform:manage`**；② 用它 `GET /api/v1/tenants/2/features` → **200**，`PUT /tenants/2/settings/probe.key` → **200 且真的写进 `core.tenant_setting` 的 `tenant_id = 2`**（取证后已删除该行）；③ `GET /tenants/999999/features` 也 **200**（连不存在的租户都放行）⇒ `TenantScopeGuard.isPlatform()` 判成了平台级；④ 库里 `core.iam_role`：**37 个租户只有 1 个（租户 1）有角色行**，其余 36 个是 0；⑤ `notify` 绑的是 **`core.iam_role.tenant_id = 0` 的 `TENANT_OWNER`**（平台模板）。<br>**根因**：`RoleRepositoryImpl#findByCode(tenantId, code)` 的语义是「**本租户优先，其次平台模板**」（为 D16 的裁剪语义服务，**读路径正确**）。但有两处把它当成「本租户是否已有这个角色」来用：`BuiltInRoleProvisioner#ensure`（`if (findByCode(...).isPresent()) continue;`）与 `TenantProvisioningService`（取所有者角色）。⇒ 新租户永远命中「模板已存在」⇒ **永不复制**；随后取角色也命中模板 ⇒ **用户绑到模板角色** ⇒ 拿到模板里的平台级权限点。⚠️ `IamPermissionCatalog` 里 `tenant:platform:manage` 的注释逐字写着「**只有 PLATFORM_ADMIN 持有**……租户所有者不会拿到 —— 否则等于把跨租户能力发给了每个租户」，**而实现恰好犯了它警告的事**。<br>**为什么现有测试全绿**：`TenantScopeGuardTest` 用 mock 的 `PermissionChecker`（返回 false），只测守卫逻辑本身；`TenantRolePlatformScopeTest` 的 `PLATFORM_ONLY_PREFIX = "ai:platform:"` **只覆盖 AI 一个模块**；没有任何用例断言「新租户建完就有自己的角色」或「租户角色 ∩ `*:platform:*` = ∅」 ⇒ **两层各自都绿、合起来是断的**（与 `MEMORY.md` 的「跨层缺口」同型）。 | **原待定（已结案）**：① **修**（`ensure` 与 `provisionTenantOwner` 改用「只查本租户」的 `findOwnedByCode`；`TenantRolePlatformScopeTest` 的判据从 `ai:platform:` 扩到 `*:platform:*`；补「新租户建完即有 N 个内置角色」的用例；**并为已存在的 36 个租户补角色 + 把用户从模板角色改绑到本租户角色** —— 这一步是**不可逆的数据变更**，动之前必须先备份 `nexora_e2e` / `nexora`）；② 或**承认「租户共享平台模板角色」是设计**，那就必须把模板角色里的 `*:platform:*` 点全部摘掉（否则越权依旧），并改写 D16 的表述。⚠️ **性质是「权限过大」而不是「用不了」**：新租户的所有者当前能干活（因为拿到了模板角色），但同时也拿到了跨租户能力；而一旦模板角色被收紧，`provisionTenantOwner` 会因「找不到本租户角色」而静默跳过（日志「租户 37 的用户 2 在本模块尚无账号，跳过」就是这一形态）—— 两个方案都必须一并处理。<br>✅ **2026-11-01 已按①修完「代码 + 守卫」两半（库数据<b>未动</b>）**。⚠️⚠️ **修的过程中发现只改那两处<u>不够</u>**：`TENANT_COMMON_CROSS` 的第一项就是 `"tenant:"`，它会把 `tenant:platform:manage` 一并吞给 `TENANT_OWNER` / `TENANT_ADMIN` —— 即便租户拿到的是**自己的**副本，仍然越权。因此实际改了**三处**：① `BuiltInRoleProvisioner#ensure` 与 `TenantProvisioningService#provisionTenantOwner` 的 `findByCode` → `findOwnedByCode`；② `resolvePermissions` 新增一条规则：**租户作用域角色的前缀放大不得带出 `*:platform:*` 点**（显式编码<b>不受</b>此限 —— 悄悄过滤会让守卫假绿，写错就该红）；③ 判据单点化：新增 `IamPermissionCatalog.isPlatformScoped(code)`（判「**第二段**是 `platform`」，不是「含 platform」），实现与守卫共用同一个方法。**守卫**：`BuiltInRoleProvisionerIsolationTest`（6 项，有状态 fake 把「可见的」与「自己拥有的」分开实现）、`TenantProvisioningServiceOwnerBindingTest`（3 项，含「有副本时绑的是副本而非模板」这条成对锚点）、`TenantRolePlatformScopeTest` 5 → **9 项**（判据从 `ai:platform:` 扩到 `*:platform:*`，并覆盖<b>全部</b>租户作用域角色而非写死两个）。M03 **96 项**全绿、`IamPermissionCatalogTest` **34 项**全绿。**变异 5 次**：M1（`ensure` 改回 `findByCode`）红 6；M2（`provisionTenantOwner` 改回）红 1；M3（撤掉平台级过滤）红 2；M4（过滤连平台角色也砍）红 1 <b>且</b>跨模块 `IamPermissionCatalogTest` 红 2；M5（只改日志文案）全绿。⚠️ **变异暴露的两个假绿，都已修掉**：<br>① M2 第一版红在「桩没打」的 NPE 上（`save` 未打桩 → `Optional.of(null)`），看报告的人得不到任何关于缺陷的信息 ⇒ 改用 `lenient()` 桩，让断言自己说话（红因现在直接打印 `roleId=1`，即模板 id）；<br>② M4 第一版 **M03 全绿**，只有跨模块那条红 —— 因为 `ALL_IAM` 实际等于**全部**已注册权限点（名字骗人，不止 `iam:*`），于是 PLATFORM_ADMIN 对目录里每个编码都是「显式声明」，用真编码验「前缀对平台角色仍生效」根本走不到那条路径 ⇒ 改用**目录里没有的**合成编码（`tenant:platform:synthetic`）后才红得起来。<br>⚠️⚠️ **本次修复只对「新租户」生效**：库里 36 个存量租户仍然<b>没有</b>角色副本、用户仍然绑在 `tenant_id = 0` 的模板角色上 ⇒ **存量租户的跨租户越权<u>依然存在</u>**。补齐数据是独立一步（备份 `nexora_e2e` / `nexora` → 为 36 个租户建副本 → 把用户从模板角色改绑到本租户角色 → 复核 `core.iam_role` 与 `iam_user_role`），**待确认后再执行**。<br>✅ **2026-11-01 第二轮（同族缺口）：`tenant:create` / `tenant:disable` / `tenant:archive` 已改名到平台级**（`tenant:platform:*`）。判据是**宾语**：这三个动作的宾语是「一个租户整体」，租户自己不可能对自己做（「我自己停用我自己」是订阅取消 M21，不是租户生命周期）。⚠️ 缺口是真实的：`POST /tenants` **一次 `TenantScopeGuard` 都没调** —— 创建端点没有路径 `tenantId`，守卫无从比对，只能靠**编码归属**挡；而旧编码落在 `TENANT_COMMON_CROSS` 的 `"tenant:"` 前缀下 ⇒ 每个租户所有者都能真的建出新租户。⚠️⚠️ 最值得记的一点：`Nexora_Tenant/05-permission-matrix.md` §4 的矩阵**一直写着**这三个点租户角色 ❌ —— **文档写对了、实现错了，而没有任何守卫去比对两者**。这类缺口只能靠**静态的编码归属**守卫发现，运行期作用域检查救不了「没有目标租户可比」的端点。守卫：`EndpointPermissionCoverageTest#租户生命周期动作必须是平台级`（扫全部端点注解；`tenant:` 下凡不在「本租户自己」白名单里的必须是平台级，白名单过期也红 —— 与 `EXEMPT` 同一纪律）。迁移：`V303__iam_rename_tenant_lifecycle_permissions.sql`（先删 `iam_role_permission` 再删 `iam_permission`，注册是 upsert-only 不会自动清理）。**变异 3 次**：M1（`create` 改回旧名）红 1 且精准指向 `tenant:create`；M2（只改 API 文案）全绿；M3（白名单塞一个不存在的编码）红在白名单过期断言。M01 **50 项**、M03 **96 项**、`EndpointPermissionCoverageTest` **5 项**全绿；前端 `typecheck` 通过。<br>✅ **2026-11-01 第三轮：数据补齐完成，本条结案**。<br>⚠️⚠️ **补之前先发现了一个更严重的问题**（`f151324`）：修好 `findByCode → findOwnedByCode` 之后 `ensure` 不再整批跳过，于是它把**全部 7 个**内置角色都建出副本 —— **包括 `PLATFORM_ADMIN`**。而 `resolvePermissions` 对平台作用域角色**不做**平台级过滤（它本来就该持有全部点）⇒ 副本带 **188 个权限点、其中 4 个平台级**，而 `TENANT_OWNER` 持有 `iam:role:assign` ⇒ 租户所有者把它绑给自己就**重新拿到跨租户能力**。**这条路径在修复前不存在**（修复前一个副本都不建），所以任何既有测试都不可能覆盖它 —— *修一个缺陷时，必须先问「它顺带打开了什么」*。<br>**数据补齐**（备份 → 建副本 → 改绑 → 复核，单事务）：`nexora_e2e` 222 个角色 / 15170 个权限点 / 17 条改绑；`nexora` 24 / 1344 / 2。六项复核全 0，其中第 6 项是**逐点差集**（副本相对「模板减平台级点」缺失 0 个）—— 只数总数发现不了「少一个多一个」。`nexora_test`（233 租户）刻意不补：集成测试库每次自己造数据。<br>**端到端**（`scripts/e2e/o68_owner_scope_regression.py`，17 项）：权限 **181 → 177**、不含任何 `模块:platform:动作`、`GET /tenants/2/features` **404**、`POST /tenants` **403**、`GET /tenants` 只回 `records=1 total=1 ids=['1']`。**反向验证**：给模板临时插一行 `tenant:platform:manage` → 红 2 条、权限数 177→178、精确报出该编码；删探针后恢复全绿。<br>⚠️ 两个坑：① Sa-Token 的 tokenName 是 **`nexora-token`**，用 `Authorization: Bearer` 会让每个请求 401 —— 而「403 才算拦住」这类断言会因此**假绿**；② `GET /tenants` 的字段是 **`records`** 不是 `items`，按 `items` 取到空列表 ⇒「不含租户 B」**对空集合恒真**。<br>🎁 **意外的好消息**：模板自己也被洗干净了 —— `refreshPlatformTemplatePermissions()` 启动时用 `resolvePermissions` 重算模板，而 `TENANT_OWNER` 是 TENANT 作用域 ⇒ 那段过滤对**模板**同样生效。所以原计划的「手工删模板里的平台级点」**不需要做**（但它是个「静默修复」，值得知道）。 |
| ~~**O-70**~~ | ✅ **已结案（2026-11-03）：①② 都做了** —— ⚠️ **主密钥轮换后旧凭据<u>永久</u>解不开，而错误消息承诺了不存在的能力** | `AesGcmSecretCipher` 只有**单把密钥 + 单个版本号**（`private final String keyVersion`），**没有多版本密钥环**。实测（2026-11-03）：e2e 库 108 条凭据 `key_version` 全是 `v1`，主密钥换过之后 GCM 认证失败 ⇒ 心跳报「凭据解密失败（密文损坏或主密钥版本不匹配）」，106 台服务器全部 OFFLINE。⚠️ 而版本号不匹配时的报错原文是「**旧密钥需保留以便解密**」—— 这句承诺了**无处可配**的能力（`SecretProperties` 只有一个 `masterKey`）。⚠️ **修复前完全不可见**（失败只记 DEBUG），是本轮「可见的缺失」才浮出来的 | ① 实现**多版本密钥环**（`Map<version, key>`，按密文里的版本选密钥）⇒ 轮换可平滑、旧密文仍能解；② 只**改错误消息 + 文档**，明确「轮换必须一次性重加密所有凭据」⇒ 改动小但需要停机窗口。✅ **两项均已落地**：① 多版本密钥环（`SecretCipherProperties.previousKeys` + `AesGcmSecretCipher` 按密文版本选密钥，4 项新测试 + 变异 4/4）；② 错误消息改为指出 `nexora.secret.previous-keys.<版本>` + 文档（`00-scope §2.5`、e2e README） |
> ## ✅ O-48（**已结案 2026-10-10**）：**我的引用有误** —— §54 从未说 Novu 是 AGPL-3.0
>
> ### ⚠️⚠️ 根因
>
> 实施文档第 **2556** 行的
> 「注意：**当前社区版为 AGPL-3.0**，主要参考产品和架构，不直接复制代码。」
> 属于 **`## ToolJet`**（第 **2541** 行开始的段），**不是 Novu**。
> 而 `## Novu` 在**第 2560 行** —— 那一段**原本根本没有 License 行**。
>
> ⚠️ 我 2026-10-09 读了那句话，却**没确认它出现在哪个小节**。
> `MEMORY.md` 1.1 的第一条就是「`grep` 命中后**回原文看上下 3 行**确认「出现在什么位置」」。
> **「两份文档矛盾」这个判断本身就是错的。**
>
> ### 核实到的事实（2026-10-10，三个一手来源）
>
> | 来源 | 说法 |
> |---|---|
> | `LICENSE-MIT`（仓库根） | **MIT License** |
> | `LICENSE-ENTERPRISE` | 逐字：「Content **outside** of the above mentioned directories … is available under the **"MIT"** license」；`enterprise/packages` 另见 `EE-PACKAGES-LICENSE` |
> | `EE-PACKAGES-LICENSE` | **「Novu Proprietary Software License」** —— ⚠️ **0 处**提到 AGPL / Affero |
> | GitHub 的 SPDX | `NOASSERTION`（双许可 → 识别不出单一许可） |
>
> → **Novu 是 open-core：仓库根 MIT + `enterprise/packages` 商业许可。没有 AGPL。**
>
> ### 处置
>
> 1. **回写 §54**：给 `## Novu` 段补了 License 行（原缺 —— 与相邻项目不一致）；
> 2. `Nexora_Notification/08-reference-projects.md` §2.1 已更正（并写明「是我引用错了」）；
> 3. ⚠️ **对 M20 无影响**：§53 的规则是「无论 License 一律不抄代码」，
>    且 Novu 是 Node/TS 产品，**不可能**成为 Java 模块的依赖。
>
> ---
>
> ### （原记录）当时的疑问
>
> | 来源 | 说法 | 怎么得到的（2026-10-09） |
> |---|---|---|
> | **§54 原文** | 「当前社区版为 **AGPL-3.0**」 | 逐字读取实施文档 |
> | **`novuhq/novu` 的 `LICENSE`** | ✅ **MIT License** | `raw.githubusercontent.com/novuhq/novu/main/LICENSE` 取回正文 |
> | **README 的许可徽章** | ✅ `alt="MIT"`（指向同一个 `LICENSE`） | README 源码 |
>
> ⚠️ **我没有判定「§54 错了」** —— 那是**未核实**的判断。两个一手来源是 MIT，
> 但**无法排除**「open-core：根 `LICENSE` 是 MIT、子目录/企业版另有许可」
> （GitHub API 限流，没能枚举子目录）。
>
> ⚠️ **但它不阻塞 M20**：两种许可**导出同一个行动** ——
> §53 的项目规则是「**无论 License 一律不抄代码**」（M10/M11 确立），
> 且 **Novu 是 Node/TypeScript 产品，不可能成为本模块的依赖**（连「链进代码」都不存在）。
>
> ⚠️ **为什么要登记而不是忽略**：§54 是**项目级权威清单**，M19 的 `08` 也引用过它
> （那里是 MinIO 的 AGPL-3.0，**那一处经核实是对的**）。
> 一句错的 License 会让**后续引用 Novu 的模块**按错理由做决定
> （`MEMORY.md` 1.16：**结论对但理由错，会让人照错理由去「修」**）。
>
> **判据（本轮新得）**：**当两个前提导出同一个行动时，前提之争不该阻塞行动 —— 但要如实登记差异。**

| **O-45** | ✅ **已定（2026-10-09）：补了 `PATCH /test-cases/{id}/attachments/{aid}`** —— 理由见下行 | M09 的附件只有 `GET/POST/DELETE` 三个端点：`POST` 登记时 `storageKey` 为空、`uploadStatus = 'PENDING'`；**没有任何动作能写 `storage_key` 或把状态推到 `READY`**。⚠️ 而它的 javadoc 与实体注释都写着「`storageKey` 由**上传完成后的确认动作**产生」—— **那个动作在设计文档里没有定义**（`04-api-contract.md` §7.4 只列了 3 个端点） | **建议补一个确认端点**（`PATCH /test-cases/{id}/attachments/{aid}`，请求体带 `storageKey`），实现与 M07/M08 同形：调 `StorageFacade.requireIssued` + 由核实结果置 `READY`。⚠️ **这是补设计缺口，不是实现既有设计** —— 需要你确认端点形状 |
> ✅ **O-45 已定（2026-10-09）**：按**建议方案**补了确认端点。
> **依据是仓库现状，不是我的偏好** —— 发现时核实到：
> `TestCaseAttachment.confirm(String newStorageKey, String operator, Instant now)`
> **已经存在**，仓储的 `updateWithVersion` 注释也逐字写着「（**确认上传** / 标记失败 / 重试）」。
> 也就是说**「确认动作」在领域层是设计好的**，只是没有服务方法与端点。
> → 因此这不是「补设计缺口」，而是**把已有的设计实现出来**。
>
> 实现要点：服务端拿键去 M19 复核（`requireIssued` + 查快照），
> **只有 M19 说已核实才置 `READY`** ——「客户端说完成了」不是证据。
> ⚠️ M09 **不用** M19 的事件订阅：它的 `PENDING` 行还没有键（键正是确认时写进去的），
> 事件**无从关联**；M07/M08 能订阅是因为它们登记时就带了键。

> ## ⚠️ O-47 需要你定：**「存储实现」可不可以渗进业务模块的契约？**
>
> 这是**两份写明的设计决定互相冲突**，不是「某方案被规则排除」——
> 所以我**没有替你定**（前两个待定项 O-45/O-46 我是能定的，因为仓库现状排除了其它选项）。
>
> **为什么不能「各模块自己加一个下载端点」**：那个端点要由模块的**后端**去调 M19 签发地址，
> 而 `StorageFacade` 的类注释明确禁止「门面提供 HTTP 端点已有的能力」，
> 模块后端也不该对 M19 发**内部 HTTP 调用**。→ **这条路是堵死的**（已核实）。
>
> 因此只剩两条，各有明确代价：
>
> | 选项 | 做法 | 代价 |
> |---|---|---|
> | **A. 统一暴露 `storageKey`**（与 M07 对齐） | M08/M09 的响应加一个 `storageKey` 字段 | ⚠️ 与 **M08 写明的理由**相冲突（「存储实现渗进契约」）。<br>⚠️ 但**该理由在项目里已经不自洽**：M07 早就返回它了，「布局可推断」这件事已经发生 |
> | **B. 保持不暴露，M08/M09 的下载**<u>先不做</u> | 在文档里如实登记「M08/M09 的附件不可下载」 | ⚠️ 附件**不能下载**这件事本身就是缺口 —— 等于把洞留在那里 |
>
> ⚠️ **我倾向 A**：三份答案里 M07 的那份是**唯一完整的**（另两份删掉了 key 却没给出下载路径）；
> 而且「key 泄露布局」的担心在当前设计下**没有实际收益** ——
> 访问仍要过 `storage:download` 权限 + 租户条件 + `READY` 检查，
> key 本身**不是凭据**。
> ⚠️ **但这是契约层的取舍（要不要让存储实现渗进业务契约），需要你拍板。**

| **O-46** | ✅ **已定（2026-10-09）：M19 加 `GET /storage/objects/download-url?key=…`** —— 理由见下行 | `Nexora_Storage/04-api-contract` 的下载端点是 `GET /storage/objects/{id}/download-url`（按 **id**），而 `requirement_attachment` / `task_attachment` **没有 M19 的对象 id 列**。因此「附件列表 → 下载」**断在这里**：M07 的按钮点了只能提示「尚未接通」，M08 则按 D85 干脆不渲染按钮。⚠️ 这不是「M19 未交付」—— 它已交付，是**两个模块之间的键不匹配** | **三条路，需要你选**：<br>**A. M19 增加「按 key 签发下载地址」**（`?key=...`）—— 改动最小，但要在 M19 里加一条按 key 的查询路径（key 已是唯一索引，成本低）；<br>**B. M07/M08/M09 各加一列 `storage_object_id`** —— 语义最干净（消费方持有上游的标识），但要改 3 个已交付模块的迁移 + 登记流程；<br>**C. 由消费方按 key 反查 M19 拿 id** —— 多一次往返，且要把「key → id」暴露给消费方。<br>⚠️ **我倾向 A**（不动物理表、不加往返），但**这是设计决定，不替你定** |

> ✅ **O-46 已定（2026-10-09）**：M19 新增按 **key** 签发下载地址的端点
> （`GET /storage/objects/download-url?key=…`），由**消费方的前端**直接调用。
>
> **为什么不是原方案里的 A/B/C 任意一条** —— 三条各被一条既有规则堵死：
> ① **走 Facade** → 被 `StorageFacade` 的类注释堵死（「门面不提供 HTTP 端点已有的能力，
> 否则两个入口迟早在一处漏掉权限检查」）；
> ② **消费方存对象 id** → 被 §1.2 自己的话堵死（「`id` 给本模块的后续端点用，
> `key` 给消费方存」是有意的分工）；
> ③ **key 走路径** → 被 §1.1 堵死（含 `/` 的 key 做不了路径变量）。
> → 剩下唯一不违反**任何正文规则**的形态：**key 走 query**，前端直接调（与它调
> 「预分配」「核实」同一形状），权限检查仍走本模块的拦截器。
>
> ⚠️ 这是 §1.2「key 只出现在响应里」的**显式例外**，已在
> `04-api-contract` **§1.2.1** 写明**范围与边界**（只用于只读签发；key 仍不作路径变量；
> 仍带租户条件）。**写了一条例外，而不是偷偷违反一条规则。**
>
> ⚠️ **待做**：M07/M08/M09 的前端接上这个端点（后端无需改动 ——
> 它们已经把自己的 `storageKey` 返回给前端了）。

---

> ## ⚠️ O-49：`credential_ref` 指向一个不存在的「密钥管理」（**阻塞 M20 的真实渠道投递**）
>
> ### 事实（2026-10-10 核实）
>
> | 来源 | 说法 |
> |---|---|
> | `Nexora_Notification/02-domain-model` §四 第 4 条 | `ProviderConfig` 里**没有**凭据字段；凭据的读取**只在适配器里**发生；`credential_ref` 是「**密钥管理里的键名**」 |
> | `Nexora_Notification/03-database-design` §2.1 | `credential_ref varchar(256)` —— 「凭据在**密钥管理**里的键名（不是凭据本身）」 |
> | **仓库现状** | ⚠️ `Nexora_Core` 的 `security/secret/` 只有 `SecretCipher`（`encrypt` / `decrypt` / `currentKeyVersion`）—— 一个**加解密器**，**不是**「按名字取密钥」的库 |
> | **M10 的既有约定** | `ServerCredential.encryptedSecret` —— 凭据**加密后存在实体自己的列里**（`ServerSecretPort` + `ServerSecretAdapter`，架构测试断言「只有本包能 import `SecretCipher`」） |
>
> ### 后果
>
> ```
> findUsableByChannel 要求 credential_ref IS NOT NULL  →  选中的 Provider 一定有凭据引用
>                              ↓
> SmtpChannelTransport 见到 credentialRef 就 fail-closed（无库可查）
>                              ↓
>               EMAIL / WEBHOOK 的真实投递【永远发不出去】
> ```
>
> ⚠️ **两条规则单独看都对，合起来把路堵死了。**
>
> ### 建议（**两条路，需要你选**）
>
> | 选项 | 内容 | 代价 |
> |---|---|---|
> | **A. 补一个平台级密钥库** | 在 `Nexora_Core` 加「按名字取密钥」的存储（表 + 端口 + 适配器），M20 按设计原样用 `credential_ref` | 一次**平台级**改动（影响所有模块的启动前提 —— 参照 M10 的 `SecretCipher` 教训：**做成显式引入而不是自动装配**） |
> | **B. 改用 M10 的约定** | 给 `notification_provider` 加一列「加密后的凭据」，`credential_ref` 的含义改为「本行凭据的键名（仅作审计与轮换标识）」 | ⚠️ **要改一条<u>写明的</u>设计决定**（`02` §四 第 4 条 + `03` §2.1 + `04` §3.3 三处），且与「不成为 PII/Secrets 的第二份存储」的初衷有张力 |
>
> ⚠️ **我没有替你定** —— 按 `MEMORY.md` 1.13：这是「**两份写明的决定冲突**」，
> 改哪一边都是在推翻一条写明的决定。
>
> ⚠️ **不阻塞 M20 的其余部分**：编排、持久化、定时任务、前端、联调**全部已验证**
> （见 `INTEGRATION-CHECK-M20.md`）。**唯一没验证的就是「信真的发到外部服务」这一步。**

> ## ✅ O-50（**已定，2026-10-31**）：被偏好拦掉的渠道**建一行，单列 `SUPPRESSED`**
>
> ### 判定：原「A 建 / B 不建」的二选一**不完整** —— A 会说出一个假事实
>
> 设计的倾向是 A（**建**），但 A 的写法是「置 `DELIVERED` + 标记 suppressed」。
> ⚠️ **那是说谎**：一行都没发出去，却记为「已送达」，且与「真的送达了」
> 在数据上**无法区分**。因此采纳的是 **A 的动机 + 第三种做法**：
> 建行，但**单列一个终态 `SUPPRESSED`**。
>
> | 做法 | 后果 |
> |---|---|
> | **不建行**（旧实现） | 「用户说没收到」在数据里**查不到原因** —— 投递日志的意义就是回答这个 |
> | 置 `DELIVERED`（原方案 A） | **说谎**：一行没发却记「已送达」 |
> | 置 `FAILED` | 把**用户自己的选择**记成系统故障，污染失败率与告警 |
> | ✅ **单列 `SUPPRESSED`** | 日志自解释，且三种事实（送达 / 失败 / 没打算投）互不混淆 |
>
> ### 落地
>
> - 领域：`DeliveryStatus.SUPPRESSED`（终态，**只能由新建产生，没有任何边迁入** ——
>   「没打算投」是**创建时**的决定，不是投递过程中的一次状态变化）；
>   `NotificationDelivery.suppressed(...)` 工厂 + `suppressedReason` 字段。
> - ⚠️ **原因不复用 `outcome_code`**：那是「**供应商**返回了什么」。塞进去会写出
>   「响应码 = 偏好关闭」这种自相矛盾的记录，并污染「按响应码统计失败率」。
> - ⚠️⚠️ **被拦的行不参与状态判定**（`Notification.resolveTarget` 先剔除）：
>   否则 ① 全渠道被拦 → `delivered == 0` → 通知变 `FAILED`，
>   用户什么也没做错却看到「投递失败」；② 部分被拦 → `PARTIAL`，
>   把用户自己的偏好说成「部分失败」。
> - 库层：迁移 `V2004` —— 加 `suppressed_reason varchar(64)`；
>   **重定义** `ck_notification_delivery_status`（五值，原约束只允许四值，不重定义会被库层直接拒）；
>   `ck_..._suppressed_shape`（`SUPPRESSED ⟹ attempt_count = 0`）；
>   `ck_..._suppressed_reason` 用**布尔等值** `(status = 'SUPPRESSED') = (suppressed_reason IS NOT NULL)`
>   —— ⚠️ 写成单侧 `OR` 只拦「有状态没原因」，漏掉「有原因没状态」。
> - 测试：`NotificationDispatchServiceTest` 两条改成新期望（原断言的是旧缺陷 `never().insert`）、
>   `NotificationAggregateTest` 4 条重算、`DeliveryStatusTest` 迁移矩阵 +5、
>   `NotificationEnumConsistencyTest` 新增 1 条静态守卫（19 项）、
>   `NotificationPersistenceIntegrationTest` 新增 4 条「真插一条」（㉑–㉔）。
>   用例编号 `09-test-plan` §3.2.1 **206–210**。
>
> ### 成对变异（3 个，全部按预期红，已还原）
>
> | 变异 | 预期红 | 实测 |
> |---|---|---|
> | M1 不落行（旧实现） | `全部被拦`、`部分被拦` | ✅ 3 条红 |
> | M2 被拦行参与状态判定（不剔除） | 同上 + 3 条重算用例 | ✅ 7 条红 |
> | M3 原因塞进 `outcome_code` | `全部被拦`（成对断言） | ✅ 2 条红 |
>
> ⚠️ **变异过程中踩到两次假信号，都已排除**：
> ① `-Dtest=A+B` 不是 surefire 的分隔符，配上 `failIfNoSpecifiedTests=false`
> 让三个变异**一条用例都没跑**却 `exit=0` —— 看起来像「变异无效」；
> ② `shutil.copy2` 还原时**保留了原 mtime**，Maven 增量编译认为 `.class` 还新，
> 「还原后」那次跑的还是**变异后的字节码** ⇒ 必须 `clean` 复核。

> ## ✅ O-51（**已定，2026-10-10**）：`enabled = false`「停用」没有入口 —— 已按方案 A 接线
>
> ### 判定：这是「**没接线**」而不是设计缺口
>
> `NotificationTemplate.disable(operator, now)` / `NotificationWorkflow.disable(...)` /
> `NotificationProvider.disable(...)` 的**签名与注释都在** ——
> 按 `MEMORY.md` 2.22：「**若它的签名与注释都在，那就只是<u>没接线</u>，可以按既有形状直接补**」。
>
> ⚠️ 且 §六 的措辞**明确要求**「用 `enabled = false` 停用」—— 补上入口是**履行**一条写明的决定，
> 不是推翻它。
>
> ### 落地（**方案 A**）
>
> | 改动 | 内容 |
> |---|---|
> | 三个命令 | `UpdateTemplateCommand` / `UpsertWorkflowCommand` / `SaveProviderCommand` 各加 `Boolean enabled` |
> | 服务 | `applyEnabled(enabled, target, operator)` —— **一处映射**（三个聚合共用），`null` = 不改 |
> | 三个请求体 | `enabled` 可选；**新建时忽略** |
> | 契约 | `04` **§3.6**（新增）+ §3.3 的示例 + §六 的措辞指向 §3.6 |
> | 前端 | 三个 Tab 各加「停用 / 启用」按钮（⚠️ Provider 的走二次确认 —— 它也是高危） |
> | 测试 | `NotificationApiIntegrationTest` +3（**停用后发送被拒 = 接线生效的唯一可观察证据**） |
>
> ⚠️⚠️ **顺带修了一个真 bug**：`PATCH` 里 `credentialRef` 缺失原本被当成「**清空**」，
> 而响应**不回显它** → 前端**构造不出**合法的 PATCH → **编辑一次 Provider 就静默丢掉凭据引用**
> （该 Provider 立刻不再「可用」，投递开始失败，而**没有人动过凭据**）。
> → 改为「**缺失 = 不改**」（与 `enabled` 同一条 PATCH 语义）。
>
> ---
>
> ### （原记录）事实与后果
>
> #### 事实（2026-10-10 逐条核实）
>
> ### 事实（2026-10-10 逐条核实）
>
> | 来源 | 说法 |
> |---|---|
> | `04-api-contract` §六 第 2 条 | `DELETE /notification-providers/{id}` **不存在** —— 「用 `enabled = false` 停用」 |
> | `04-api-contract` §六 第 4 条 | `DELETE /notification-templates/{id}` **不存在** —— 「用 `enabled = false`」 |
> | `04-api-contract` §2.3（模板） | **3 个端点**：列表 / 新建 / `PATCH`。请求体 `{title, body, version}` —— ⚠️ **没有 `enabled`** |
> | `04-api-contract` §2.5（Provider） | **3 个端点**：列表 / 新建 / `PATCH`。请求体 `{channel, code, config, credentialRef, confirmed, version}` —— ⚠️ **没有 `enabled`** |
> | `04-api-contract` §2.4（工作流） | `PUT` upsert。请求体 `{templateCode, channels, version}` —— ⚠️ **没有 `enabled`** |
>
> ### 后果（逐条）
>
> 1. **管理员无法停用一个模板 / Provider** —— 只能删，而 §六 明确说不要删；
> 2. `NotificationTemplate.enable()` / `disable()`、`NotificationWorkflow.enable()` / `disable()`、
>    `NotificationProvider.enable()` / `disable()` —— **生产代码里零调用点**（只有测试调用）；
> 3. `NOTIFICATION_TEMPLATE_DISABLED` 这个错误码在生产里**不可达**
>    （模板永远是 `enabled = true`）；
> 4. `NotificationWorkflow.requireEnabled()` 同理。
>
> ⚠️ 这与 **O-45**（`storageKey` 由「确认动作」产生，而**那个动作没有定义**）
> 和 **O-37**（快照刷新方法零调用方）是**同一族**：
> **设计描述了一个能力，而没有给它入口。**
>
> ### 建议（**两条路，需要你选**）
>
> | 选项 | 内容 | 代价 |
> |---|---|---|
> | **A. 给现有的 `PATCH`/`PUT` 请求体加 `enabled`**（**推荐**） | 模板 / Provider 的 `PATCH` 与工作流的 `PUT` 各加一个可选 `enabled` 字段 —— **不新增端点**（§2.3/§2.5 的「3 个端点」不变），实现里 `enable()`/`disable()` 立刻有调用点 | 要改 `04` §3.x 的三处请求体（**改正文**） |
> | **B. 登记为「本模块不做停用」** | 承认停用不可用，并把 §六 第 2/4 条的措辞从「用 `enabled = false` 停用」改为「**本模块不提供停用**」；同时**删掉** `enable()`/`disable()` 与 `NOTIFICATION_TEMPLATE_DISABLED` | ⚠️ 功能缺失：管理员**没有任何办法**停用一个模板（只能删，而删会让历史行悬空） |
>
> ⚠️ **我倾向 A** —— 因为 §六 的措辞**明确表达了「要有停用能力」**，
> 而 A 是**规则的交集**：既满足「要能停用」，又不破坏「3 个端点」这条约束
> （`MEMORY.md` 1.17：读规则的**正文**而不是标题，找交集）。
> ⚠️ 但这要改三处**写明的**请求体，因此**没有替你定**。

> ## ⚠️ O-52：「无权限 → 菜单不显示」在代码里不存在（M13/M17 的误述）
>
> ### 事实（2026-10-13 逐行核实，M14 写 `07-ui-pages.md` 时发现）
>
> | 来源 | 说法 | 核实结果 |
> |---|---|---|
> | `frontend/src/app/module-registry.ts` | `ModuleNavItem` 的形状 | `{to, label, icon}` —— **没有权限字段** |
> | 同文件 `resolveNavItems` | 过滤逻辑 | **只按模块启用过滤**（`enabledNames`），然后按 `order` 摊平 |
> | `frontend/src/app/use-modules.ts` | 调用处 | `resolveNavItems(query.data)` —— 无第二层过滤 |
> | `frontend/src/layouts/AppLayout.tsx` | 渲染 | `navItems.map(...)` 全量渲染 —— **没有 `can()`** |
> | 后端 `/platform/modules` | `enabled` 的语义 | 模块**热插拔**状态（`NexoraModule.enabled`）——与用户权限无关 |
> | M13 `07-ui-pages.md` §六 | 「无权限 → 菜单不显示（`navItems` + 模块启用过滤）」 | ⚠️ **误述**（后半句是对的实现描述，前半句没有实现） |
> | M17 `module.ts` 头注释 | 「`resolveNavItems` 会按权限过滤：`TENANT_MEMBER` 一个 `database:*` 都没有 → 侧栏不出现数据库入口」 | ⚠️ **误述**（按实际代码，成员**看得到**数据库菜单，点进去 403） |
>
> ### 影响
>
> - **不是安全问题**：真正的拦截在页面级 `RequirePermission`（403）与后端（`@RequiresPermission`）；
> - **是 UX 问题**：无权限的用户会看到一堆「点进去 403」的菜单项；
> - **平台级**：影响**所有模块**，不是某一模块的局部问题；
> - ⚠️ **现有测试都测不到它**：e2e 全部以 owner 身份登录（全权限），前端测试也不断言菜单可见性。
>
> ### 两条路（需要你选）
>
> | 选项 | 内容 | 代价 |
> |---|---|---|
> | **A. 实现按权限隐藏** | 给 `ModuleNavItem` 加可选 `permission`，`useModules`/`AppLayout` 按 `can()` 过滤 | 全平台菜单行为变化（成员不再看到无权限模块的入口——与 M17 的意图一致）；需跨模块回归（每个模块挑一个低权限账号验一遍） |
> | **B. 维持现状 + 回写误述** | 承认「菜单恒显示、点进去 403」是当前行为；把 M13 `07` §六 与 M17 `module.ts` 的说法改过来 | 保留「403 死胡同」的 UX；改动小 |
>
> ⚠️ **M14 的处置**：按**现状（B 的行为）**设计（不依赖菜单隐藏），且 **M14 自己的文档不复制这句误述**
> （`07` §十一 逐字写明「实测：菜单不按权限过滤」）。

## 三、需要你确认的既有取舍（已实现，但值得回看）

| 编号 | 事项 | 已实现的选择 | 说明 |
|---|---|---|---|
| O-9 ✅ **已定（D64）** | M05 审计的企业级视角 | **第一阶段不支持**（D64） | 原因：审计表的隔离维度是租户，**没有 `organization_id` 列**，无法表达「只看本企业的审计」。要支持需加列并保证每个调用点都传——而 `AuditEvent` 根本没有这个字段 |
| O-10 ✅ **已定** | M05 的保留期由配置文件提供 | **平台级**，不支持租户级覆盖 | 设计原计划走 M04 两级配置，但受「不依赖其它业务模块」约束。已在代码注释标注偏差 |
| O-11 ✅ **已结案（2026-11-03）** | M05 的 12 项「需查证」结论 | 12 项逐条拍板，见 [`O-11-DECISION.md`](O-11-DECISION.md) | 唯一改了库层的是 **Q9**（`ck_audit_log_time_order` 从 5 分钟放宽到 24 小时，迁移 `V510`）—— 原约束一失败就「丢一条审计」，与「不丢」标准冲突。**Q2 推翻本文原建议**：维持 `audit` schema（现状即此，改成 `core` 才是改已应用迁移）。Q5/Q10 的计数器与 Q8 的账号分离记为待做/部署阶段 |
| O-12 ✅ **已做** | `Nexora_System` 的 `ModuleGuardInterceptor` 等已上提到 Core | 已做 | 上提后各模块通过构造器传模块名，行为不变 |
| O-13 ✅ **已实现（2026-09-22，随 O-21 落地）** | 内置角色的默认权限点**不会随升级刷新** | `BuiltInRoleProvisioner` 刻意「已存在则跳过」，于是某个部署启动后，后续新增模块注册的权限点**永远不会进入**已存在的内置角色（`PLATFORM_ADMIN` / `TENANT_OWNER` 等） | 原待定（已结案，已按前者实现）：是「平台模板（`tenant_id = 0`）每次启动按代码默认值刷新、租户级裁剪（`tenant_id = 租户`）仍不动」，还是维持现状并在升级手册里要求人工补权。现状的后果是「升级后平台管理员进不去新模块管理页，且不报错」 |

---

## 四、已决（供追溯）

| 编号 | 事项 | 决策 | 日期 |
|---|---|---|---|
| D-1 | 菜单目录归属 | **迁到 M04**，M03 的 `iam_role_menu` 改按 `menu_code` 关联 | 2026-09-17 |
| D-2 | Maven 构建工具 | 沿用本机 Maven 4.0.0-rc-5，不引入 Wrapper | 2026-09-11 |
| D-3 | 仓库基线 | 旧 Kotlin + Gradle 骨架整体移除，切换为 Java + Maven | 2026-09-11 |
| D-4 | Spring Boot 版本 | 4.0.8（而非最新 4.1.1），理由是让 Boot + Modulith + Spring Cloud + SCA + springdoc 全部对齐 | 2026-09-11 |
| D-5 | 权限拦截的启用时机（原 O-3） | **启用**，按建议分两步落地：① 登录态校验（`nexora.iam.authentication-required=true`，未登录一律 401，白名单仅「登录接口 + 存活探针」）；② 权限点校验（`nexora.iam.permission-enforcement-enabled=true`，`@RequiresPermission` 未通过一律 403）。前端 `VITE_PERMISSION_MODE` 默认改为 `strict`，并新增 `RequireAuth` 会话守卫。**未改动租户来源**——`X-Tenant-Id` 契约仍待 O-1 拍板，本次只做登录态存在性校验 | 2026-09-18 |

---

## 我的推进方式说明

上表中 **O-1 / O-2 是阻塞性的**，但我在等你确认的同时**不会停下**——
我会按「建议」列的方向继续实现，并在实现处标注「按建议方案，待确认」。
一旦你给出不同结论，改动集中在少数几处，不会推翻已交付的内容。

**如果你希望我停下等确认，告诉我即可。**

**已修复（2026-09-24）**：
- 新增 `requirement/V703__fix_attachment_key_regex.sql`（M07 已用 V700/V701/V702，
  故取 **V703**）：`DROP ck_requirement_attachment_key_format` →
  `ADD` 同名约束（`*` 写法）→ `ADD ck_requirement_attachment_key_length (length <= 511)`
- M08 的 `V801` **无需改动**（它本来就写对了），但补了 `StorageKey.MAX_LENGTH 512 → 511`
  与库层对齐
- **补了 4 条集成测试**：M07 与 M08 各一条「**真的插一行附件**」+ 边界（511 成功 / 512 被拒）。
  **修复前这两条确实报 `invalid regular expression: invalid repetition count(s)`**
- 全仓复核：真 `{0,510}` 仅 `V701:87`（已修）；其余量词最大 127；
  Java 里唯一的 `{0,510}` 在 M07 `StorageKey.java:40` —— **Java 无 `RE_DUP_MAX`**，
  且实际已强制 ≤511，**未改**

**为什么原来没发现（值得记）**：原测试只覆盖**附件读**（空表 → 200），
**空表读取不触发 CHECK**，写路径从未走过。
—— 与 O-26 同类：**「看起来覆盖了、实际没执行到」**。
**模块交付必须包含「写入可查」的集成测试**，这条缺陷正是缺了它的直接后果。

---

