# Nexora_Deployment（M15）　09　测试计划

> 承接前面 8 份文档的决策与不变式。用例编号 **1501–1800**（M14 用到 1350，不冲突）。
> ⚠️ 每条用例都要能回答「它抓的是哪个不变式 / 哪条决策」。

---

## 一、分层与总量

| 层 | 位置 | 用例段 | 关键性 |
|---|---|---|---|
| 单元（值对象 / 状态机 / 计划） | `modules/Nexora_Deployment/src/test` | 1501–1620 | ⭐⭐ |
| 持久化集成 | `Nexora_App`（`-Dnexora.test.datasource=local`） | 1621–1700 | ⭐⭐ |
| **编排集成（门面替身）** | `Nexora_App` | **1701–1760** | ⭐⭐⭐ **最重要** |
| API 集成 | `Nexora_App` | 1761–1790 | ⭐⭐ |
| 架构 / 守卫 | `Nexora_App` | 1791–1800 | ⭐⭐ |
| 前端（vitest） | `frontend/src/modules/deployment` | —— | ⭐ |
| e2e（真浏览器） | 手动 + CDP 脚本 | —— | ⭐⭐（**见 §九 的未覆盖项**） |

---

## 二、单元测试（1501–1620）

### 2.1 值对象（1501–1520）

| # | 用例 | 断言 |
|---|---|---|
| 1501 | `EnvironmentName` 正常 | 1–64、trim、无控制字符 |
| 1502 | `EnvironmentName` 空 / 全空白 | 拒（`DEPLOY_NAME_INVALID`） |
| 1503 | `EnvironmentName` 含换行 / 制表 | 拒 |
| 1504 | `EnvironmentName` 首尾空白 | **拒**（规范形态 —— 与库层 `btrim(name)=name` 同规则） |
| 1505 | `TargetName` 同族 | 同 1501–1504 |
| 1506 | `VersionLabel` 合法集 | `1.2.3` / `2026.10.17-1` / `1.2.3-rc.1+build5` 全过 |
| 1507 | `VersionLabel` 非法 | 空 / 含空格 / 含 `/` / 65 字符 → 拒 |
| 1508 | `ArtifactRef` 可空 | `null` 过 |
| 1509 | `ArtifactRef` 含空白 | 拒（`DEPLOY_ARTIFACT_REF_INVALID`） |
| 1510 | `ArtifactRef` **任意形态** | `docker://x` / `harbor.example.com/a:1` / `s3://b/k` 全过（⚠️ **不校验格式** —— `02` §六） |
| 1511 | `TargetPath` 绝对路径 | `/opt/app` 过 |
| 1512 | `TargetPath` 相对路径 | `opt/app` 拒 |
| 1513 | `TargetPath` 含 `..` | `/opt/../etc` 拒 |
| 1514 | `TargetPath` 含换行 / 超 512 | 拒 |
| 1515 | `DeployCommand` 空 / 全空白 | 拒 |
| 1516 | `DeployCommand` 超 `max-command-length` | 拒 |
| 1517 | `DeployCommand` 含 NUL | 拒（值对象层；库层由 PG 类型兜底） |

### 2.2 状态机（1521–1560）—— **本模块最该测的一处**

> ⚠️ 八态 × 8 个动作 = 64 个格子。**逐格断言**（不要只测「合法路径」）：
> 「非法迁移必须抛 `DEPLOY_RELEASE_STATE_INVALID`」。

| # | 用例 | 断言 |
|---|---|---|
| 1521 | `PENDING_APPROVAL` × {approve, reject, cancel} | 全允许 |
| 1522 | `PENDING_APPROVAL` × {start, finishSucceeded, finishFailed, finishRolledBack} | 全拒 |
| 1523 | `APPROVED` × {start, cancel} | 允许 |
| 1524 | `APPROVED` × {approve, reject} | 拒（不能批两次；也不能批已批的） |
| 1525 | **`RUNNING` × `cancel`** | **拒**（⚠️ `00` §4.2：执行中不能取消） |
| 1526 | `RUNNING` × {finishSucceeded, finishFailed, finishRolledBack} | 允许 |
| 1527 | **五个**终态 × **任何动作** | 全拒（逐态 × 8 动作 = 40 组合） |
| 1528 | ⚠️ **自转换**（`PENDING_APPROVAL → PENDING_APPROVAL`） | 拒 —— 构造「approve 两次」的输入，断言第二次拒 |
| 1529 | `REJECTED` 缺 reason | 拒（构造器 / 方法层） |
| 1530 | `approve` 时 `operator == requestedBy` | 拒（`DEPLOY_SELF_APPROVAL`） |
| 1531 | `NORMAL` 环境工厂 | 初始 `APPROVED` 且 `approvedBy == requestedBy`、`approvedAt == requestedAt` |
| 1532 | `PROTECTED` 环境工厂 | 初始 `PENDING_APPROVAL` 且审批字段全空 |
| 1533 | `kind=ROLLBACK` 但目标无 `rollbackCommand` | 拒（`DEPLOY_TARGET_COMMAND_INVALID` 或专用码 —— 按 `02` §4.6） |
| 1534 | `kind=DEPLOY` 但传了 `rollbackOfReleaseId` | 拒 |
| 1535 | 快照字段 | 工厂把 `targetName` / `environmentName` / `protectionLevel` **拷进**发布（之后改目标不影响它） |

### 2.3 `ReleasePlan`（纯函数：由 target + release 生成五段计划）（1561–1580）

| # | 用例 | 断言 |
|---|---|---|
| 1561 | 全配置的目标 | 五段齐全，顺序 = PRE_CHECK/BACKUP/DEPLOY/HEALTH_CHECK/ROLLBACK |
| 1562 | 无 `preCheckCommand` | PRE_CHECK 段仍在，标记 `skipped` |
| 1563 | 无 `backupCommand` | BACKUP 段 `skipped` |
| 1564 | 无 `healthCheckCommand` | HEALTH_CHECK 段 `skipped`（**不重试**） |
| 1565 | 无 `rollbackCommand` | 计划里**没有** ROLLBACK 段（失败即 `FAILED`） |
| 1566 | 平台两项 PreCheck **永远在** | 即使 `preCheckCommand` 为空，平台的两条命令仍生成 |
| 1567 | 命令里的变量注入 | 生成的命令含 `NX_RELEASE_VERSION='…'`（POSIX 单引号） |
| 1568 | 回滚计划的 `NX_ROLLBACK_TO` | 取「上一次成功发布的 versionLabel」；没有则空串 |
| 1569 | ⚠️ 值含单引号 | 转义为 `'\''`（复用 `CommandScript.quote`） |
| 1570 | 计划是**不可变**的 | 同一输入两次生成，命令文本逐字相同（键排序确定性） |

### 2.4 错误码 / 配置键（1581–1600）

| # | 用例 | 断言 |
|---|---|---|
| 1581 | 错误码**恰好 20 个** | 枚举 `values().length == 20` |
| 1582 | 每个码的 HTTP | 逐条与 `04` §四 的表一致 |
| 1583 | 配置键**恰好 4 个** | `DeployConfigKeys` 的常量数 == 4，且都以 `nexora.deployment.` 开头 |
| 1584 | 上限**夹取** | 配置给 999 时，`retries` 仍被夹到 10（常量） |
| 1585 | ⚠️ **没有**「租户级并发上限」这个键 | 断言键集合里**不存在**（M14 的 `O-54` 教训：不登记不打算接线的键） |

---

## 三、持久化集成（1621–1700）

| # | 用例 | 断言 |
|---|---|---|
| 1621 | 环境 CRUD | 建 → 读 → 改名 → 读回 |
| 1622 | 环境名唯一 | 同租户重名 → `DEPLOY_ENVIRONMENT_NAME_DUPLICATE`（409） |
| 1623 | 跨租户同名 | 允许 |
| 1624 | 环境**不可删** | 仓储接口里**没有** `delete`（编译期即证明） |
| 1625 | 目标软删 | `deletedAt` 置位；`findById` 返回空 |
| 1626 | 软删后同名可重建 | 建 → 软删 → 再建同名 → 成功 |
| 1627 | 目标列表按环境过滤 | 只返回该环境下的（且未软删） |
| 1628 | 发布插入 + 读回 | 八态字段往返一致 |
| 1629 | **并发闸门** | 同目标插第二条活跃 → 撞 `uk_deployment_release_active` → 翻译成 `DEPLOY_RELEASE_ALREADY_ACTIVE` 且 message 带在跑那条的 id |
| 1630 | ⚠️ 闸门诊断查询走 `REQUIRES_NEW` | 冲突后仍能读到「在跑那条」的 id（**不报 25P02**） |
| 1631 | 闸门释放 | 第一条 `CANCELLED` 后，第二条可插 |
| 1632 | 状态条件更新 | `markRunningIfApproved` 对 `PENDING_APPROVAL` 的行 → 0 行（**不是异常**） |
| 1633 | 审批条件更新 | 两人同时批 → 只有一个影响 1 行，另一个 0 行 → 服务层 409 |
| 1634 | step append-only | 仓储**没有** `update` / `delete`（编译期） |
| 1635 | step 顺序 | 同 release 多条 HEALTH_CHECK 按 `id` 升序返回 |
| 1636 | step 的 SKIPPED | `exitCode` / `output` 读回为 `null`（不是 0 / ""） |
| 1637 | 发布列表筛选 | `targetId` / `environmentId` / `status` 三参数组合 |
| 1638 | 发布列表排序 | `created_at DESC` |
| 1639 | jsonb / 数组 | **本模块没有 jsonb 列** —— 断言表结构里不含（防将来悄悄加） |
| 1640 | 回滚关联 | `rollback_of_release_id` 往返；FK 指向存在的发布 |

⚠️ **集成测试的两条环境纪律**（`MEMORY.md` 2.23 / 2.4）：
① 必须带 `-Dnexora.test.datasource=local`；
② `@Transactional` 由 `FlexTransactionManager` 管 —— repository 写入回滚，
但 **jdbc 直插 autocommit 不回滚**（若用 jdbc 夹具，必须显式清理）。

---

## 四、⭐⭐⭐ 编排集成（1701–1760）—— **最重要的一组**

**形状**：真 bean（3 个仓储 + 5 个服务 + `CommandGateFacade` 的真实现）+
**`ServerExecutionFacade` 的测试替身**（可编排：成功 / 非零退出 / 超时 / 服务器不存在 / 大输出 / **阻塞**）。

### 4.1 五段顺序与 fail-fast（1701–1720）

| # | 用例 | 断言 |
|---|---|---|
| 1701 | 全成功 | 五段按序执行；`ServerExecutionFacade` 收到的**命令文本逐字**符合预期（含 `NX_RELEASE_*`）；终态 `SUCCEEDED` |
| 1702 | PRE_CHECK 失败 | 只跑 1 段；`FAILED` + `failedStage=PRE_CHECK`；**后四段零调用**（`verify(never())`） |
| 1703 | BACKUP 失败 | 停在 BACKUP；**DEPLOY 零调用**（没有备份就没有退路） |
| 1704 | DEPLOY 非零退出 | `failedStage=DEPLOY`；有 `rollbackCommand` → 自动回滚 → `ROLLED_BACK` |
| 1705 | DEPLOY 失败且**无** `rollbackCommand` | `FAILED`（不回滚） |
| 1706 | HEALTH_CHECK 连续失败 | 重试到上限；每次一条 step；`failedStage=HEALTH_CHECK` |
| 1707 | HEALTH_CHECK 第 2 次通过 | 前一条 FAILED、后一条 SUCCEEDED；**终态 SUCCEEDED** |
| 1708 | 自动回滚成功 | `ROLLED_BACK`；ROLLBACK step 的 `SUCCEEDED`；`NX_ROLLBACK_TO` = 上一成功版本 |
| 1709 | 自动回滚**失败** | 终态仍是 `FAILED`（⚠️ **不伪装成回滚成功**）；ROLLBACK step `FAILED` |
| 1710 | 无 `preCheckCommand` / `backupCommand` | 对应 step 是 `SKIPPED`（**仍然记一条** —— 否则历史缺段） |

### 4.2 闸门与审批（1721–1735）

| # | 用例 | 断言 |
|---|---|---|
| 1721 | 命令命中危险规则 | 该段 `FAILED`；**审计有 `DEPLOY_STEP_DANGEROUS_COMMAND`**；message 指「改脚本」不含「找管理员」 |
| 1722 | 闸门不可用（M10 缺失） | 段失败（**fail-closed**），不是跳过 |
| 1723 | `PENDING_APPROVAL` 的发布**不能**开始 | `start` → 409 `DEPLOY_RELEASE_STATE_INVALID`；门面**零调用** |
| 1724 | 自批 | 409 `DEPLOY_SELF_APPROVAL`；状态**不变**（仍是 `PENDING_APPROVAL`） |
| 1725 | `PROTECTED` + 缺 `backupCommand` | **发起时** 400 `DEPLOY_BACKUP_REQUIRED`；**不落库**（`verify(never()).insert`） |
| 1726 | 目标停用 | 发起 → 409 `DEPLOY_TARGET_DISABLED` |
| 1727 | 服务器不存在（M10 返回 empty） | 发起时 404 `DEPLOY_SERVER_NOT_FOUND`（**前置**，不是 202 之后才失败） |
| 1728 | 执行前拒绝全部前置 | 一次构造多个问题（停用 + 缺备份 + 服务器不存在），断言**第一个**返回的是哪条（顺序固定） |

### 4.3 ⚠️ 异步与事务（1736–1750）—— **M14 的五条教训逐条落点**

| # | 用例 | 断言 |
|---|---|---|
| 1736 | ⚠️⚠️ **afterCommit 投递** | 连续发起 3 条发布（冷池 + 热池）：**全部**能跑完。⚠️ 判据：若在事务内直接 `execute`，热池的会卡在 `APPROVED`（M14 实测指纹：冷池首个成功、热池后续全卡） |
| 1737 | ⚠️ **执行线程有租户上下文** | 危险命令被拒后，查 `audit_log` 的 `tenant_id` **== 本租户**（不是 0） |
| 1738 | 线程池复用不串租户 | 租户 A 的发布跑完后，租户 B 的发布审计落 B（`finally` 清理生效） |
| 1739 | 启动后行消失 | 不产生僵尸发布（`RUNNING` 卡死）—— 异常逃逸时兜底 `FAILED` |
| 1740 | 取消与执行竞争 | `APPROVED` 时取消成功；`RUNNING` 时取消 → 409 |

### 4.4 输出与截断（1751–1760）

| # | 用例 | 断言 |
|---|---|---|
| 1751 | 大输出 | 超过 `max-output-kb` → `truncated=true`，且截断在 **UTF-8 边界**（不产生半个汉字） |
| 1752 | 输出原样保存 | 换行 / ANSI 转义 / 中文都原样（**不脱敏、不清洗** —— `01` D210） |
| 1753 | 空输出 | `output` 存 `""` 还是 `null`？→ **`""`**（跑了但没输出 ≠ 没跑） |
| 1754 | 每段 step 的耗时 | `finishedAt >= startedAt`；耗时 = 两者差 |

---

## 五、API 集成（1761–1790）

| # | 用例 | 断言 |
|---|---|---|
| 1761 | 未登录 | 401（所有 18 个端点） |
| 1762 | 成员只读 | GET 200 / 所有写 403 |
| 1763 | **20 个错误码逐一触发** | 每个码都能被某个请求打到（⚠️ 与 M14 同款：**一个用例最多一次数据库级失败**） |
| 1764 | 428 清单（9 处） | 缺 `confirmed` → 428（**不是 400** —— 查询型的必须 `required=false`） |
| 1765 | 跨租户 | 一律 404（环境 / 目标 / 发布） |
| 1766 | 状态不能由客户端置位 | 请求里带 `status` 字段被**忽略**（或 400）—— 断言不会因为传 `status: SUCCEEDED` 而改状态 |
| 1767 | 乐观锁 | 过期 `version` 的 PATCH → 409 `DEPLOY_VERSION_CONFLICT`（⚠️ **必须比对**，不能只判非空） |
| 1768 | DELETE 走 query | `?version=&confirmed=` |
| 1769 | 序列化 | 响应里**没有**内部字段（如 `deletedAt`）；`SKIPPED` 段的 `exitCode` 是 `null` 不是 0 |
| 1770 | 回滚端点返回新发布 | 201 + `kind=ROLLBACK` + `rollbackOfReleaseId` |

---

## 六、架构测试（1791–1795）

| # | 规则 |
|---|---|
| 1791 | 领域层不依赖 Spring / 不依赖 `adapter` / `infrastructure` |
| 1792 | 跨模块只走 `com.nexora.server.api` / `com.nexora.notification.api` / `core` |
| 1793 | **不存在 `api` 包**（`01` D213：v1 无消费者）—— 断言包不存在（加时必须有守卫） |
| 1794 | 控制器在 `adapter.input.web`；仓储实现在 `adapter.output.persistence` |
| 1795 | 领域层不 import `com.nexora.cicd.*`（`00` D2：不接线 M14） |

---

## 七、守卫测试（1796–1800）

| # | 守卫 | 断言 |
|---|---|---|
| 1796 | 错误码**恰好 20** | 枚举常量数 |
| 1797 | 配置键**恰好 4** | 常量数 + 前缀 |
| 1798 | 审计动作**恰好 10** | 常量数（`01` D214 —— 实现期从 8 补到 10） |
| 1799 | 通知事件码**恰好 1** | `deployment.release.failed` |
| 1800 | append-only 仓储**无修改路径** | `DeploymentStepRepository` 的方法名集合里不含 `update` / `delete` |

⚠️ **每条守卫都要验证「会红」**（`nexora-module-design` 纪律 4）：临时破坏一次，确认失败，再恢复。

### 7.1 已落地：枚举 / 值对象与库层 `CHECK` 的一致性守卫（21 项）

> `DeploymentEnumConsistencyTest`（`domain/model` 包内）。本模块 **22 条唯一命名 `CHECK`**
> 逐条被引用（`grep` 反向核过）。首跑即绿 —— 守卫类测试的红只能由**变异**证明（见下表 34 条）。

| # | 用例 | 覆盖的库层约束 / 交叉断言 |
|---|---|---|
| 1 | 环境名与目标名共用同一条形状规则 | `ck_deploy_env_name_shape` + `ck_deploy_target_name_shape`（**两张表逐字相同**）+ trim 归一 |
| 2 | 保护级别：环境列与发布快照两处同源 | `ck_deploy_env_protection` + `ck_deploy_release_protection` + 列默认 `'NORMAL'` |
| 3 | 部署目录：绝对路径 / 禁 `..` / 禁换行 / 限长 512 | `ck_deploy_target_path_shape`（**512 接受、513 拒绝**） |
| 4 | 命令上限 4096；必填非空白、可选空则写 `NULL` | `ck_deploy_target_deploy_command` + `ck_deploy_target_optional_commands`（四个命令各一条上限）+ `DeployCommand.HARD_MAX_LENGTH` |
| 5 | 健康检查参数：库层 1–10 / 1–60，领域层还要 ≤300 秒 | `ck_deploy_target_health_params` + 列默认 3 / 5 + **600 组穷举** |
| 6 | 发布状态八态 + 三组判据自洽 | `ck_deploy_release_status` + `isActive`/`isTerminal`/`isExecutionTerminal` 互斥且并集为全体 |
| 7 | 发布类型 | `ck_deploy_release_kind` + `mainStage()` |
| 8 | 版本号正则**逐字同源**（探针等价） | `ck_deploy_release_version_label` + `VersionLabel.SHAPE` |
| 9 | 制品引用：可空 / 非空白 / ≤512 / 无 ASCII 空白 | `ck_deploy_release_artifact_ref` + 全角空格方向 |
| 10 | 回滚形状双向 | `ck_deploy_release_rollback_shape`（两个方向各一条 400） |
| 11 | 审批形状三分支，`CANCELLED` 刻意不约束 | `ck_deploy_release_approval_shape`（放行组合数 1/1/**4**） |
| 12 | 拒绝理由双向 | `ck_deploy_release_reject_shape` + `varchar(200)` 上限 |
| 13 | 开始时间双向 | `ck_deploy_release_start_shape` |
| 14 | 结束时间双向 | `ck_deploy_release_finish_shape` |
| 15 | 失败阶段：`IS NOT NULL` 不能省 | `ck_deploy_release_failed_stage`（**NULL 三值逻辑**）+ 阶段集合同源 |
| 16 | 八态状态机产出的每一行都被五条形状约束放行 | 五个状态 × 五条约束的交叉矩阵 |
| 17 | 步骤阶段 / 状态 | `ck_deploy_step_stage` + `ck_deploy_step_status` |
| 18 | 跳过形状双向 | `ck_deploy_step_skip_shape`（含 `truncated = FALSE`） |
| 19 | 步骤时间单调 | `ck_deploy_step_time`（相等合法） |
| 20 | 并发闸门谓词 == `isActive()` | `uk_deployment_release_active` |
| 21 | 结构：跨模块软引用 / 环境不可删 / 目标软删释放名字 / append-only / 无占位符 | `server_id` 无外键；`uk_deploy_env_name` 无谓词；`uk_deploy_target_name` 带 `WHERE deleted_at IS NULL`；`deployment_step` 无 `deleted_at` / `version` |

#### ⚠️ 三条「必须按这个姿势测」的判据

1. **`ck_deploy_release_failed_stage` 的 `failed_stage IS NOT NULL` 是必测项。**
   `CHECK` 只在表达式为 `FALSE` 时判违反；`failed_stage` 为 `NULL` 时 `failed_stage IN (...)` 求值是
   `NULL`，`NULL OR false` 还是 `NULL` ⇒ **整条约束通过**。删掉这一句，「FAILED 但没写失败阶段」
   就能落库，界面渲染成「失败了，但不知道在哪一步」。用例 15 直接断言这一句存在。
2. **`ck_deploy_release_approval_shape` 的 `CANCELLED` 分支一个列都不能约束。**
   取消可能来自 `PENDING_APPROVAL`（没批过）也可能来自 `APPROVED`（NORMAL 免审批后取消）。
   写成「必须为空」会误拒 NORMAL 环境的取消。用例 11 断言这一支的子句是**空集对空集**，
   并把两个来源的 `CANCELLED` 行都送进放行检查。
3. **`uk_deployment_release_active` 的谓词必须 == `isActive()`。**
   宽了 ⇒ 合法发布被误拒（409）；窄了 ⇒ 两条发布同时跑在同一台机器上。

#### ⚠️ 解析器必须剥注释 —— 否则「注释里的同一段文字」会满足断言

`ck_deploy_release_failed_stage` 上方的注释里就写着「`failed_stage IS NOT NULL` 这一句不能省」，
而注释正好夹在 `finish_shape` 与 `failed_stage` 两个 `CONSTRAINT` 之间。按「截到下一个
`CONSTRAINT`」取块时，`finish_shape` 的块会把这段注释吞进来 ⇒ 解析出
「PENDING_APPROVAL 必填 failed_stage」这种不存在的规则，**5 条用例同时假红**。

修法：`read()` 里先剥掉所有 `--` 行注释。**剥注释是通用纪律**——它同时堵住另一类假绿：
「断言某段文字存在」被注释里的同段文字满足。

#### 两处「库层单侧」，如实登记（不编假守卫）

| 位置 | 现状 | 方向 |
|---|---|---|
| `markFailed(null)` / `markRolledBack(null)` | 领域层不校验阶段非空，库层会拒 | **不可达**：`DeployExecutionService` 三个调用点都保证非 `null`（看门狗还显式兜 `PRE_CHECK`）；库层是兜底 |
| `requested_by` / `approved_by` | 两侧都不校验非空白，库层只有 `IS NOT NULL` | 无可比对象，不编假守卫 |

#### 变异表（**34 次 34 红**，首轮即全红）

| # | 变异 | 结果 |
|---|---|---|
| 1–4 | 名称形状：去掉 `btrim = name` / 去掉控制字符（环境、目标各一次） | 各 1 红 |
| 5–7 | 部署目录：允许相对路径 / 允许 `..` / 限长 512→256 | 各 1 红 |
| 8–9 | 命令上限：部署命令 4096→2048 / 健康检查命令 4096→8192 | 各 1 红 |
| 10–11 | 健康检查：重试上界 10→12 / 间隔上界 60→120 | 各 1 红 |
| 12–14 | 发布状态少 `CANCELLED` / 类型多 `PROMOTE` / 快照级别少 `PROTECTED` | 各 1 红 |
| 15–16 | 版本号 `{1,64}`→`{1,65}` / 制品引用 `\s`→`\n` | 各 1 红 |
| 17–20 | 回滚 / 审批 / 拒绝理由 / 开始时间：双向改单向 | 1 / **2** / 1 / 1 红 |
| 21 | 结束时间反向（非终态也要求 `finished_at`） | **6 红** |
| 22 | 失败阶段删掉 `IS NOT NULL`（三值逻辑事故复现） | 1 红 |
| 23–26 | 步骤：阶段少 `ROLLBACK` / 状态多 `RUNNING` / 跳过不再要求「无输出」/ `>=`→`>` | 各 1 红 |
| 27–28 | 并发闸门多放 `SUCCEEDED` / `isActive()` 加上 `SUCCEEDED` | 1 / **2** 红 |
| 29–34 | 领域层：`VersionLabel` 64→65 / `TargetLimits` 300→900 / 跳过校验放过截断位 / `ArtifactRef` 只拦半角空格 / 路径 512→256 / 命令 4096→2048 | 各 1–2 红 |

迁移文件的 27 次变异全部**字节级还原**，`git diff --stat -- src/main` 为空。

#### 本轮踩到的三个坑

1. **`stage IN (...)` 会命中 `failed_stage IN (...)`** —— 变异脚本的目标串第一次命中 2 次。
   词边界不够，要带上缩进（`        stage IN`）才能唯一化。
2. **枚举 `parseOrNull` 大小写敏感**：探针写成 `" running "`（小写）会抛 400 ——
   那不是实现错，是探针错。**枚举名永远大写**。
3. **循环变量不是 effectively final**：600 组穷举里 `() -> 目标(retries, interval)` 编译失败，
   必须在循环体内复制到 `final int`。

---

## 八、前端（vitest + 真浏览器）

| 项 | 内容 |
|---|---|
| `module.test.ts` | 三处与后端一致 + navItems **恰好 3 项** + label 不重名 |
| `routes.test.tsx` | 4 页可解析 / 每条带 `RequirePermission` / **每个 navItem 指向真实路由** |
| `lib/deploy-display.test.ts` | 八态中文穷举 / 五段中文 / 活跃与终态判定 / 时长与相对时间（注入 `now`） |
| `guard/error-message-parity.test.ts` | 加 `DEPLOY_` 前缀 + `DeploymentErrorCode.java` + 20 条差异登记 |
| `lib/deploy-error-messages.test.ts` | `describeServerNameDegradation` 四态（命中用 hint / hint 为 null 的兜底句 / 不认识的 impact → null / 缺省输入 → null）+ `describeDeployError` 映射、回落、兜底 |
| `api.test.ts` | **双向**：`targets()` 能读到 `degradations`（唯一带降级的读端点）；其余 6 个读端点必须保持裸数据（顺手统一成 `getEnvelope` 会让调用方读到 `undefined`） |
| `pages/TargetsPage.test.tsx` | 页面级跨层：信封带 `DEPLOY_SERVER_NAME_UNAVAILABLE` → 提示条出现且列表行还在；无降级 → 不提示；别的 impact → 不提示；列表从 `data` 解包（3 行） |

> **⚠️ 为什么 `api.test.ts` 不能省**：`TargetsPage.test.tsx` mock 的是 `useTargets` 这个 **hook**，
> `api.ts` 根本不参与。实测：把 `deploymentApi.targets` 从 `getEnvelope` 退回 `api.get`，
> 页面那 4 条用例**全部仍然通过**（退回后信封解包的类型断裂由 `tsc` 兜住，不是测试兜住）。
> 「哪个端点带降级」只能在契约层单独钉。

**e2e（真浏览器）的断言面**：
1. 侧栏 3 项位置正确（150 → **160** → 170）；
2. 4 页渲染、零 4xx/5xx；
3. **审批按钮在自己发起的发布上「禁用 + 说明」**（不是不渲染）；
4. 把环境从 `PROTECTED` 改成 `NORMAL` 时，确认文案含「**将关闭审批**」；
5. 发起 → `PENDING_APPROVAL` → 另一账号审批 → `APPROVED` → 开始 → 阶段时间线出现。

---

## 九、⚠️ 本模块**不做** / **未覆盖**的测试（如实登记）

| # | 项 | 为什么 | 影响 |
|---|---|---|---|
| 1 | **真机 SSH 成功路径** | 需要一台可达的目标机 + 凭据；本机 `bigdata-major` 有 sshd（22→host 2222）但**凭据处置要先与用户确认** | ⚠️ **「部署真的能改动目标机」这件事，在拿到真机前<u>从未被证明</u>** —— 编排测试用的是替身（它证明「命令组装对、顺序对、失败处理对」，不证明「SSH 真能跑」） |
| 2 | Rolling / 蓝绿 / 金丝雀 | v1 不做（`00` §1.2） | 无 |
| 3 | 多机批量发布 | v1 不做 | 无 |
| 4 | 平台管理部署凭据 | v1 不做（`00` §1.7） | 无 |
| 5 | 部署输出脱敏 | 平台不承诺（`01` D210） | 残余风险已在 UI 写明 |
| 6 | 审批多级 / 会签 | v1 一级 | 无 |

⚠️ **第 1 条是唯一「核心能力未证明」的项** —— 它必须在 M15 交付报告里**逐字写明**，
不能因为「编排测试 60 例全绿」就说「部署功能已验证」。

---

## 十、⚠️ 已知的坑（逐条，供实现时对照）

1. ⚠️⚠️ **CHECK 只对 FALSE 失败，对 NULL 放行**（**本模块 `03` 预实测抓到**）：
   `col IN (...)` 在 `col IS NULL` 时求值为 **NULL**，`NULL OR false` = NULL → **约束通过**。
   → 凡「可空列」参与 `IN` / `BETWEEN` / 比较，**必须显式写 `IS NOT NULL`**。
   ⚠️ 反向用例（「该拒的拒了吗」）才能发现它 —— 正向用例永远发现不了。
2. ⚠️⚠️ **异步任务不能抢在事务提交前投递**（M14 实测）：`@Transactional` 里
   `executor.execute` → 工作线程的条件更新撞「未提交的行不可见」→ 0 行 → 静默退出 →
   **发布永远停在 APPROVED**。修法 `afterCommit`。判据：**冷池首个成功、热池后续全卡**。
3. ⚠️ **执行线程没有租户上下文**（M14 实测）→ 审计落到租户 0。投递时绑定 + `finally` 清理。
4. ⚠️ **撞唯一索引后的诊断查询要 `REQUIRES_NEW`**（M14 实测）：否则 `25P02`，409 变 500。
5. ⚠️ **逐条提交的循环方法不加 `@Transactional`**（M14）：一条被拒会传染后续。
6. ⚠️ **乐观锁必须比对版本**（M14 实测）：只判「非空」= 锁形同虚设。
7. ⚠️ **查询型 `confirmed` 必须 `required = false`**（M14 实测）：否则缺参被参数绑定拦成 400（契约要 428）。
8. ⚠️ **一个用例最多一次「数据库级失败」且收尾**（M14）：唯一冲突会中止事务。
9. ⚠️ **状态机「自转换」最易漏**：`approve` 两次、`cancel` 两次 —— 构造两条分支都匹配的输入，
   断言只有一条生效。「曾离开过某状态」不能只看当前状态（`MEMORY.md` 5.10）。
10. ⚠️ **`SKIPPED` 段的 `exitCode` 必须是 `null`**（不是 0）：库层已拦，但**服务层也要给对**
    （否则「跳过」与「成功退出 0」在界面上无法区分）。
11. ⚠️ **D9.5：跑消费方测试前先 install 本模块**（Maven 4 项目级仓；
    后端在跑时会**静默**拷贝失败 → 测到旧 jar）。
12. ⚠️ **heredoc 会把 `\n` 写成 `//n`**：改文件一律用编辑器工具（已两次）。
13. ⚠️ **`TaskStop` 只杀 shell 不杀 java**：收尾时 `jps` 查残留（否则锁 fat jar）。
14. ⚠️ **前端：审批按钮是「禁用 + 说明」不是「不渲染」**（`01` D215）——
    不渲染会让人以为没有审批功能。

---

## 十一、执行顺序（照 M14 的节奏）

```text
① 单元（值对象 + 状态机 + ReleasePlan）           ← 最快拿到反馈
② 持久化集成（含并发闸门 REQUIRES_NEW）
③ 编排集成（门面替身；⭐ 最重要，会抓真缺陷）
④ API 集成（20 错误码 + 9 处 428 + 状态不可置位）
⑤ 架构 / 守卫（每条验证「会红」）
⑥ 前端（骨架 → 4 页 → 门禁四道）
⑦ e2e（真浏览器；真机 SSH 待用户确认凭据）
```

⚠️ **顺序不能倒**：③ 会改 ② 的仓储接口（例如发现需要 `markRunningIfApproved`），
④ 会改 ③ 的错误码；先写 API 集成会反复重写。
