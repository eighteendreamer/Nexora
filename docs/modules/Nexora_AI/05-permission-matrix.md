# Nexora_AI（M22）　05　权限矩阵

> 权威来源：`01` D2201–D2214 + `IamPermissionCatalog` 的**实测内容**。
> ⚠️ 本模块是 M03 的**第 11 次**注册。

---

## 一、4 个权限点（`ai:` 前缀）

| 点 | 高危 | 危险面 | 为什么这个粒度 |
|---|---|---|---|
| `ai:view` | 否 | 看 provider 列表 / 分析历史 / 提案 / 调用记录 | 只读，不含「花钱」与「发数据」 |
| `ai:platform:manage` | ✅ | **建改 provider（含密钥）** | ⚠️ 换 `base_url` = 把**所有租户的数据**导到另一个地址 |
| `ai:invoke` | ✅ | 分析 / 生成 SQL / 生成报表草稿 | ⚠️ **数据外发 + 按次花钱**（一次调用可能把一段日志发给第三方） |
| `ai:sql:execute` | ✅ | **执行 AI 生成的 SQL** | ⚠️ 真的读库（`SELECT *` 能把 PII 拉出来） |

### 1.1 ⚠️⚠️ 为什么 `invoke` 与 `sql:execute` 必须分开

| 角色 | invoke | sql:execute | 现实对应 |
|---|---|---|---|
| 研发 / 运维 | ✅ | ❌ | 可以让 AI 起草 SQL，但**不能自己按执行**（贴给 DBA 审） |
| DBA / 数据负责人 | ❌ | ✅ | 只看「这条 SQL 能不能跑」，不必自己会写 prompt |

合并成一个点 = **「让 AI 生成一条 `select * from 员工` 然后自己点执行」** ——
`00` §3.3 说的那个洞（只读白名单挡不住 PII）就靠**这一步分离**来兜。

⚠️ 与 M15 的「发起 / 审批 / 执行」三点分开同一思路（`MEMORY.md` 4.9）。

### 1.2 ⚠️ `manage` 为什么也是高危，以及为什么它**只给平台**

`base_url` 决定**数据发给谁**。一个被改成 `https://evil.example.com` 的 provider
等于把全部租户的上下文持续外发 —— 而**调用记录里看不出来**（记录只存 provider_code）。
→ 高危 + 审计（`06` §三）。

⚠️ **2026-10-31（O-58）**：它同时是**平台级**动作 —— 改一次影响**全部租户**，
所以编码改为 `ai:platform:manage`，只注册进 `PLATFORM_ADMIN`；
租户角色拿到它等于「一个客户能改所有客户的数据出口」。详见 §2.1。

---

## 二、M03 的**四处**注册（第 11 次）

| # | 位置 | 内容 | 漏掉的后果 |
|---|---|---|---|
| 1 | `PERMISSION_POINTS` | 4 个点（`view` 非高危，其余 3 个高危） | ⚠️ **高危不弹二次确认** |
| 2 | `TENANT_COMMON_CROSS` | **三个精确编码**：`"ai:view"` / `"ai:invoke"` / `"ai:sql:execute"`（**不是** `"ai:"` 前缀） | ⚠️ **租户所有者/管理员全 403，且无从排查** |
| 3 | `TENANT_MEMBER` | **只加 `"ai:view"`** | 给前缀 = 成员默认能发数据 + 花钱 + 执行 SQL |
| 4 | 排除清单（`IamPermissionCatalogTest`） | 加 `code.startsWith("ai:")` | 不列**不报错**，只是企业级角色（HR/行政）拿到 AI 权限 |

⚠️ **这是第 11 次**（M11/M12/M19/M13/M17/M14/M15/M16/M18/M21 之后）。
⚠️ **第 4 处**仍是唯一「漏了不报错、也没有现象」的一处。

### 2.1 ⚠️⚠️ 第 2 处**不能**写前缀（2026-10-31，O-58 更正）

原文写「加前缀 `"ai:"`」——**那是个越权缺陷，已改**。实测：租户 1 的 `TENANT_OWNER`
调 `POST /api/v1/ai/providers`（带 `confirmed`）→ **201，真的写进平台级表**
（`tenant_id = 0`）。因为 `"ai:"` 前缀同时吞掉了 `ai:platform:manage`。

判据是**「这个动作改的是谁的资源」**：

| 点 | 归谁 | 理由 |
|---|---|---|
| `ai:platform:manage` | **只有 `PLATFORM_ADMIN`** | provider 是平台资源，`base_url` 决定**全部租户**的数据发给谁 |
| `ai:view` / `ai:invoke` / `ai:sql:execute` | 租户所有者/管理员 | 用平台配好的模型处理**自己的**数据；「发给谁」没变 |

守卫：`TenantRolePlatformScopeTest`（`modules/Nexora_IAM`，5 项）——
**成对**断言「租户角色 ∩ `ai:platform:*` = ∅」**且**「租户仍然持有那三个」，
外加一条**前提非空**（前缀写错时前两条会对空集恒真）。
集成侧：`AiApiIntegrationTest` 用例 2233（租户所有者建/改 → **403**，换平台管理员 → **201**）。

⚠️⚠️ **`O-55`（新登记）**：四处注册只让权限点**存在**，**不让已存在租户持有** ——
真实升级时老租户的 `TENANT_OWNER` 不会有 `ai:*`，表现为**全 403 且不报错**。

---

## 三、端点 ↔ 权限点（**15 条全覆盖**）

| 端点 | 权限 |
|---|---|
| `GET /ai/providers`、`GET /ai/limits`、`GET /ai/usage`、`GET /ai/ops/analyses`(+`/{id}`)、`GET /ai/sql/proposals`(+`/{id}`)、`GET /ai/invocations` | `ai:view` |
| `POST /ai/providers`、`PATCH /ai/providers/{id}` | **`ai:platform:manage`** |
| `POST /ai/ops/analyses`、`POST /ai/sql/proposals`、`POST /ai/reports/drafts` | **`ai:invoke`** |
| `POST /ai/sql/proposals/{id}/execute`、`POST /ai/sql/proposals/{id}/reject` | **`ai:sql:execute`** |

⚠️ **没有一条端点无权限点**（`09` 有反射守卫逐条核对 + **条数断言**，与 M21 同款）。

---

## 四、`TENANT_MEMBER` 拿到什么

| 点 | 给？ | 理由 |
|---|---|---|
| `ai:view` | ✅ | 成员要能看「平台配了哪些模型、我们花了多少」—— **成本透明**，不是使用权 |
| `manage` / `invoke` / `sql:execute` | ❌ | 全部是「花钱 + 发数据 + 读库」；`manage` 还额外是**平台级**（§2.1） |

⚠️ 因此成员的 AI 页是**只读的**：能看 provider 与调用记录，**看不到任何「让 AI 干活」的按钮**（`07` §六）。

---

## 五、⚠️ 与「功能开关」的边界

本模块**不**给别的模块「加 AI 按钮」的权限：每个模块的 AI 入口（如 M18 的「AI 起草」）
由**那个模块**的页面决定是否渲染，权限仍判 `ai:invoke`。
→ 即：**AI 是能力，不是每个模块的开关**（`00` §一：§32 第一句）。

---

## 六、下一步

`06-event-contract.md`：**0 事件** / 1 类通知（分析完成，可选）/ 5 个审计动作。
