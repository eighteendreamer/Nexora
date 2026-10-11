# Nexora_Monitor　M12　模块设计

> 承接 `00-scope.md`（**两处决策独立编号**，不要混用：`00` 是 D1–D10，本稿从 D101 起）。
> 依据：实施文档 §22 / §34 / §42 / §59 / §40、`ROADMAP.md` §4.2、
> 既有模块（**尤其 M10 Server 的观测表与 M20 Notification 的出站闸门**）的成例。

---

## 一、模块结构（包布局）

```text
com.nexora.monitor
├── api/                              ⚠️ 对外唯一契约（@NamedInterface("api")）
│   ├── package-info.java             必须声明 @NamedInterface("api")
│   ├── MonitorFacade.java            被 M18 Report 用：取某服务器的聚合指标
│   └── MetricQuery.java              入参（serverId + 时间范围 + 档位）
├── domain/                           ⚠️ 不依赖 Spring、不依赖任何 SDK
│   ├── model/                        Probe / ProbeTarget / ProbeResult /
│   │                                 AlertRule / Alert / MetricBucket
│   ├── repository/                   仓储接口（**全部带 tenantId**）
│   ├── service/                      纯规则：AlertStateMachine / ProbeOutcomePolicy
│   └── port/                         ⭐ MetricQueryPort（**D101 的落点**）/
│                                     ProbeTransport / AlertNotifier
├── application/                      编排 + 事务
│   ├── MetricRollupService.java      四档聚合（**幂等 upsert**）
│   ├── ProbeRunService.java          跑一次探测
│   └── AlertEvaluationService.java   规则求值 + 状态机推进
├── adapter/
│   ├── input/web/                    控制器 + DTO
│   └── output/
│       ├── persistence/              MyBatis-Flex 仓储实现（schema = observability）
│       ├── metric/                   ⭐ MetricQueryPort 的实现（**读 M10 的样本**）
│       ├── probe/                    HTTP / TCP 探测（⚠️ 复用 Core 的出站地址策略）
│       └── alert/                    告警 → M20 的投递适配器
└── infrastructure/                   定时任务（聚合 + 探测 + 求值）
```

⚠️ **`domain/port/MetricQueryPort` 是本模块最重要的一个端口**（见 D101）：
它把「指标从哪来」这个**会变的事实**关在一个接口后面。

---

## 二、决策

### 2.1 D101　⭐ **读路径收敛在 `MetricQueryPort` 后面**（`00` D2 的落点）

**问题**：`00-scope` D2 定了「第一阶段不引入 Prometheus」，
但**将来可能引入**（§22 的「技术」列了它）。若领域层与前端**直接依赖样本表的形状**，
将来换数据源就是一次**跨层重写**。

**做法**：领域层只认识 `MetricQueryPort`，它回答的是**已经降维过的问题**：

```java
public interface MetricQueryPort {
    /** 取某个服务器在 [from, to) 内的聚合序列（已按档位聚合）。 */
    List<MetricPoint> series(long tenantId, long serverId, MetricKind kind,
                             Instant from, Instant to, Granularity granularity);
}
```

⚠️ **判据：端口要回答「调用方的问题」，不是「数据源的表结构」**
（`MEMORY.md` 4.17：端口要把「世界的复杂性」收敛成**一种**形状）。
因此**没有** `selectSamplesBetween(...)` 这种把表结构泄漏出去的签名。

### 2.2 D102　⭐ **聚合任务：<u>一个</u>，四档一起算**（不是四个任务）

**依据**：M20 的 D108「定时任务：一个，不是三个」——同一形态。

**理由（三条）**：
1. 四个档位**读的是同一份原始样本** → 一个任务扫一次，比四个任务各扫一次省；
2. **四个任务的启动顺序无法保证** → `5m` 可能先于 `raw` 跑完，于是 `5m` 读到**不完整**的 raw；
3. ⚠️ **`@EnableScheduling` 必须自己声明**（`MEMORY.md` 2.21 第 ④ 条：
   用「别人声明的开关」时，那个开关不在了会**静默停止** —— 症状是曲线**不再更新**，而不报错）。

### 2.3 D103　⭐ **聚合是「补算」，不是「实时」** —— 幂等 + 回看窗口

**问题**：定时任务会**漏跑**（应用重启、部署、异常）。若聚合只算「刚刚过去的那一分钟」，
那么**漏掉的那一段永远是空的** —— 而曲线上的「空」与「没采到」**看起来一样**
（`MEMORY.md` 5.11 的同族判据）。

**做法**：
- **按 bucket 幂等 upsert**（唯一键 `(server_id, granularity, bucket_start)`）；
- **回看窗口**：每次跑都重算最近 **N 个 bucket**（N ≥ 3），把漏掉的补上；
- ⚠️ **补算必须是幂等的** —— 重算同一个 bucket 要得到同一个值（聚合是**纯函数**）。

⚠️ **不能靠「记一个 last_run_at」**：那是一个**会被写坏的状态**，
而写坏之后的表现是「某些 bucket 永远不补」，**不报错**。

### 2.4 D104　⚠️ **速率差分的三个边界**（`00` D7 的落点）

`net_json.rxBytes/txBytes` 是**累计计数**（自开机起），速率必须**差分**。三个边界逐条：

| # | 边界 | 处置 |
|---|---|---|
| 1 | **第一个点没有前驱** | ⚠️ **该点的速率是「未知」**（`null`），**不是 0** —— 与 M10 的「采不到写 NULL」同一条判据 |
| 2 | **计数器回绕 / 重启归零** | 差分为**负** → **丢弃该点**（`null`），**不是取绝对值**（取绝对值会画出一个巨大的假尖峰） |
| 3 | **采样间隔不均匀**（心跳漂移、漏采） | 速率 = Δ值 / **Δ实际时间**，**不是**除以「期望的 60 秒」 |

⚠️ **第 3 条还有个副作用**：若两个相邻样本的时间差**过大**（比如中间漏了 10 分钟），
那个速率**在统计上没意义** → 超过阈值时同样置 `null`。

### 2.5 D105　✅ **出站地址策略已上提到 Core**（**2026-10-11 已执行**，`ROADMAP` TD-12）

> ✅ **结论**：`OutboundAddressPolicy` + `HostResolver` + `SystemHostResolver`
> 已在 **`com.nexora.core.common.net`**；M20 的 Webhook 出站改为直接依赖 Core。
> **本模块的探测直接复用，不再自建。**
> ⚠️ 上提时**连 `HostResolver` 一起** —— 它的 javadoc 里带着一条安全要求
> （「域名**只解析一次**，且连接用**已校验的那个 IP**」），各写一份会让第二份**丢掉它**。
> ⚠️ **探针已验证**：改坏 Core 的策略 → **M20 的 transport 用例红**（证明真的在委托）。
>
> **以下是当时的论证（保留，因为它解释了「为什么当时 package-private 是对的」）。**

**已核实的事实**：

| 事实 | 位置 |
|---|---|
| M20 有完整的 SSRF 出站地址策略（8 类被拒段 + IPv4-mapped 绕过路径） | `Nexora_Notification/adapter/output/sender/OutboundAddressPolicy.java` |
| ⚠️ 它是 **`final class`（package-private）**，且注释写明「它**不是**领域概念，暴露它会让调用方以为它是值对象」 | 同上 |
| **M12 的「探测」也要打<u>用户给的</u> URL / 主机**（`00` D3） | 本稿 §1.2 |

→ ⚠️⚠️ **若不处理，M12 会写出第二份出站地址策略** ——
而这是 `AGENTS.md` 硬约束「**同一规则只能有一个可信实现**」的直接违反。

**处置（与 TD-1 同一手法，`MEMORY.md` 1.8）**：

- 把**纯判定部分**（「这个已解析的 IP 能不能连」）上提到
  **`Nexora_Core/common/net/OutboundAddressPolicy`**（**public**）；
- M20 与 M12 各留一个**薄的适配**（M20 保留它自己的错误码与 `HostResolver`）；
- ⚠️ **DNS 解析仍留在各模块**（`HostResolver` 是**可注入的桩点**，M20 的测试靠它脱离网络）。

⚠️ **为什么判定是纯函数**：它不查 DNS，只回答「这个 IP 能不能连」→
可以**完全脱离网络**测试（`MEMORY.md` 2.7 第 ③ 条）。

⚠️ **这是本模块对已交付模块的第 2 处改动**（第 1 处是 `00` D4/D5），**需你拍板**（见 §四）。

### 2.6 D106　⚠️ **探测：独立调度 + 独立超时预算**（不能拖垮聚合）

**问题**：探测是**出站 I/O**（HTTP/TCP），会慢、会挂。
若与聚合任务共用线程池，**一个卡住的探测会拖住聚合** →
症状是「曲线停更」，而根因在探测。

**做法**：
- **独立的调度器与线程池**（`@Qualifier` 区分 —— `MEMORY.md` 7.2「同一上下文多个 `Executor` bean」）；
- **每个探测有硬超时**，且**总预算**有上限（一批探测不能无限跑）；
- ⚠️ **探测失败是「结果」不是「异常」**（`MEMORY.md` 4.17：端口的失败用**返回值**表达）——
  「连不上」正是探测**要测的东西**，它不该让任务失败。

### 2.7 D107　⚠️ **告警状态机：四态 + 去抖 + 沉默**（Spug 模型的落位）

```text
OK ──(连续 N 次不满足)──▶ PENDING ──(继续不满足)──▶ FIRING ──(恢复)──▶ RESOLVED
 ▲                            │                                          │
 └──────(中途恢复：撤销)───────┘                                          │
 └──────────────────────(RESOLVED → OK)──────────────────────────────────┘
```

| 概念 | 落位 | 参考 |
|---|---|---|
| **去抖**（连续 N 次才告警） | `PENDING` 态的计数（`consecutive_failures`） | Spug「报警阈值」 |
| **沉默**（相同事件周期内只报一次） | `Alert.silenced_until` | Spug「通道沉默」 |
| **恢复通知** | `FIRING → RESOLVED` 也发一条（**带故障持续时间**） | Spug「告警与恢复」 |
| ⚠️ **两类事件都记入历史** | `alert` 表的**状态迁移**（不是只记「当前状态」） | Spug「报警历史」 |

⚠️ **「自转换」是这里最容易漏的非法边**（`MEMORY.md` 5.10）：
`PENDING → PENDING`（连续不满足的第 2..N 次）**是合法的**，而
`FIRING → FIRING`（沉默期内又满足）**也是合法的** —— 因此**不能**照抄别的状态机的「禁止自转换」，
必须**逐个写出来**并各配一个用例。

### 2.8 D108　⚠️ **告警与 M20 的接线：先登记模板 + 显式确认**（不能只发事件）

**问题（`MEMORY.md` 2.21 第 ② 条的正面命中）**：若本模块「发一个 `AlertFired` 事件就完事」，
而 M20 侧**还没有对应的模板** → 事件发了、**影响 0 行**、**不报错**。

**做法（两条，缺一不可）**：
1. **本模块必须在启用规则前，确保模板存在**（走 M20 的 `api` 登记，或要求运维先配）；
2. **告警的投递是「显式确认」而不是「订阅」** —— 因为**关联键（模板码）由本模块产生**，
   而「订阅的前提是消费方已持有能关联的键」（`MEMORY.md` 2.21 第 ② 条末）。

⚠️ **载荷要带足以让订阅方<u>不误判</u>的字段**（`MEMORY.md` 4.13）：
`severity` / `probeName` / `target` / `failureCount` / **`startedAt`（恢复通知要算持续时间）**。

### 2.9 D109　**幂等：同一 `(server_id, granularity, bucket_start)` 只能有一行**

唯一约束**同时防两件事**：聚合任务重跑、两个实例同时跑（第一阶段单实例，但**约束不该依赖这个前提**）。

⚠️ **判据：幂等靠「唯一约束 + upsert」，不靠「只跑一次」**（`MEMORY.md` 4.15 的同族）。

### 2.10 D110　⚠️ **降级矩阵**（`00` 的依赖挂掉时）

| 依赖 | 挂掉时 | 依据 |
|---|---|---|
| **M10 的样本读不到** | 曲线**显示「数据不可用」**，**不是画成 0**；聚合任务**跳过**（不写 0） | 「未知 ≠ 否」（M10 的同一判据） |
| **M20 发不出通知** | 告警**照常进历史**，标记「通知未送达」；⚠️ **不阻断状态机推进** | 「读可降级、写必须失败」的**边界**：告警状态是**事实**，通知是**投递** |
| **探测目标不可达** | 那是**探测结果**，不是系统故障 | D106 |
| **M04 配置读不到** | 用**默认值**并**记 WARN**（不能静默用默认值） | `MEMORY.md` 5.7 |

### 2.11 D111　**`api` 与 `events` 两个包都必须有 `@NamedInterface`**

⚠️ 与 M20 的 D109 同一形态。⚠️ **事件包尤其**：`@NamedInterface("events")` 是**订阅的前提**，
而**没有订阅方时不会被任何测试发现**（`MEMORY.md` 2.21 第 ① 条）→ **建包时就加**。

---

## 三、与其它模块的边界

### 3.1 本模块依赖谁

| 依赖 | 通道 | ⚠️ 注意 |
|---|---|---|
| **M10 Server** | `api` 的 Facade | ⚠️ **不直接查 `infra.server_metric_sample`** —— 即使同库（`00` §5.3） |
| **M11 Resource** | `api` 的 Facade | 容器清单（**容器指标来源待定**，`00` D5） |
| **M20 Notification** | `api` + 事件 | D108 |
| **M04 System** | `api` 的 Facade | 租户级配置（保留期/阈值/频率） |
| **Nexora_Core** | 直接依赖 | `OutboundAddressPolicy`（D105 上提后）、`NexoraException`、分页、租户上下文 |

### 3.2 谁依赖本模块

**M18 Report**（后续）—— 经 `api/MonitorFacade`。
⚠️ **M13 Log 不依赖本模块**（`ROADMAP` §4.2：观测与数据访问**互相独立**）。

### 3.3 ⚠️ 本模块**改动**已交付模块的地方（**逐条，与 `00` §八 对齐**）

| # | 模块 | 改什么 | 是否阻塞开工 |
|---|---|---|---|
| 1 | **M10 Server** | 扩采集（IO / Packet / TCP / Process）—— **`00` D4 选 A 时** | ⚠️ **是**（不解决则 4 项指标做不成） |
| 2 | **M11 Resource** | 采集容器指标 —— **`00` D5 选 D 时** | ⚠️ **是**（不解决则容器监控整块做不成） |
| 3 | **Nexora_Core** | 上提 `OutboundAddressPolicy` —— **D105** | ⚠️ **是**（不解决则会造出第二份实现） |
| 4 | **M03 IAM** | 注册权限点（**四处**，`MEMORY.md` 4.11） | 交付时 |

⚠️ **前 3 条都是「改已交付模块」** —— 与 M20 的「不改任何已交付模块」形成对照，
因此**必须逐条拍板**，不能默认动手（`00` §九）。

---

## 四、需同步修改的其它模块（**本模块自己不改，先登记**）

| # | 模块 | 改什么 |
|---|---|---|
| 1 | **实施文档 §22** | 回写「技术」清单（Prometheus/Alertmanager 的处置）+ 补 3 条路由（`00` §1.5） |
| 2 | **实施文档 §34** | 若 Network/Traffic 定为**标签**，回写 §34 |
| 3 | **`ROADMAP.md` §5.5** | 新增一条技术债：**出站地址策略跨模块重复**（D105；与 TD-1 同族） |

---

## 五、判定实验的结果（**2026-10-11 已执行 2 个，1 个待做**）

**方法**：读源码 + 只读查本机库（`nexora_e2e` / `nexora`）。**未改动任何代码。**

### ✅ 实验 2：`disk_json` / `net_json` 的**实际形状**

| 结论 | 证据 |
|---|---|
| 它们是 **JSON 数组**（不是对象） | `ServerHeartbeatTask:271-272`：`jsonMapper.writeValueAsString(metrics.disks())` —— 序列化的是 `List<DiskUsage>` |
| 元素形状 = **record 分量名**（无 `@JsonProperty`） | `HostMetrics.DiskUsage(String mount, Long totalKb, Long usedKb)` / `NetworkUsage(String iface, Long rxBytes, Long txBytes)`；类里**没有任何 `@Json*` 注解** |
| ⚠️⚠️ **这两个形状<u>从未被任何测试断言过</u>** | 在 `Nexora_Server/src/test` 与 `Nexora_App/src/test` 里 grep `"mount"` / `"iface"` / `"rxBytes"` → **0 命中** |

⚠️⚠️ **第 3 条是一个真实缺口**：`disk_json` / `net_json` 是**跨模块契约**
（M12 要 `jsonb_array_elements` 展开它），而它**没有守卫**——
M10 一旦把 `totalKb` 改名（或加一个派生 getter，见 `MEMORY.md` 5.7），
**M12 的解析会静默返回空数组**，而两边**都不会报错**。
→ **已登记**（`00-scope` §八 第 6 条）。

### ✅ 实验 3：M10 的心跳任务**有没有产生过真实样本**

| 结论 | 证据 |
|---|---|
| ⚠️ **本地两个库里都是 0 行，且 `infra.server` 也是 0 行** | `SELECT count(*) FROM infra.server_metric_sample` → `nexora_e2e`: 0、`nexora`: 0；`infra.server` 同为 0 |
| 采集周期 = **`nexora.server.heartbeat.interval-seconds`（默认 60s）**，用 `fixedDelay` 而非 `fixedRate` | `ServerHeartbeatTask:117-118`；注释写明「`fixedRate` 在上一轮未结束时**会并发起下一轮**」 |

⚠️⚠️ **直接后果（技能 §四 第 ① 条）**：
**集成测试的外部依赖只能<u>自己造</u>** ——
不能假设「库里有真实样本」。做法：集成测试**直接往 `infra.server_metric_sample` 插合成样本**
（这同时意味着**本模块的集成测试依赖 M10 的表结构**，而按 `00` §5.3 应当走 M10 的 `api` ——
⚠️ **这两条有张力，见下**）。

> ⚠️ **一处需要拍板的张力**：`00` §5.3 定了「不直接查 M10 的表，必须经 `api`」。
> 而集成测试要造样本，最直接的方式是**直接插表**。
> 建议：**测试里直插**（测试不是生产代码），但**必须在测试类里写明理由**，
> 且**生产代码的读路径一律走 `api`**。→ 已列入 `00` §九。

### ⏳ 实验 1：聚合 SQL 在 100 万行样本上的性能（**待做**）

**为什么必须先做**：若 `date_trunc` + `GROUP BY` + `jsonb_array_elements` 扫不动，
**聚合策略要换**（例如在 raw 落库时就把 bucket 序号算好）—— 这是**会推翻设计**的一件事。

**做法**：**脱离框架**做一个单文件（`MEMORY.md` 2.7 第 ② 条），
用 100 万行合成数据灌进**临时表**再计时。⚠️ **等 D4 定下来再做**（列的形状会变）。

---

## 六、下一步

1. **先定 `00-scope` §九 的 5 条**（其中 D4 / D5 / D105 三条**不解决不能开工**）；
2. 执行 §五 的 3 个判定实验；
3. 写 `02-domain-model.md` → `09-test-plan.md`。
