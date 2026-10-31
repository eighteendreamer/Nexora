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

### 2.2 ⚠️⚠️ 2026-10-31 补一列：`notification_provider.encrypted_secret`（O-49）

**问题**：`credential_ref` 被定义成「**密钥管理里的键名**」，而**平台没有那个存储**
（`Nexora_Core` 只有 `SecretCipher` 一个加解密器）⇒
`SmtpChannelTransport` 见到它就 fail-closed，而 `findUsableByChannel` 又要求它非空
⇒ **真实渠道从交付起就发不出**（功能空壳，界面上一切正常）。

**处置**：新增迁移 `V2003__notification_provider_encrypted_secret.sql`：

```sql
ALTER TABLE platform.notification_provider ADD COLUMN encrypted_secret text;
ALTER TABLE platform.notification_provider
    ADD CONSTRAINT ck_notification_provider_secret_shape
        CHECK (encrypted_secret IS NULL OR encrypted_secret ~ '^v[0-9]+:');
```

| 判据 | 说明 |
|---|---|
| **`~ '^v[0-9]+:'` 而不是 `LIKE 'v%:'`** | PG 的 `LIKE` 是**整串匹配**：「以 v 开头**且以冒号结尾**」，真实密文 `v1:<base64>` **永不满足**（M10 V1003 的真实事故） |
| **`text` 而不是 `varchar(n)`** | 密文长度随明文线性增长（base64 + nonce + tag），钉一个宽度会在「口令长一点」时**写库失败** |
| **`credential_ref` 保留但废弃** | 只写库留痕，**不再参与任何判定**（迁移只能新增，删列会让旧数据无法回读） |

⚠️ **`update(entity, false)` 不忽略 null** ⇒ 映射时若不把库中现值搬回 `encrypted_secret`，
「改个端口」会**静默清空凭据**。守卫：`NotificationApiIntegrationTest.编辑provider不清掉凭据`。

---

## 三、⚠️⚠️ 一处必须写清的分工：**库层只管「形状」，转换靠领域层**

### 3.1 事实

`notification_delivery` 的 CHECK **全部是形状约束**：

| 约束 | 管什么 |
|---|---|
| `ck_..._status` | 状态取值在**五个**之内（O-50 加了 `SUPPRESSED`，**重定义**而非新增） |
| `ck_..._attempts` | `0 ≤ attempt_count ≤ max_attempts`，`max_attempts > 0` |
| `ck_..._sending_shape` | `SENDING` ⟹ `attempt_count ≥ 1` |
| `ck_..._delivered_shape` | `DELIVERED` ⟹ `delivered_at IS NOT NULL` |
| `ck_..._failed_shape` | `FAILED` ⟹ `attempt_count ≥ max_attempts` |
| `ck_..._not_delivered_shape` | 非 `DELIVERED` ⟹ `delivered_at IS NULL` |
| `ck_..._suppressed_shape`（`V2004`） | `SUPPRESSED` ⟹ `attempt_count = 0` —— 它是「**从未尝试**」，不是「投了但失败了」 |
| `ck_..._suppressed_reason`（`V2004`） | ⚠️ **布尔等值**：`(status = 'SUPPRESSED') = (suppressed_reason IS NOT NULL)`。写成单侧 `OR` 只拦「有状态没原因」，漏掉「有原因没状态」 |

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

## 4.2 ⚠️⚠️ 集成测试抓到的**两个真缺陷**（2026-10-09，**都只有真跑一次才暴露**）

### ① `ck_notification_workflow_channels_not_empty` **对空数组完全不生效**

初稿写的是 `CHECK (array_length(channels, 1) >= 1)`。

⚠️ **PostgreSQL 的 `array_length` 对<u>空数组</u>返回 NULL**（不是 0）：

```
array_length(ARRAY[]::varchar[], 1)  →  NULL
NULL >= 1                            →  NULL
```

⚠️ 而 **CHECK 约束只在表达式为 FALSE 时才算违反** —— NULL 是「未知」，**视为通过**。
→ 那条约束对空数组**静默放过**（实测：空数组插得进去）。

⚠️ 也不能指望另一条 `channels <@ ARRAY[...]` —— **空集是任何集合的子集**，
`ARRAY[] <@ ARRAY['EMAIL',...]` 为 **TRUE**。

**修法**：改用 `cardinality(channels) >= 1`（空数组 → 0，非空 → 元素个数）。
⚠️ 因为 **V2000 已应用**，修法是**新增 `V2001`**（`MEMORY.md` 3.1）。

> ⚠️ **通用判据（新得）：用聚合函数的结果做 CHECK 时，先问「它对<u>空输入</u>返回什么」** ——
> 聚合函数对空输入返回 NULL 是**常态**，而 CHECK 把 NULL 当成「通过」。

### ② 实体字段名 `configJson` 被映射到**不存在的列** `config_json`

MyBatis-Flex 按 camelToUnderline 把 `configJson` 映射成 `config_json`，
而**列叫 `config`** → `ERROR: column "config_json" of relation "notification_provider" does not exist`。

⚠️ 这与 M06 的 `ProjectViewEntity` 是**同一个坑的两个方向**：
那里是「列叫 `filter_json`，所以字段必须叫 `filterJson`」；
这里是「列叫 `config`，所以字段必须**显式写** `@Column(value = "config")`」。

**修法**：`@Column(value = "config", typeHandler = JsonbStringTypeHandler.class)`。
⚠️ 字段名保留 `Json` 后缀是为了**表明类型是 JSON 文本**（不是 Map）——
列名与字段名不一致时，**显式写 `value`** 比改名更清楚。

### ③ ⚠️ 一处「库层比领域层松」的已知方向（**刻意不改**）

`created_by` 在库层**可空**，而聚合的构造器要求它非空 ——
这是 **「库层比领域层松」的方向，是安全方向**（`MEMORY.md` 3.6）：
领域层更严只会让「**绕过领域层的写**」读不回来，**不会**让合法写入失败。
⚠️ 反向（库层更严）才危险 —— 那会让「领域层通过、写库失败」。

### ④ ⚠️ Flyway 把 SQL 里的 `${...}` 当成**它自己的占位符**

初稿的注释与表注释里写了 `${name}` → Flyway **解析阶段直接失败**：

```
FlywayException: Unable to parse statement in db/migration/notification/V2000__notification_core.sql
No value provided for placeholder: ${name}
```

⚠️ **而它用 `psql` 手工执行 DDL 时<u>永远发现不了</u>**（psql 不认识 Flyway 占位符）——
§四 的 17 条「真插一条」全是 psql 跑的，因此**全部漏过了这一条**。

**修法**：迁移文件里**不得出现**「美元符紧跟左花括号」这两个连续字符；
需要表达它时用**正则转义写法**：`body !~ '\$\{'`（`\$` 是字面美元符、`\{` 是字面左花括号，
语义与 `position(...) = 0` 等价 —— 已实测三条边界：无占位符通过 / 含占位符被拦 / 单独的 `$` 与 `{` 不误拦）。

---

## 4.3 ⚠️ 投递日志的保留期：**30 天**（2026-10-10 实现清理任务时定）

| 项 | 值 | 落点 |
|---|---|---|
| 保留期 | **30 天** | `NotificationDispatchJob.DELIVERY_RETENTION` |
| 清理方式 | 每轮派发任务按 `updated_at < now() - 30d` 分批删（`deleteOlderThan`） | `01` D108 第 2 件事 |

⚠️ **为什么是 30 天**：投递日志是<strong>排障与投诉排查</strong>用的，不是业务数据 ——
30 天足够覆盖「用户说没收到」的追溯窗口，又不至于无限增长。

⚠️ **为什么用 `updated_at` 而不是 `created_at`**：重试会刷新 `updated_at`，
而一条**一直在重试**的行不该因为「创建得早」被删掉（它还在被处理）。

⚠️ 守卫测试（`09` 用例 170）断言<strong>本常量与本文一致</strong> ——
保留期写错会让清理任务删错数据，而那是**不可逆**的。

⚠️ **它只删投递日志，不删 `notification`** —— 通知是<strong>收件人的历史</strong>
（`04` §六：没有「删除通知」这个动作）。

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

## 八、⭐ 2026-10-12 追加：`V2002` 工作流加「收件人」

> **依据**：M12 的 `00-scope` §9.4（**用户拍板**「让 M20 的工作流支持收件人」）。
> ⚠️ **新增迁移而不是改 `V2000`** —— `V2000` 已应用，改它会破坏 Flyway 校验和，
> **应用直接起不来**（`MEMORY.md` 3.1）。

```sql
ALTER TABLE platform.notification_workflow
    ADD COLUMN IF NOT EXISTS recipient_user_ids bigint[] NOT NULL DEFAULT '{}';
```

- ✅ **实测**（本机 `nexora` 库）：列已建，`recipient_user_ids | ARRAY | NO | '{}'::bigint[]`；
- ⚠️ `NOT NULL DEFAULT '{}'`（**不是可空**）—— 可空会让「没有值」有**两种表示法**，
  而两种在任何比较里都**互不相等**（`MEMORY.md` 3.1）；
- ⚠️ 用 `bigint[]` 而不是 `jsonb`：它是一列**标识**，不是结构 ——
  数组让「查某个收件人在哪些工作流里」可以用 `@>`；
- ⚠️ 类型处理器是 Core 的 `LongArrayTypeHandler`，它与 `StringArrayTypeHandler`
  **共用骨架 `PgArrayTypeHandler`**（`MEMORY.md` 1.8 的「形状的家」）。

### 8.1 ⚠️⚠️ 为什么**不加**「收件人非空」的 CHECK（如实登记，不是遗漏）

看似该加（「启用着但发给零个人」是静默失效），但**不能加**，理由有两条，缺一不可：

1. ⚠️ **`enabled = true` + 收件人为空在<u>旧路径</u>下是合法的** ——
   `NotificationFacade.send(...)` 的收件人**由调用方显式给出**，
   工作流的 `enabled` 只管「这个事件要不要发」，**从不表示「发给谁」** →
   加一条无条件的 CHECK 会让**既有部署的迁移直接失败**（启动不了）；
2. ⚠️⚠️ **加一条「条件于 `enabled`」的 CHECK 也不行**：那要求本迁移去**停用**
   那些「启用着但收件人为空」的工作流 —— 而**停用会改变已交付功能的行为**
   （M08/M09 等调用方原本能发出去的会突然发不出去），且**不报错**。
   → 一个「为了更严」的约束，代价是**让另一个已交付的能力静默失效**。

→ **由新路径的领域层拦**（`domain` 比库层严 —— 那是**安全**的方向，`MEMORY.md` 3.6 ②）：
`NotificationFacade.sendByEvent(...)` 在收件人为空时**明确返回 `RECIPIENTS_MISSING`**，
**不静默跳过**（见 `04-api-contract.md` §八）。

⚠️ **判据：库层约束只能在「它对<u>所有</u>写入路径都成立」时才加。**

⚠️ 本迁移**不改任何既有数据**（实测两个库的 `notification_workflow` 都是 **0 行**）。

---

## 九、下一步

1. 本稿待确认 —— 特别是 **§三 的分工**（库层不管转换）；
2. 写 `04-api-contract.md`；
3. ⚠️ **`V2000` 尚未在真实库应用** —— 本文的验证是在**临时库**做的。
   真实应用要等实现阶段（届时用 `nexora_e2e` 或迁移测试）。
