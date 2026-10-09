# Nexora_Notification　M20　数据库设计

> 承接 `02-domain-model.md`（§三 的两条状态机是本文的**直接输入**）。
> ⚠️ schema 归属读 `V1__init_schemas.sql` 的**注释**，不猜。

---

## 一、schema 与迁移号段

| 项 | 值 | 依据 |
|---|---|---|
| schema | **`platform`** | `V1__init_schemas.sql` 的注释原文：「通知、对象存储、计费、AI、插件（**M19-M23**）」 |
| 迁移号段 | **`V2000+`** | 每模块一段 100；M19 用 V1900/V1901 |
| 迁移文件 | `db/migration/notification/V2000__notification_core.sql` | 与 M19 的 `db/migration/storage/` 同形 |

---

## 二、表清单（**6 张**，与 6 个聚合一一对应）

| # | 表 | 对应聚合 |
|---|---|---|
| 1 | `platform.notification_template` | `NotificationTemplate` |
| 2 | `platform.notification_workflow` | `NotificationWorkflow` |
| 3 | `platform.notification_provider` | `NotificationProvider` |
| 4 | `platform.notification_preference` | `NotificationPreference` |
| 5 | `platform.notification` | `Notification` |
| 6 | `platform.notification_delivery` | `NotificationDelivery` |

### 2.1 ⚠️ 2026-10-09 补一列：`notification_provider.credential_ref`

**问题**：`04-api-contract` §3.3 把 `credentialRef` 作为**与 `config` 并列的一等字段**
（请求体里两者平级），而初稿的 DDL **只有 `config jsonb`** —— 那会导致
「键名塞进 jsonb 的某个保留键」这种**隐式约定**。

**处置**：**加一列** `credential_ref varchar(256)`（可空 —— `IN_APP` 这类渠道不需要凭据），
并加一条形状约束（非 `NULL` 时不得为空白 —— 空串会让「没配」与「配了个空的」无法区分）。

⚠️ **为什么可以直接改 V2000**：它**尚未在任何真实库应用过**（§七）——
这正是「**还没应用**与**已应用**要分清」那条纪律的正面用法（`MEMORY.md` 3.1）。
⚠️ 改完**重跑了那组「真插一条」用例**（见 §四）。

---

## 三、⚠️⚠️ 一处必须写清的分工：**库层只管「形状」，转换靠领域层**

### 3.1 事实

`notification_delivery` 的 CHECK **全部是形状约束**：

| 约束 | 管什么 |
|---|---|
| `ck_..._status` | 状态取值在四个之内 |
| `ck_..._attempts` | `0 ≤ attempt_count ≤ max_attempts`，`max_attempts > 0` |
| `ck_..._sending_shape` | `SENDING` ⟹ `attempt_count ≥ 1` |
| `ck_..._delivered_shape` | `DELIVERED` ⟹ `delivered_at IS NOT NULL` |
| `ck_..._failed_shape` | `FAILED` ⟹ `attempt_count ≥ max_attempts` |
| `ck_..._not_delivered_shape` | 非 `DELIVERED` ⟹ `delivered_at IS NULL` |

⚠️ **它们<u>都</u>看不到「旧值」** —— CHECK 只能看**当前行**。
因此 `DELIVERED → SENDING` 这种**回退**在库层**拦不住**（实测：会成功）。

### 3.2 ⚠️ 这不是缺陷 —— 它是**项目既有的分工**

实测 M07：`requirement_attachment.upload_status` 只有
`CHECK (upload_status IN ('PENDING','READY','FAILED'))`，
**没有任何「不可回退」的库层约束** —— 状态机全在领域层
（`AttachmentStatus.requireTransitionTo`，M07/M08/M09 三处同形）。

**因此本模块照抄这个分工**：

| 层 | 管什么 | 落点 |
|---|---|---|
| **库层** | **形状**（枚举取值 + 字段间的形状不变式 + 租户隔离 + 外键） | 本迁移文件 |
| **领域层** | **转换**（`02` §3.3 的 10 条非法边） | `DeliveryStatus.requireTransitionTo` |

> ⚠️ **为什么不让库层管转换**：CHECK 看不了旧值；要管就得写**触发器**，
> 而触发器会把状态机**变成两份实现**（`AGENTS.md`：同一规则只能有一个可信实现）。
>
> ⚠️ **代价（如实登记）**：一条绕过领域层的原生 `UPDATE` 可以把 `DELIVERED` 改回 `SENDING`。
> **本模块接受这个代价** —— 原生 SQL 只出现在迁移与测试里（`MEMORY.md` 2.10）。

### 3.3 ⚠️ 我的探针一开始**把这两件事混了**

「真插一条」的第 ⑭ 条断言「已送达被回退应当被拒」——**它失败了**。
⚠️ 那不是实现缺陷，是**我的期望写错了**：我把「库层该拦」当成了前提。
**已按事实更正期望，并把这条分工写进本文**（`MEMORY.md` 1.16：结论对但理由错更麻烦）。

---

## 四、⭐ 「真插一条」验证结果（**已执行，2026-10-09**）

**方法**：在全新临时库 `nexora_probe_m20` 里建 `platform` schema，
**原样**跑 `V2000__notification_core.sql`，再用 **17 个用例**逐条验。
⚠️ **2026-10-09 加列后已重跑**（`MEMORY.md` 3.1：改 DDL 就必须重验）。

| # | 用例 | 结果 |
|---|---|---|
| ① | 合法 `PENDING` 通知 | ✅ 插入成功 |
| ② | 状态取值 `BOGUS` | ✅ 被拒（`ck_notification_status`） |
| ③ | **正文残留 `${name}`** | ✅ 被拒（`ck_notification_body_rendered`） |
| ④ | `tenant_id = 0` | ✅ 被拒 |
| ⑤ | **Provider 的 config 带 `password` 键** | ✅ 被拒（`ck_notification_provider_config_no_secret`） |
| ⑥ | 合法 `PENDING` 投递（attempt=0） | ✅ 插入成功 |
| ⑦ | `SENDING` 但 `attempt_count = 0` | ✅ 被拒（`..._sending_shape`） |
| ⑧ | `DELIVERED` 但无 `delivered_at` | ✅ 被拒（`..._delivered_shape`） |
| ⑨ | `FAILED` 但 `attempt < max` | ✅ 被拒（`..._failed_shape`） |
| ⑩ | 非终态却有 `delivered_at` | ✅ 被拒（`..._not_delivered_shape`） |
| ⑪ | **跨租户的投递** | ✅ 被拒（复合外键） |
| ⑫ | ⚠️ **转换** `PENDING → SENDING → PENDING`（重试） | ✅ **合法**（不能被拦！） |
| ⑬ | ⚠️ **转换** `SENDING → DELIVERED` | ✅ **合法** |
| ⑭ | **转换** `DELIVERED → SENDING`（回退） | ⚠️ **库层拦不住** —— 见 §三（**领域层**管） |
| ⑮ | 行数断言 | ✅ `notification = 1`、`delivery = 1` |
| ⑯ | ⚠️ **带 `credential_ref` 的 provider** | ✅ 插入成功（2026-10-09 补列后新增） |
| ⑰ | ⚠️ **空白 `credential_ref`** | ✅ 被拒（`ck_notification_provider_credential_ref_shape`） |

> ⚠️ **⑫⑬ 才是「转换」类用例的意义**（`MEMORY.md` 3.6）：
> 它们证明**合法的转换没有被形状约束误拦**。
> ⚠️ ⑭ 说明**回退**这件事**不归库层管** —— 两件事必须分开验。

### 4.1 顺带验掉的「不确定写法」

| 写法 | 结论 |
|---|---|
| `position('${' in body) = 0` | ✅ 可用于 CHECK（`position` 是 immutable） |
| `channels <@ ARRAY[...]::varchar(16)[]` | ✅ 可用于 CHECK（数组包含） |
| `jsonb_typeof(config) = 'object'` | ✅ 可用于 CHECK |
| `config ?\| ARRAY['password',...]` | ✅ 可用于 CHECK（jsonb 的「有任一键」） |
| 正则 `(\.[a-z][a-z0-9-]*)+` 的重复组 | ✅ 可用（未触及 `RE_DUP_MAX` 的 255 上限） |

---

## 五、索引（**按查询形状建，不是按列建**）

| 索引 | 服务的查询 | 形状 |
|---|---|---|
| `idx_notification_delivery_pending` | 定时任务扫待投递（`01` D108） | `(status, id) WHERE status IN ('PENDING','SENDING')` —— **部分索引** |
| `idx_notification_inbox` | 收件箱：某租户某用户，倒序 | `(tenant_id, recipient_user_id, id DESC)` |
| `idx_notification_status` | 列表页按状态筛选 | `(tenant_id, status, id DESC)` |

⚠️ **为什么待投递用部分索引**：`DELIVERED` 的行会**持续增长**，
而扫描永远只看 `PENDING`/`SENDING` —— 全表索引会让它越来越慢。

---

## 六、⚠️ 迁移的硬约束（`MEMORY.md` 3.1）

1. **修改已应用的迁移必然破坏 Flyway 校验和 → 应用启动直接失败** ——
   本模块的 V2000 一旦应用，**只允许新增 V2001+**；
2. ⚠️ **即使是注释也改了就是改了**；
3. ⚠️ **写守卫测试断言旧迁移未被改动**（`09-test-plan` 的落点）。

---

## 七、下一步

1. 本稿待确认 —— 特别是 **§三 的分工**（库层不管转换）；
2. 写 `04-api-contract.md`；
3. ⚠️ **`V2000` 尚未在真实库应用** —— 本文的验证是在**临时库**做的。
   真实应用要等实现阶段（届时用 `nexora_e2e` 或迁移测试）。
