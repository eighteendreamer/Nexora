# Nexora_Monitor　M12　权限矩阵

> 承接 `00-scope.md` §七、`04-api-contract.md` §二。
> ⚠️ 权威来源是 **`IamPermissionCatalog` 的<u>实测</u>内容**（角色与前缀），不是记忆。
> ⚠️ **本稿已逐条核对过** `IamPermissionCatalog.java`（2026-10-11）。

---

## 一、权限点清单（**4 个**）

| # | 权限点 | 高危 | 对应端点（`04` §二） | 说明 |
|---|---|---|---|---|
| 1 | `monitor:view` | 否 | 1–5 / 9 / 10 / 13 | 读：总览 / 指标 / 探测项 / 探测记录 / 告警 / 规则 |
| 2 | `monitor:probe:manage` | **是** | 6 / 7 / 8 | 探测项的增改 + **立即探测一次** |
| 3 | `monitor:rule:manage` | **是** | 14（+ `PATCH`） | 告警规则的增改 |
| 4 | `monitor:alert:handle` | 否 | 11 / 12 | 告警的**确认**与**静默** |

⚠️ **没有「收件箱」那类固有能力端点** —— 与 M20 **刻意不同**（`04` §1.1）：
M20 的收件箱是「**我自己的**通知」，而监控数据是「**租户的**服务器状态」。

### 1.1 ⚠️ 编码的硬约束：**最多三段**

`PermissionCode` 的正则与 `core.iam_permission` 的 `ck_iam_permission_code_format` 一致，
**最多三段**。→ `monitor:probe:manage` ✅（三段）；⚠️ **不许**写成
`monitor:alert:rule:manage`（四段，会被库层拒）。

### 1.2 ⚠️ 为什么**两个** `manage` 都是高危

| 权限点 | 高危的理由 |
|---|---|
| `monitor:probe:manage` | ⚠️ 它让平台**出站请求用户给的地址** —— 这是 SSRF 面（`OutboundAddressPolicy` 拦的是**地址**，而「谁能发起出站请求」本身也要**收紧**）；且探测本身是**对目标的一次访问**（可能被目标方视为扫描） |
| `monitor:rule:manage` | ⚠️ 改一条规则会**静默改变告警行为** —— 「以为它在盯着」而实际没有，是**最坏的一类错误** |

→ 两者都走 `CommandSupport.requireConfirmed`（缺 `confirmed` → **428**）。

### 1.3 ⚠️ 为什么「立即探测一次」归 `probe:manage` 而不是 `view`

它与 6/7 是**同一类动作**（都是「让平台去访问一个地址」）。
⚠️ **只读用户不能触发出站请求** —— 否则 `monitor:view` 就变成了一个**扫描器**。

### 1.4 ⚠️ `monitor:alert:handle` 为什么**要做成权限点**（不是固有能力）

**判据（`MEMORY.md` 4.11）：问「租户有没有理由<u>收紧</u>它」** ——
**有**：静默一条告警会**让它不再通知**，租户**有理由**只让值班的人能静默。
→ 它是权限点，**不是**固有能力。

⚠️ 与 M20 的收件箱对比：**「每个人都能看自己的通知」** 是固有能力（没有理由收紧）；
**「谁能让别人收不到告警」** 是权限（有理由收紧）。

### 1.5 ⚠️ 为什么「确认」与「静默」**共用一个权限点**

它们都是「**值班的人处理告警**」这一个能力（`04` §3.4）。
⚠️ **但它们在契约上是两个动作**（`04` §3.4 逐条辨析过：确认**不改变通知行为**）——
**权限相同 ≠ 语义相同**，两者都要保留。

---

## 二、内置角色 × 权限点矩阵

| 角色 | `view` | `probe:manage` | `rule:manage` | `alert:handle` |
|---|---|---|---|---|
| `PLATFORM_ADMIN` | ✅ | ✅ | ✅ | ✅ |
| `TENANT_OWNER` | ✅ | ✅ | ✅ | ✅ |
| `TENANT_ADMIN` | ✅ | ✅ | ✅ | ✅ |
| `TENANT_MEMBER` | ✅ | ❌ | ❌ | ❌ |
| `ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER` | ❌ | ❌ | ❌ | ❌ |

### 2.1 ⚠️⚠️ `TENANT_MEMBER` **绝不能给 `"monitor:"` 前缀**

给前缀会让**每个普通成员**默认获得：
- `monitor:probe:manage` → **让平台去请求任意地址**（内网可达面）；
- `monitor:rule:manage` → **改告警规则**（把不该静音的静音掉）。

⚠️ 这与 M19 的 `storage:`、M20 的 `notification:` 是**同一坑**，而且**更隐蔽**：
「改规则」之后**界面上看起来什么都没变**，只是告警**不再响**。

→ **只给全等的 `"monitor:view"`**。

### 2.2 ⚠️ `TENANT_MEMBER` **给 `monitor:view`**（与 M20 **刻意不同**）

| | M10 `server:` | M11 `resource:` | M19 `storage:` | M20 `notification:` | **M12 `monitor:`** |
|---|---|---|---|---|---|
| 普通成员 | `server:view` | `resource:view` | `storage:view` | ❌ **不给 view** | ✅ **给 `monitor:view`** |

⚠️ **M20 是例外**（通知的**管理侧**读是管理功能），而 M10/M11/M19/M12 是**同一条惯例**：
**「看自己租户的资源状态」是普通成员的固有能力**（研发也要看服务器 CPU 高不高）。

⚠️ **本稿与 M20 不同，是刻意的** —— 若照抄 M20 会得到一个「普通成员看不到监控」的租户，
而那不是任何一条文档要求的。

### 2.3 ⚠️ 企业级角色（`ORG_*`）**一条都不给**

监控是**租户级**能力，企业级角色的作用域是「企业」（`RoleScope.ORGANIZATION`），
而 `UserRole.effectiveIn(tenantId, 0)` 对 `ORGANIZATION` 作用域**恒 false** ——
补进去是**无效授予**（`IamPermissionCatalogTest` 的注释逐字记录过这一点）。

---

## 三、⚠️ 需在 M03 注册的**四处**（`MEMORY.md` 4.11）

⚠️ **逐条列出，因为「漏一处」与「通过」在测试结果上看起来一样。**

| # | 位置 | 加什么 | 漏掉的后果 |
|---|---|---|---|
| 1 | `IamPermissionCatalog.PERMISSION_POINTS` | 4 个 `PermissionPoint`（**只有 `probe:manage` / `rule:manage` 是 `highRisk`**） | 库里的 `high_risk` 恒为 `false`（自动扫描只给占位值）→ **高危操作不弹二次确认** |
| 2 | `IamPermissionCatalog.TENANT_COMMON_CROSS` | `"monitor:"` | 租户所有者/管理员进不去监控页、所有接口 **403 且不报错**（菜单不显示） |
| 3 | `IamPermissionCatalog` 里 **`PLATFORM_ADMIN`** 的前缀清单 | `"monitor:"` | ⚠️ 这一处漏掉**会主动报错**（「平台管理员持有全部已注册权限点」守卫直接红） |
| 4 | ⚠️⚠️ **`IamPermissionCatalogTest.企业级角色不持有系统权限` 的 `noneMatch` 排除清单** | `code.startsWith("monitor:")` | ⚠️ **这一处漏掉<u>不会</u>让任何测试变红** —— 它是一份**清单类断言**，作用是**强制下一个人逐个想一遍**（`MEMORY.md` 4.11） |

⚠️ **第 2 与第 3 是<u>两个独立的列表</u>**（`TENANT_COMMON_CROSS` 与 `PLATFORM_ADMIN`），
**都要加**。⚠️ **两处的「漏掉后果」不同，已逐字核实**：

| 处 | 证据（2026-10-11 读源码） | 漏掉会怎样 |
|---|---|---|
| 第 3 处（`PLATFORM_ADMIN`） | `IamPermissionCatalogTest.平台管理员持有全部权限点` 的断言是 **`containsExactlyInAnyOrderElementsOf(registered)`** | ✅ **主动报错**（测试直接红） |
| 第 2 处（`TENANT_COMMON_CROSS`） | 没有任何断言覆盖它 | ❌ **不报错** —— 只表现为「租户所有者/管理员进不去监控页、所有接口 403」 |

### 3.1 ⚠️ 第 4 处的性质要说清（**它不是生产代码**）

那份「排除清单」写在**守卫测试**里，而它的断言是
「`ORG_*` 角色不持有 `system:` / `project:` / … 前缀」。

⚠️ **因为 `ORG_*` 只拿到 `ORG_LEVEL_CROSS = List.of("organization:")`（已核实），
这条断言<u>恒真</u>** —— 因此**加不加 `monitor:` 都不影响它的结果**。

**那它为什么必须加**：它是**「下一个人的检查清单」**。
⚠️ 实测的教训（`IamPermissionCatalogTest` 的注释逐字记录）：
**M10 交付时漏了 `server:`、M19 交付时漏了 `storage:`、M20 交付时漏了 `notification:`** ——
**三次**。⚠️ 而这条注释本身的结论是：
> **「漏列一个」与「通过」在测试结果上看起来一样。**

→ **本稿的处置**：**加**，并**在同一处写明理由**（而不是只加一行 `|| code.startsWith("monitor:")`）。

### 3.2 ⚠️ `monitor:` 与既有前缀**不重叠**

| 域 | 前缀 | 说明 |
|---|---|---|
| 研发域 | `project:` / `requirement:` / `task:` / `testcase:` | |
| 运维域 | `server:`（M10）/ `resource:`（M11）/ **`monitor:`（M12）** | ⚠️ **三者并列而不重叠** |
| 平台能力 | `storage:` / `notification:` | |

⚠️ **`monitor:` 不复用 `server:`** —— 虽然监控数据来自服务器，但
「**谁能看服务器清单**」（`server:view`）与「**谁能看服务器指标**」（`monitor:view`）
是**两个能力**（一台服务器可以「可见但不可监控」—— 那是**数据量级**的差别）。

---

## 四、守卫测试（**逐条列出**，`09-test-plan` 的落点）

| # | 断言 | 落点 |
|---|---|---|
| 1 | `TENANT_MEMBER` 对 `monitor` **恰好**只有 `monitor:view` | ⚠️ 断言**集合相等**而不是 `contains`（后者放得过「多了一个不该有的」） |
| 2 | 不存在**四段**的 `monitor:*` | 扫已注册权限点（§1.1） |
| 3 | `ORG_*` **一条** `monitor:*` 都没有 | 第 4 处清单要加 `monitor:` |
| 4 | `PLATFORM_ADMIN` 持有全部已注册的 `monitor:*` | 已有通用守卫（漏了会主动报错） |
| 5 | `monitor:*` 的权限点**恰好是那 4 个** | ⚠️ 「恰好」而不是「包含」—— 「顺手多给一个」时 `contains` 仍然通过 |
| 6 | `high_risk` **恰好**是 `probe:manage` 与 `rule:manage` | 高危标记漏了 → 不弹二次确认 |
| 7 | 权限点描述**不含 markdown 标记** | 已有通用守卫 |

⚠️ **第 1、5、6 条的「恰好」是刻意的**（`MEMORY.md` 1.6：
「清单类一致性必须断言『**恰好是**那 N 个』」）。

---

## 五、下一步

1. **D5（容器监控的来源）仍待你定** —— 若定为「M11 采集」，**本矩阵不变**
   （容器指标仍是 `monitor:view` 下的读），但 M11 那边要加一个权限点或复用 `resource:view`；
2. 写 `06-event-contract.md`（两个事件 + 与 M20 的接线）；
3. 写 `07`–`09`。
