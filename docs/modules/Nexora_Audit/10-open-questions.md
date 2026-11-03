# Nexora_Audit 存疑事实查证结论

> 模块编号：M05　文档性质：**查证结论**（不是设计文档，不改变任何设计决策的效力）
> 查证对象：`docs/PROGRESS.md` §「需查证事项」列出的 **12 项**（`docs/PROGRESS.md:646-661`）
> 　　　　　＋ M05 各文档正文中另外 4 处标注「需查证」的条目（见 §1.2）
> 查证日期：2026-09-17
> 信源优先级（`AGENTS.md:6-13`）：① 仓库既有代码/配置/迁移　② 项目开发计划与工程实施文档
> 　　　　　　　　　　　　　　　　　③ 官方文档与官方示例　④ 联网检索（一手来源优先）

> ## ✅ 12 项已全部拍板（2026-11-03）
>
> 逐条决策、现状核对与落地动作见 [`docs/O-11-DECISION.md`](../../O-11-DECISION.md)。
> 本文件保留**查证过程**（为什么这么建议），不再承担「待决」职能。
>
> | 项 | 拍板结果 | 落地 |
> |---|---|---|
> | Q1 保留期 | 在线 **180 天** / 归档 **1095 天**；依据写「工程建议值 + 网安法 6 个月下限」，**不写「等保 3 年」** | 已实现（`AuditProperties` 默认值即此） |
> | Q2 `audit` schema | **维持 `audit` schema**（推翻本文「落 core」的建议 —— 现状就是 `audit`，改成 `core` 才是改已应用迁移） | 文档修正 |
> | Q3 API 审计范围 | **不全量、不采样**；写操作/权限拒绝/显式高风险读落审计，普通读只进访问日志 | 已实现 |
> | Q4 定时任务 | **不引入 Quartz**；归档保持人工触发 | 已实现 |
> | Q5 量级 | 不提前改按天分区；加写入速率指标，阈值改可配置 | ⏳ 指标待实现 |
> | Q6 导出上限 | **100,000 行 + 200MB 双上限** | 已实现 |
> | Q7 Filter 顺序 | **不存在该 Filter**；IP/UA 在落库时采集 | 已实现 |
> | Q8 数据库账号 | **第一阶段不做账号分离**；文档标注「四道防线实际三道」 | 文档标注 |
> | Q9 5 分钟 CHECK | **库层放宽到 24 小时**，5 分钟降级为应用层 WARN | ✅ `V510` |
> | Q10 M12/M13 | 约束移交；M05 侧保留日志 + 计数器 | ⏳ 计数器待实现 |
> | Q11 `AuditEvent` | **不改 Core** | 已实现 |
> | Q12 未二次确认 | **接受缺口**：`DENIED` 只有权限拒绝一条来源 | 文档写明 |
> | Q13 Agent 标识 | **必须来自网关认证**，缺 `operator_id` 时拒绝写入而非降级为 `SYSTEM` | 移交 M10 核对 |
> | Q14 租户保留期 | 接受折中：**影响查询可见窗口，不影响物理归档** | 文档写明 |

---

## 0. 阅读须知：结论分类口径

本文档所有结论被归入以下四类之一，**请勿混用**：

| 分类 | 标记 | 含义 | 效力 |
|---|---|---|---|
| **项目已规定** | `【项目规定】` | 能在实施文档、AGENTS.md、既有代码/配置/迁移中找到明确条款 | **有约束力**，设计必须遵守 |
| **项目未规定** | `【未规定】` | 查遍了上述信源，确实没有条款 | 设计自由度；下列「建议」仅供评审 |
| **项目现状如此** | `【现状】` | 不是「规定」，而是代码事实（如某处不发事件） | 是事实基线，改动需走评审 |
| **查不到** | `【查不到】` | 依赖尚未交付的模块，或一手来源不可得 | 不能据此下结论，须移交责任方 |

> **「业界建议」一律单独标注**，与「项目规定」分开写。
> 本文字节级引用的仓库文件路径与行号，均以查证当日的仓库状态为准。

### 0.1 一句话总览

| 类别 | 项数 | 编号 |
|---|---|---|
| 项目已规定 | 1 | Q3（部分：§44 要求「所有 API」具备 Audit，但未规定全量/采样） |
| 项目未规定（需建议） | 12 | Q1、Q2、Q3、Q4、Q5、Q6、Q8、Q9、Q11、Q12、Q13、Q14 |
| 项目现状如此（非规定） | 2 | Q7（无 Sa-Token 拦截器）、Q10（确认拒绝不发事件） |
| 查不到 | 2 | Q5（量级）、Q10（M12/M13 未交付） |
| **发现设计基于错误前提** | **3 处** | 见 §3 |

> 说明：`docs/PROGRESS.md` 的清单是 **12 项**；M05 文档正文另标注了 4 项（Q13–Q16）。
> 故本文档实际逐项查证 **16 项**，编号 Q1–Q16 与 PROGRESS 清单的对应关系见 §1.1。

---

## 1. 查证清单与编号对照

### 1.1 与 `docs/PROGRESS.md:646-661` 的 12 项对照

| 本文编号 | `docs/PROGRESS.md` 行 | PROGRESS 原表述 |
|---|---|---|
| Q1 | 648 | 审计保留期数字（§59/§60 均非审计） |
| Q2 | 649 | §36 的 `audit` schema 是否意味着必须物理隔离 |
| Q3 | 650 | 「API 调用」审计的范围：全量还是采样 |
| Q4 | 651 | 定时任务选型：§46 是否规划 Quartz / Spring Scheduling |
| Q5 | 652 | 实际审计量级（影响分区粒度、是否上 ES） |
| Q6 | 653 | 导出上限 100,000 行是否合理 |
| Q7 | 654 | `AuditContextFilter` 的顺序 |
| Q8 | 655 | DB 账号是否可授予「无 DELETE 权限」 |
| Q9 | 656 | `ck_audit_log_time_order` 的 5 分钟是否足够 |
| Q10 | 657 | M12/M13 能否在不写库前提下处理 `AuditWriteFailedEvent` |
| Q11 | 658 | `AuditEvent` 是否应改由 Core 扩展 |
| Q12 | 659 | §15 高危操作未二次确认时是否发事件 |

### 1.2 M05 文档正文中额外标注的 4 项

| 本文编号 | 标注位置 | 事项 |
|---|---|---|
| Q13 | `02-domain-model.md:230` | Agent 回调是否携带可识别标识（`actor_type = AGENT` 的判定依据） |
| Q14 | `02-domain-model.md:354`、`03-database-design.md:539` | 租户级保留期与按月物理分区的冲突如何处置 |
| Q15 | `09-test-plan.md:401`、`09-test-plan.md:433` | §46 是否要求本模块做性能压测 |
| Q16 | `01-module-design.md:183` | `REQUIRES_NEW` 挂起外层事务的实际开销 |

> `01-module-design.md:229`、`03-database-design.md:507/535/536/539/576/582`、
> `04-api-contract.md:300/456`、`01-module-design.md:599/666/670/677/679` 等处的「需查证」，
> 均收敛为上述 16 项之一（同一事项在多份文档重复标注）。

---

## 2. 逐项查证结论

### Q1　审计保留期（Hot / Archive 数字与法规年限）

| 字段 | 内容 |
|---|---|
| **问题** | 审计记录的在线保留期与归档保留期，项目是否有规定？ |
| **查证来源** | ① `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md:2733-2751`（§59 监控数据生命周期）<br>② 同文件 `:2755-2770`（§60 日志生命周期）<br>③ 全文件检索无「审计保留期 / audit retention」条款<br>④ `03-database-design.md:479-483`（M05 声明「保留期配置权威在 M04」）<br>⑤ `backend/modules/Nexora_System/src/main/resources/db/migration/system/V401__system_config_and_flag.sql` 与 `SystemBootstrapInitializer.java`（检索 `audit` 无结果）<br>⑥ `01-module-design.md:334-341`、`03-database-design.md:531-540`（M05 自述「保留期数字在实施文档里没有规定」） |
| **结论** | **【未规定】** 项目对审计保留期**没有任何规定**。<br>M05 文档的自我判断正确：§59 是监控数据（Raw 7d / 5m 30d / 1h 180d / 1d 2y），§60 是日志（Hot 7d / Warm 30d / Archive 180d），**两者都不是审计**。<br>另：`audit.retention.online-days` / `archive-days` 这两个配置项**当前在 M04 中并不存在**，M05 文档所述「平台默认由 M04 的启动初始化器写入」（`03-database-design.md:480`）是**尚未发生的动作**，不是现状。 |
| **依据** | §59 与 §60 的适用对象分别是 Metric 与 Log（`§59` 首行「默认：Raw Metric」；`§60` 首行「默认：Hot/Warm/Archive」）；M05 是 Audit，§15（`:605-631`）与 §36（`:1705-1751`）均无保留期数字。`V401` 与 `SystemBootstrapInitializer` 中检索 `audit` 零命中，说明配置项尚未预置。 |
| **若项目未规定则给建议** | **以下全部是「业界建议」，不是项目规定：**<br>· **硬下限（法规，建议法务确认）**：《中华人民共和国网络安全法》第二十一条第（三）项要求「采取监测、记录网络运行状态、网络安全事件的技术措施，并按照规定留存相关的网络日志**不少于六个月**」。注意两点：① 其对象是「**网络日志**」，是否等同「审计日志」需法务确认；② 一手来源为国家法律法规数据库（https://flk.npc.gov.cn/ ），本次查证通过多个二手来源交叉一致但**未取得可直链的一手页面**，故标注为**待法务确认**。<br>· **等保年限**：本次**未能从一手来源**（GB/T 22239-2019 标准原文）核到「三级要求具体年限」的条款原文，检索结果全为博客与厂商页面（按查证纪律不予引用）。**故不建议在设计中把「等保 3 年」写成依据。**<br>· **建议取值**：Hot（在线可查）**≥ 180 天**，Archive（归档文件）**≥ 1095 天（3 年）**。这是「比 6 个月法规下限更宽、且覆盖一次年度审计周期」的工程取值，**M05 现有取值可用，但依据应从「等保」改述为「建议值 + 6 个月法规下限」**。<br>· **必须补的动作**：M05 §12「需要同步修改的其它模块」（`01-module-design.md:628-636`）**遗漏了「M04 需预置 `audit.retention.*` 平台默认值」这一条**，应补入。 |

---

### Q2　§36 的 `audit` schema 是否要求「审计必须物理隔离」

| 字段 | 内容 |
|---|---|
| **问题** | 实施文档 §36 列出 `audit` schema，是否意味着审计表必须与 `core` 物理隔离（独立备份 / 独立权限）？ |
| **查证来源** | ① `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md:1705-1751`（§36 全文）<br>② 关键句在同文件 `:1751`<br>③ `backend/Nexora_App/src/main/resources/db/migration/V1__init_schemas.sql:8-9`（`core` 及其注释）、`:29-30`（`audit` schema）<br>④ 4 个既有模块的建表迁移：`Nexora_Tenant/.../V100__tenant_core_tables.sql:8`、`Nexora_Organization/.../V200__organization_core_tables.sql:13`、`Nexora_IAM/.../V300__iam_core_tables.sql:11`、`Nexora_System/.../V400__system_menu_and_module.sql:11`<br>⑤ `01-module-design.md:203-231`（D2）、`03-database-design.md:30-47` |
| **结论** | **【未规定】——§36 不要求物理隔离。**<br>§36 是「**建议** PostgreSQL Schema」清单，并在结尾明确写：<br>「**是否最终物理拆 Schema，由实际迁移成本决定；逻辑模块边界必须先建立。**」（`:1751`）<br>即：物理拆分是**可选项**，判据是**迁移成本**，硬要求只有「逻辑模块边界」这一条。<br>**另一处必须指出的现状矛盾**：已应用的 `V1__init_schemas.sql` 里两处注释互相冲突——<br>· `:9`　`core` 注释 = `'租户、组织人员、IAM、系统、审计（M01-M05）'`（**已包含审计**）<br>· `:30`　`audit` 注释 = `'审计日志归档与检索（M05）'`（**也指向 M05**）<br>因此「M05 落 `core`」与「M05 落 `audit`」**都能在同一份已应用迁移里找到注释依据**。这不是查证能裁决的问题，**必须由评审明确裁决**（M05 的 D2 决策点）。 |
| **依据** | §36 `:1711-1720` 给出 8 个 schema 建议（含 `audit`），`:1724-1749` 给出示例映射（`core.tenant` / `core.organization` / `core.user` …，**`audit` 未给任何示例表**），`:1751` 给出「由迁移成本决定」的免责句。仓库侧：4 个既有模块的建表语句全部带 `core.` 前缀，无一使用其他 schema。 |
| **若项目未规定则给建议** | · **建议维持 M05 的 A 方案（落 `core`）**：与 M01–M04 一致，且不需要改任何**已应用**的迁移脚本（硬约束）。<br>· `audit` schema 保留为「归档批次将来独立存放」的预留位（已建、无表、零成本，删它反而要改已应用迁移）。<br>· **若评审要求物理隔离**（例如为了独立备份/独立权限），代价是：改 `V1` 的 `core` 注释（**属已应用迁移，与硬约束冲突**，只能以新增注释迁移的方式修正）+ 迁移脚本目录约定变化 + 跨 schema 授权管理复杂化。**收益是备份与权限策略可分离**。<br>· **建议把「裁决结果」写进 `03-database-design.md:30-47`**，并顺手修正 `V1` 中 `core` 注释与 `audit` 注释的语义重叠（用一条新的 `COMMENT ON SCHEMA` 迁移，不改历史脚本）。 |

---

### Q3　「API 调用」审计是全量还是采样

| 字段 | 内容 |
|---|---|
| **问题** | §15 把「API 调用」列为 M05 业务，是否规定全量审计每个请求，还是允许采样？ |
| **查证来源** | ① 实施文档 `:605-631`（§15 M05 Audit，业务清单在 `:609-618`，其中 `:613` 为「API 调用」）<br>② 实施文档 `:1944-1970`（§44 API 规范），其中 `:1962-1970` 列出「所有 API」必须满足的属性<br>③ `01-module-design.md:186-201`（两条通道）、`:666`（D4） |
| **结论** | **【未规定】采集方式，但【项目规定】了「所有 API 都要有 Audit」——两者存在张力，需评审明确语义。**<br>· §15 **只列了「API 调用」四个字**，全篇没有「全量 / 采样 / 比例 / 采样率」任何表述。→ **全量还是采样：项目未规定。**<br>· §44 `:1969` 在「所有 API」的必选属性清单里明确列出 **`Audit`**。这是一条**有约束力的项目规定**，但它规定的是「每个 API 都要具备审计属性」，**没有规定「每个请求都要落一条审计记录」**。 |
| **依据** | §15 `:609-618` 是名词清单（登录日志 / 登录失败 / 操作日志 / 权限拒绝 / API 调用 / 高危操作 / SSH 命令 / 部署操作 / 文件操作 / 数据库查询），无范围限定词。§44 `:1962-1970` 的属性清单为：DTO 与 Domain Model 分离、不直接暴露 Entity、OpenAPI、Validation、Permission、Audit、TraceId。 |
| **若项目未规定则给建议** | **建议：不做「逐请求全量落 `audit_log`」，也不做「随机采样」。**<br>理由（这是 M05 现有取向的加强版）：<br>· **量级**：逐请求全量比命令类审计高 2–3 个数量级（M05 自己的估算，`01-module-design.md:197`）。分区表 + 3 个索引的前提下，读请求会把写放大推到主导地位。<br>· **采样损失**：随机采样会让「取证」变成概率事件——**恰好需要的那条被采掉的概率不为零**，而审计的价值恰恰在「事后能查到」。因此**不建议采样**。<br>· **建议的分层（替代方案）**：<br>　① 写操作 → 已有 `COMMAND` 通道覆盖（**这已满足 §44 的「Audit」属性**）；<br>　② 权限拒绝 → `DENIED`（`PermissionDeniedEvent` 订阅）；<br>　③ **显式高风险读**（数据库查询、文件下载、审计导出、平台级跨租户查询）→ 逐次落审计；<br>　④ 普通读请求 → 只进访问日志（M13 Loki），**不进 `audit_log` 主表**。<br>· **若合规方坚持「全量」**：走 M05 已定义的 `STREAM` 通道 + 有界队列 + 批量 INSERT，**且不与 `audit_log` 同表**（避免污染取证主表的信噪比）。<br>· **必须补的动作**：把 §44 的「Audit」在本模块文档里**明确解释为「具备审计能力」而非「逐请求落库」**，否则将来评审会以 §44 为依据要求全量。 |

---

### Q4　定时任务选型（§46 是否规划 Quartz / Spring Scheduling）

| 字段 | 内容 |
|---|---|
| **问题** | 项目是否已选型定时任务方案？归档任务该用什么？ |
| **查证来源** | ① 全仓检索 `@Scheduled` / `@EnableScheduling` / `Quartz` / `TaskScheduler` / `ScheduledExecutor`（`backend/`，排除 `target/`）：**零命中**<br>② 依赖检索：`backend/pom.xml`、`Nexora_App/pom.xml`、`Nexora_Core/pom.xml` 中 `quartz` / `scheduling` / `scheduler`：**零命中**<br>③ 现有的「非请求触发」机制：`@ApplicationModuleListener`（Spring Modulith 异步事件）——`Nexora_IAM/.../TenantCreatedListener.java:46`、`Nexora_Organization/.../TenantCreatedEventListener.java:40`、`Nexora_IAM/.../EmployeeResignedListener.java:58`；`backend/pom.xml:270-271`<br>④ 一次性启动初始化：`@EventListener(ApplicationReadyEvent.class)`——`Nexora_IAM/.../IamBootstrapInitializer.java:69`、`Nexora_System/.../SystemBootstrapInitializer.java:220`<br>⑤ 实施文档 `:1998-2115`（§46 开发阶段全文） |
| **结论** | **【未规定】且【现状】当前代码里没有任何定时任务。**<br>· §46 只列 Phase 0–6 与各阶段交付物（`:2000-2115`），**没有出现「定时任务 / 调度 / Quartz / Scheduled」任何字样**，也未规划选型。<br>· 仓库现状：**没有** `@Scheduled`、**没有** `@EnableScheduling`、**没有** Quartz 依赖。已有的「非 HTTP 触发」只有两类：<br>　① `@ApplicationModuleListener`——官方语义是 **`@Async` + `@Transactional(REQUIRES_NEW)` + `@TransactionalEventListener`**，即「事务提交后异步执行的事件监听器」，**它是事件驱动，不是定时**（来源：Spring Modulith 官方文档 https://docs.spring.io/spring-modulith/reference/events.html ）；<br>　② `@EventListener(ApplicationReadyEvent.class)`——**启动时一次性**执行。 |
| **依据** | 检索命令与命中情况见「查证来源」①–④。Spring Modulith 文档原文：「To ease the declaration of what is supposed to describe the default way of integrating modules via events, Spring Modulith provides `@ApplicationModuleListener` as a shortcut.」其等价手写形式为 `@Async` + `@Transactional(propagation = Propagation.REQUIRES_NEW)` + `@TransactionalEventListener`，文档描述为 "An async, transactional event listener"。 |
| **若项目未规定则给建议** | **建议：第一阶段维持 M05 现有方案（不引入调度器），但把「运维脚本」升级为「脚本 + 手动触发入口」。**<br>· **最小改动路线**：Spring 自带 `@Scheduled`（Spring Boot 已含，无需新依赖，只需 `@EnableScheduling`）。**但必须注意**：`@Scheduled` 在多实例部署下会**每个实例各跑一次**，因此归档**不能**只靠调度器保证唯一——M05 已设计的部分唯一索引 `uk_audit_archive_batch_active`（`03-database-design.md:344-346`）正是幂等闸门，两者必须配套；若将来要多实例安全，再引入 ShedLock 之类的分布式锁。<br>· **不建议第一阶段引入 Quartz**：它会带来新依赖 + Quartz 自带表 + 集群协调配置，与 §72 第 20 条「第一阶段不为了微服务而微服务」的取向不一致。Quartz 的适用场景是「需要持久化作业、错过补偿、集群协调」，当前需求不满足。<br>· **与现有代码风格一致的做法**：沿用 M03/M04 的「启动时幂等初始化」模式（`IamBootstrapInitializer` / `SystemBootstrapInitializer`）——分区预建就是这种模式（`03-database-design.md:489-507`）。**归档不建议放在启动时**（启动触发归档等于「重启即删数据」，风险过高），仍应保留为显式运维动作。<br>· **需要评审确认的是**：「归档是否需要无人值守自动执行」。若答案是需要，则引入 `@Scheduled` 是唯一合理选择，并应同步评审连接池与多实例语义。 |

---

### Q5　实际审计量级（影响分区粒度与是否上 ES）

| 字段 | 内容 |
|---|---|
| **问题** | 真实写入量级是多少？单分区是否会在「按月」粒度下超过阈值？ |
| **查证来源** | ① 仓库内检索容量规划/压测结果：**无任何相关数据**<br>② 实施文档 `:1998-2115`（§46）、`:2209-2262`（§49 测试策略）、`:2266-2290`（§50 CI 门禁）、`:2328-2352`（§52 DoD）：**均无容量规划或量级预估**<br>③ 可间接推算的既有事实：`CommandSupport.audit(...)` 共 **45 个调用点、分布在 14 个命令服务**（检索 `backend/modules --include=*.java`，排除 `target/`）<br>④ `03-database-design.md:206-212`、`01-module-design.md:439-447` |
| **结论** | **【查不到】** 项目**既没有规定、也没有任何可用的量级数据**。<br>· 无生产流量、无压测报告、无容量规划文档。<br>· 因此 M05 的「单分区 > 2000 万行 → 改按天」**无法被验证**，它是一个**自定的触发条件**（这比凭空选定「按天」要好，方向正确）。 |
| **依据** | 检索范围与零命中情况见①；§46/§49/§50/§52 全文无容量相关内容。间接事实：命令类审计的写入量 ≈ 业务写操作量，可由 14 个命令服务的 45 个调用点估算「每类写操作一条」，但**缺 QPS 基数，无法推算分区行数**。 |
| **若项目未规定则给建议** | · **不建议在无数据时提前改按天分区**：按月 + `DEFAULT` 分区兜底（`03-database-design.md:202-204`）已能保证「不丢」，且 3 年 = 36 个分区的规划开销远小于 1095 个。<br>· **建议把「2000 万行」改为可配置的告警阈值**（走 M04 两级配置），并配套一个**运维可观测指标**（如 `audit_partition_max_rows`），这样阈值调整不需要改代码（符合 `AGENTS.md:120`「所有可配置项都应支持动态调节」）。<br>· **建议第一阶段就采集写入速率指标**（Micrometer counter，M05 的 `§4.1.3` 已有 `audit_write_failure` 计数器，再加一个 `audit_write_total` 即可），**用真实数据替代猜测**。<br>· **ES 的引入判据同样应数据化**：建议定为「`detail` 全文检索需求出现，或单表 > 1 亿行」，而不是按时间拍脑袋（§38 `:1772-1785` 已把 ES 定位为「大规模审计检索」，判据留给项目）。 |

---

### Q6　导出上限 100,000 行是否合理

| 字段 | 内容 |
|---|---|
| **问题** | 单次导出的行数上限，项目是否有规定？ |
| **查证来源** | ① 实施文档 `:2790-2802`（§62 数据库查询限制：Max Rows = 10,000 / Timeout = 10s / Max Result Size = 20MB）<br>② §15（`:605-631`）、§44（`:1944-1970`）：**无导出上限条款**<br>③ `04-api-contract.md:298-305`、`:456`（D59）；`01-module-design.md:599`、`:677`（D15） |
| **结论** | **【未规定】** 项目没有规定审计导出的上限。<br>**特别提醒**：§62 的 `Max Rows = 10,000` **不适用于审计导出**——§62 的标题是「数据库查询限制」，对象是 **M17 Database 模块的只读查询**（`§17` 与 `§27` 定义的 `SELECT/WITH/EXPLAIN` 场景），与 M05 的审计导出是两件事。**不可把 §62 的 10,000 当作审计导出的项目规定**。 |
| **依据** | §62 `:2790-2798` 上下文为「默认：Max Rows = 10,000 / Timeout = 10s / Max Result Size = 20MB；管理员可调整」，其服务对象是 §27 M17 Database 的查询链路（`:1265-1281` 的 `SQL → Parser → Permission → Read Only → Timeout → Limit → Execute`）。 |
| **若项目未规定则给建议** | · **行数上限本身不是问题，缺「字节上限」才是问题**：`detail` 是 `varchar(2000)`（`03-database-design.md:107`），100,000 行 × 2KB ≈ **200MB** 单次响应。仅限行数**防不住**这种组合。<br>· **建议双上限**：行数上限（默认 100,000）+ **字节上限**（建议 200MB，与 §62 的「Max Result Size = 20MB」同思路但量级更高，因为审计导出要含 IP/UA 用于取证）。二者任一超限即拒绝。<br>· **建议两项都改为可配置**（`AGENTS.md:120`「可配置项不硬编码」），走 M04 两级配置：`audit.export.row-limit`、`audit.export.max-bytes`。<br>· **建议保留「流式 CSV 直出」而不改为异步链接**（`04-api-contract.md:307-312` 的理由成立：下载链接会绕过权限校验，且依赖未交付的 M19）。 |

---

### Q7　`AuditContextFilter` 的顺序

| 字段 | 内容 |
|---|---|
| **问题** | M05 的 `AuditContextFilter` 应排在什么位置？现有过滤器/拦截器的顺序是怎么定的？ |
| **查证来源** | ① `backend/Nexora_Core/src/main/java/com/nexora/core/trace/TraceIdFilter.java:20-22`（`@Component` + `@Order(Ordered.HIGHEST_PRECEDENCE)`，`extends OncePerRequestFilter`）<br>② 各模块 `WebConfiguration.addInterceptors(...)`：`Nexora_IAM/.../IamWebConfiguration.java:49-61`、`Nexora_Tenant/.../TenantWebConfiguration.java:24-28`、`Nexora_Organization/.../OrganizationWebConfiguration.java:29`、`Nexora_System/.../SystemWebConfiguration.java:40`——**全部没有 `.order(...)`**<br>③ `Nexora_IAM/.../OrganizationContextInterceptor.java:27-41`（唯一会写上下文的自定义拦截器）<br>④ `backend/Nexora_Core/.../tenant/TenantContext.java:11-12`（注释：「通过 `set(String)` 由**认证链路**写入，业务代码只读」）、`:26-28`<br>⑤ 全仓检索 `SaInterceptor` / `registerSaInterceptor` / `sa-token` 拦截器注册：**零命中**；Sa-Token 的实际用法只有 `StpUtil.getLoginIdDefaultNull()`（`Nexora_Core/.../security/CurrentOperatorResolver.java:37`、`Nexora_IAM/.../WebSupport.java:38`、`Nexora_IAM/.../PermissionCheckerImpl.java:86`）与 `StpUtil.login(...)`（`Nexora_IAM/.../AuthCommandService.java:124`）<br>⑥ `TenantContext.set(...)` 的唯一生产调用点：`Nexora_Tenant/.../TenantController.java:253`（切换租户接口） |
| **结论** | **【现状】——M05 文档此处的两个前提都不成立：**<br>· **前提 1 不成立**：「当前租户由 Sa-Token 拦截器写入」（`01-module-design.md:420`）**与代码事实不符**。仓库里**没有任何 Sa-Token 拦截器**，Sa-Token 只被「读」（`StpUtil.getLoginIdDefaultNull()`），登录态由业务代码显式 `StpUtil.login()` 建立；**租户上下文目前没有请求级写入链路**，唯一的生产写入点是切换租户接口（`TenantController.java:253`）与测试代码。<br>· **前提 2 不成立**：「Filter 必须排在租户/登录态解析之后」在 Servlet 模型下**不可能成立**——`Filter` 由容器在 `DispatcherServlet` **之前**执行，`HandlerInterceptor` 在 `DispatcherServlet` **之内**执行。因此**任何 Filter 都早于任何 HandlerInterceptor**，「把 Filter 排在拦截器之后」无法实现。<br>· **好消息**：M05 的设计**实际上不依赖 Filter 拿到租户/操作人**——它把租户归一与操作人解析放在**落库时**（`01-module-design.md:154-155` 第 1 步、`02-domain-model.md:233-249` §6.2），此时仍在同一请求线程、已过拦截器。**这个位置是正确的**，`AuditContextFilter` 只需采集 IP/UA（`01-module-design.md:409-415`），顺序不敏感。 |
| **依据** | `TraceIdFilter` 用 `@Order(Ordered.HIGHEST_PRECEDENCE)` 定序（Filter 链路唯一的显式顺序声明）；各 `WebConfiguration` 的 `addInterceptors` 均未调用 `.order()`，Spring MVC 按注册顺序 + 默认 order 执行，**项目没有对拦截器顺序做出任何显式约定**。检索 `SaInterceptor`/`registerSaInterceptor` 零命中。 |
| **若项目未规定则给建议** | · **明确写清两件事**（修正 `01-module-design.md:420` 一行即可）：<br>　① 租户/操作人的兜底解析**不在 Filter 阶段**，而在 `PersistentAuditEventPublisher` 落库时（现有设计，保持不变）；<br>　② `AuditContextFilter` 只采集 `clientIp` / `User-Agent`，**不依赖登录态与租户**，因此顺序不敏感；建议与 `TraceIdFilter` 保持一致地使用 `@Order`（放在 `TraceIdFilter` 之后、`Ordered.LOWEST_PRECEDENCE` 之前），理由是**它需要 `traceId` 已就绪**（`01-module-design.md:161` 的 `trace_id` 补全）。<br>· **若确实需要请求级租户解析**：只能在 Filter 内自行解析（例如 `X-Tenant-Id` 请求头——`Nexora_IAM/.../WebSupport.java:26` 已确立该约定），**不能「等拦截器」**。但这条路建议不要走：M03 的 `WebSupport` 明确把 `X-Tenant-Id` 标注为「**设计文档未覆盖的细节**」「需要评审补充的契约」，把它提升为全平台 Filter 级依赖会放大这个未评审缺口。 |

---

### Q8　数据库账号能否禁 `DELETE`

| 字段 | 内容 |
|---|---|
| **问题** | 现有数据源与 Flyway 配置是怎样的？有没有分离读写账号？能否给应用账号禁 `DELETE`？ |
| **查证来源** | ① `backend/Nexora_App/src/main/resources/application.yml:12-23`（数据源）<br>② 同文件 `:30-40`（Flyway）<br>③ 全仓检索 `readOnly` / 第二套 `spring.datasource` / 独立迁移账号：**零命中**<br>④ `backend/Nexora_App/src/main/resources/application-nacos.yml`（仅 Nacos 配置，无数据源）<br>⑤ `01-module-design.md:251-258`（四道防线，含「数据库」防线） |
| **结论** | **【未规定】且【现状】当前不可行。**<br>· 现有配置是**单一数据源、单一账号**，默认值就是 `postgres`：<br>　`url: jdbc:postgresql://.../nexora`、`username: ${NEXORA_DB_USER:postgres}`、`password: ${NEXORA_DB_PASSWORD:postgres}`（`application.yml:14-16`）<br>· **没有读写分离、没有应用账号/迁移账号分离**。<br>· **`postgres` 是超级用户**，对超级用户 `REVOKE DELETE` **不构成有效防线**（超级用户与属主可绕过权限检查）。因此「不给应用账号 `DELETE` 权限」这条防线**在现有配置下无法落地**。<br>· 补充：Flyway 复用同一个 DataSource（`application.yml:30-40` 未指定独立账号），且 `schemas: [public]`、`out-of-order: true`、`baseline-on-migrate: true`——说明迁移与运行同账号同库。 |
| **依据** | `application.yml:12-23` 只有一个 `spring.datasource` 块；Hikari 仅一个连接池（`maximum-pool-size: 10`，`:19`）。检索 `readOnly` / `spring.datasource.read` / `flyway.user` 均零命中。`flyway.schemas: [public]`（`:34-35`）说明 Flyway 的默认 schema 是 `public`，而实际表全部显式写成 `core.xxx`（各模块迁移），即**表的 schema 归属不依赖 Flyway 的 `schemas` 配置**——M05 的迁移也必须显式写 `core.` 前缀。 |
| **若项目未规定则给建议** | · **建议引入账号分离（3 个角色）**：<br>　① `nexora_migrator`：库/表属主，具备 DDL，仅 Flyway 使用；<br>　② `nexora_app`：非属主、非超级用户，业务读写；<br>　③ **审计专用授权**：在 `core.audit_log`（及其分区）上对 `nexora_app` 只授 `INSERT, SELECT`，**不授 `UPDATE, DELETE, TRUNCATE`**。<br>· **落地方式**：M05 迁移末尾（或 `scripts/` 下的幂等脚本）执行 `REVOKE UPDATE, DELETE, TRUNCATE ON core.audit_log FROM nexora_app;`，并在部署文档写明需要两个账号。<br>· **注意分区表的特殊性**：父表上的 `GRANT/REVOKE` **不会自动作用到分区**，需对每个分区单独授权，或在新建分区时一并授权（`AuditPartitionMaintainer` 建分区后补 `GRANT`）。这是引入该防线时最容易漏的一步。<br>· **这是建议，不是项目规定**；它会牵动 `application.yml`、CI、本地环境与部署脚本，**建议在评审时与 M05 的 D2/D3 一并决策**。<br>· **在当前单账号配置下，M05 的四道防线实际只有三道有效**（代码 / 表结构 / 界面）。这一点应在 `01-module-design.md:251-258` 显式标注，避免评审误以为库层防线已生效。 |

---

### Q9　`ck_audit_log_time_order` 的 5 分钟是否足够

| 字段 | 内容 |
|---|---|
| **问题** | `CHECK (occurred_at <= created_at + interval '5 minutes')` 的 5 分钟窗口，是否足以吸收集群时钟偏差？ |
| **查证来源** | ① `03-database-design.md:134-136`（约束定义）、`:174-181`（理由与「需查证」）、`:576`（D41）<br>② `02-domain-model.md:326-336`（归一规则：`occurredAt` 远晚于当前时间 > 5min → 改写为 `Instant.now()`）<br>③ `backend/Nexora_Core/.../audit/AuditEvent.java:47-59`（`occurredAt = Instant.now()`，应用进程时钟）<br>④ 官方文档：PostgreSQL 18 `now()` 语义——https://www.postgresql.org/docs/current/functions-datetime.html （Table 9.33 与 9.9.5）<br>⑤ 项目内检索 NTP / 时钟同步规定：**无** |
| **结论** | **【未规定】** 项目没有时钟同步或偏差容限的规定；5 分钟是 M05 自定值。<br>**但查证发现一处设计内部张力（建议评审）**：该 `CHECK` 的失败后果是**插入失败 → 降级日志 → 丢记录**（`03-database-design.md:167`、`01-module-design.md:158-162`），而 M05 的第一标准是「**不丢**」（`01-module-design.md:31`）。**「用可能丢记录的方式去拦一个不影响正确性的时钟偏差」与「不丢」标准冲突。** |
| **依据** | 官方文档明确：`now()` 返回「**Current date and time (start of current transaction)**」，且「Since these functions return the start time of the current transaction, their values do not change during the transaction」。因此 `created_at DEFAULT now()` 取的是**审计插入事务的开始时间**（数据库节点时钟），而 `occurred_at` 来自 `AuditEvent.of(...)` 的 `Instant.now()`（应用节点时钟）——**两者确实是跨机比较**，M05 的分析方向正确。 |
| **若项目未规定则给建议** | · **建议把「5 分钟」拆成两个不同的量**：<br>　① **库层 `CHECK` 放宽到 24 小时**（或更大），只拦「明显错乱」（如 1970 / 2999 年），保证「不丢」；<br>　② **「偏差 > 5 分钟」降级为指标 + WARN 告警**（M05 的 `02-domain-model.md:334` 已经在应用层这么做了），**而不是让插入失败**。<br>· **理由**：时钟偏差是**可观测的运维问题**，不是数据正确性问题；用「丢一条审计」去惩罚它，代价与收益不成比例。这与 M05 自己的取舍原则一致（`01-module-design.md:171`「宁可多记，不可漏记」）。<br>· **另一处需要补的细节**：`02-domain-model.md:334` 的归一比较基准是「当前时间」，而 `CHECK` 的比较基准是 `created_at`。**两者之间还夹着「从归一完成到真正 INSERT」的耗时**（连接池排队、慢 SQL）。若该耗时可能超过窗口，则**应用层已归一、库层仍会拒绝**——建议把归一基准与库层窗口的关系在文档里写清（或统一为「库层窗口远大于应用层窗口」，例如 5 分钟 vs 24 小时）。<br>· **建议增加一个 `occurred_at` 早于 `created_at` 的比例指标**，用于判断集群时钟健康状况。 |

---

### Q10　M12/M13 能否在不写库的前提下处理 `AuditWriteFailedEvent`

| 字段 | 内容 |
|---|---|
| **问题** | M05 要求 `AuditWriteFailedEvent` 的订阅方「不得写库」。M12 Monitor / M13 Log 的实现是否满足？ |
| **查证来源** | ① `backend/modules/` 目录清单：存在 `Nexora_Tenant` / `Nexora_Organization` / `Nexora_IAM` / `Nexora_System` / `Nexora_Audit`，其余（含 `Nexora_Monitor` / `Nexora_Log`）**只有 `pom.xml` + `package-info.java` 占位**<br>② 实施文档 `:2073-2085`（§46 Phase 4 才交付 Monitor / Log / Alert）<br>③ `06-event-contract.md:184-191`（M05 自述「属它们的交付范围」）<br>④ 全仓检索 `AuditWriteFailedEvent` 的订阅方实现：**零命中** |
| **结论** | **【查不到】** M12 / M13 **尚未交付**，无法查证其实现。<br>**并且**：「订阅方不得写库」这条约束**不是项目规定**，它是 M05 单方面提出的要求，**尚未写进 M12/M13 的任何文档**（它们的文档也还不存在）。 |
| **依据** | `backend/modules/Nexora_Monitor` 与 `Nexora_Log` 无源码目录；实施文档 §46 把 Monitor / Log / Alert 放在 Phase 4（`:2073-2085`），而当前进度只到 M04 完成、M05 设计完成（`docs/PROGRESS.md:20`）。`06-event-contract.md:191` 自己标注了「属它们的交付范围」。 |
| **若项目未规定则给建议** | · **风险实际可控，但不应依赖未来模块**：M05 的降级路径（`01-module-design.md:158-162`）已经**同时**做了三件事——a. 结构化日志（logger `NEXORA_AUDIT`）、b. Micrometer 计数器 `audit_write_failure`、c. 发布 `AuditWriteFailedEvent`。**即使 M12/M13 的实现写库，a 与 b 仍然独立有效。**<br>· **建议把约束显式移交**：在 M12/M13 启动设计时，把「`AuditWriteFailedEvent` 的消费方必须能在不写库的前提下处理」写入它们的 `06-event-contract.md`，而不是停留在 M05 文档里。<br>· **建议补一条更硬的兜底**：M05 侧再加一个**进程外可观测出口**（如把降级日志固定为单行 JSON 到 stdout，便于 Loki/文件采集）。理由：`AuditWriteFailedEvent` 是**进程内事件**，若进程整体崩溃（磁盘满导致 JVM 退出等），进程内告警与审计会一起消失；而 stdout 日志能被外部采集器保住。<br>· **不建议为此在 M05 内自建告警通道**（会与 M12/M20 的职责重叠）。 |

---

### Q11　`AuditEvent` 是否应改由 Core 扩展

| 字段 | 内容 |
|---|---|
| **问题** | 为补全 IP / traceId / operatorId，是改 Core 的 `AuditEvent`，还是由 M05 侧补全？ |
| **查证来源** | ① `backend/Nexora_Core/.../audit/AuditEvent.java:26-35`（9 字段 record）、`:47-59`（`of(...)` 工厂）<br>② `backend/Nexora_Core/.../application/CommandSupport.java:94-111`（`audit(...)` 硬编码 `operatorId = null`、`success = true`）<br>③ 调用点规模：检索 `CommandSupport.audit` 得 **45 个调用点、14 个文件**（`backend/modules`，排除 `target/`）<br>④ `01-module-design.md:99-112`（§3.2 三个缺口 + 「为什么不改 Core」）、`:665`（D3）<br>⑤ `AGENTS.md:85-96`（模块边界规则） |
| **结论** | **【未规定】** 项目对「是否扩展 Core 的 `AuditEvent`」没有规定——这是一个**设计决策**，不是可查证的事实。<br>**可查证的部分是「代价」**：改动需要同步修改 **45 个调用点 / 14 个命令服务**，M05 文档所述「14 个命令服务」的规模**经核实准确**。 |
| **依据** | `AuditEvent` 是 `record`，9 个字段：`action / resourceType / resourceId / tenantId / operatorId / success / highRisk / detail / occurredAt`（`AuditEvent.java:26-35`）。`CommandSupport.audit(...)` 在构造时硬编码 `null` 与 `true`（`:105-107`），所以现有调用点**没有一个**会传 IP/UA/操作人。调用点统计见③。 |
| **若项目未规定则给建议** | · **建议维持 M05 现状（M05 侧补全，不改 Core）**，理由三条：<br>　① **契约稳定性**：`AuditEvent` 已被 14 个命令服务使用，是事实上的已发布契约；<br>　② **分层正确性**：IP / User-Agent 是 HTTP 概念，放进 Core 的领域契约会让 Core 依赖 Web 语义（与 `AGENTS.md:85-96` 的模块边界精神不符）；<br>　③ **改动面**：45 个调用点 + 各自测试，收益仅是「少一次字段补全」。<br>· **但必须补一句文档约定**（M05 已写，建议加强）：**`AuditEvent` 是「业务语义最小集」，`audit_log` 是「完整取证视图」**。任何「审计缺字段」的评审意见都应先问「这个字段是业务语义还是请求上下文」——前者改 Core，后者留在 M05。<br>· **一个应显式承认的代价**：M05 侧补全意味着 **`AuditEvent` 的消费方（若将来出现第二个）拿不到 IP/UA**。目前只有一个消费方（M05），所以可接受；若将来出现第二个，应重新评估。 |

---

### Q12　§15 高危操作未二次确认时是否发事件

| 字段 | 内容 |
|---|---|
| **问题** | 高危操作因缺少二次确认被拒绝时，当前是否发事件？若不发，M05 的 `DENIED` 是否缺这一来源？ |
| **查证来源** | ① `backend/Nexora_Core/.../application/CommandSupport.java:56-61`（`requireConfirmed`）<br>② `backend/Nexora_Core/.../common/exception/ErrorCode.java:47-48`（`CONFIRMATION_REQUIRED`）<br>③ 调用点：`Nexora_Organization/.../DepartmentCommandService.java:183`、`Nexora_Organization/.../EmployeeCommandService.java:199`、`Nexora_Organization/.../OrganizationCommandService.java:183` 等<br>④ 对照：权限拒绝**有**事件——`Nexora_IAM/.../PermissionCheckerImpl.java:98-103`（`publishDenied` → `PermissionDeniedEvent`）<br>⑤ `02-domain-model.md:158-169`、`:165`（M05 的「需查证」标注） |
| **结论** | **【现状】当前不发事件，也不写审计。M05 的担心成立。**<br>`CommandSupport.requireConfirmed(confirmed, action)` 的实现**只有一行抛异常**：<br>`throw new NexoraException(ErrorCode.CONFIRMATION_REQUIRED, action + "属高危操作，需二次确认")`<br>它**既不发布领域事件，也不调用审计端口**（该方法的签名里连 `AuditEventPublisher` 都没有）。<br>因此 M05 规划的 `result = DENIED` 的**第二条来源（高危操作未二次确认）在第一阶段确实会缺失**——`DENIED` 将只有「权限拒绝」一条来源。 |
| **依据** | `CommandSupport.java:56-61` 方法体仅含 `if (!confirmed) { throw ... }`；对照 `PermissionCheckerImpl.java:72-78` 的 `require(...)` 在抛异常**之前**调用了 `publishDenied(permission)`——两者行为不同，这是关键差异。`CONFIRMATION_REQUIRED` 定义在 `ErrorCode.java:47-48`（HTTP 428 PRECONDITION_REQUIRED）。 |
| **若项目未规定则给建议** | **这是 M05 文档自己提出的设计缺口，建议二选一（均属 M00 Core 改动，需评审）：**<br>· **方案 A（推荐）：在 `GlobalExceptionHandler` 统一拦截**——`backend/Nexora_Core/.../common/exception/GlobalExceptionHandler.java` 捕获 `NexoraException(CONFIRMATION_REQUIRED)` 时发一条领域事件（如 `ConfirmationRequiredEvent`），由 M05 订阅落 `DENIED`。<br>　**优点**：一处实现覆盖全部调用点，符合 `AGENTS.md:108`「同一规则、状态机、事件流、权限判定、配置读取逻辑只能有一个可信实现」。**缺点**：需要 Core 改动（与 M05「Core 一行不用改」的取向冲突）；且 `GlobalExceptionHandler` 是 Web 层，非 HTTP 触发（如内部调用 `requireConfirmed`）拿不到。<br>· **方案 B：改 `requireConfirmed` 签名加 `ApplicationEventPublisher`**——让每个调用点传入 publisher。<br>　**缺点**：**改变了 45 个调用点之外的另 3+ 处调用签名**，且「每个调用点都要记得传 publisher」是典型的「靠人遵守的约定」，容易出现遗漏。<br>· **方案 C（成本最低，建议先做）**：**第一阶段显式接受这个缺口**，在 `02-domain-model.md:165` 与 `09-test-plan.md` 中写明「`DENIED` 第一阶段只有权限拒绝一条来源」，并在 `audit_log.result` 的列注释（`03-database-design.md:280-282`）里同样注明。**不要为了凑齐 `DENIED` 的来源而在第一阶段改 Core。**<br>· **不建议的方案**：让 M05 订阅全部业务事件来「顺便」捕获确认拒绝——这会直接破坏 M05 的 D4/D5（单一写入路径、不订阅业务事件）。 |

---

### Q13　Agent 回调是否携带可识别标识

| 字段 | 内容 |
|---|---|
| **问题** | `actor_type = 'AGENT'` 的判定依据是什么？Agent 回调是否携带可识别标识？ |
| **查证来源** | ① 实施文档 `:1799-1831`（§40 Agent 架构与 Agent API 清单）<br>② 同文件 `:2673-2701`（§57 Secrets：`server_credential` 由 Secret Service 管理）<br>③ `backend/modules/Nexora_Server`（M10）**未交付**（无源码目录）<br>④ `02-domain-model.md:226-231`（`actorType` 判定表）、`:230`（M05 的「需查证」标注）<br>⑤ `03-database-design.md:124-129`（`ck_audit_log_actor_type`、`ck_audit_log_operator_required`） |
| **结论** | **【未规定】且【查不到】。**<br>· §40 只给出了 Agent 的 API 端点清单（`GET /system`、`GET /metrics`、`GET /processes`、`GET /docker`、`GET /nginx`、`POST /command`、`POST /resource/action`）与「所有命令必须：权限验证、审计、超时、输出限制、危险命令拦截」，**没有定义 Agent 的身份标识形态或鉴权头**。<br>· M10 Server / Agent 模块**尚未交付**，无法从代码查证。<br>· M05 的库层约束已要求「`AGENT` 必须有 `operator_id`」（`ck_audit_log_operator_required`），但**没有规定这个 `operator_id` 从哪来**。 |
| **依据** | §40 `:1811-1831` 是端点与「必须项」清单，无身份标识定义；§57 `:2689-2693` 只说明 `server_credential` 归 Secret Service 管理，未说明 Agent 如何自证身份。M05 的 `03-database-design.md:188` 表格中 `AGENT` 一行写「有 Agent 标识」，但该标识的来源在 M05 文档里**没有出处**。 |
| **若项目未规定则给建议** | · **建议在 M10 设计时明确一条原则：`AGENT` 的标识必须来自「网关侧认证结果」，不能采信 Agent 自报的 id。**<br>　理由：Agent 运行在被管理服务器上，属**不可信环境**；若 `operator_id` 取 Agent 请求体里的自报值，则「操作人」可被伪造，审计的第一问「谁做的」失去意义。正确链路是：Agent 携带凭据 → Agent Gateway 校验 → 网关注入受信的 Agent 标识（与租户绑定）→ M05 落库。<br>· **建议 M05 侧增加一条降级规则**：`actor_type = 'AGENT'` 但 `operator_id` 缺失时，**不要**降级为 `SYSTEM`（会掩盖「凭据校验失败」），而应拒绝写入并告警——因为「Agent 未通过认证却触发了动作」是高危信号。<br>· **这是建议，需 M10 设计时一并评审**；在此之前，`AGENT` 这个取值在第一阶段可以视为「已定义但未启用」。 |

---

### Q14　租户级保留期与按月物理分区的冲突

| 字段 | 内容 |
|---|---|
| **问题** | AGENTS.md 要求「配置影响租户行为就必须支持租户维度」，但分区是物理的、租户是逻辑的。M05 的折中是否可接受？ |
| **查证来源** | ① `AGENTS.md:118-124`（配置与租户规则，逐条列出）<br>② `02-domain-model.md:342-365`（M05 的处理，含 `:354` 的「需查证」标注）<br>③ `03-database-design.md:531-540`（保留期分层与 `:539` 标注）<br>④ 官方文档：PostgreSQL 分区裁剪由分区键约束驱动——https://www.postgresql.org/docs/current/ddl-partitioning.html （5.12.4 Partition Pruning）<br>⑤ 实施文档 §59 `:2751`、§60（「最终可由租户自定义」，仅针对监控数据） |
| **结论** | **【未规定】——项目没有规定如何解决该冲突。**<br>M05 的处理（**平台级保留期决定物理归档；租户级保留期只影响查询可见窗口**）是一个**自定的折中**，需要评审确认是否可接受。<br>**AGENTS.md 的规定是真实存在的**（`AGENTS.md:121`：「只要配置会影响租户业务行为，就必须支持按租户维度生效，不能默认做成全局共享配置」），但**它没有预见到「物理分区」这一约束**。 |
| **依据** | AGENTS.md `:120-124` 四条规则均为「必须支持租户维度」，无例外条款。PostgreSQL 官方文档确认分区是物理结构，分区裁剪「driven only by the constraints defined implicitly by the partition keys」——**租户不是分区键，因此无法只 detach 某个租户的数据**。实施文档 §60 `:2751`「最终可由租户自定义」仅出现在监控数据生命周期（§59），**不适用于审计**。 |
| **若项目未规定则给建议** | · **建议第一阶段接受 M05 的折中，但必须在「租户可见的地方」写清楚**：<br>　① 在 M04 的配置项说明与 M05 的界面上标注「保留期配置影响**查询可见窗口**，不影响**物理归档时间**」；<br>　② 在 `03-database-design.md` 的 `audit.retention.*` 配置说明旁加同样的一句。<br>　**理由**：这个折中本身是合理的（物理约束无法绕开），但「租户以为数据被删了」是可避免的误解——而审计场景下这种误解会直接变成投诉或合规质疑。<br>· **建议明确「升级路径」的触发条件**：若某租户有硬性独立留存要求，则升级为 `PARTITION BY LIST (tenant_id)` 再按时间子分区。**注意**：这会显著增加分区数量（租户数 × 月数）与维护复杂度，**不建议在无真实需求时提前实施**。<br>· **建议在评审时把这条冲突作为「AGENTS.md 规则的已知例外」记录**，避免后续有人以 AGENTS.md 为依据要求「物理归档按租户生效」。 |

---

### Q15　§46 是否要求本模块做性能压测

| 字段 | 内容 |
|---|---|
| **问题** | M05 的 D114「第一阶段不做性能压测」是否违反项目规定？ |
| **查证来源** | ① 实施文档 `:1998-2115`（§46 开发阶段：Phase 0–6 与交付物）<br>② `:2177-2205`（§48 每阶段必须完成的工程任务：Domain Design → … → Documentation）<br>③ `:2209-2262`（§49 测试策略：Unit / Integration / Architecture / E2E）<br>④ `:2266-2290`（§50 CI 质量门禁：Lint → Compile → Unit → Architecture → Integration → Frontend → E2E Smoke → Build）<br>⑤ `:2328-2352`（§52 Definition of Done 清单）<br>⑥ `09-test-plan.md:401`、`:433`（D114） |
| **结论** | **【未规定】——§46（以及 §48/§49/§50/§52）都没有要求性能压测。**<br>M05 的 D114「第一阶段不做压测」**不违反任何项目规定**。 |
| **依据** | §46 只列 Phase 与交付物；§48 的固定工程任务链**不含性能测试**；§49 的四类测试是 Unit / Integration / Architecture / E2E，**无 Performance**；§50 的 CI 门禁八步**无压测**；§52 的 DoD 十九项**无压测**。 |
| **若项目未规定则给建议** | · **建议维持「第一阶段不做压测」**，但**保留两条廉价且已被 M05 采纳的性能纪律**：<br>　① **`EXPLAIN` 断言分区裁剪**（`09-test-plan.md:427` D108）——这是「分区表设计是否正确」的机器验证，比压测更早发现问题；<br>　② **写入延迟与失败计数指标**（Micrometer，M05 `§4.1.3` 已有 `audit_write_failure`）——用真实数据替代压测。<br>· **建议明确「何时必须压测」的触发条件**（避免这条决策被无限期沿用）：<br>　① 审计表单分区行数接近阈值（Q5）时；<br>　② 引入 `STREAM` 通道（高频批量写入）时；<br>　③ `publish` 的 P99 超过 `01-module-design.md:595` 设定的 20ms 时。<br>· **不建议把压测写进 §52 的 DoD**（会拖慢所有模块），但建议在 M05 的 `09-test-plan.md` 里写明上述触发条件。 |

---

### Q16　`REQUIRES_NEW` 挂起外层事务的实际开销

| 字段 | 内容 |
|---|---|
| **问题** | M05 采用 `REQUIRES_NEW` 独立事务写审计，声称「不额外占连接直到真正需要」。该说法是否成立？ |
| **查证来源** | ① `01-module-design.md:178-184`（代价与缓解表）、`:183`（「需查证实际开销」）、`:663`（D1）<br>② 官方文档：Spring Framework `Propagation.REQUIRES_NEW`——https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/transaction/annotation/Propagation.html <br>③ 官方文档：Spring Framework `AbstractPlatformTransactionManager#doSuspend` / `#doResume`——https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/transaction/support/AbstractPlatformTransactionManager.html <br>④ `backend/Nexora_App/src/main/resources/application.yml:18-23`（Hikari `maximum-pool-size: 10`） |
| **结论** | **【未规定】——项目没有关于事务挂起开销的规定。但 M05 的表述与官方文档不符，方向可能相反（见 §3.2）。**<br>官方文档只说明 `REQUIRES_NEW` 会**挂起**当前事务，**没有**任何「不额外占连接」的表述；相反，`doSuspend` 的返回值被明确描述为「**an object that holds suspended resources**」——即**被挂起的资源被保存起来供恢复**，而**不是归还连接池**。因此在外层事务持有一条连接的同时，新事务会**再取一条连接**，同一时刻占用 **2 条**。 |
| **依据** | Spring 官方 javadoc 原文：`REQUIRES_NEW` —「Create a new transaction, and suspend the current transaction if one exists.」；同页 NOTE —「Actual transaction suspension will not work out-of-the-box on all transaction managers.」；`doSuspend` —「Suspend the resources of the current transaction. Transaction synchronization will already have been suspended.」返回值 —「an object that holds suspended resources (will be kept unexamined for passing it into doResume)」。 |
| **若项目未规定则给建议** | · **建议在编码阶段做一次真实测量**（M05 文档自己也要求「实测应关注」）：在外层 `@Transactional` 内调用 `publish`，用 Hikari 的 `HikariPoolMXBean.getActiveConnections()` 断言「同一时刻的活跃连接数」。<br>· **建议提前评估连接池风险**：`maximum-pool-size: 10`（`application.yml:19`）。若确认嵌套占用 2 条连接，则**最坏情况下的并发审计写入能力减半**，且审计会与业务**争抢同一个池**——这与 M05「审计不该成为业务可用性的单点」（`01-module-design.md:184`）的目标相矛盾。<br>· **建议的缓解方向（按代价从低到高）**：<br>　① 把审计写入改为**在业务事务提交后**执行（`TransactionSynchronization#afterCommit`）——此时外层事务已结束、连接已归还，`REQUIRES_NEW` 不再嵌套；**代价**是「业务回滚后审计仍在」这一偏差方向会变化（回滚的业务不会触发 afterCommit，**失败类审计会丢**）——**这会推翻 M05 的 D1，需慎重**；<br>　② 为审计配置**独立的小 DataSource / 独立连接池**，与业务池隔离；<br>　③ 适度提高 `maximum-pool-size`，并加连接等待超时告警。<br>· **建议在 `01-module-design.md:183` 把「不额外占连接直到真正需要」改为中性表述**（例如「挂起的外层事务会持有其连接，因此嵌套期间可能占用 2 条连接，实测确认」），避免该说法被后续实现者当作已证实的前提。 |

---

## 3. 发现的设计前提问题（**需单独处理**）

以下问题不属于「查证结论」，而是**查证过程中发现 M05 设计文档基于不成立的前提**，或**跨模块动作清单不完整**。
建议在评审时单独立项处理。

### 3.1 `AuditContextFilter` 顺序的前提错误（**影响面最大**）

| 项 | 内容 |
|---|---|
| **位置** | `01-module-design.md:420` |
| **原文前提** | 「必须在「租户/登录态解析」之后……**当前租户由 Sa-Token 拦截器写入**，Filter 与拦截器的先后需实测确认」 |
| **事实** | ① 仓库中**不存在任何 Sa-Token 拦截器**（全仓检索 `SaInterceptor` / `registerSaInterceptor` 零命中）；<br>② `TenantContext` 目前**没有请求级写入链路**，唯一生产写入点是 `Nexora_Tenant/.../TenantController.java:253`（切换租户接口）；<br>③ **Filter 在 `DispatcherServlet` 之前执行，`HandlerInterceptor` 在其之后**——「把 Filter 排在拦截器之后」在 Servlet 模型下**不可能实现**。 |
| **影响** | 若按原表述实现（例如试图通过 `.order(...)` 让 Filter 晚于拦截器），会得到一个**永远取不到租户的 Filter**，且「实测确认」也无法解决（不是顺序问题，是阶段问题）。 |
| **建议** | 按 §2-Q7 的建议改述：① `AuditContextFilter` 只采集 IP/UA，顺序不敏感；② 租户/操作人兜底解析保留在**落库时**（现有设计正确）；③ 若必须 Filter 级租户解析，只能靠请求头自解析。**只改 `01-module-design.md:420` 一处，不需要改动其他设计。** |

### 3.2 `REQUIRES_NEW` 开销表述与官方文档不符

| 项 | 内容 |
|---|---|
| **位置** | `01-module-design.md:183` |
| **原文** | 「Spring 的 `REQUIRES_NEW` 用 `SuspendedResourcesHolder` 挂起，**不额外占连接直到真正需要**」 |
| **事实** | 官方文档未支持「不额外占连接」；`doSuspend` 返回「**an object that holds suspended resources**」，即被挂起资源被**持有**而非释放。方向可能相反（嵌套期间占用 2 条连接）。详见 §2-Q16。 |
| **影响** | 代价被低估：在 `maximum-pool-size: 10` 的配置下，审计写入与业务争抢同一连接池，与 M05「审计不成为业务单点」的目标相矛盾。 |
| **建议** | 按 §2-Q16 改为中性表述，并在编码阶段实测。**不影响 D1 的选型结论**（独立事务仍是正确方向），只影响代价评估与连接池配置。 |

### 3.3 §60 数字的语义误读（保留期）

| 项 | 内容 |
|---|---|
| **位置** | `01-module-design.md:339`、`03-database-design.md:535` |
| **原文** | 「**上取 §60 日志 Archive 的 180 天**作为「在线」下限」 |
| **事实** | §60（`:2755-2770`）的三层是 `Hot: 7 days` / `Warm: 30 days` / `Archive: 180 days`——**`Archive` 是「归档层保留 180 天」，不是「在线可查 180 天」**。把归档层的数字读作在线层的下限，是**层语义错配**。 |
| **影响** | 数值上恰好可用（180 天作为在线下限本身合理），但**依据不成立**——评审若追问「§60 哪一句说在线是 180 天」，文档无法自证。 |
| **建议** | 改为「**建议值 180 天**（理由：覆盖法规 6 个月下限 + 一次半年度审计周期；参考 §60 归档层 180 天的量级）」。**数值不变，只改依据表述**。 |

### 3.4 跨模块动作清单不完整（`01-module-design.md:628-636`）

M05 的 §12「需要同步修改的其它模块」列了 M03 与 M04 两项，**经查证漏了以下三项**：

| 遗漏项 | 事实来源 | 为什么必须补 |
|---|---|---|
| **M01 Tenant 的 `06-event-contract.md`** | `docs/modules/Nexora_Tenant/06-event-contract.md:141`：「`Nexora_Audit` (M05) \| **全部事件** \| 落审计」 | M05 决定**只订阅 `PermissionDeniedEvent`**，M01 的契约若不改，会与 M05 冲突（且 M01 事件很多，全订阅会与端口路径重复落库） |
| **M02 Organization 的 `06-event-contract.md`** | `docs/modules/Nexora_Organization/06-event-contract.md:94`：「`Nexora_Audit` (M05) \| **全部事件** \| 落审计」（另有 `:28-84` 约 19 行逐事件标注「M05 Audit」） | 同上。M02 的逐事件标注也需要一并修正 |
| **M04 System 需预置 `audit.retention.*` 配置** | `backend/modules/Nexora_System/.../SystemBootstrapInitializer.java` 与 `V401__system_config_and_flag.sql` 中检索 `audit` **零命中** | M05 声明「保留期走 M04 两级配置，平台默认由 M04 的启动初始化器写入」（`03-database-design.md:480`）——**这是 M04 侧的待办，但没写进 M05 的跨模块清单** |

> **另附**：`docs/PROGRESS.md:599/630-631` 也只写了 M03/M04，与 `01-module-design.md:628-636` 同样遗漏 M01/M02。

### 3.5 章节引用错误（`§30`）

| 项 | 内容 |
|---|---|
| **位置** | `01-module-design.md:341` |
| **原文** | 「AGENTS.md 与 **§30**：只要配置影响租户行为就必须支持按租户生效」 |
| **事实** | 实施文档的 **§30 是「M20 Notification」**（`企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md:1378`）。「配置与租户规则」在 **`AGENTS.md:118-124`**，**在实施文档中没有对应章节号**。 |
| **影响** | 评审按 §30 去查会查到通知模块，属可核对的引用错误。 |
| **建议** | 改为「`AGENTS.md:118-124`（配置与租户规则）」。**顺带建议全量复核 M05 文档的 § 引用**（本次仅抽样核对了 §30，其余引用未逐条验证）。 |

---

## 4. 结论汇总表

| 编号 | 问题 | 结论分类 | 一句话结论 |
|---|---|---|---|
| Q1 | 审计保留期 | 【未规定】 | §59/§60 均非审计；项目无规定。M05 的 180d/1095d 可用但依据应改述；`audit.retention.*` 配置在 M04 **尚不存在** |
| Q2 | `audit` schema 物理隔离 | 【未规定】 | §36 明确「由迁移成本决定」，**不要求物理隔离**。但 `V1` 的 `core`/`audit` 注释互相冲突，需评审裁决 |
| Q3 | API 调用全量/采样 | 【未规定】+【项目规定】 | 采集方式未规定；§44 规定「所有 API 都要有 Audit」但未说逐请求落库。**建议分层，不采样、不全量落主表** |
| Q4 | 定时任务选型 | 【未规定】+【现状】 | §46 无规划；**仓库当前零定时任务**（无 `@Scheduled`/Quartz）。Modulith 监听器是事件驱动不是定时 |
| Q5 | 实际审计量级 | 【查不到】 | 无任何流量/压测数据。「2000 万行」是自定阈值，建议改为可配置告警 + 采集真实指标 |
| Q6 | 导出上限 100,000 行 | 【未规定】 | §62 的 10,000 行是 M17 数据库查询的，**不适用**。建议加**字节上限**（100k×2KB≈200MB）并改为可配置 |
| Q7 | `AuditContextFilter` 顺序 | 【现状】 | **前提错误**：无 Sa-Token 拦截器；且 Filter 永远早于 Interceptor。现设计（落库时解析）正确，顺序不敏感 |
| Q8 | DB 账号禁 `DELETE` | 【未规定】+【现状】 | **当前不可行**：单一 `postgres` 超级用户账号，无读写分离。需引入账号分离（建议），且分区需逐分区授权 |
| Q9 | 5 分钟时钟偏差 | 【未规定】 | 自定值。**建议 `CHECK` 放宽至 24h，把 5 分钟降级为指标告警**——现有「拒绝即丢记录」与「不丢」标准冲突 |
| Q10 | M12/M13 不写库 | 【查不到】 | 两模块未交付。「订阅方不得写库」是 M05 单方要求，尚未写入 M12/M13。M05 的日志+指标兜底独立有效 |
| Q11 | 是否扩展 Core 的 `AuditEvent` | 【未规定】 | 设计决策。**建议维持 M05 侧补全**；已核实改动面为 45 个调用点 / 14 个命令服务 |
| Q12 | 高危确认拒绝是否发事件 | 【现状】 | **当前不发事件、不写审计**（`requireConfirmed` 只抛异常）。M05 的担心成立，第一阶段 `DENIED` 只有权限拒绝一条来源 |
| Q13 | Agent 回调标识 | 【未规定】+【查不到】 | §40 未定义 Agent 身份标识形态；M10 未交付。**建议标识必须来自网关认证，不采信自报值** |
| Q14 | 租户级保留期 vs 按月分区 | 【未规定】 | 项目无规定。M05 的折中（租户级只影响可见窗口）合理，**但必须在租户可见处写明**，避免误解为「数据被删」 |
| Q15 | §46 是否要求压测 | 【未规定】 | §46/§48/§49/§50/§52 **均无压测要求**。D114「不做压测」不违规；建议写明「何时必须压测」的触发条件 |
| Q16 | `REQUIRES_NEW` 开销 | 【未规定】 | 无项目规定。**M05 表述与官方文档不符**：挂起资源被持有而非释放，嵌套期间可能占 2 条连接（池仅 10） |

---

## 5. 本次查证使用的来源清单（可核对）

### 5.1 仓库内来源

| 类别 | 文件 |
|---|---|
| 实施文档 | `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md`（§15/§30/§36/§38/§40/§44/§46/§48/§49/§50/§52/§56/§57/§58/§59/§60/§62/§72） |
| 项目规则 | `AGENTS.md`（`:6-13` 信源优先级、`:85-96` 模块边界、`:108` 单一可信实现、`:118-124` 配置与租户规则、`:126-131` 日志与错误处理） |
| 进度记录 | `docs/PROGRESS.md`（`:536-661` M05 章节、`:646-661` 需查证清单） |
| M05 设计文档 | `docs/modules/Nexora_Audit/` 全部 9 份（`01`–`09`） |
| 其他模块文档 | `docs/modules/Nexora_Tenant/06-event-contract.md:141`、`docs/modules/Nexora_Organization/06-event-contract.md:28-94`、`docs/modules/Nexora_IAM/06-event-contract.md:128`、`docs/modules/Nexora_System/06-event-contract.md:103` |
| 数据库迁移 | `backend/Nexora_App/src/main/resources/db/migration/V1__init_schemas.sql`、各模块 `db/migration/<module>/V*__*.sql` |
| 应用配置 | `backend/Nexora_App/src/main/resources/application.yml`、`application-nacos.yml` |
| Core 代码 | `Nexora_Core`：`audit/AuditEvent.java`、`audit/AuditEventPublisher.java`、`audit/LoggingAuditEventPublisher.java`、`application/CommandSupport.java`、`tenant/TenantContext.java`、`trace/TraceIdFilter.java`、`security/CurrentOperatorResolver.java`、`common/exception/ErrorCode.java`、`common/exception/GlobalExceptionHandler.java`、`config/NexoraCoreConfiguration.java` |
| 模块代码 | `Nexora_IAM`：`PermissionCheckerImpl.java`、`RequiresPermissionInterceptor.java`、`IamWebConfiguration.java`、`OrganizationContextInterceptor.java`、`WebSupport.java`、`AuthCommandService.java`、`UserCommandService.java`；`Nexora_Tenant`：`TenantWebConfiguration.java`、`TenantController.java`；`Nexora_Organization`：`OrganizationWebConfiguration.java`、`DepartmentCommandService.java`、`EmployeeCommandService.java`、`OrganizationCommandService.java`；`Nexora_System`：`SystemWebConfiguration.java`、`SystemBootstrapInitializer.java` |
| 依赖清单 | `backend/pom.xml`（`:270-271` Modulith 事件支持）、`backend/Nexora_Core/pom.xml`、`backend/Nexora_App/pom.xml` |

### 5.2 官方文档来源（一手）

| 主题 | URL |
|---|---|
| PostgreSQL 18 · 表分区（唯一约束须含分区键、`DEFAULT` 分区、索引自动应用、分区裁剪） | https://www.postgresql.org/docs/current/ddl-partitioning.html |
| PostgreSQL 18 · 日期时间函数（`now()` = 当前事务开始时间） | https://www.postgresql.org/docs/current/functions-datetime.html |
| Spring Framework 7 · `Propagation.REQUIRES_NEW` | https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/transaction/annotation/Propagation.html |
| Spring Framework 7 · `AbstractPlatformTransactionManager#doSuspend` / `#doResume` | https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/transaction/support/AbstractPlatformTransactionManager.html |
| Spring Modulith · Events（`@ApplicationModuleListener` 语义） | https://docs.spring.io/spring-modulith/reference/events.html |

### 5.3 未能取得一手来源的条目（**明确标注，不得作为项目依据**）

| 条目 | 状态 |
|---|---|
| 《中华人民共和国网络安全法》第二十一条第（三）项「留存相关的网络日志不少于六个月」 | 多个二手来源表述一致；**未取得可直链的一手页面**（国家法律法规数据库 https://flk.npc.gov.cn/ 为 JS 应用）。**建议法务确认**；且该条对象为「网络日志」，是否等同「审计日志」需确认 |
| GB/T 22239-2019（等保 2.0）三级「审计记录留存具体年限」 | **未能从一手来源核到条款原文**；检索结果全为博客与厂商页面，按查证纪律不予引用。**故本文档不建议以「等保 3 年」作为设计依据** |

---

## 6. 本次查证**没有**做的事（边界声明）

| 项 | 说明 |
|---|---|
| 未写任何代码 | 本任务为查证，`backend/` 未做任何改动 |
| 未修改已应用的迁移脚本 | `V1__init_schemas.sql` 与各模块 `V1xx`–`V4xx` 保持原样 |
| 未修改 M05 之外的设计文档 | 除 `docs/PROGRESS.md` 追加一行进度外，未改动其它模块文档 |
| 未逐条复核 M05 的**全部** § 引用 | 仅抽样核对了 §30（发现错误）、§59/§60、§36、§44、§46、§62；其余引用未逐条验证，建议后续单独做一次引用体检 |
| 未做实测 | Q16（连接占用）、Q5（量级）、Q9（时钟偏差）均需编码阶段或生产环境实测，本文档只给出「应如何测」 |
| 未裁决设计决策 | Q2（schema 归属）、Q3（采集范围）、Q12（是否改 Core）属评审权限，本文档只提供事实与建议 |
