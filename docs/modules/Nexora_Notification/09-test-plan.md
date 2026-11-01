# Nexora_Notification　M20　测试计划

> 承接前八份。依据：§47（开发顺序）/ §49（测试要求）/ `02-domain-model.md`（两条状态机与不变式）/
> `03-database-design.md`（库层 CHECK，**已在临时库实测 15 用例**）/
> `04-api-contract.md`（16 端点 + 13 错误码）/ `05-permission-matrix.md`（5 权限点）/
> `06-event-contract.md`（2 事件）/ `07-ui-pages.md`（1 页面）/ `08-reference-projects.md`。

---

## 一、⚠️ 本模块的测试重心：**不是解析、不是签名，是「幂等 + 隔离 + SSRF」**

M19 的重心是**状态机 + 租户隔离 + 签名**。本模块**没有签名、没有解析** ——
它读的是 `JavaMailSender` / HTTP 客户端的**结构化结果**，写的是**自己的库**。

| 重心 | 为什么 | 用例区间 |
|---|---|---|
| **① 两条状态机 + 投递幂等** | ⚠️ **投递是不可逆副作用**（收件人已经看到了）—— 重复发送**无法撤销**，而漏发可补（`01` D103） | 1–60 |
| **② SSRF 四道闸** | ⚠️ **本模块最重的安全面**（`00-scope` D6 / `01` D105）—— Webhook 出站是**服务端主动发起**的连接 | 45–60 |
| **③ 库层的形状不变式** | 只有**真插一条**才暴露（`MEMORY.md` 3.4）；⚠️ 本稿**已预实测 15 条** | 61–85 |
| **④ 租户隔离 + ⚠️ 跨<u>用户</u>越权** | 收件箱**没有权限点**（`04` §1.1）—— 漏掉 `recipient_user_id` 过滤 = **任何人能读全租户的通知** | 86–105 |
| **⑤ 投递幂等与重试** | 并发领取、崩溃恢复、重试上限 | 106–118 |
| **⑥ API 状态码（13 个错误码）** | 契约承诺 | 119–140 |

> ⚠️ **重心①与②是本模块<u>独有</u>的** —— M06–M19 都没有「不可逆的外部副作用」，
> 也没有「服务端主动连外部地址」。**测试重心跟着风险走，不跟着模块体量走。**

---

## 二、真实样本（**本机实测，2026-10-09**）

### 2.1 ⚠️ 本机**没有** SMTP（实测）—— 与 M19 的处境**相反**

| 探测 | 结果 |
|---|---|
| `bigdata-major` 容器内 25 / 1025 / 465 / 587 / 8025 | **全部无监听** |
| 宿主机同样的端口 | **全部关闭** |
| 本机容器清单 | 只有 `bigdata-major` + `Memgraph` |

> ⚠️ M19 有现成的 `rustfs` 可复用（`Nexora_Storage/09-test-plan` §2.4）；
> **本模块没有任何可复用的投递服务** —— 因此「测试时投递目标是谁」**必须在设计阶段定**
> （`00-scope` D2 就是这么来的）。

### 2.2 ⭐ 判定实验**已通过**：GreenMail 2.1.3 在 Boot 4 下可用

| 项 | 结果 |
|---|---|
| 候选 | **GreenMail 2.1.3**（`com.icegreen:greenmail-junit5`，**Apache-2.0**，见 `08` §三） |
| 实验 | 用 **`spring-boot-starter-mail` 的 `JavaMailSender`**（**生产栈**）发一封信，断言桩收到 |
| 结果 | ✅ `Tests run: 1, Failures: 0` |
| 结论 | **不需要自写桩，也不需要容器** |

⚠️ **为什么用真实的 `JavaMailSender` 而不是直接调 GreenMail 的 API**：
后者只能证明「桩自己能用」，**证明不了它和 `spring-boot-starter-mail` 能共存** ——
而**后者才是会出问题的地方**（M19 的 S3Mock 就是「最新稳定版」却在 Boot 4 下
`NoClassDefFoundError`，见 `Nexora_Storage/09-test-plan` §2.3）。

> ⚠️ **判据：判定实验要打「生产代码会走的那条路径」，不是打桩自己的 API。**

### 2.3 ⚠️ Webhook 的测试目标：**本地桩 HTTP 服务器**（不连外网）

| 需要 | 做法 |
|---|---|
| 正常响应 | `com.sun.net.httpserver.HttpServer`（**JDK 自带，零依赖**）监听随机端口 |
| **超时** | 桩里 `Thread.sleep` 超过客户端超时 |
| **响应体超限** | 桩返回一个超大 body |
| **重定向** | 桩返回 `302` + `Location` 指向另一个桩 → 断言**不跟随** |
| **私网地址** | ⚠️ 不需要真连 —— 「解析后校验 IP」是**纯函数**，用**桩 resolver** 注入私网 IP 即可（用例 45–52） |

> ⚠️ **判据：能做成纯函数的检查，就不要用网络测** —— 网络测会慢、会不稳，
> 而且**测不出「检查发生在哪一层」**。

---

## 三、单元测试（用例 1–60）

### 3.1 `NotificationStatus` 状态机（用例 1–12）

```
PENDING ──有投递开始──▶ DELIVERING → DELIVERED / PARTIAL / FAILED
   └──无投递行需要投（全部渠道被偏好拦掉）──▶ DELIVERED
```

| # | 用例 | 断言 |
|---|---|---|
| 1 | 新建 | 状态 = `PENDING`，`suppressedCount = 0`，`readAt` 为 `null` |
| 2 | `PENDING → DELIVERING` | ✅ 通过 |
| 3–5 | `DELIVERING → DELIVERED / PARTIAL / FAILED` | ✅ 三条都通过；⚠️ **只改 `status`** —— `notification` 表**没有** `deliveredAt`/`failedAt` 列（完成时刻在**投递行**与**事件载荷**里） |
| 6 | ⚠️⚠️ **`PENDING → DELIVERED`** | ✅ **允许**（**不是跳步**）—— 全部渠道被用户偏好关掉时，一条投递行都不会产生，「本模块处理完毕」是**事实**（`02` §3.4）。⚠️ 跳步的判据是「**没发就说到发了**」，而这里**本来就没有要发的东西** |
| 7 | ⚠️ **`PENDING → PARTIAL` / `PENDING → FAILED`（跳步）** | ❌ 抛 —— 一条投递都没发生，不可能「部分成功」或「全部失败」 |
| 8–10 | ⚠️ **三个终态各自不可再迁** | `DELIVERED` / `PARTIAL` / `FAILED` → 任何目标都抛（含自身） |
| 11 | ⚠️ **没有 `setStatus` 方法** | 反射断言方法名集合（编译期保证的运行时补强） |
| 12 | ⚠️ **`DELIVERED` 不等于「用户收到了」** | 断言存在 `suppressedCount` 字段且**不参与**状态判定（`02` §3.4） |

> ⚠️⚠️ **2026-10-09 实现时更正了用例 1/3–5/6/7（四处）** —— 它们与 `02` §3.1/§3.4 矛盾：
> ① 初稿把 `PENDING → DELIVERED` 当成「跳步」判 ❌，而 `02` §3.4 **明确论证了它合法**；
> ② 用例 1/3–5 断言 `deliveredAt` / `failedAt` 字段，而 `V2000` 的 `notification` 表
> **根本没有这两列**（只有 `read_at`）。
> ⚠️ **以 `02` 与 `V2000` 为准**（前者有论证、后者是权威 DDL），**回写正文而不是加补充说明**（`MEMORY.md` 4.6）。

### 3.2 `DeliveryStatus` 状态机（用例 13–30）⭐ 幂等的核心

```
PENDING ⇄ SENDING → DELIVERED / FAILED
```

| # | 用例 | 断言 |
|---|---|---|
| 13 | 新建 | 状态 = `PENDING`，`attemptCount = 0` |
| 14 | `PENDING → SENDING` | ✅ 通过，且 `attemptCount` **恰好 +1** |
| 15 | ⚠️ **`SENDING → PENDING`（重试回收）** | ✅ 通过 —— 它是 D103「先标 `SENDING` 再发」的**恢复路径** |
| 16 | `SENDING → DELIVERED` | ✅ 通过，写入 `deliveredAt` |
| 17 | `SENDING → FAILED` | ✅ 通过，写入 `errorCode` |
| 18 | ⚠️ **`PENDING → DELIVERED`（跳步）** | ❌ 抛 —— ⚠️ **投递的跳步是<u>真跳步</u>**：它**没有**「全部被偏好拦掉」那条例外（用例 6 的那条例外只属于 `Notification` —— 投递行是「确定要投」才建的，建了就必须经过 `SENDING`） |
| 19 | ⚠️ **`PENDING → FAILED`（跳步）** | ❌ 抛 |
| 20 | ⚠️ **`SENDING → SENDING`** | ❌ 抛 —— **并发重复领取**会让同一条被发两次 |
| 21 | ⚠️⚠️ **`DELIVERED → SENDING`（回退）** | ❌ 抛 —— ⚠️ **库层 CHECK 拦不住这条**（`03` §3.2 实测），**只能靠领域层** |
| 22 | ⚠️ **`FAILED → PENDING`** | ❌ 抛 —— 允许它会让「**重试上限形同虚设**」（扫描任务永远重试） |
| 23 | ⚠️ **人工重发是<u>新的一行</u>** | 断言「重发」不修改原行，而是插入一条新的 `delivery` —— 这样「被发过几次」在数据里看得出来 |
| 24 | ⚠️ **重试上限** | `attemptCount >= maxAttempts` 时**不允许**再 `PENDING → SENDING`；且**必须先 `FAILED`**（`03` 的 `ck_..._failed_exhausted`） |
| 25–30 | `errorCode` 与 `attemptCount` 的组合 | ① `FAILED` 必须带 `errorCode`；② 非 `FAILED` 带 `errorCode` → 抛；③ `attemptCount = 0` 的 `SENDING` → 抛（`03` 的 `ck_..._sending_attempt`） |

#### 3.2.1 ✅ 已落地：`SUPPRESSED`（**用例 206–210**，O-50，2026-10-31）

> 用例 13–30 是「投递**过程**」的状态机；`SUPPRESSED` **不在这张图的任何一条边上** ——
> 它只能由**新建**产生。因此单列一组。

| # | 用例 | 断言 | 落点 |
|---|---|---|---|
| 206 | 工厂建出来就是终态 | `NotificationDelivery.suppressed(...)` → 状态 `SUPPRESSED`、`attemptCount = 0`、`deliveredAt = null`、`suppressedReason = PREFERENCE_OFF` | `DeliveryStatusTest` / `NotificationEnumConsistencyTest` |
| 207 | ⚠️ **不得迁入** | `@EnumSource(DeliveryStatus.class)`：**每一个**状态 `→ SUPPRESSED` 都抛（含 `PENDING → SUPPRESSED`：那是「排队之后被悄悄取消」） | `DeliveryStatusTest.不得迁入suppressed` |
| 208 | ⚠️⚠️ **被拦的行不参与状态判定** | ① 全被拦 → 通知 `DELIVERED`（**不是 `FAILED`**）；② 部分被拦 → `PENDING`（**不是 `PARTIAL`**）；③ 部分被拦且有失败 → `FAILED`/`PARTIAL` 按**未拦**的那些算 | `NotificationAggregateTest`（4 条） |
| 209 | ⚠️ **原因不能塞进 `outcome_code`** | 被拦行的 `suppressedReason = PREFERENCE_OFF`，**且** `outcome().code() != PREFERENCE_OFF` —— 成对断言，防「两个字段同值」的假绿 | `NotificationDispatchServiceTest.全部被拦` |
| 210 | ★★ 库层形状（静态守卫） | ① `ck_notification_delivery_status` **两次定义**、取最后一次含 `SUPPRESSED`；② `ck_..._suppressed_shape` = `status <> 'SUPPRESSED' OR attempt_count = 0`，穷举 `attempt_count ∈ {0,1,3}`；③ `ck_..._suppressed_reason` 是**布尔等值** `(status = 'SUPPRESSED') = (suppressed_reason IS NOT NULL)`，**不能**写成单侧 `OR` | `NotificationEnumConsistencyTest.被拦投递行的形状与库层一致` |

> ⚠️ **为什么 210 不能省**：只改 Java 不改迁移 ⇒ 插 `SUPPRESSED` 行被库层直接拒绝，
> 而所有单元测试（桩仓储）**全绿**。
>
> ⚠️ **为什么 210 的第 ③ 条必须是布尔等值**：
> 写成 `status <> 'SUPPRESSED' OR suppressed_reason IS NOT NULL` 只拦「有 `SUPPRESSED` 却没原因」，
> 漏掉「**有原因却没标 `SUPPRESSED`**」—— 那种行看起来像「被拦了但没原因」，谁也解释不了。

### 3.3 投递编排的幂等（用例 31–44）⭐ 本模块独有

| # | 用例 | 断言 |
|---|---|---|
| 31 | ⚠️⚠️ **`provider.send` 被调用时，库里已经是 `SENDING`** | 在 provider 桩里**读数据库**断言（这是 D103 的**唯一**可观察证据） |
| 32 | ⚠️ **发送失败时状态停在 `SENDING`**（不是 `PENDING`） | 断言 —— 「标记了但没发出去」正是 D103 选择的**可补偿**那一侧 |
| 33 | ⚠️ **超时的 `SENDING` 被回收为 `PENDING`** | 造一条 `updated_at` 早于阈值的 `SENDING` → 扫描后变 `PENDING` |
| 34 | ⚠️ **并发领取只有一条成功** | 两条线程同时「`PENDING` → `SENDING`」→ **影响行数合计 = 1**（条件更新） |
| 35 | ⚠️ **同一通知的两个渠道互不影响** | Email 成功、Webhook 失败 → 两个投递行状态不同（`02` §1.1 的「必须是两个聚合」） |
| 36 | `Notification.status` **由投递行重算** | 3 渠道：全成功 → `DELIVERED`；部分成功 → `PARTIAL`；全失败 → `FAILED` |
| 37 | ⚠️ **重算幂等** | 同一组投递行重算两次 → 状态不变，且**不重复发** `CompletedEvent`（`06` §4.3） |
| 38 | ⚠️ **只有「非终态 → 终态」那一次发事件** | 断言事件发布次数**恰好 1** |
| 39 | ⚠️ **被偏好拦掉的渠道** | ✅ **O-50 已拍板：<u>建一行</u>，状态 `SUPPRESSED`、`attemptCount = 0`、`suppressedReason = PREFERENCE_OFF`**。⚠️ 不建行 ⇒「用户说没收到」在数据里查不到原因；置 `DELIVERED` ⇒ 说谎；置 `FAILED` ⇒ 把用户的选择记成故障（见 §九 第 4 条） |
| 40 | ⚠️ **全部渠道被拦掉** | `Notification.status` = `DELIVERED` 且 `deliveredCount = 0`、`suppressedCount = N`（`06` §3.2：这正是载荷里必须带它的原因）。⚠️ **每个渠道仍各有一行 `SUPPRESSED`**，且这些行**不参与状态判定** —— 否则 `delivered == 0` 会让通知变成 `FAILED` |
| 41 | `In-App` 渠道不经过 provider | 断言 `In-App` 的投递**不调** `provider.send` |
| 42 | ⚠️ **收件人用 `userId` 而不是邮箱** | 断言投递行的收件人字段是 id；邮箱**只在调用 `EmailProvider` 的那一刻**由 IAM 解析 |
| 43 | ⚠️ **IAM 不可用时投递失败**（不是发错人） | 桩 IAM 抛异常 → 投递 `FAILED`，`errorCode` 是「收件人不可解析」（`02` §2.2 的**刻意代价**） |
| 44 | ⚠️ **`notification_delivery` 的收件人快照** | 断言历史投递行**不随用户改邮箱而变**（因为存的是 `userId`） |

> ✅ **2026-10-10：本组已落成代码（单元部分）** ——
> `NotificationDeliveryProcessorTest`（**15 条**）、`NotificationDeliverySenderTest`（**12 条**）、
> `NotificationDispatchJobTest`（**9 条**）。
>
> | 用例 | 落点 |
> |---|---|
> | 33（超时回收） | `NotificationDeliveryProcessorTest.回收` |
> | 36/37/38（重算与事件次数） | `NotificationDeliveryProcessorTest.记账` |
> | 41（In-App 不经过端口） | `NotificationDeliverySenderTest.inApp不经过端口` |
> | 42（收件人从 IAM 取） | `NotificationDeliverySenderTest.收件人` |
> | 43（IAM 不可用 → 失败） | `NotificationDeliverySenderTest.IAM不可用时失败` |
> | 167（`@Scheduled` 恰好 1 个） | `NotificationDispatchJobTest.恰好一个调度方法` |
> | 170（保留期） | `NotificationDispatchJobTest.保留期与文档一致` |
>
> ⚠️⚠️ **用例 31/34/35/39/40/44 仍是<u>集成测试</u>的落点**（`§4.3`）——
> 它们要验「另一个连接看不看得见」「影响行数」「跨用户快照」，
> 而桩仓储<strong>测不出</strong>这些（`MEMORY.md` 2.2 / 2.4）。
>
> ⚠️⚠️ **本组抓到 2 个真 bug**（都只有写测试才暴露）：
> ① **`Notification.recomputeStatus` 的重试路径会抛异常** ——
> 「是否已开始投递」原本只看**当前状态**（所有行都是 `PENDING`），
> 而失败会**回退到 `PENDING`** → 通知从 `DELIVERING` 被判成该回退 `PENDING` →
> **非法转换** → **每一次重试都炸**。
> ⭐ 判据：**「曾经离开过 `PENDING`」无法从当前状态看出来，`attemptCount > 0` 才是持久证据**。
> ② **`NotificationDeliverySender` 的收件人解析写成三元表达式** ——
> `channel == EMAIL ? email : phone` 让 **`WEBHOOK` 静默走成「取手机号」**，
> 而错误信息指向「recipient 不为 null」，**根因在选错字段**。
> ⭐ 判据：**枚举有四个取值时用 `switch` 穷举，不要用「不是 A 就是 B」**。

### 3.4 SSRF 四道闸（用例 45–60）⚠️ 本模块最重的安全面

| # | 用例 | 断言 |
|---|---|---|
| 45 | ⚠️ **非 `https` 被拒** | `http://` → `NOTIFICATION_WEBHOOK_URL_INVALID` |
| 46 | ⚠️ **URL 带用户名密码被拒** | `https://user:pass@host/` → 同上 |
| 47 | URL 超长被拒 | > 2048 → 同上 |
| 48 | ⚠️⚠️ **解析后的 IP 落在 `10.0.0.0/8`** | 桩 resolver 返回 `10.1.2.3` → `NOTIFICATION_WEBHOOK_TARGET_BLOCKED` |
| 49 | ⚠️⚠️ **`127.0.0.1`（回环）** | 同上 |
| 50 | ⚠️⚠️ **`169.254.169.254`（链路本地 / 云元数据）** | 同上 —— **这条是 SSRF 最经典的攻击目标** |
| 51 | ⚠️ **`::1` 与 `fc00::/7`（IPv6）** | 同上 |
| 52 | ⚠️ **公网 IP 放行** | 桩 resolver 返回 `93.184.216.34` → 通过（**不能把合法地址也拦了**） |
| 53 | ⚠️⚠️ **检查的是<u>解析后</u>的 IP，不是主机名** | 桩 resolver 对 `evil.example.com` 返回 `127.0.0.1` → **被拒**（**这是防 DNS rebinding 的那一步**） |
| 54 | ⚠️ **域名只解析<u>一次</u>** | 计数 resolver：断言调用**恰好 1 次**，且连接用的是**已校验的那个 IP**（否则「校验 A、连 B」） |
| 55 | ⚠️ **不跟随重定向** | 桩返回 `302` → 断言**不跟随**，且**报错**（跟随会绕过 IP 校验） |
| 56 | ⚠️ **超时** | 桩 `sleep` 超过阈值 → 抛，且**在超时内**返回 |
| 57 | ⚠️ **响应体上限** | 桩返回超大 body → 断言**读满上限即停**（不是读完全部再判断） |
| 58 | ⚠️ **DNS 解析失败** | 抛，且**不是** 500（应是投递失败 + `errorCode`） |
| 59 | ⚠️ **URL 里的凭据不进审计/日志** | 断言 `detail` 里**不含**完整 URL（只留 host） |
| 60 | ⚠️ **`0.0.0.0` / 广播地址 / 组播** | 逐条被拒 |

> ✅ **2026-10-10：本组已落成代码** ——
> `modules/Nexora_Notification/src/test/java/com/nexora/notification/adapter/output/sender/`
> 的 `WebhookOutboundTest`（**19 条**）与 `NotificationSenderAdapterTest`（**9 条**）。
>
> ⚠️⚠️ **三处刻意的测法与一处如实登记**：
> ⚠️ **2026-10-11 迁移**：用例 48–53、60 的**纯函数**部分（`OutboundAddressPolicy.isBlocked`）
> **已随实现搬到 `Nexora_Core`**（`OutboundAddressPolicyTest`）—— `ROADMAP` §5.5 的 **TD-12**：
> 这条规则**不再是 M20 独有的**（M12 的探测也要打用户给的 URL），
> 因此**规则的家与它的用例一起上提**（与 TD-1 的同一手法）。
> ⚠️ **本模块保留**「**经 transport 注入桩 resolver**」的那几条 ——
> 它们测的是「**transport 有没有真的调用策略**」，不是策略本身（两者都要有，`MEMORY.md` 2.15）。
>
> - **用例 48–53、60 用<u>纯函数</u>测**（`OutboundAddressPolicy.isBlocked`）——
>   它**不需要网络**；用真实网络测它既慢又不稳，而且**测不出「检查发生在哪一层」**
>   （`MEMORY.md` 2.7 ③）。用例 52（公网放行）也在这里测 ——
>   若走 transport，它会真的去连 `93.184.216.34`。
> - **用例 45–47、53、54、58、59 用<u>桩 resolver</u> 测** ——
>   真实 DNS **无法**返回 `169.254.169.254`，也**无法**计数「解析了几次」。
> - **用例 55–57 打<u>本地</u> `HttpServer`**（JDK 自带）——
>   超时 / 不跟随重定向 / 响应体上限**只能**靠真实 HTTP 行为验证。
>   ⚠️ 这一组**不经过** IP 校验（本地桩必然在 `127.0.0.1`，而回环**正是**要拦的地址）——
>   **不为测试给策略开「允许回环」的口子**，那条口子会成为**生产里的绕过路径**。
>
> ⚠️⚠️ **如实登记：用例 54 的强保证没有做到。**
> 原文要求「连接用的是**已校验的那个 IP**」，而本实现是
> **「校验一次 + 立即发起请求」**（`HttpClient` 按 URI 自行解析）——
> 把 rebinding 的窗口压到最小，但**不是**「绑定到已校验 IP 再连」。
> 真要做到需要自定义 `ProxySelector`/`SocketFactory` 并处理 TLS 的 SNI 与证书校验
> （证书是签给**主机名**的）——**代价高于第一阶段的安全收益**，已如实登记在 §八。

---

### 3.5 ✅ 已落地：O-59 告警预置（**用例 211–225**，2026-11-01）

**为什么要有这一节**：M12 的告警投递走 `sendByEvent("monitor.alert.fired", …)`，
而**没有工作流时它返回 `NO_WORKFLOW`、什么也不发**。因此「告警响了但开箱不通知任何人」
不是缺陷，是**默认配置为空**的必然结果 —— 而「告警没人收到」等于监控功能不存在。

#### 落地内容

| 组件 | 作用 |
|---|---|
| `NotificationBootstrapCatalog` | 预置清单（**一处维护**）：2 个模板 + 2 个工作流 |
| `NotificationBootstrapInitializer` | `ApplicationReadyEvent` 时遍历**活跃租户**，缺则补 |
| `NotificationTenantCreatedListener` | 订阅 `TenantCreatedEvent`，给**新租户**补一份 |
| `TenantQueryFacade#listActiveOwnerUserIds` | M01 新增：租户 → 生效中的所有者的**账号 id** |

#### 用例

| # | 用例 | 落在哪 |
|---|---|---|
| 211 | 新租户补齐预置模板与工作流，收件人取租户所有者 | `NotificationBootstrapInitializerTest.新租户补齐预置` |
| 212 | 已存在的模板与工作流一概不碰（**含用户停用的**） | `...已存在的不覆盖` |
| 213 | 模板已存在时只补工作流 | `...只补缺的那一半` |
| 214 | 没有所有者时仍建工作流，但收件人为空 | `...没有所有者仍建工作流` |
| 215 | 多个租户各补各的（**收件人不串租户**） | `...多个租户各补各的` |
| 216 | 分页遍历：**遇空页才停**，不能只取第一页 | `...分页遍历` |
| 217 | M01 不可用时跳过预置，不抛 | `...M01不可用时跳过` |
| 218 | 新建租户事件 → 按该租户的生效所有者补齐 | `NotificationTenantCreatedListenerTest.新租户补齐` |
| 219 | M01 不可用时监听器跳过，**不抛**（否则回滚 M01 的事务） | `...M01不可用时跳过` |
| 220 | 补齐后真实库里有 2 模板 + 2 工作流，收件人是所有者 | `NotificationBootstrapIntegrationTest.补齐落库` |
| 221 | 重复补齐不产生第二份（**幂等**） | `...幂等` |
| 222 | 补齐后 `sendByEvent` 真的能投出一条站内信 | `...告警能投出` |
| 223 | 预置事件码 == M12 的契约事件码 | `NotificationBootstrapContractTest.事件码一致` |
| 224 | 预置模板的每个占位符都由 M12 真的产出 | `...占位符都被产出` |
| 225 | 两个预置模板说不同的话（防复制粘贴） | `...两个模板不同` |

#### ⚠️⚠️ 用例 223–225 是**跨模块**的，必须放在 `Nexora_App`

事件码与模板变量名**分别写在两个模块里**（M12 的 `NotificationAlertNotifier`
与 M20 的 `NotificationBootstrapCatalog`），谁也引用不了谁（M12 依赖 M20，反向会成环）。

⚠️ 任何一侧写错，**两边的单元测试都不会红**：
- 事件码写错 → M20 的工作流**永远匹配不上**，投递返回 `NO_WORKFLOW`，
  而「预置成功了」的测试照样绿（它只查了行存在）；
- 变量名多写一个 → 渲染后残留 `${...}`，发送 **400**，
  而「模板存在且启用」的测试照样绿。

→ **判据：跨层的字符串契约必须有跨层的断言。**

#### ⚠️ 为什么是**两个**模板，不是原建议的一个

原建议写的是「1 个模板 + 2 个工作流」。实施时发现做不到：**模板只做
`${name}` 变量替换、没有条件分支**（`01` D104），而「告警触发」与「告警恢复」
对收件人的**下一步动作不同** —— 恢复通知唯一的依据是**故障持续了多久**，
而 `durationMinutes` **只在恢复时有值**（触发时是空串，刻意不是 `"0"`：未知 ≠ 0）。

共用模板的话，恢复通知要么说「持续 0 分钟」（**假的**），
要么暴露 `eventKind` 的英文枚举名 `RESOLVED` 给用户看。
→ **拆成两个模板**，各自的正文说各自的话。

#### ⚠️ 为什么渠道只有 `IN_APP`

`EMAIL` / `SMS` / `WEBHOOK` 都**需要先配 Provider**。预置它们会让**每一条告警在投递时**
撞上「渠道没有可用的 Provider」而 **409** —— 那不是「开箱可用」，是「开箱就报错」。
站内信是本模块自己就能投递的渠道（`resolveProviderCode` 对它直接返回 `null`），
因此它**真正开箱可用**。运维配好 Provider 之后在界面上加渠道即可。

#### ⚠️ 为什么不是一条 SQL 迁移

`notification_workflow.recipient_user_ids` 要的是**账号 id**，而「租户 → 所有者」
是一张关联表、所有者还会变动。迁移跑在租户数据之前，**写不出来**；
写死的 id 换库后就指向不存在的人，而那种错误**只在发送时**才暴露。

⚠️ 另外：模板正文里全是 `${...}`，而迁移文件里**不得出现**「美元符紧跟左花括号」
（`V2000` 的文件头注释：Flyway 会把它当自己的占位符，**解析阶段直接失败**）。
两个理由都指向同一个结论：**预置必须走运行时**。

#### ⚠️ 原建议里没有「新租户」这一条

原建议只写「启动初始化（遍历租户，给没有工作流的租户补一份）」。按那个做完，
**存量租户修好了、新租户照旧坏** —— 而两者的症状完全一样（告警没人收到）。
因此加了 `NotificationTenantCreatedListener`，两条路径**共用
`ensureForTenant` 同一份实现**（否则「只在新建租户上出现」的缺陷在开发库上永远复现不了）。

#### 变异验证：4 次，3 红 1 绿

| 变异 | 预期 | 实际 |
|---|---|---|
| M1 去掉模板的「存在判断」 | 用例 221 红 | ✅ **3 个用例全 ERROR** —— 形态比预期**更重**：`ApplicationContext` 加载失败 |
| M2 预置事件码少写一个字母（`fired` → `fire`） | 用例 223 红 | ✅ 用例 223 红（`expected: "monitor.alert.fired" but was: "monitor.alert.fire"`） |
| M3 模板正文加一个 M12 不产出的 `${unknownVariable}` | 用例 224 红 | ✅ 用例 224 红（报「could not find `unknownVariable`」） |
| **M4（反向对照）只改文案、不动占位符** | **必须全绿** | ✅ **3 项全绿** |

⚠️ M4 是**成对**的那一半：证明用例 223–225 不是「任何改动都红」的粗暴断言 ——
否则运维改一句文案就会让守卫变红，守卫很快会被加 `@Disabled`。

⚠️⚠️ **M1 的红是「应用起不来」而不是「断言失败」，这个形态本身就是一条判据**：
`uk_notification_template_code` 是唯一约束，去掉「缺则补」之后**第二次启动**就会撞它。
如果初始化器吞掉异常，这个缺陷会表现为「每次重启刷一堆 ERROR 日志但应用照跑」——
比启动失败**更难发现**。这正是本节选择 **fail-fast** 的理由（`NotificationBootstrapInitializer` 类注释）。

#### ⚠️ 变异过程里的两个假信号（都不是被测对象的问题）

1. **`install` 的增量编译会让 jar 与源码不一致** —— 源码与 `.class` 的 mtime 落在同一秒时，
   Maven 判定「不用重编译」，于是打出来的 jar 还是**上一个变异**的字节码。
   实测：M3（只改正文）跑出来 `事件码一致` 也红，报 `but was: "monitor.alert.fire"` ——
   而源码与 jar 里都是 `monitor.alert.fired`（`javap` 核过）。
   ⚠️ **修法：每个变异前 `clean install`，不是 `install`。**
2. **`-Dtest=A,B` 是逗号分隔**（不是 `+`，不是两次 `-Dtest`）——
   写成两次 `-Dtest` 只有**最后一个**生效，看起来「跑了一批、其实只跑了一个类」。

---

## 四、集成测试（用例 61–140）

### 4.1 ⚠️ 库层的形状不变式（用例 61–85）—— **必须「真插一条」**

⚠️ **这一组本稿<u>已经预先实测过</u>**（2026-10-09，本机 PG，**全新临时库**
`nexora_probe_m20`，原样跑 `V2000__notification_core.sql`）——
**13 条显式通过 + 行数断言通过 + 1 条已知限制 = 15**：

| # | 插入 | 期望 | 本稿实测 |
|---|---|---|---|
| 61 | 合法 `PENDING` 通知 | 成功 | ✅ |
| 62 | 合法 `PENDING` 投递 | 成功 | ✅ |
| 63 | 非法 `status` 取值 | 拒绝 | ✅ |
| 64 | ⚠️ **正文残留 `${name}`** | 拒绝 | ✅ `ck_..._body_rendered` |
| 65 | `tenant_id = 0` | 拒绝 | ✅ `ck_..._tenant_positive` |
| 66 | ⚠️⚠️ **`config` 带 `password` 键** | 拒绝 | ✅ `ck_..._config_no_secret` |
| 67 | `SENDING` 但 `attempt_count = 0` | 拒绝 | ✅ `ck_..._sending_attempt` |
| 68 | `DELIVERED` 但无 `delivered_at` | 拒绝 | ✅ |
| 69 | `FAILED` 但未用尽次数 | 拒绝 | ✅ `ck_..._failed_exhausted` |
| 70 | 非终态却带 `delivered_at` | 拒绝 | ✅ |
| 71 | ⚠️ **跨租户投递（复合外键）** | 拒绝 | ✅ |
| 72 | ⚠️ **转换** `PENDING → SENDING → PENDING`（重试） | ✅ 合法 | ✅ **「转换」类用例，不是「形状」** |
| 73 | ⚠️ **转换** `SENDING → DELIVERED` | ✅ 合法 | ✅ 同上 |
| 74 | ⚠️⚠️ **转换** `DELIVERED → SENDING`（回退） | ⚠️ **库层拦不住**（CHECK 看不到旧值） | ⚠️ **已知限制**，靠领域层（用例 21） |
| 75 | 迁移 `V2000` 幂等 | 重复执行不报错 | 待验（`IF NOT EXISTS`） |
| 76–85 | 其余 10 条与 `03` 逐条对应 | — | ⚠️ **实现时逐条落成代码**（本稿只预实测了 15 条） |

> ⚠️ **本表最关键的两条是 72/73 与 74**：
> 前两条证明**合法的转换没有被形状约束误拦**（M19 的 `V1900` 双向等值就犯过这个错，
> 见 `Nexora_Storage/09-test-plan` §4.1 用例 45）；
> 后一条说明「回退」**不归库层管**。**「形状」与「转换」必须分开验**（`MEMORY.md` 3.6）。
>
> ✅ **2026-10-09：本组已落成代码** ——
> `Nexora_App/src/test/java/com/nexora/notification/NotificationPersistenceIntegrationTest.java`
> 的 `库层约束` 嵌套类（**20 条**，含本组 17 条 + 工作流空渠道 + 分类格式 + 凭证引用）。
> ⚠️ **`V2000` 已在真实库应用**（本地集成测试库），因此后续修正只能**新增迁移**
> （`V2001` 就是这么来的，见 `03` §4.2 ①）。
>
> ⚠️⚠️ **而这一组用 `psql` 跑过一遍<u>并没有</u>保住它** —— 集成测试首次运行时，
> **Flyway 在解析阶段就失败了**（`V2000` 里含 `${...}`，被当成 Flyway 占位符）。
> **psql 不认识 Flyway 的占位符，所以 §四 的 17 条全都没发现这一条**（`03` §4.2 ④）。
>
> > ⚠️ **判据：`psql` 跑的验证 ≠ Flyway 跑的验证。**
> > 前者只验 SQL 语义，后者还要过 Flyway 的**解析**（占位符、分号切分、编码）。
> > **凡是「迁移能不能跑起来」的问题，必须让 Flyway 真跑一次。**

### 4.2 租户隔离 + ⚠️ **跨用户越权**（用例 86–105）

| # | 用例 | 断言 |
|---|---|---|
| 86–90 | 管理侧 5 个资源跨租户 | 模板 / 工作流 / Provider 列表与详情：租户 A 用 B 的 `id` → **404**（**不是 403**） |
| 91 | 列表只返回本租户 | 租户 B 的模板不出现在 A 的列表里 |
| 92 | ⚠️ **工作流的唯一约束含 `tenant_id`** | 不同租户可以用同一个 `event_code` |
| 93 | ⚠️ **模板码在租户内唯一** | 同租户重复 → `NOTIFICATION_TEMPLATE_CODE_DUPLICATE`（409） |
| 94 | ⚠️ **Provider 列表不含凭据** | 断言响应 JSON **不含** `secret` / `encrypted_secret`，也不含明文；只有 `hasSecret`（布尔）。⚠️ 连掩码都不给 —— 掩码泄露长度与前缀，且诱导「把掩码当值提交」 |
| 95 | ⚠️⚠️ **跨<u>用户</u>越权：列表** | 用户 B 用自己的 token 拉列表 → **看不到**用户 A 的通知（`04` §1.1 明确要求这一条） |
| 96 | ⚠️⚠️ **跨用户越权：详情** | 用户 B 用 A 的 `notificationId` → **404**（`NOTIFICATION_NOT_FOUND` **刻意不区分**） |
| 97 | ⚠️⚠️ **跨用户越权：标记已读** | 用户 B 标记 A 的通知 → **404**，且**A 的通知仍是未读**（断言副作用没发生） |
| 98 | ⚠️ **全部已读只影响自己** | 用户 B 调 `read-all` → A 的未读数**不变** |
| 99 | ⚠️ **未读数只算自己** | 两个用户各自的未读数互不影响 |
| 100 | ⚠️ **仓储层强制（不靠应用层过滤）** | 直接调仓储带错 `userId` → 空（`01` D5 第 2 条的同源做法） |
| 101 | ⚠️ **收件箱的 5 个端点都不标 `@RequiresPermission`** | 反射断言（`04` §1.1）—— 且**必须**同时有用例 95–99 兜住 |
| 102–105 | 数据范围 | 本模块**没有** `ORGANIZATION` 级配置（全是 `TENANT` 级 + 用户级偏好） |

### 4.3 投递链路的端到端（用例 106–118）⭐ 本模块的核心闭环

| # | 用例 | 断言 |
|---|---|---|
| 106 | ⚠️ **端到端：事件 → 通知 → 投递 → 桩收到信** | 用 **GreenMail** 收信，断言主题与正文（`02` §2.3 的**快照**） |
| 107 | ⚠️ **正文是渲染后的快照** | 投递后**改模板** → 重新读通知，正文**不变** |
| 108 | ⚠️ **`In-App` 渠道** | 不经过 GreenMail，直接可查（未读数 +1） |
| 109 | ⚠️ **偏好生效** | 关掉 Email → 投递行被 `suppressedCount` 计数，**不发信** |
| 110 | ⚠️ **重试** | 桩第一次失败、第二次成功 → `attemptCount = 2`，最终 `DELIVERED` |
| 111 | ⚠️ **重试到上限** | 一直失败 → 最终 `FAILED`，且**不再重试** |
| 112 | ⚠️ **崩溃恢复** | 手工把投递置 `SENDING` + 旧 `updated_at` → 扫描后回到 `PENDING` → 再投递成功 |
| 113 | ⚠️ **不重复发信** | 投递成功后**再跑一次扫描** → GreenMail 收到的信**仍然只有 1 封**（**这是 D103 的验收标准**） |
| 114 | ⚠️ **`CompletedEvent` 恰好发一次** | 断言事件被收到**恰好 1 次**（`06` §4.3） |
| 115 | ⚠️ **`CompletedEvent` 的 `suppressedCount`** | 全渠道被拦 → 载荷里 `deliveredCount = 0` 且 `suppressedCount > 0`（`06` §3.2） |
| 116 | ⚠️ **`CreatedEvent` 不带 `title`/`body`** | 断言载荷**不含**正文（`06` §3.1） |
| 117 | ⚠️ **投递日志的清理** | 造一条超过保留期的行 → 扫描后删除；**保留期内的不动** |
| 118 | ⚠️ **一个任务干两件事** | 断言 `@Scheduled` 方法**恰好 1 个**（`01` D108） |

> ✅ **2026-10-10：本组已落成代码（编排部分）** ——
> `Nexora_App/src/test/java/com/nexora/notification/NotificationDeliveryIntegrationTest.java`
> （**11 条**，全部通过）。
>
> ⚠️⚠️ **它<u>刻意不加</u> `@Transactional`** —— D103 的「先提交 `SENDING`、再调外部服务」
> 需要**真实的事务边界**；用例包在事务里会让 `claim()` **加入**它，
> 于是「标记」在「发送」时并未提交 → **「崩溃后不重复发送」根本测不出来**（假绿，`MEMORY.md` 2.4 ①）。
>
> | 用例 | 落点 |
> |---|---|
> | 106（端到端） | `端到端投递`（发送 → 派发 → 桩收到**渲染后**的正文） |
> | 107（正文快照） | `正文是快照`（投递后改模板，通知里的字不变） |
> | 108（In-App） | `inApp不经过发送器`（不出站，但收件箱查得到） |
> | 110/111（重试） | `重试后成功` / `用尽次数后不再重试` |
> | 112（崩溃恢复） | `崩溃恢复`（旧 `updated_at` 的 `SENDING` → 回收 → 投递成功） |
> | 113（**不重复发信**） | `不重复发信`（成功后连跑三轮，仍然只一封 —— **D103 的验收标准**） |
> | 114/115/116（事件） | `完成事件恰好一次` / `完成事件载荷` / `创建事件不带正文` |
> | 117（清理） | `清理超期日志`（40 天前的删、保留期内的不动） |
> | 118（一个任务） | 已在 `NotificationDispatchJobTest.恰好一个调度方法` |
>
> ⚠️⚠️ **本组用<u>桩发送器</u>，不是真实 SMTP**：真实 SMTP 往返由
> `SmtpChannelTransportTest`（打 **GreenMail**）单独验证，这里要验的是**编排与持久化**。
>
> ⚠️ **历史背景（已解除）**：`notification_provider.credential_ref` 曾指向一个不存在的
> 「密钥管理」—— `SmtpChannelTransport` 见到它就 fail-closed，而 `findUsableByChannel`
> 又要求它非空 ⇒ 真实投递**永远发不出去**。
> **O-49（2026-10-31）已解除**：凭据改为 `encrypted_secret` 密文列
> （`SecretCipher` 加密、投递时解密），`credential_ref` 只留痕、不再参与判定。
>
> ⚠️ 「**信真的发出去了吗**」由 `SmtpChannelTransportTest`（打 **GreenMail**，
> 模块内，3 条）单独验证 —— 它覆盖了桩发送器够不到的**协议层**。
> ⚠️ 但仍**未**验证「真实第三方邮件服务」（`§八` 第 2 条不变）。

### 4.4 API 状态码（用例 119–140）

| # | 用例 | 期望 |
|---|---|---|
| 119 | 未登录 | `401` |
| 120–124 | 5 个权限点各缺一次 | `403`（`view` / `send` / `template:manage` / `provider:manage` / `preference`） |
| 125 | ⚠️ **收件箱端点<u>不需要</u>权限点** | 无任何权限点的用户也能调通（与 120–124 对照） |
| 126 | 不存在的 `id` | `404` |
| 127 | ⚠️ **不存在的路径** | `404`（**不是 500** —— 兜底 handler 的坑，`MEMORY.md` 4.8） |
| 128 | 模板码重复 | `409 NOTIFICATION_TEMPLATE_CODE_DUPLICATE` |
| 129 | 模板已停用仍用于发送 | `409 NOTIFICATION_TEMPLATE_DISABLED` |
| 130 | ⚠️ **变量缺失** | `400 NOTIFICATION_VARIABLE_MISSING`，且**渲染后仍残留 `${`** |
| 131 | 渲染后正文 > 4000 | `400 NOTIFICATION_BODY_TOO_LONG` |
| 132 | 渠道不在四个之内 | `400 NOTIFICATION_CHANNEL_UNSUPPORTED` |
| 133 | 该渠道无启用的 Provider | `409 NOTIFICATION_PROVIDER_NOT_CONFIGURED` |
| 134 | ⚠️ **请求体里出现凭据字段** | `400 NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED` |
| 135 | Webhook URL 非法 | `400 NOTIFICATION_WEBHOOK_URL_INVALID` |
| 136 | ⚠️ **Webhook 目标落在私网** | `400 NOTIFICATION_WEBHOOK_TARGET_BLOCKED` |
| 137 | 乐观锁冲突 | `409 NOTIFICATION_VERSION_CONFLICT` |
| 138 | ⚠️ **Provider 改/建缺 `confirmed`** | `428 CONFIRMATION_REQUIRED`（**平台级 code，复用**） |
| 139 | ⚠️ **`notification:provider:manage` 无权限时** | `403`（**不是 428** —— 授权检查早于参数解析，`MEMORY.md` 2.19） |
| 140 | ⚠️ **端点 3/4 用 `POST` 而非 `PATCH`** | 断言路由方法（`04` §2.1） |

> ✅ **2026-10-10 补充：§4.4 的「写后读回」缺口已补**（`ROADMAP` §5.2 自检第 1 条）。
>
> 逐条核对 9 个写端点 → **3 个只有状态码断言**，现补上「**真的写一行再读回来**」：
>
> | 用例 | 断言 |
> |---|---|
> | 标记一条已读 | 未读数 **−1** + `readAt` 非空 + **另一条仍是未读**（防「标记一条」被实现成「全部已读」）+ 重复标记**不再减**（幂等） |
> | 全部已读 | 未读数 **归零** + 列表里**每一条**的 `readAt` 都非空 |
> | 偏好整体替换 | 写一次读回来；**再写一次只发一条 → 上一次的另一条必须消失**（「整体替换」的语义） |
>
> ⚠️ **为什么「只断言状态码」不够**：一个把 `readAt` 写到**所有行**的实现同样返回 200 ——
> 而界面上看起来完全正常（未读数确实变了，只是变得更多）。

> ✅ **2026-10-10：本组已落成代码** ——
> `Nexora_App/src/test/java/com/nexora/notification/NotificationApiIntegrationTest.java`
> （**23 条**，全部通过）。它是**唯一**能验证「契约承诺的状态码」的地方 ——
> 单测直接调 Service 会**绕过**拦截器与异常处理器（`MEMORY.md` 2.15）。
>
> ⚠️⚠️ **两条如实登记（不冒充已覆盖）**：
> - **用例 136（Webhook 目标落在私网 → 400）**：
>   `NOTIFICATION_WEBHOOK_TARGET_BLOCKED` 目前**没有抛出点** ——
>   第 2 道闸（解析后校验 IP）在发送适配器里，而 **SMTP / Webhook 适配器尚未实现**
>   （`domain/port` 只有端口接口）。该用例要等适配器落地后补。
> - **用例 140（端点 3/4 用 POST 而非 PATCH）**：
>   已由 `RouteRegistrationTest` 在模块内断言路由方法，**不在本类重复**。
>
> ⚠️⚠️ **本类发现并修复了一个<u>平台级</u>缺口**：
> `GET /api/v1/notifications/send` 会**匹配到** `GET /notifications/{id}`（端点 3 是 POST），
> 于是 `"send"` 解析 `long id` 失败 → `MethodArgumentTypeMismatchException`
> → 落到 Core 的 `@ExceptionHandler(Exception.class)` 兜底成 **500**。
> **「id 写成了非数字」被报成「服务器内部错误」** —— 它会污染 5xx 告警，
> 并把用户引向「联系运维」而不是「改 URL」（与 `handleEndpointNotFound` 同一类）。
> → 已在 Core 的 `GlobalExceptionHandler` 补 `MethodArgumentTypeMismatchException` → **400**
> （**加法式**，惠及全部模块；Core 自带一条单测）。

---

## 五、架构测试（用例 141–155）

| # | 用例 | 断言 |
|---|---|---|
| 141 | 其它模块**只能** import `com.nexora.notification.api` | ArchUnit |
| 142 | `domain` **不依赖** `application` / `adapter` / `infrastructure` | ArchUnit |
| 143 | ⚠️ **`domain` 不知道 `JavaMailSender` / HTTP 客户端存在** | `domain` 里**不得出现** `org.springframework.mail` / `java.net.http` |
| 144 | `NotificationSender` 是**接口**，实现在 `adapter/output/` | ArchUnit |
| 145 | ⚠️ **`domain/port` 与 `domain/repository` 分离** | `01` §1.2 的同源做法 |
| 146 | ⚠️ **`api/package-info.java` 有 `@NamedInterface("api")`** | 读源文件断言那一行（**不指望 `NexoraModulithTest`**，`MEMORY.md` 2.21） |
| 147 | ⚠️ **`domain/event/package-info.java` 有 `@NamedInterface("events")`** | 同上 —— ⚠️ M19 漏过（`MEMORY.md` 2.24） |
| 148 | ⚠️ **`api` 包不得依赖领域服务与仓储** | 同 M19 的规则 |
| 149 | `*Service.java` ≤ 500 行 | Checkstyle（已有） |
| 150–155 | 与 M10/M11/M19 同形的 6 条通用规则 | ArchUnit |

> ✅ **2026-10-10：本组已落成代码** ——
> `Nexora_App/src/test/java/com/nexora/architecture/NotificationArchitectureTest.java`
> （**12 条**，含 1 条非空守卫）。
>
> | 用例 | 落点 |
> |---|---|
> | 141（只依赖别人的 api） | `不得依赖其它模块的非api包`（**排除法**：新增模块自动生效） |
> | 142（domain 不依赖外层） | `领域层不得依赖外层` |
> | 143（domain 不知道邮件/HTTP） | `领域层不得依赖邮件与HTTP客户端` |
> | 144（端口是接口、实现在 adapter） | `端口实现必须在适配器层` + `NotificationSender.class.isInterface()` |
> | 145（port 与 repository 分离） | `端口包不得依赖仓储包` |
> | 148（api 不依赖 service/repository） | `api包不得依赖领域服务与仓储` |
> | 150–155 | `领域层不得依赖Spring框架` / `应用层不得依赖适配器层` / `控制器不得互相调用` / `控制器不得直接依赖数据访问层` / `控制器不得直接暴露实体` |
>
> ⚠️⚠️ **一条<u>非空守卫</u>是必须的**：ArchUnit 的包名写错时是**空匹配**，
> 而**「空匹配」与「规则成立」的输出完全一样**（`MEMORY.md` 2.1）。
> `分析范围非空` 断言「本模块的类 > 50 个且端口类型在范围内」。
>
> ⚠️⚠️ **已验证守卫<u>真的会红</u>**（`MEMORY.md` 2.1）：
> 临时给领域层加一个 `java.net.http.HttpClient` 依赖 → `领域层不得依赖邮件与HTTP客户端`
> **报 2 处违规**；还原后全绿。⚠️ 这一步不能省 —— 不验证的话，
> 「规则全绿」与「规则在空匹配」看起来一模一样。
>
> ⚠️ **一处 API 细节**：ArchUnit 的 `dependOnClassesThat()` **返回的是另一个构建器**，
> 之后不能再对「目标类」链式加条件（编译不过）→ 两个条件要用 `DescribedPredicate` 合并。

---

## 六、守卫测试（**用例 156–180，回报最高的一组**）

| # | 用例 | 断言 | 为什么回报高 |
|---|---|---|---|
| 156 | **权限点恰好 5 个** | `notification:*` 的清单**恰好**是那 5 个 | 多一个就是死配置 |
| 157 | ⚠️ **不存在四段的 `notification:*`** | 正则扫全部权限点 | `PermissionCode` **最多三段**（`05`）—— 四段会**注册不了**，而报错位置离原因很远 |
| 158 | **事件恰好 2 个** | 扫 `domain/event/` 目录 | 契约写 2 个、代码 1 个 —— M11 踩过（`MEMORY.md` 2.16） |
| 159 | **路由恰好 16 个** | 反射枚举 `@*Mapping` + 断言**每个管理端点都有权限点** + 断言**收件箱 5 个没有** + 断言权限取值**恰好**是那 5 个 | ⚠️ **M11 漏过同类守卫**（`MEMORY.md` 2.15）。⚠️ 写「**恰好 N**」而不是「至少 N」—— M19 证明那条刻意的差异**会起作用** |
| 160 | ⚠️ **`TENANT_MEMBER` 恰好只持有 `notification:preference`** | 断言「**恰好**」不是「包含」 | ⚠️ 断言「包含」时，**顺手给了前缀仍然通过** —— 而给前缀 = 普通成员获得 `provider:manage`（**改投递目标**） |
| 161 | ⚠️ **`TENANT_MEMBER` <u>不</u>持有 `notification:view`** | 断言**不含** | 本模块**刻意与 M06–M19 惯例不同**（`05`）—— 不写断言会被后人「顺手补齐」 |
| 162 | ⚠️ **`ORG_*` 的排除清单含 `notification:`** | 扫排除清单 | ⚠️ **M11 与 M19 各漏过一次同类清单**（`MEMORY.md` 2.16 第 3 条） |
| 163 | `PLATFORM_ADMIN` 持有全部已注册权限点 | 已有通用守卫 | 漏了会主动报错 |
| 164 | ⚠️⚠️ **`ProviderConfig` <u>没有</u>凭据字段** | **反射扫字段名**（`apiKey` / `password` / `secret` / `token` / `credential`） | ⚠️ 它测的是**结构**：**「未来有人加一个 `apiKey` 字段」不会被任何行为测试发现**，而它会**不报错地**把凭据写进数据库 |
| 165 | ⚠️ **`NotificationTemplate` 的正文变量恰好是 `\$\{[a-zA-Z_][a-zA-Z0-9_]*\}` 形式** | 正则扫渲染器 | 放宽它 = 悄悄支持了表达式（`01` D104 的边界） |
| 166 | ⚠️ **`Notification` 没有 `setStatus`** | 反射断言方法名集合 | 不变式的编译期保证 |
| 167 | ⚠️ **`@Scheduled` 方法恰好 1 个** | 反射扫全模块 | `01` D108（**不复制 M19 的缺口**） |
| 168 | ⚠️ **`V1__init_schemas.sql` 未被改动** | 读文件断言含 `platform` 那行原文 | `MEMORY.md` 3.1 第 ④ 条 |
| 169 | ⚠️ **`V2000` 的约束名恰好是设计里那 N 个** | 读迁移文件断言约束名集合 | 少一个约束 = 少一道闸，而**没有任何测试会红** |
| 170 | ⚠️ **投递日志的保留期常量与文档一致** | 断言常量值 | 保留期写错会让清理任务删错数据 |
| 171 | ⚠️ **`config` 的 CHECK 关键词清单含 `password` / `secret` / `token` / `apiKey`** | 读迁移文件断言 | ⚠️ 与用例 164 是**两层**：164 管**代码**，这条管**库**。缺一层有盲区（`MEMORY.md` 2.3） |
| 172–180 | 9 条与既有模块同形的守卫 | — | — |

> ✅ **2026-10-10：本组已落成代码** ——
>
> | 用例 | 落点 |
> |---|---|
> | 146/147（`@NamedInterface`） | `modules/.../api/ApiExportGuardTest`（3 条）—— ⚠️ **先剥掉注释行**再断言 |
> | 156（权限点恰好 5 个） | `Nexora_App/.../iam/IamPermissionCatalogTest.通知权限点恰好五个` |
> | 157（不存在四段） | 同上 `.不存在四段的通知权限点` |
> | 158（事件恰好 2 个） | `NotificationContractGuardTest.事件恰好两个` |
> | 159（路由恰好 16 个） | `RouteRegistrationTest`（模块内，5 条） |
> | 160/161（`TENANT_MEMBER`） | `IamPermissionCatalogTest` 两条 |
> | 162（ORG 排除清单） | `IamPermissionCatalogTest.企业级角色不持有系统权限` |
> | 164（`ProviderConfig` 无凭据字段） | `NotificationValueObjectsTest`（反射扫字段名） |
> | 165（占位符正则） | `NotificationContractGuardTest.占位符`（3 条）—— ⚠️ **逐字钉住正则** |
> | 166（没有 `setStatus`） | `NotificationAggregateTest.没有setStatus` |
> | 167（`@Scheduled` 恰好 1 个） | `NotificationDispatchJobTest.恰好一个调度方法` |
> | 168（`V1` 未被改动） | `NotificationContractGuardTest.schema归属未被改动` |
> | 169（约束名恰好 34 个） | `NotificationContractGuardTest.约束名恰好三十四个`（**扫 V2000+V2001**） |
> | 170（保留期） | `NotificationDispatchJobTest.保留期与文档一致` |
> | 171（库层禁词清单） | `NotificationContractGuardTest.配置的禁词清单` |
>
> ⚠️⚠️ **`ApiExportGuardTest` 比 M19 的同名守卫强一点**：M19 对**全文**做 `contains` ——
> 而 `package-info.java` 的 javadoc 里**很容易提到** `@NamedInterface("api")`（本模块两份都提到了），
> 于是「删掉真注解、注释还在」**照样绿**。本模块**先滤掉注释行**再断言（`MEMORY.md` 5.1）。

### 6.1 ✅ 已落地：`NotificationEnumConsistencyTest`（19 项，2026-10-30；O-50 后 +1）

**测试类不抄库层字面量，而是从迁移文件里解析出来比对。** 抄一份副本只能证明「我抄得对」。
本模块 5 份迁移里共 **37 条**命名 `CHECK`，逐条被引用：
**36 条**由本类引用，`ck_notification_provider_secret_shape` 由集成测试
（`NotificationPersistenceIntegrationTest`，真插一条违规行看报错）引用。
⚠️ 这个数字是 **2026-10-31 用 `grep -ohE 'CONSTRAINT +ck_'` 实测**的，
不要凭印象改（原稿写的「34 条」偏低一条 —— 漏算了 O-49 的 `secret_shape`）。

> 与 §四 4.1 的关系：4.1 是「真插一条」的**集成**验证（证明库层真的这样判，需要数据库）；
> 本节是**不依赖数据库的静态守卫**（证明领域层与库层同源，`mvn test` 就跑）。
> 两者互补：4.1 抓「DDL 写错了」，本节抓「改了一边没改另一边」。

| # | 用例 | 守的约束 |
|---|---|---|
| 1 | ★ 渠道清单在四处一致 | 三个 `*_channel` 的 `IN (...)` + `ck_notification_workflow_channels_valid` 的 `<@ ARRAY[...]` |
| 2 | 通知状态与库层一致 | `ck_notification_status` + `isTerminal` 恰是后三个 + `delivered()` 只对 `DELIVERED` 为真 |
| 3 | 投递状态与库层一致 | `ck_notification_delivery_status`（**O-50 后是五个值、两次定义**）+ `isTerminal` 恰是后三个 |
| 4 | **★★ 投递时刻与状态是双条件** | `*_delivered_shape` 与 `*_not_delivered_shape` 一对逆否，穷举 4 状态 × 2 时刻 |
| 5 | 投递尝试次数形状与库层一致 | `ck_notification_delivery_attempts` 三条 + `SENDING` / `FAILED` 两条形状 |
| 6 | **★★ 工作流渠道非空用 `cardinality`** | `ck_notification_workflow_channels_not_empty` 的**两次定义** |
| 7 | 工作流渠道不得重复 | **单侧守卫**（库层无去重）+ 反向断言「库层若开始去重就改双向」 |
| 8 | ★ 码形状与库层一致 | 三条格式正则**逐字等于** `CodePatterns`，15 个探针 |
| 9 | ★ 配置不得含凭据键 | `ck_notification_provider_config_no_secret` ↔ `ProviderConfig.FORBIDDEN_KEYS` |
| 10 | 配置类没有凭据字段 | 反射守 record 分量（恰好 2 个）与字段名 |
| 11 | ★ 凭据密文形状与库层一致（**O-49 新增**） | `ck_notification_provider_secret_shape`：`encrypted_secret IS NULL OR ~ '^v[0-9]+:'`。⚠️ **不能写 `LIKE 'v%:'`** —— PG 的 LIKE 是整串匹配，「以 v 开头且以冒号结尾」，真实密文 `v1:<base64>` 永不满足（M10 V1003 的真实事故） |
| 12 | Provider 渠道比库层更严 | 库层允许 `IN_APP`、领域层拒绝（**刻意不对称**）+ `WEBHOOK` 必须 https |
| 13 | 正文不得残留占位符 | `ck_notification_body_rendered` + **三个迁移文件里不得出现「美元符紧跟左花括号」** |
| 14 | 标题与正文长度与库层一致 | 四个 `*_not_blank` + 8000 / 4000 + 列宽 256，**两侧边界** |
| 15 | 配置必须是 JSON 对象 | `ck_notification_provider_config_object` + 序列化形状 |
| 16 | 租户与用户标识为正 | 六处 `tenant_id > 0` + `recipient_user_id > 0` + `user_id > 0` |
| 17 | 被拦渠道数非负 | `ck_notification_suppressed_non_negative` ↔ `requireSuppressedCount` |
| 18 | 收件人非空只在领域层 | `V2002` 的**单侧守卫登记** + 去重 + 非正数 |
| 19 | **★★ 被拦投递行的形状（O-50 新增，用例 210）** | `ck_notification_delivery_suppressed_shape`（`SUPPRESSED ⟹ attempt_count = 0`，穷举 0/1/3）+ `ck_notification_delivery_suppressed_reason` 的**布尔等值** `(status = 'SUPPRESSED') = (suppressed_reason IS NOT NULL)`。⚠️ 单侧 `OR` 只拦一半 |

#### ★★ 用例 6：`V2000` 那条「渠道非空」对空数组**完全不生效**

```sql
-- V2000（原写法）
CHECK (array_length(channels, 1) >= 1)
```

PostgreSQL 的 `array_length` 对**空数组**返回的是 **`NULL`**（不是 `0`），而
**`CHECK` 只在表达式为 `FALSE` 时才判违反** —— `NULL` 是「未知」，**视为通过**。
于是空渠道数组插得进去：「启用了但一个渠道都没有」的工作流能建出来，
通知**静默地发不出去**（没有任何一条投递行，也没有任何报错）。

`V2001` 换成 `cardinality(channels) >= 1`（对空数组返回 `0`）。用例 6 因此：

1. 断言该约束名在全部迁移里**有两次**带 `CHECK` 的定义；
2. 断言**第一次**（`V2000`）用的是 `array_length`；
3. 断言**最后一次**（`V2001`）用 `cardinality(channels) >= 1` 且**不含** `array_length`；
4. 走领域层：空渠道列表被拒、单渠道被接受。

> ⚠️ 另一条 `channels <@ ARRAY['EMAIL',...]` **也拦不住空数组** ——
> **空集是任何集合的子集**，它对 `ARRAY[]` 恒为 `TRUE`。用例 6 把这句话写成了断言。
>
> ⚠️ 同类陷阱：**任何用聚合函数结果做 `CHECK` 的写法都要先问「它对空输入返回什么」**——
> 聚合函数对空输入返回 `NULL` 是常态，而 `CHECK` 把 `NULL` 当通过。

#### ★ 用例 4：两条「单维度」约束合起来是**双条件**

```sql
CHECK (status <> 'DELIVERED' OR delivered_at IS NOT NULL)   -- 已送达 ⟹ 有时刻
CHECK (status =  'DELIVERED' OR delivered_at IS NULL)       -- 非送达 ⟹ 无时刻
```

两者互为逆否，合起来等价于「`delivered_at` 有值 **当且仅当** `status = 'DELIVERED'`」。
**少任何一条**都会让「已送达却没时刻」（界面上显示送达、审计里查不到时间）或
「待投递却有时刻」（定时任务会把它当成已发）写进去。

用例 4 的做法：解析成 `ShapeRule(negated, status, condition)` → 断言 `delivered_at`
恰好有两条、且方向相反（`<>` 与 `=` 各一）→ 穷举 `4 状态 × 2 时刻`，断言
`库层放行 == (hasDeliveredAt == (status == DELIVERED))` → 再走**真实状态机**
（`claim` / `succeed` / `fail`）把投递驱到四个状态，断言产出的行落在放行集合里。

> ⚠️ 这是**「单维度约束」拼出来的跨维度不变式**：每条约束单独看都只谈一个状态，
> 没有任何一条能单独保证双条件。**只测其中一条 = 测不出另一半。**

#### ★ 用例 8：三条正则必须与 `CodePatterns` **逐字相同**

`CodePatterns` 的 javadoc 声称「库层的两条 `CHECK` 用的是**逐字相同**的正则」。
只有 `isEqualTo("^" + CodePatterns.DOTTED + "$")` 能证明这句话：

```java
assertThat(regexLiteral("ck_notification_template_code_format"))
        .isEqualTo("^" + CodePatterns.DOTTED + "$");
assertThat(regexLiteral("ck_notification_preference_category_format"))
        .isEqualTo("^" + CodePatterns.SEGMENT + "$");
```

`contains(SEGMENT)` **证明不了**：把点分正则的 `(\.段)+$` 改成 `(\.段)*$`（允许单段），
`contains` 仍然绿，而那正好是「模板码 `task` 能建、事件码 `task` 建不了」的漂移。
15 个探针（`task.assigned` / `task` / `Task.assigned` / `task..assigned` / `1task.assigned` / 空串 …）
逐条断言「领域层接受 == 库层正则接受」。

#### ★ 用例 9：库层 `?|` 大小写敏感、领域层归一 —— **刻意不对称**

库层清单写的是驼峰 `'apiKey'`，领域层 `FORBIDDEN_KEYS` 是小写集合。用例 9 因此分两段：

- **归一后相等**：`libraryKeys.toLowerCase() == FORBIDDEN_KEYS`；
- **原始清单断言**：含 `apiKey`、**不含** `apikey` —— 说明库层那条 `?|`（大小写敏感）
  只拦驼峰那一种写法，`{"APIKEY": ...}` 库层放行、**领域层拒绝** ⇒ **400 而不是 500**，方向安全。

> 只写第一段会漏掉「库层到底能拦哪些写法」；只写第二段会漏掉「两边清单是否同源」。

#### ★ 用例 13：Flyway 占位符是**只在真跑 Flyway 时**才炸的硬约束

`V2000` 的正文约束写成 `CHECK (body !~ '\$\{')` 而不是字面量 `'\${'` ——
后者会被 **Flyway 当成自己的占位符**，解析阶段直接失败
（`No value provided for placeholder`），**应用起不来**；而 `psql` 手工执行 DDL
永远发现不了这个错误。用例 13 因此对**三个迁移文件**逐个断言不含「美元符紧跟左花括号」。

#### ⚠️ 四处「库层管不了」或**刻意单侧** —— 如实登记，不编假守卫

| 事 | 为什么库层管不了 | 落点 |
|---|---|---|
| 渠道数组**元素去重** | PG 不许在 `CHECK` 里写子查询 | 领域层 `NotificationWorkflow`（用例 7 是**单侧**，并反向断言「库层若开始去重就改双向」） |
| 工作流**收件人非空** | 加 `CHECK` 会让**既有部署**的迁移失败，或静默停用已交付的能力 | `V2002` **只在注释里登记**「为什么不能加」（用例 18 断言约束名不存在 + 迁移里有登记） |
| Provider 不得配 `IN_APP`、`WEBHOOK` 必须 https | 库层 `channel` 是**四渠道通用枚举**（同一个枚举服务三张表） | 领域层更严 = **400**（用例 12 显式断言这个方向） |
| jsonb 的「存在键」运算**大小写敏感** | 库层没法表达「归一后比较」 | 领域层归一 = 更严（用例 9 第二段） |

#### 变异验证：19 次，19 红

| # | 变异 | 红 |
|---|---|---|
| 1 | `V2001` 的 `cardinality` 改回 `array_length` | 1 |
| 2 | `V2000` 非终态改成**允许**投递时刻（双条件断一条） | 1 |
| 3 | `V2000` 投递渠道清单少 `WEBHOOK` | 1 |
| 4 | `V2000` 工作流渠道数组少 `SMS` | 1 |
| 5 | `V2000` 模板码正则 `+$` → `*$`（允许单段） | 1 |
| 6 | `V2000` 分类正则去掉 `$` 锚点 | 1 |
| 7 | `V2000` 凭据禁词清单少 `token` | 1 |
| 8 | `V2000` `credential_ref` 列宽 256→128 | 1 |
| 9 | `V2000` `jsonb_typeof(config)` `'object'`→`'array'` | 1 |
| 10 | `V2000` 正文占位符 `!~` → `~`（**语义反转**） | 1 |
| 11 | `V2000` 通知正文上限 4000→2000 | 1 |
| 12 | `V2000` `FAILED` 只要求试过 1 次 | 1 |
| 13 | `V2002` 补上「收件人非空」（把单侧守卫改成双侧） | 1 |
| 14 | `ProviderConfig.FORBIDDEN_KEYS` 少 `token` | 1 |
| 15 | `CREDENTIAL_REF_MAX_LENGTH` 256→128 | 1 |
| 16 | `NotificationChannel.requiresProvider` 取反（`IN_APP` 也要 Provider） | 2 |
| 17 | `NotificationDelivery.claim` 不递增 `attemptCount` | 2 |
| 18 | `Notification.requireSuppressedCount` 放过负数 | 1 |
| 19 | `NotificationDelivery.succeed` 不写 `deliveredAt` | 1 |

> 迁移变异必须**字节级还原**（读原字节 → 改 → 跑 → 写回原字节 → 断言字节一致），
> 否则 Flyway 报 `checksum mismatch`。每轮结束用 `git diff --stat -- src/main` 核验为空。

#### ⚠️ 首轮 17/19：两条「未生效」是**脚本**问题，不是测试问题

变异 3 与 5 用 `\n` 拼多行源码，而迁移文件是 **CRLF** ⇒ `replace` **命中 0 次**，
脚本按「变异未生效」退出，而不是当成绿。补成 `\r\n` 后各 1 红。

> **判据：变异脚本必须把「未生效」与「全绿」分开报。** 否则一次拼错的行尾会让整轮结论
> 看起来是「这两条规则测不到」，从而去改本来没问题的测试。
>
> ⚠️ 顺带纠正一个常见误读：`git` 说「`LF` will be replaced by `CRLF` the next time Git
> touches it」**不代表工作区现在是 `LF`** —— 它说的是「下次 Git 碰它时会换」。
> 判据用 `b'\r\n' in bytes` 实测，别拿 warning 当事实。

#### 解析陷阱（与 M05 / M10 / M13 / M14 同一族）

| 陷阱 | 本模块的落点 | 解法 |
|---|---|---|
| **同一约束定义多次** | `ck_notification_workflow_channels_not_empty`（`V2000` 建、`V2001` `DROP` 后重建） | 按版本顺序扫全部迁移，取**最后一次** |
| **块必须在语句边界截断** | 只截到下一个 `CONSTRAINT` 会把 `COMMENT ON TABLE … '通知工作流：事件 → 模板 → 渠道列表…'` 与后续建表的 `DEFAULT '{}'` 吞进来 | `;` 与下一个 `CONSTRAINT` **取近者** |
| `DROP` / `COMMENT ON` 干扰 | `DROP CONSTRAINT`、`COMMENT ON CONSTRAINT` | 两个 lookbehind：`(?<!ON\s)` / `(?<!DROP\s)` |
| 正则无 `$` 时用 `matches()` | `SHAPE_RULE` 是**包含匹配** | 用 `find()`（PG `~` 也是包含匹配，两边一致） |
| 形状正则**不能**带 `$` 锚点 | 同一块里两条 `status <> … OR …` 规则时，`$` 只匹配到**后一条** | `status\s*(<>\|=)\s*'([A-Z]+)'\s+OR\s+([^)]+)`，不加尾部锚点 |
| 迁移文件是 **CRLF** | 变异脚本拼多行源码命中 0 次 | 用 `\r\n`；判据 `b'\r\n' in bytes` |

> ⚠️ 第一条陷阱**第一次跑就踩到了**：断言「渠道清单与枚举一致」时报了 **6 个值**
> （四个渠道 + 一段中文注释 + `{}`），而那不是「库层清单写错了」，是**解析器切错了块**。
> **解析器出错时，症状长得像被测对象出错** —— 先确认解析出来的东西对不对，再判断断言。

#### 验证

- `NotificationEnumConsistencyTest`：**18 条 / 0 失败**。
- `Nexora_Notification` 全量单测：**319 条 / 0 失败**；23 份 XML / **319 个 `testcase` 元素**
  （与 console 的 `Tests run` 一致）。
- 19 次变异全部定向还原，`git diff --stat -- src/main` 为空（含三个迁移文件的字节级还原）。
- 未跑集成组（本轮改动只有单元测试）。

---

## 七、前端测试（用例 181–205）

| # | 用例 | 断言 |
|---|---|---|
| 181–186 | 收件箱铃铛 | ① 未读数为 0 时**不显示**红点；② > 99 显示 `99+`；③ 下拉打开时拉列表；④ 点「全部已读」后红点消失；⑤ ⚠️ **未读数只查自己的**（接口不带 `userId` 参数）；⑥ 轮询间隔可配置 |
| 187–192 | 标记已读 | ① 点单条 → 调 `POST /notifications/{id}/read`；② 幂等（重复点不报错）；③ ⚠️ **未读数本地 -1 但不超过 0**；④ 失败时**回滚**本地计数；⑤ `read-all` 后列表全部变已读；⑥ ⚠️ **不轮询整页**（只轮询未读数） |
| 193–198 | 模板 / 工作流 / Provider 三个 Tab | ① 只读用户看不到「新建」按钮（`Can`）；② ⚠️ **Provider 表单的口令框<u>写后不回显</u>**（`type="password"`，编辑时**留空 = 不改**，绝不回填掩码；O-49）；③ 高危操作走二次确认；④ 模板正文用 `textarea` 而**不是** Monaco；⑤ ⚠️ **变量提示来自模板本身**，不是硬编码清单 |
| 199–203 | 偏好对话框 | ① 打开时拉自己的偏好；② 保存是**整体替换**（断言请求体是完整清单）；③ ⚠️ **取消勾选会显式发出 `enabled: false`**（不是「不传」）；④ 保存后关闭对话框；⑤ 无 `notification:preference` 时按钮隐藏 |
| 204 | ⚠️ **`api.ts` 的路径** | **所有路径都不以 `/api/v1` 开头**（`MEMORY.md` 5.3） |
| 205 | ⚠️ **JSX 文本卫生** | 已有**全仓**守卫（`jsx-text-hygiene.test.ts`） |

> ✅ **2026-10-10：本组已落成代码** —— `frontend/src/modules/notification/`（**40 条测试**）。
>
> | 用例 | 落点 |
> |---|---|
> | 181①（0 不显示红点）/ 181②（99+） | `components/InboxBell.test.tsx` + `lib/notification-format.test.ts` |
> | 181③（下拉打开才拉列表） | `InboxBell.test.tsx`（断言**关着时不拉**） |
> | 181④（全部已读后红点消失） | `InboxBell.test.tsx` |
> | 181⑤（未读数只查自己的） | `api.test.ts`（断言 query 里**没有** `userId` / `tenantId`） |
> | 181⑥（轮询间隔可配置） | `lib/notification-format.ts` 的 `pollIntervalMs()`（读 `VITE_NOTIFICATION_POLL_MS`） |
> | 187①（点单条 → markRead） | `InboxBell.test.tsx` |
> | 187②（幂等：已读的不再调） | `InboxBell.test.tsx` |
> | 187③（本地 -1 且不超过 0） | `InboxBell.test.tsx`（乐观更新） |
> | 187④（失败回滚） | `InboxBell.test.tsx` |
> | 187⑤（read-all 后列表变已读） | `InboxBell.test.tsx`（`onSettled` 失效重取） |
> | 187⑥（不轮询整页） | `InboxBell.test.tsx`（列表查询 `enabled: open`） |
> | 193–198（三个 Tab） | `components/TemplateTab.tsx` / `WorkflowTab.tsx` / `ProviderTab.tsx` |
> | 195②（**口令写后不回显**） | `ProviderTab.tsx`（`type="password"` + 「留空 = 不修改」；列表只显示 `hasSecret` 徽标） |
> | 195④（正文用 textarea 不是 Monaco） | `components/NotificationTextarea.tsx` |
> | 199①–199④（偏好对话框） | `components/PreferencesDialog.test.tsx` |
> | 199⑤（无权限时按钮隐藏） | `InboxBell.test.tsx`（`Can` 判定） |
> | 204（路径不以 `/api/v1` 开头） | `api.test.ts`（**逐条断言 15 个路径**） |
> | 205（JSX 文本卫生） | 全仓守卫（已有，本次未触发） |
>
> ⚠️⚠️ **用例 199②③ 是本组最要紧的两条**（`PreferencesDialog.test.tsx`）：
> 接口语义是「这份清单**就是**全部」—— 只发「改动的」会让**先前显式关闭**的组合被删除
> → 退回默认 → **悄悄变成开启**；而「取消勾选」不发 `false` 会与「没设置过」**无法区分**。
> 两条都**不报错**，只表现为「我明明关掉了，怎么还在发」。
>
> ⚠️ **一处测试自身的坑（值得记）**：`InboxBell` 的「全部已读」用例初稿让桩一直返回 `unread: 5`
> —— 而 `onSettled` 会失效重取，**服务端的值覆盖乐观值**（这是**期望**行为）。
> 桩必须**模拟服务端**（已读后返回 0），否则红的是**测试**而不是被测代码。

---

## 八、⚠️ 本模块**不做**的测试（**如实登记，不冒充已覆盖**）

| # | 不做的 | 为什么 | 影响 |
|---|---|---|---|
| 1 | ⚠️ **真实 SMS 网关** | 需要真实凭据与付费账号；本机也没有 | ⚠️ `SmsProvider` 只靠桩验证 —— **「真实短信能发出去吗」未验证** |
| 2 | ⚠️ **真实第三方邮件服务**（SendGrid 等） | 同上 | ⚠️ 同上；GreenMail 只验证 **SMTP 协议**这一层 |
| 3 | ⚠️ **多实例并发跑定时任务** | 需要两个进程 | ⚠️ `01` D108 写明**第一阶段单实例**；⚠️ **多实例下会重复投递** —— 这是**已知前提**，不是已覆盖 |
| 4 | ⚠️ **DNS rebinding 的真实攻击** | 需要控制 DNS 与时间窗 | 只测「**解析后校验 IP**」这一步（用例 53/54）—— ⚠️ **测的是防御措施，不是攻击** |
| 5 | ⚠️ **Provider 的限流 / 配额** | 需要真实服务 | 不做限流（`00-scope` 未列） |
| 6 | ⚠️ **`digest` / `delay`** | **本模块不做这两个能力**（`01` D4 收缩） | 不适用 |
| 7 | ⚠️ **WebSocket / SSE 实时推送** | 本模块用**轮询**（`07` §二） | 不适用 |
| 8 | **邮件在各客户端的实际渲染** | 需要真实邮箱 | 只断言 SMTP 收到的 `MIME` 内容 |
| 9 | ⚠️ **保留期到期后的真实清理** | 需要时间推进 | 用「造一条旧行」代替（用例 117） |
| 10 | ~~⚠️⚠️ **凭据的解析**（`credentialRef` → 真实密钥）~~ | ✅ **已解除（O-49，2026-10-31）**：凭据改为 `encrypted_secret` 密文列，由 `SecretCipher` 解密。⚠️ **解密失败仍然 fail-closed**（`unavailable`，不是静默裸连）—— 主密钥轮换/密文损坏时降级成匿名裸连，投递还会「成功」 | 已覆盖：`SmtpChannelTransportTest`「主密钥缺失 → unavailable」「密文损坏 → unavailable」；`NotificationApiIntegrationTest.凭据落库是密文`（库里无明文 + 能解回原文） |
| 11 | ⚠️ **「绑定到已校验 IP 再连」**（用例 54 的强保证） | 需要自定义 `SocketFactory`/`ProxySelector` 并处理 TLS 的 SNI 与证书校验 | 本实现是「校验一次 + 立即请求」，**rebinding 窗口被压到最小但未消除** |
| 12 | ⚠️⚠️ **真实渠道的端到端投递**（EMAIL / WEBHOOK） | ✅ **阻塞已解除（O-49）**：`SmtpChannelTransport` 不再因「没有密钥库」fail-closed | ⚠️ 仍**未**对真实第三方服务验证（第 2 条不变）—— GreenMail 只证明**协议层**。⚠️ 真实 SMTP 服务的认证/限流/退信策略仍属未验证 |

> ⚠️ **第 1、2 条是本模块最大的未验证项** —— 「**通知真的能送到用户手上吗**」
> 在真实渠道上**从未被证明**。⚠️ **不要因为 GreenMail 全绿就当成已覆盖**：
> 它验证的是**协议层**（EHLO/MAIL/RCPT/DATA），不是**服务商的 API**。
>
> ⚠️ **第 3 条要写进交付说明** —— 它是**前提**（单实例），不是缺口；
> 但**多实例部署前必须先做分布式锁**，否则**会重复发信**。

---

## 九、⚠️ 本模块已知的「坑」（**逐条，供实现时对照**）

| # | 坑 | 判据 / 做法 |
|---|---|---|
| 1 | ⚠️⚠️ **库层 CHECK 管不了状态转换** | `03` §3.2 实测：`DELIVERED → SENDING` **能改成功**。**转换靠领域层**（用例 21）—— ⚠️ **不要为此写触发器**（会让状态机变成两份实现） |
| 2 | ⚠️ **`channels <@ ARRAY[...]::varchar(16)[]` 可用于 CHECK** | 已实测（`03` §3.3）；⚠️ **右边必须显式转型**，否则 `text[]` 与 `varchar[]` 类型不匹配 |
| 3 | ⚠️ **`config ?| ARRAY['password',...]` 可用于 CHECK** | 已实测；⚠️ 它是**库层**的闸，与用例 164 的**反射闸**是两层 |
| 4 | ⚠️ **「被偏好拦掉」的渠道要不要建投递行** | ✅ **2026-10-31 结案（O-50）**：**建**，单列终态 `SUPPRESSED` + `suppressed_reason`。原稿的「置 `DELIVERED` + 标记 suppressed」被否决 —— 那**说谎**（一行没发却记「已送达」），且与「真的送达了」在数据上无法区分。判据没变：**投递日志要回答「为什么没发」** |
| 5 | ⚠️ **`provider.send` 里读数据库**（用例 31） | ⚠️ 若 provider 桩与投递在同一事务里，会读到**未提交**的状态 —— **必须用独立事务/独立连接**，否则用例 31 是**假绿**（`MEMORY.md` 2.4 第 ① 条） |
| 6 | ⚠️ **`SENDING` 的回收阈值要大于最慢的 provider 超时** | 否则「正在发」的行会被回收 → **重复发送**（正是 D103 要避免的） |
| 7 | ⚠️ **审计里不写完整 Webhook URL** | URL 可能含 token（用例 59） |
| 8 | ⚠️ **重试不进审计** | 一次失败 3 次重试会留 4 条「某人发了通知」（`01` D106） |
| 9 | ⚠️ **`CONFIRMATION_REQUIRED` 复用 Core** | 不要新造（`MEMORY.md` 4.7） |
| 10 | ⚠️ **授权检查早于参数解析** | 无 `provider:manage` 时缺 `confirmed` → 应是 **403 不是 428**（用例 139，`MEMORY.md` 2.19） |
| 11 | ⚠️ **收件箱无权限点 ⇒ 越权风险全压在 `recipient_user_id` 上** | 用例 95–99 是**唯一**的防线（`04` §1.1 的代价） |
| 12 | ⚠️ **`Notification` 与 `NotificationDelivery` 的写入者不同** | 前者在请求事务里，后者在定时任务里 —— **不要合并成一个聚合**（`02` §1.1） |
| 13 | ⚠️ **`V2000` 尚未在真实库应用** | 实现第一步是应用它并**重跑 §4.1**（`03` §一） |

---

## 十、下一步

1. **本稿待你确认** —— 特别是：
   - **§八 第 1/2/3 条未覆盖项**（真实渠道 / 多实例）；
   - ~~**§九 第 4 条**（被偏好拦掉的渠道要不要建投递行）~~ —— ✅ **2026-10-31 已结案（O-50）**；
   - **§九 第 6 条**（`SENDING` 回收阈值与 provider 超时的关系）。
2. ⚠️ **至此 M20 的 9 份设计文档全部完成** → 可以进入实现阶段：
   `V2000` 应用 → 后端（domain → port → persistence → api → application → adapter）
   → 前端 → 测试。
3. ⚠️ **实现前必须先解决**：`05` 的三处 M03 权限点注册（否则**六个管理端点全 403**，
   与 M19 踩过的同一个坑，`MEMORY.md` 2.22）。

> ⚠️ **本稿只定测试计划，不含测试代码**。⚠️ 用例编号是**计划**，
> 实现后必须回写「每条用例落在哪个文件」—— 那是 `MEMORY.md` **2.16** 的第三种审计。
