# 实施文档逐章核对台账（§ 级）

> **用途**：`企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md` 共 **75 章**。
> 本表记录「**哪一章已被逐条机械核对过、用什么判据、结论是什么**」。
>
> **为什么需要它**（2026-10-25 建）：本项目反复出现的形态是
> **「章节里的要求没有落点，且没有任何机制发现」** ——
> §34 出过 **6 次「缺整段」**（全是写某个模块设计时偶然发现）、
> §54 的 License 缺口**连待办都写下了却仍拖了一个月**（详见 `docs/PROGRESS.md` §三十七）。
> ⇒ 核对必须**留痕**，否则下一次仍会有人从头再扫一遍、或以为「扫过了」。
>
> **用法**：每核一章，在下表加一行（判据 + 结论 + 证据）。⚠️ **不许只写「已核」** ——
> 必须写**判据**（否则无法判断这一行的结论是否可信；见 `MEMORY.md` 1.2）。

---

## 一、统计

| 项 | 数 |
|---|---:|
| 实施文档总章数 | 75 |
| **已逐条机械核对** | **12**（§34 / §35 / §44 / §45 / §52 / §53 / §54 / §57 / §58 / §62 / §63 / §64） |
| 已知有「具体数字/清单」但尚未核对 | **8**（§36 / §37 / §38 / §39 / §56 / §59 / §60 / §61） |

> ⚠️ 「尚未核对」只统计**已知含可机械核对内容**的章节 —— 其余章节多为叙事（阶段划分、工程原则、
> 团队角色），**没有可比对的落点**，故不列入。⚠️ 这**不等于**它们没问题：叙事章也可能藏着
> 「说了却没人做」的承诺（§52 的 `License Review` 就是藏在 DoD 清单里的）。

---

## 二、已核对的章节

| § | 章节 | 判据（怎么核的） | 结论 | 证据/出处 |
|---|---|---|---|---|
| **§34** | 前端页面规划 | 解析 §34 的 15 段 / 87 项 → 与前端**真实路由字面量**逐项对照 | ⚠️ **挖出 O-61**：第一段「工作台」7 项里 3 项零落点（`Dashboard`/`Todo`/`Recent Activity`），且**从未被任何文档登记**（其余 14 段各有一个模块认领，只有它跨模块） | `docs/UI-PAGE-INVENTORY.md` + 守卫 `ui-page-inventory.test.ts`（6 条） |
| **§35** | 页面组件统一规则 | 清单里 `Pagination` 是否存在于 `components/ui/` → 再扫全仓是否有人自造 | ⚠️ **挖出 TD-19**：`pagination.tsx` **不存在**，而「上一页/下一页」被**复制 13 处且已分叉**（边界三种写法、两处没用 shadcn `Button`、文案 `·`/`，` 两种） | `ROADMAP` §5.5 TD-19 + 守卫 `list-pagination-single-home.test.ts`（5 条） |
| **§44** | API 规范（7 项） | 逐项：DTO 与 Domain 分离 / 不暴露 Entity / OpenAPI / Validation / Permission / Audit / TraceId | ✅ **7 项全绿** —— ① 领域类型**不进方法签名**（只在 `private` 转换方法里出现，返回值一律 DTO）；② 端点 **512/512** 有 `@Operation`；③ **165/165** 交叉核对：DTO 确有约束注解的端点**全部**带 `@Valid`（无一「声明了却不生效」）；④ 权限点见 `EndpointPermissionCoverageTest`；⑤ 22 个模块均有审计调用；⑥ `TraceIdFilter` + `Result.traceId` 链路完整 | 本轮实测（下方「三、核对方法」） |
| **§45** | API 返回规范 | 响应体四字段 + 分页四字段是否统一 | ✅ `Result` = `code/message/data/traceId`（+ 有论证的 `degradations`）；分页全仓**一个形状** `records/page/pageSize/total`（`PageSlice` 是**领域层**中间产物，与 `PageResult` 的分层**有论证**，非违规） | `Result.java` / `PageResult.java` / `PageSlice.java` |
| **§52** | Definition of Done（License 部分） | 19 项里挑 `License Review`：§54 每条是否有 `License：` 字段 + 每个模块 `08-reference-projects.md` 是否有登记 | ⚠️ **挖出 4 处空缺**：§54 的 `QA Studio`/`ToolJet` + 模块级 `Nexora_IAM`/`Nexora_System` **零登记**。⚠️ 根因是**「有待办无机制」**（§54 的 M14 补充写明了待办，仍拖了一个月） | `docs/PROGRESS.md` §三十七 + 守卫 `license-registry.test.ts`（4 条） |
| **§53** | 开源项目参考规则 | 记录格式六项（项目/模块/参考项目/GitHub/License/参考内容）是否落地 | ✅ 与 §54 一并核（`License` 补齐后 `14/14`）；`参考内容` 与 `不采用` 在各模块 `08` 里都有 | 同 §52 |
| **§54** | 主要开源参考项目 | 逐条：是否有 `GitHub` + `License` 字段 | ✅ 补齐后 **14/14** 都有（一手核验：QA Studio/ToolJet/Unleash = AGPL-3.0，其余 Apache-2.0） | 同 §52 |
| **§57** | Secrets（5 条禁令） | 逐条找守卫：不返回前端 / 不写普通日志 / 不写审计明文 / 不放 Git / 不放数据库明文 | ✅ **5 条都有对应机制** —— 响应侧 `SecretLeakContractTest`（扫**整段报文**，防「多了一个你没想到的字段」）；架构侧 `SecretHygieneGuardTest`；审计库层 `ck_audit_log_detail_no_secret`（V500:70）；`SecretCipher` fail-fast 缺主密钥 | 本轮实测 |
| **§58** | 高危命令策略 | `CommandPolicy` 是否在 Agent 侧 + §58 的**九条命令是否逐条在册** + 默认处置 | ✅ **九条逐条实测在册**（`CommandPolicy.defaultPolicy()`：`RM_RECURSIVE_ROOT` / `MKFS` / `DD` / `SHUTDOWN` / `REBOOT` / `IPTABLES_FLUSH` / `DOCKER_SYSTEM_PRUNE` / `DROP_DATABASE` / `TRUNCATE_TABLE`）。⚠️ 默认是 **`CONFIRM` 而非 `DENY`**（§58 原文写的是「Deny / Confirm」，取 Confirm 有论证：`09-test-plan` §2.1 的逐条枚举更具体 + 「不把运维锁死」）。⚠️ 拦截**必须在 Agent（=M10 服务器）侧**，只在控制面拦会被「绕过平台直接调」绕过 | `CommandPolicy.java:116-142` + `Nexora_Server/00-scope.md` §2.3 |
| **§62** | 数据库查询限制（3 个数字） | 逐字比对默认值：Max Rows 10,000 / Timeout 10s / Max Result Size 20MB + 是否「管理员可调整」 | ✅ **三个数字逐字一致**（`DEFAULT_QUERY_MAX_ROWS=10_000` / `DEFAULT_QUERY_TIMEOUT_SECONDS=10` / `DEFAULT_QUERY_MAX_RESULT_MB=20`），且**租户级可配**（`DatabaseSettings` 唯一入口，M04 不可用时回落默认 + WARN） | `DatabaseConfigKeys.java` |
| **§63** | CI Runner 安全 | 核心要求「Runner **不允许直接运行在主控服务 JVM 内**」→ 实测 Runner 实际在哪执行 | ✅ **成立**（且是**重定义**的形态）：M14 `00-scope` **D2** 明确「**Runner = M10 的服务器**（SSH 执行）」—— 构建步骤经 `ServerExecutionFacade` 到**独立的目标机**，**完全不在主控 JVM 内**（实测：M14/M10 的生产代码里**零** `ProcessBuilder` / `Runtime.exec`）。⚠️ **§63 每条 Job「独立 Container / CPU / Memory 限制」在 v1 <u>未</u>实现** —— 容器化 runner 已**登记第二阶段**（`08-reference-projects.md` §3.5 第 2 条），代价写在 `02` §九 第 1 条。⚠️ **这也说明「§63 全绿」是有条件的**：核心禁令成立，隔离能力是**已登记的第二阶段项** | `Nexora_CICD/00-scope.md` D2 + `08-reference-projects.md:137` |
| **§64** | 部署安全 | 核心要求「**生产不能一键无审批发布**」→ 实测审批闸门 + 链路七段 | ✅ **成立**：`ProtectionLevel.PROTECTED` = 「这个环境的发布**必须由他人审批**」；`PROTECTED → PENDING_APPROVAL` 且 `approvedBy` 为空；**四眼原则**有专属错误码 `DEPLOY_SELF_APPROVAL`（「不能审批自己发起的发布」）；`PROTECTED` 环境的发布**备份命令必填**（`DeployStage.BACKUP` + `DeployTarget.hasBackupCommand`）；`PROTECTED → NORMAL`（关掉审批）**允许但留审计** | `ProtectionLevel.java` / `DeploymentRelease.java:111,424` / `DeployErrorCode:91` |

---

## 三、核对方法（可复用）

| 章类型 | 判据怎么取 |
|---|---|
| **有清单**（§34 页面、§35 组件、§52 DoD、§54 参考项目） | 解析文档 → 与**代码里的真实落点**逐项对照（路由字面量 / 文件是否存在 / 字段是否存在） |
| **有数字**（§62 三限额、§59/§60 生命周期） | 逐字比对默认值常量 + 是否有「可调整」的读取入口 |
| **有禁令**（§57 Secrets、§58 高危命令） | 逐条找**守卫或库层约束**（没有守卫的禁令等于没有） |
| **API 约定**（§44/§45） | 交叉核对：**声明方**（DTO 的 `@NotNull`）与**触发方**（端点的 `@Valid`）是否都齐 ⚠️ 只数一边会得出错误结论 |

⚠️ **两条踩过的坑**（写进 `MEMORY.md`）：
1. **同名类型跨模块会伪造结论**：按「类名」聚合时，`Nexora_CICD` 的 `SaveRepositoryRequest`（有约束）
   会被算到 `Nexora_Artifact` 的同名类型头上 → 误报「有约束但缺 `@Valid`」。
   ⇒ 判据必须**按文件 / FQN 解析**，不能按类名。
2. **「数了没标注解的端点」会得出 44 个假缺陷** —— 那些 DTO 本来就**没有任何约束注解**，
   加不加 `@Valid` 都不生效，属**代码风格差异而非缺陷**。
   ⇒ 判据是「**声明了却不生效**」，不是「没加注解」。

---

## 四、尚未核对的章节（8 章，已知都有「具体数字/清单」）

| § | 章节 | 备注 |
|---|---|---|
| §36 | 数据库总体分区 | 各模块 schema 归属（O-14 已决）；核对时读 `V1__init_schemas.sql` 的注释 |
| §37 | Redis 使用边界 | 「不要把 Redis 当主数据库」→ 核对「有没有把业务主数据放 Redis」 |
| §38 | Elasticsearch 使用边界 | ⚠️ **已有口径回写**（M13：第一阶段走 Loki），核对时要**先读那段回写**再判 |
| §39 | Nacos 使用边界 | 「不为看起来微服务化而大量注册内部模块」→ 核对 `application-nacos.yml` 的注册面 |
| §56 | 数据隔离策略 | 租户/企业双层隔离 → 核对每个模块的表是否都带 `tenant_id` |
| §59 | 监控数据生命周期 | 4 档：7d / 30d / 180d / 2y（M12 已有 `MonitorSettings.retentionDays`，**逐档比对数字**） |
| §60 | 日志生命周期 | Hot 7d / Warm 30d / Archive 180d + 「**支持对象存储归档**」← ⚠️ 归档是否真的接上了要单独核 |
| §61 | 报表权限 | 三层：Report → Dataset → DataSource（「有 Report 权限不代表能直接访问 DataSource」） |

---

## 五、与其它文档的关系

| 文档 | 回答什么 |
|---|---|
| **实施文档** | 原始方案（最高事实来源，75 章） |
| **本文件** | 哪一章**已被逐条机械核对**、用什么判据、结论是什么 |
| `docs/PROGRESS.md` | 每轮的完整过程与实测数字 |
| `docs/OPEN-DECISIONS.md` | 核对中发现的问题（O-xx）的完整背景 |
| `docs/ROADMAP.md` | 后续怎么走 + 技术债（TD-xx） |

> ⚠️ **本表不得与实施文档冲突**：若冲突，以实施文档为准并回改本表。
> ⚠️ 核对中发现的**产品决策类**问题（如 O-61 工作台要不要做）**只登记、不擅自实现**。