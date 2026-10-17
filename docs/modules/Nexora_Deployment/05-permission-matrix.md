# Nexora_Deployment（M15）　05　权限矩阵

> 承接 `00` D10 / D6、`01` D206 / D214、`04` 的 18 个端点。
> 权威来源：`IamPermissionCatalog`（实测读出，2026-10-17）与 §64 的审批链。

---

## 一、权限点清单（**5 个**，其中 4 个高危）

| # | 权限点 | 说明 | 高危 | 端点 |
|---|---|---|---|---|
| 1 | **`deployment:view`** | 看环境 / 目标 / 发布 / **部署历史（含命令原文与输出）** / 限额 | 否 | 1 / 4 / 6 / 9 / 11 / 12 / 18 |
| 2 | **`deployment:config:manage`** | 环境与目标的增改删（⚠️ 改环境 = 改**审批策略**；改目标 = 改**跑什么命令**） | ⚠️ **是** | 2 / 3 / 5 / 7 / 8 |
| 3 | **`deployment:release:create`** | 发起发布（含回滚类发布） | ⚠️ **是** | 10 / 17 |
| 4 | **`deployment:release:approve`** | 审批 / 拒绝（`PROTECTED` 环境必需） | ⚠️ **是** | 13 / 14 |
| 5 | **`deployment:release:operate`** | 开始执行 / 取消 | ⚠️ **是** | 15 / 16 |

### 1.1 ⚠️ 为什么是 5 个（`00` D10 的 4 点扩为 5 —— 逐条论证）

**① `config:manage` 必须与 `release:create` 分开**（两种不同的权力）：

| | `config:manage` | `release:create` |
|---|---|---|
| 改的是 | **未来所有发布**会执行什么 | **这一次**执行什么 |
| 生效时间 | 下次发布起 | 立刻 |
| 典型角色 | 平台 / SRE（定标准） | 应用负责人（发自己的版本） |

⚠️ 合成一个点 = 「能发版的人就能改部署脚本」——那等于**没有审批**：
他可以先把 `deployCommand` 改成任意命令，再发一次（`PROTECTED` 的审批人看到的是
「一次正常的发布」）。

**② `release:approve` 必须独立**（§64 的四眼）：
审批人**不能是**发起人（D206）。若 `approve` 与 `create` 是同一个点，
任何能发版的人都能自批 —— 四眼在权限层面就失效了（只剩一条 409 兜底）。

**③ `release:operate`（开始执行）必须与 `create` 分开**：
「发起」写一条记录；「开始」**真的改目标机**。与 M14 的
`ci:pipeline:manage` / `ci:run:trigger` 同一判据。
⚠️ 特别是 `PROTECTED` 环境：审批通过后，**执行可以由第三人**（值班 SRE）按下 ——
「谁批的」与「谁按的」分开，审计才读得懂。

### 1.2 ⚠️ `deployment:config:manage` 为什么是本模块**最重的配置权限**

它同时握着两个旋钮：

| 旋钮 | 后果 |
|---|---|
| `target.deployCommand` / `backupCommand` / `rollbackCommand` | ⚠️ **在目标机上执行任意命令**（比 M14 的 pipeline 更直接：没有 YAML 解析、没有 step 拆分，就是一段 shell） |
| `environment.protectionLevel` | ⚠️ **把 `PROTECTED` 改回 `NORMAL` = 关掉审批** |

⚠️ 第二个旋钮尤其危险：它**不产生任何发布记录**，却让之后的每一次发布都不再需要第二个人。
→ 所以它**必须**有审计（`DEPLOY_ENVIRONMENT_SAVE`）且**必须**在界面上可见
（`07` §四：保护级别是环境页的**首列**，不是藏在编辑框里）。

### 1.3 ⚠️ 为什么不给 `deployment:step:view` 之类的细粒度读点

部署历史里有**命令原文与输出** —— 看起来该单独控。但：
1. 能看到「这次发布做了什么」是 `view` 的**必要组成**（否则 `view` 只能看状态，无法解释失败）；
2. 加一个 `step:view` 会让「有 view 但没 step:view」的人看到一个**残缺**的详情页
   （有状态、没有原因）—— 那比不给更糟；
3. 真正需要收窄的是**写**（`config:manage`），读的边界已经由租户隔离保证。

⚠️ 如实登记：**部署输出可能包含敏感信息**（`01` D210：平台不脱敏）——
租户若要收窄，只能不给 `deployment:view`。这是能力缺口，不是「已覆盖」。

---

## 二、内置角色 × 权限点矩阵

| 角色 | `view` | `config:manage` | `release:create` | `release:approve` | `release:operate` |
|---|:--:|:--:|:--:|:--:|:--:|
| **`PLATFORM_ADMIN`** | ✅ | ✅ | ✅ | ✅ | ✅ |
| **`TENANT_OWNER`** | ✅ | ✅ | ✅ | ✅ | ✅ |
| **`TENANT_ADMIN`** | ✅ | ✅ | ✅ | ✅ | ✅ |
| **`TENANT_MEMBER`** | ✅ | ❌ | ❌ | ❌ | ❌ |
| **`ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER`** | ❌ | ❌ | ❌ | ❌ | ❌ |

### 2.1 ⚠️ `TENANT_MEMBER` 给 `view` 的论证（与 M13/M14 同款判据）

- 部署状态是**团队共享的事实**（「现在生产上是什么版本」），不是管理者的私产；
- 收紧的代价：普通成员看不到「我的版本发出去了没有」，只能去问；
- **放宽是租户可以自己做的**（自定义角色），收紧会让已用起来的租户突然失去能力
  （`IamPermissionCatalog` 里 TENANT_MEMBER 那段注释的既有判据）；
- ⚠️ **只给 `deployment:view` 这一个完整编码**，**绝不给 `deployment:` 前缀** ——
  给前缀 = 普通成员默认能「改部署脚本 + 发起 + 审批 + 执行」= 权限放大的重灾。

### 2.2 企业级角色（`ORG_*`）**一条都不给**

- `ORG_*` 的作用域是**企业（组织）**，不是租户；`UserRole.effectiveIn(tenantId, 0)`
  对 ORGANIZATION 作用域恒 `false` —— 补进去是**无效授予**；
- 与 project/requirement/task/testcase/server/resource/storage/notification/monitor/log/database/ci
  **同一判据**（`IamPermissionCatalogTest.企业级角色不持有系统权限` 的排除清单）。

---

## 三、⚠️ M03 第 7 次四处注册清单（开工前置 —— 逐条）

> 前置：`IamPermissionCatalog.java` 的四处 + 守卫测试一处。**四处漏任何一处都不报错**
> （漏①高危不弹二次确认；漏②管理员全 403 静默；漏③普通成员获高危能力；漏④企业级角色默认拿到）。

| # | 位置 | 加什么 | 漏了的后果 |
|---|---|---|---|
| 1 | `PERMISSION_POINTS` | **5 个** `PermissionPoint`（见 §一；4 个 `highRisk=true`） | 高危操作不弹二次确认；权限点不存在 → 无法授权 |
| 2 | `TENANT_COMMON_CROSS` | **`"deployment:"`** 前缀 | `TENANT_OWNER` / `TENANT_ADMIN` **全 403 静默**（第 **7** 次踩坑位） |
| 3 | `TENANT_MEMBER` 的**精确编码**清单 | **`"deployment:view"`**（只这一个，**绝不给前缀**） | 给前缀 = 成员默认获得「改脚本 + 发布 + 审批 + 执行」 |
| 4 | `IamPermissionCatalogTest.企业级角色不持有系统权限` 的排除清单 | **`code.startsWith("deployment:")`** | 没列**不报错** —— 企业级角色会默认拿到（已 **6** 次） |
| 5 | 守卫测试（`IamPermissionCatalogTest`） | ① 成员**恰好那 N 个**的全集守卫更新（M14 后是 12 个 → **13 个**）；② 成员对这 5 个点的**逐点断言**（view ✅ / 其余 ❌ —— **单向**，不写「空集」）；③ 不存在四段的 `deployment:*` | 清单漂移无感 |

⚠️ **`deployment:` 的编码最多三段**（`deployment:release:create` 就是 3 段）——
平台限制最多三段（`PermissionCode` 正则 + `ck_iam_permission_code_format`），
所以**不能**出现四段的编码（加第四段会注册失败）。

⚠️ **红验证（照 M13/M14 纪律）**：临时把 `deployment:release:approve` 塞进成员清单
→ 守卫必须变红 → 复原。

---

## 四、端点 ↔ 权限点逐条映射（**18 条全覆盖** —— 「每个端点必有权限点」）

| # | 端点 | 权限点 | 确认 |
|---|---|---|---|
| 1 | `GET /deployment/environments` | `deployment:view` | |
| 2 | `POST /deployment/environments` | `deployment:config:manage` | **428** |
| 3 | `PATCH /deployment/environments/{id}` | `deployment:config:manage` | **428** |
| 4 | `GET /deployment/targets` | `deployment:view` | |
| 5 | `POST /deployment/targets` | `deployment:config:manage` | **428** |
| 6 | `GET /deployment/targets/{id}` | `deployment:view` | |
| 7 | `PATCH /deployment/targets/{id}` | `deployment:config:manage` | **428** |
| 8 | `DELETE /deployment/targets/{id}` | `deployment:config:manage` | **428** |
| 9 | `GET /deployment/releases` | `deployment:view` | |
| 10 | `POST /deployment/releases` | `deployment:release:create` | **428** |
| 11 | `GET /deployment/releases/{id}` | `deployment:view` | |
| 12 | `GET /deployment/releases/{id}/steps` | `deployment:view` | |
| 13 | `POST /deployment/releases/{id}/approve` | `deployment:release:approve` | **428** |
| 14 | `POST /deployment/releases/{id}/reject` | `deployment:release:approve` | |
| 15 | `POST /deployment/releases/{id}/cancel` | `deployment:release:operate` | |
| 16 | `POST /deployment/releases/{id}/start` | `deployment:release:operate` | **428** |
| 17 | `POST /deployment/releases/{id}/rollback` | `deployment:release:create` | **428** |
| 18 | `GET /deployment/limits` | `deployment:view` | |

⚠️ **#17 用 `create` 而不是 `operate`**：回滚是**发起一次新发布**（`kind=ROLLBACK`）——
它产生一条新的发布记录，与 #10 同性质。⚠️ 但它**同时**改变目标机，所以它
**必须**过审批（`PROTECTED` 环境的回滚同样是 `PENDING_APPROVAL`）。
→ 「谁能发起」= `create`；「谁来批」= `approve`；「谁按开始」= `operate`。三段分离。

⚠️ **#14（拒绝）不要 428**：拒绝是「不做」，是安全方向；
要求确认只会让审批人懒得拒绝（转而什么都不做，发布就一直挂着）。

---

## 五、下一步

`06-event-contract.md`：候选事件逐个核对（预计 **0 个**）+ 通知走 `sendByEvent`
（`deployment.release.failed` / `deployment.release.rolled_back`）。
