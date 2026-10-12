# Nexora_Notification　M20　权限矩阵

> 承接 `00-scope.md` §六、`04-api-contract.md` §二。
> ⚠️ 权威来源是 **`IamPermissionCatalog` 的<u>实测</u>内容**（角色与前缀），不是记忆。

---

## 一、⚠️ 先调和一处**文档矛盾**（`00-scope` §六 ↔ `04` §1.1）

| 文档 | 说法 |
|---|---|
| `00-scope` §六 | `notification:view` —— 对应「列表 / 详情（**自己的**收件箱）」 |
| `04` §1.1 | 收件箱的 5 个端点**不设权限点**（它是登录用户的固有能力） |

⚠️ **两者不可能同时成立**。**裁决：以 `04` 为准**，并把 `00-scope` §六 回写。

**理由**：若收件箱要 `notification:view`，那么**每一个新用户**都必须被授予它，
否则连自己的通知都看不到 —— 而「每个登录用户都有」的权限**不是权限，是固有能力**。
⚠️ 这与 M11 的 `resource:view` 那类**不同**：后者是「能不能看**别人的**资源」。

**回写后的 `notification:view` 只覆盖<u>管理侧</u>的读**（模板 / 工作流 / Provider 列表）。

---

## 二、权限点清单（**5 个**）

| # | 权限点 | 高危 | 对应端点（`04` §二） |
|---|---|---|---|
| 1 | `notification:view` | 否 | 7 / 10 / 12（模板 / 工作流 / Provider **列表**） |
| 2 | `notification:send` | 否 | 6（手动发一条） |
| 3 | `notification:template:manage` | 否 | 8 / 9 / 11（模板增改 + 工作流 upsert） |
| 4 | `notification:provider:manage` | **是** | 13 / 14（Provider 新建 / 更新，⚠️ 含**投递目标**） |
| 5 | `notification:preference` | 否 | 15 / 16（**自己的**偏好） |

⚠️ **收件箱的 5 个端点（1–5）<u>不在表内</u>** —— 见 §一。

### 2.1 ⚠️ 编码的硬约束：**最多三段**

`PermissionCode` 的正则与 `core.iam_permission` 的
`ck_iam_permission_code_format` 一致，**最多三段**。

- ✅ `notification:view`（2 段）
- ✅ `notification:provider:manage`（3 段）
- ❌ `notification:provider:credential:manage`（4 段）—— **注册不了**

⚠️ 因此「Provider 的凭据管理」**不单独设权限点** ——
它被 `notification:provider:manage` 覆盖。**这不是偷懒，是编码空间的硬约束。**

### 2.2 ⚠️ 为什么不给「读一条通知的投递详情」设权限点

`04` §六 第 6 条已说明：**投递日志没有端点**（它是运维视图）。
⚠️ **没有端点的权限点是死配置**（`MEMORY.md` 2.16）——
因此**现在不造**，等 M12 接入、真加了端点时再补。

---

## 三、内置角色 × 权限点矩阵

| 角色 | `notification:view` | `notification:send` | `…:template:manage` | `…:provider:manage` | `…:preference` | 怎么给的 |
|---|---|---|---|---|---|---|
| `PLATFORM_ADMIN` | ✅ | ✅ | ✅ | ✅ | ✅ | **前缀 `"notification:"`** |
| `TENANT_OWNER` | ✅ | ✅ | ✅ | ✅ | ✅ | **前缀 `"notification:"`**（经 `TENANT_COMMON_CROSS`） |
| `TENANT_ADMIN` | ✅ | ✅ | ✅ | ✅ | ✅ | 同上（**共用同一清单**） |
| `TENANT_MEMBER` | ❌ | ❌ | ❌ | ❌ | ✅ | **只给 `"notification:preference"` 这一个** |
| `ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER` | ❌ | ❌ | ❌ | ❌ | ❌ | 企业级角色**不碰通知** |

### 3.1 ⚠️⚠️ `TENANT_MEMBER` **绝不能给 `"notification:"` 前缀**

给前缀 = 普通成员默认获得 **`notification:send`（手动发）** 与
**`notification:provider:manage`（改投递目标）**。

⚠️ **后者是本模块最重的一处权限放大**：把 SMTP 指向攻击者的服务器，
就能**收到本平台发出的所有邮件**。它比 M10 的「对生产机执行任意命令」更隐蔽 ——
**它不报错，只是所有通知都抄送了一份给攻击者**。

**因此写 `"notification:preference"`（全等），不是 `"notification:"`（前缀）** ——
与 M08/M09/M10/M11/M19 的同一处写法一致。

### 3.2 ⚠️ 为什么 `TENANT_MEMBER` **<u>不</u>给 `notification:view`**

⚠️ 这与 M06–M19 的惯例**不同**（那几处都给 `xxx:view`）。理由：

1. 普通成员的**收件箱不需要它**（§一：收件箱无权限点）；
2. `notification:view` 在本模块**只覆盖管理侧的列表**（模板 / 工作流 / Provider）——
   普通成员**不需要看模板与投递目标配置**；
3. ⚠️ 而 Provider 列表即使不含凭据，也**暴露了投递拓扑**（有哪些渠道、指向哪个主机）。

> ⚠️ **判据：`xxx:view` 要不要给普通成员，取决于「它覆盖的是什么」** ——
> 覆盖「自己的数据」时应当无权限点；覆盖「租户的管理配置」时**不该给普通成员**。

### 3.3 ⚠️ 为什么 `TENANT_MEMBER` 给 `notification:preference`

它是**唯一**一个普通成员该有的点 —— 「要不要给我发邮件」是**个人的事**
（`00-scope` D5），而租户**可能因合规要求收紧它**（例如「审计通知不可关」），
所以它**保留为权限点**而不是做成固有能力。

⚠️ **这正是它与收件箱的区别**：收件箱**没有可收紧的余地**（谁都必须能看自己的通知），
偏好**有**（合规场景）。

### 3.4 ⚠️ 企业级角色为什么不给

`ORG_*` 的跨模块前缀只有 `"organization:"`（实测 `ORG_LEVEL_CROSS`）。
通知是**租户级**能力，与「企业」无关 —— 与 M10/M11/M19 同一取舍。

---

## 四、⚠️ 需在 M03 注册的**三处**（`MEMORY.md` 4.11）

| # | 位置 | 加什么 | 漏掉的后果 |
|---|---|---|---|
| 1 | `PERMISSION_POINTS` | 5 个 `PermissionPoint`（**只有 `notification:provider:manage` 是 `highRisk`**） | 库里的 `high_risk` 恒为 `false`（自动扫描只给占位值） |
| 2 | `TENANT_COMMON_CROSS` **与** `PLATFORM_ADMIN` 的前缀清单 | `"notification:"` | 租户所有者/管理员/平台管理员进不去通知管理页、所有管理接口 **403 且不报错** |
| 3 | `TENANT_MEMBER` 的清单 | **只加全等 `"notification:preference"`** | ⚠️ 若写成前缀 → 普通成员默认能**改投递目标**（见 §3.1） |

⚠️ **第 2 处的「与」不是笔误**：`TENANT_COMMON_CROSS`（OWNER/ADMIN 共用）与
`PLATFORM_ADMIN` 的清单是**两个独立的列表**，**都要加**。
M19 交付时实测确认过：`PLATFORM_ADMIN` 那一处漏掉**会主动报错**
（`IamPermissionCatalogTest` 的「平台管理员持有全部已注册权限点」直接红），
而 `TENANT_COMMON_CROSS` 那一处漏掉**不报错**。

---

## 五、守卫测试（**逐条列出**，`09-test-plan` 的落点）

| # | 断言 | 落点 |
|---|---|---|
| 1 | `TENANT_MEMBER` 对 `notification` **恰好**只有 `notification:preference` | 断言**集合相等**而不是 `contains`（后者放得过「多了一个不该有的」） |
| 2 | 不存在**四段**的 `notification:*` | 扫已注册权限点（§2.1 的硬约束） |
| 3 | `ORG_*` **一条** `notification:*` 都没有 | 企业级角色的排除清单**要加 `notification:`** |
| 4 | `PLATFORM_ADMIN` 持有全部已注册的 `notification:*` | 已有通用守卫（漏了会主动报错） |
| 5 | 权限点描述**不含 markdown 标记** | 已有通用守卫 |

⚠️ **第 3 条的清单要记得加** —— M11 与 M19 各漏过一次同类清单
（`MEMORY.md`：**漏列一个与通过看起来一样**）。

---

## 六、下一步

## ⭐ 2026-10-12 追加：工作流「收件人」的权限（**没有新增权限点**）

> **依据**：M12 的 `00-scope` §9.4（**用户拍板**「让 M20 的工作流支持收件人」）。
> ⚠️ 本节回答一个**必须显式回答**的问题：**「配收件人」要不要一个新的权限点？**

### A. ✅ 结论：**不新增** —— 它归 `notification:template:manage`

| 动作 | 权限点 | 理由 |
|---|---|---|
| 改工作流的模板 / 渠道 | `notification:template:manage` | 既有 |
| ⭐ **改工作流的收件人** | **同上**（`notification:template:manage`） | 见下 |

**判据（`MEMORY.md` 4.11 的同族）**：**问「租户有没有理由<u>收紧</u>它」** ——
- **有** → 权限点；
- **没有** → **固有能力**。

⚠️ 「改收件人」与「改模板/渠道」是**同一件事的三个侧面**：
它们都改变「这个事件的通知**送到哪里**」。
⚠️ **拆成两个权限点会制造一个假的组合**：「能改模板但不能改收件人」这种角色
在业务上**没有意义** —— 而它会**增加判断分歧**（每个新用户都要被多授予一个点）。

### B. ⚠️⚠️ 但它**确实是高危的** —— 而 `highRisk` 的落点在**审计**，不在权限点

改收件人 = **改通知的去向**（把告警送到一个没人看的邮箱）。
⚠️ 它与 `notification:provider:manage`（改投递目标）**同级**。

**处置**：`NotificationWorkflow` 的增改**已经**走
`CommandSupport.requireConfirmed`（二次确认）+ `highRisk = true` 的审计 ——
**收件人字段的增改复用它，不新开一条路径**。
⚠️ **判据：权限点的数量由「角色能否被区分」决定，不由「操作有多危险」决定** ——
危险由**二次确认 + 审计**兜。

### C. ⚠️ 谁该被配成收件人（**运维约定，不是权限点**）

⚠️ 本模块**不校验**收件人是否属于该租户 ——
`sendByEvent` 会把 `recipientUserId` 交给 IAM 解析地址，
**跨租户的 id 会在那一刻失败**（而那是**投递失败**，不是越权：它发不出去）。

⚠️ 但**这不等于不用管**：配一个**别的租户**的 id 会让投递**永远失败**，
而失败原因只出现在投递日志里。→ **登记为观察项**，将来可加「收件人必须属于本租户」的校验
（那需要 M12/M20 都能调 IAM 的「用户在不在这个租户里」—— 目前 `IamQueryFacade` 没有这个方法）。

---

## 七、下一步

