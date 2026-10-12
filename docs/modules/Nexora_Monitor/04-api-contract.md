# Nexora_Monitor　M12　API 契约

> 承接 `00-scope.md`（D1–D10）、`01-module-design.md`（D101–D111）、`02-domain-model.md`、`03-database-design.md`。
> 依据：实施文档 §22（业务）/ §34（页面）/ §42（展示档位）/ §44（API 通用约定）。
> ⚠️ 页面与端点的**权威来源是 §34**（`00-scope` §1.5）。

---

## 一、通用约定（§44 的落点）

| 项 | 约定 |
|---|---|
| 前缀 | `/api/v1/monitor`（**统一前缀**，不做 `monitor-<资源>` 的散落命名） |
| 信封 | `Result<T>`（`{code, message, data, traceId}`）—— **平台统一，本模块不另造** |
| 新建 | **`201 Created`**（端点 6 / 14）—— ⚠️ 平台约定，M03 / M06 / M07 / M08 契约逐字如此。**2026-10-12 实测补**：本模块此前返回 200（漏加 `@ResponseStatus`），与约定不符，已对齐 |
| 分页 | `PageResult<T>`（`{records, page, pageSize, total}`）—— ⚠️ 不是 `PageSlice`（内部类型） |
| 租户 | 从**服务端上下文**取，**不接受客户端传 `tenantId`** |
| 鉴权 | 走平台的权限拦截器（`@RequiresPermission`） |
| 高危 | 走 `CommandSupport.requireConfirmed`（缺 `confirmed` → **428 `CONFIRMATION_REQUIRED`**） |
| 乐观锁 | 走 `version`；冲突 → **409 `MONITOR_VERSION_CONFLICT`** |
| 时间 | ⚠️ **一律 `timestamptz` 的 ISO-8601 带偏移**（`2026-10-11T04:05:00Z`）—— 不带偏移会让「哪个时区的 12:05」**没有唯一答案** |

### 1.0 ⚠️ **租户 0（平台）不能用监控** —— 与 M19/M20 同一条设计

`tenant_id > 0` 由**聚合构造器 + 库层 CHECK** 共同要求（`03-database-design` §三）。
→ 租户 0 调任何写端点会得到 **4xx**，而**这是设计**，不是缺陷。
⚠️ 与 M19/M20 的区别：本模块的**读**端点也要求 `tenantId > 0`
（监控数据**天然按租户隔离**，没有「平台级公共监控」这个概念）。

### 1.1 ⚠️ **没有「收件箱」那类固有能力端点**

与 M20 不同：本模块**没有**「登录用户天然可用」的端点 ——
监控的**每一个**读端点都要 `monitor:view`。
⚠️ **理由**：M20 的收件箱是「**我自己的**通知」（每个登录用户都有）；
而监控数据是「**租户的**服务器状态」—— 租户**有理由**决定谁能看。

---

## 二、端点清单（**15 个**）

### 2.1 指标（读，**4 个**）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 1 | `GET` | `/monitor/overview` | `monitor:view` | 总览：各服务器**当前值** + 未恢复告警数 |
| 2 | `GET` | `/monitor/servers/{serverId}/metrics` | `monitor:view` | 指标**序列**（见 §3.1 的参数） |
| 3 | `GET` | `/monitor/servers/{serverId}/latest` | `monitor:view` | 该服务器**最新一份**样本（原样，**不聚合**） |
| 4 | `GET` | `/monitor/metric-kinds` | `monitor:view` | ⚠️ **可选的指标清单 + 每个的单位与聚合方式**（前端**不硬编码**） |

⚠️ **端点 4 为什么必须存在**：`MetricKind` 的**取值、单位、聚合方式**（仪表 vs 计数器）
是本模块的**领域知识**（`02-domain-model` §7.1）。
若前端硬编码一份，则**加一个指标要改两处**（`MEMORY.md` 1.8）。
⚠️ 它同时是**前端图表配置的唯一来源**（哪个指标用哪种 y 轴、要不要算速率）。

### 2.2 探测项（**4 个**）

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 5 | `GET` | `/monitor/probes` | `monitor:view` | | 列表 |
| 6 | `POST` | `/monitor/probes` | `monitor:probe:manage` | **是** | 新建 |
| 7 | `PATCH` | `/monitor/probes/{id}` | `monitor:probe:manage` | **是** | 更新（含 `enabled` 停用） |
| 8 | `POST` | `/monitor/probes/{id}/run` | `monitor:probe:manage` | **是** | **立即探测一次**（动作，见 §3.3） |

⚠️ **为什么 `probe:manage` 是高危**（两个理由，缺一不可）：
1. 它让平台**出站请求用户给的地址** —— 这是 SSRF 面（虽然 `OutboundAddressPolicy` 拦着，
   但「谁能发起出站请求」本身是要**收紧**的能力）；
2. 探测本身是**对目标的一次访问**（可能被目标方视为扫描）。

⚠️ **端点 8 归 `probe:manage` 而不是 `view`** —— 它与 6/7 是**同一类动作**
（都是「让平台去访问一个地址」）。⚠️ 只读用户**不能**触发出站请求。

⚠️ **没有 `DELETE`** —— 用 `enabled = false` 停用（`02-domain-model` §3.1；
与 M20 的 `04` §六 同一条判据：删除会让历史行的引用悬空）。

⚠️ **`kind` 不可修改**（`Probe` 类注释逐字：「要换类型 = 新建探测 + 停用旧的」）——
请求里改 `kind` 会得到 **400 `MONITOR_PROBE_KIND_IMMUTABLE`**：
**显式拒绝**，不是静默忽略（⚠️ 2026-10-12 联调实测：此前实现会收下 `kind` 却丢掉它，
并用**旧 kind** 校验新 target，报出「探测 URL 语法非法」这种**指向错误方向**的消息）。

### 2.3 探测记录（**1 个**）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 9 | `GET` | `/monitor/probes/{id}/results` | `monitor:view` | 探测记录（分页，倒序） |

### 2.4 告警（**3 个**）

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 10 | `GET` | `/monitor/alerts` | `monitor:view` | | 列表（可按 `state` / `severity` 过滤） |
| 11 | `POST` | `/monitor/alerts/{id}/silence` | `monitor:alert:handle` | | **静默**（带 `minutes`，见 §3.4） |
| 12 | `POST` | `/monitor/alerts/{id}/ack` | `monitor:alert:handle` | | **确认**（见 §3.4） |

⚠️ **11/12 用 `POST` 而不是 `PATCH`**：它们是**动作**（与 M20 的 `/read` 同一形态），
且**不改资源本身的可编辑字段**。

### 2.5 告警规则（**2 个**）

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 13 | `GET` | `/monitor/rules` | `monitor:view` | | 列表 |
| 14 | `POST` | `/monitor/rules` | `monitor:rule:manage` | **是** | 新建 |
| — | `PATCH` | `/monitor/rules/{id}` | `monitor:rule:manage` | **是** | 更新（含 `enabled`） |

⚠️ **上表把 14 与 PATCH 合并计数**（§二 的「15 个」= 15 个路径）；
⚠️ **`rule:manage` 是高危**：改一条规则会**静默改变告警行为** ——
「以为它在盯着」而实际没有，是**最坏的一类错误**。

### 2.6 容器（**1 个**，2026-10-12 随 `00-scope` D5 补）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 15 | `GET` | `/monitor/servers/{serverId}/containers` | `monitor:view` | 该服务器上容器的**实时**指标（cAdvisor；**不落库**） |

⚠️ **它是本模块<u>唯一</u>「实时抓取」的读端点**：每次调用实时去目标机的
cAdvisor 抓**两次**（CPU / 网络 / IO 是累计计数器，算速率要两个抓取点）——
一次调用约 2 秒；目标不可达时等待到超时。

⚠️⚠️ **「采不到」是 200 + `degradations`，不是 4xx/5xx** ——
没人部署 cAdvisor 是**完全正常的状态**；报错误码会让页面上
「未部署 cAdvisor」与「接口坏了」**无法区分**。降级记录的
`impact = MONITOR_CADVISOR_UNAVAILABLE`（**稳定标识**，前端按它决定提示形态；
`dependency = cadvisor`，`hint` 里含服务器名与失败原因码）。

⚠️ **服务器不存在 = 404 `MONITOR_SERVER_NOT_FOUND`** —— 与指标 / 最新样本端点**刻意不同**：
那两个对未知 `serverId` 返回「空」（把问题转给 M10 的样本表，「没有样本」是合法结果）；
而容器指标**必须先取到服务器的 `host`** 才能去抓 cAdvisor ——
服务器不存在时**连尝试都无法开始**（请求的问题 → 404）。

⚠️ **速率字段为 `null` = 「不可得」，不是 0**（第二个抓取点缺样本 / **计数器重置** /
第二次抓取失败）—— 前端**必须**渲染成「—」，**不许补 0**
（补 0 = 把「采不到」说成「容器空闲」）。

⚠️ **`cpuPercent` 是单核百分比**（与 `docker stats` 同口径）——多核容器可超 100%。

响应（`data` 部分；空列表 + 降级 或 有容器 + 无降级）：

```json
{
  "containers": [
    {
      "containerId": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      "name": "web-1",
      "image": "nginx:1.27",
      "cpuPercent": 12.5,
      "memoryUsedBytes": 52428800,
      "memoryLimitBytes": null,
      "networkRxBytesPerSecond": 330.0,
      "networkTxBytesPerSecond": 120.0,
      "diskReadBytesPerSecond": 0.0,
      "diskWriteBytesPerSecond": null,
      "restartCount": 0
    }
  ]
}
```

⚠️ `memoryLimitBytes: null` 可能是「未设上限」或「不得而知」（cAdvisor 用 int64 哨兵表示无上限）；
`restartCount: 0` 是**真实值**（cAdvisor 仅 > 0 时输出 `restartcount` 标签，缺标签 = 0 次）。

---

## 三、请求与响应形状（关键端点）

### 3.1 端点 2：指标序列（**参数最多，也最容易做错**）

```http
GET /api/v1/monitor/servers/7/metrics
    ?kind=CPU_USAGE
    &dimension=/data            # 可选：仅「按挂载点 / 网卡 / 设备」的指标需要
    &from=2026-10-10T04:00:00Z
    &to=2026-10-11T04:00:00Z
    &maxPoints=500              # 可选：默认 500，上限 2000
```

**响应**：

```json
{
  "code": 0,
  "data": {
    "kind": "CPU_USAGE",
    "unit": "%",
    "aggregation": "GAUGE",
    "granularity": "M5",
    "points": [
      { "bucketStart": "2026-10-10T04:00:00Z", "avg": 12.34, "min": 10.0, "max": 15.0, "sampleCount": 5 },
      { "bucketStart": "2026-10-10T04:05:00Z", "avg": null,  "min": null, "max": null, "sampleCount": 0 }
    ]
  }
}
```

⚠️⚠️ **三个必须写进契约的点**：

| # | 点 | 为什么 |
|---|---|---|
| 1 | **`avg` / `min` / `max` 可以为 `null`** | 「窗口内没有样本」—— 前端必须画**断点**，**不是 0**（`02-domain-model` §6.1） |
| 2 | **响应里回显 `granularity`** | ⚠️ 服务端**按 `maxPoints` 选档**，客户端必须知道**它拿到的是哪一档** —— 否则「同样的曲线为什么点数不同」无法解释 |
| 3 | **`aggregation` 回显 `GAUGE` / `COUNTER`** | ⚠️ 计数器的值是**速率**（已差分），前端**不能**再对它做「累计」类处理 |

⚠️ **`maxPoints` 而不是 `granularity` 作为主参数**：让客户端说「我要多少个点」，
**服务端选档**（`02-domain-model` §7.3）—— 否则客户端要自己知道
「过去 24h 该用哪一档」，而那是**服务端的领域知识**。
⚠️ **`granularity` 也接受**（作为高级参数），但**不能同时给两个**（同时给 → 400）。

### 3.2 端点 1：总览

```json
{
  "code": 0,
  "data": {
    "servers": [
      { "serverId": 7, "name": "prod-web-01", "online": true,
        "metrics": { "CPU_USAGE": 12.34, "MEMORY_AVAILABLE": 5242880 },
        "sampledAt": "2026-10-11T04:04:59Z" }
    ],
    "alertCounts": { "FIRING": 2, "PENDING": 1, "RESOLVED": 3 }
  }
}
```

⚠️ **`online` 来自 M10**（心跳判定），**不是**本模块算的（`00-scope` D10）。
⚠️ **`metrics` 里的值可以为 `null`**（同 §3.1 的第 1 点）。
⚠️ **`sampledAt` 是「这份数据有多新」的唯一依据** —— 前端必须显示它，
否则「曲线不动」与「数据停了」分不清。

### 3.3 端点 8：立即探测一次

```http
POST /api/v1/monitor/probes/34/run
{ "confirmed": true }
```

**响应（⚠️ 200，即使探测失败）**：

```json
{
  "code": 0,
  "data": {
    "success": false,
    "latencyMs": 5000,
    "statusCode": null,
    "failureReason": "TIMEOUT"
  }
}
```

⚠️⚠️ **「探测失败」返回 <u>200</u> 而不是 4xx** ——
**「连不上」正是这个端点要测的东西**（`MEMORY.md` 4.17：端口的失败用**返回值**表达）。
若返回 4xx，调用方**分不清**「我的请求有问题」与「目标不通」。

⚠️ **它仍然记一条 `probe_result`**（与定时探测**同一条路径**）——
否则「手动测通了、定时还是失败」会**查不出原因**。

### 3.4 端点 11/12：静默与确认

```http
POST /api/v1/monitor/alerts/99/silence   { "minutes": 60 }
POST /api/v1/monitor/alerts/99/ack
```

| 动作 | 语义 | ⚠️ 与另一个的区别 |
|---|---|---|
| **静默** | **一段时间内不再通知**（`silencedUntil = now + minutes`） | 它**改变通知行为** |
| **确认** | 「我看到了」（记 `acknowledgedAt` / `acknowledgedBy`） | ⚠️ 它**不改变通知行为** —— 沉默期外仍会通知 |

⚠️⚠️ **两者刻意分开**：把它们合成一个「已处理」会让
「我看到了但还没修」**静默地停止后续通知** —— 而那正是**漏掉告警**的常见原因。

---

## 四、错误码清单（**`MonitorErrorCode`，20 个**）

> ⚠️ 与 M20 同一条纪律：**不复用平台错误码去表达「方向不对」的语义**
> （`MEMORY.md` 4.5）。⚠️ 也**不新造**平台已有的（`CONFIRMATION_REQUIRED` 走平台）。

| # | 码 | HTTP | 触发 |
|---|---|---|---|
| 1 | `MONITOR_PROBE_NOT_FOUND` | 404 | 探测项不存在（或不属于本租户） |
| 2 | `MONITOR_PROBE_TARGET_INVALID` | 400 | 目标形状非法（URL / `host:port`） |
| 3 | `MONITOR_PROBE_INTERVAL_INVALID` | 400 | 间隔不在 [10, 3600] |
| 4 | `MONITOR_PROBE_TIMEOUT_INVALID` | 400 | 超时 ≥ 间隔（`02` §3.2 第 3 条） |
| 5 | `MONITOR_PROBE_THRESHOLD_INVALID` | 400 | 阈值不在 [1, 10] |
| 6 | `MONITOR_PROBE_SERVER_REQUIRED` | 400 | `TCP`/`PORT` 缺 `serverId` |
| 7 | `MONITOR_PROBE_TARGET_DUPLICATE` | 409 | 同租户 + 同类型 + 同目标已存在 |
| 8 | `MONITOR_PROBE_TARGET_BLOCKED` | 400 | ⚠️ 目标解析到内网 / 回环（`OutboundAddressPolicy`） |
| 9 | `MONITOR_RULE_NOT_FOUND` | 404 | 规则不存在 |
| 10 | `MONITOR_RULE_NAME_DUPLICATE` | 409 | 规则名重复 |
| 11 | `MONITOR_RULE_SOURCE_MISMATCH` | 400 | `source` 与字段**不恰好匹配**（`02` §4.2 第 1 条） |
| 12 | `MONITOR_RULE_CHANNEL_INVALID` | 400 | 渠道为空 / 重复 / 取值不在 M20 的枚举内 |
| 13 | `MONITOR_RULE_COMPARATOR_INVALID` | 400 | 比较符与指标不相容 |
| 14 | `MONITOR_SEVERITY_INVALID` | 400 | 级别不在 `{WARNING, CRITICAL}` |
| 15 | `MONITOR_ALERT_NOT_FOUND` | 404 | 告警不存在 |
| 16 | `MONITOR_ALERT_STATE_INVALID` | 409 | 状态机不允许的流转（`02` §5.2 的 4 条非法边） |
| 17 | `MONITOR_METRIC_QUERY_INVALID` | 400 | `kind` 未知 / `dimension` 不适用 / `maxPoints` 与 `granularity` **同时给** / 时间范围非法 |
| 18 | `MONITOR_VERSION_CONFLICT` | 409 | 乐观锁 |
| 19 | `MONITOR_PROBE_KIND_IMMUTABLE` | 400 | ⚠️ 修改探测类型（`kind` 不可变 —— **显式拒绝**；2026-10-12 联调补） |
| 20 | `MONITOR_SERVER_NOT_FOUND` | 404 | ⚠️ 服务器不存在或不属于本租户（容器端点的前置；**与指标端点刻意不同** —— 见 §2.6） |

⚠️ **HTTP 状态的选取原则**（与 M20 一致）：400 = 请求本身不合法；
404 = 不存在**或不属于本租户**（**刻意不区分**）；409 = 状态冲突。

### 4.1 ⚠️ **不做成错误码的三件事**（容易想当然）

| 情形 | 处置 | 为什么 |
|---|---|---|
| **探测连不上 / 超时 / DNS 失败** | ✅ **不是错误码**，是 `probe_result` 的 `failureReason` | 「连不上」是**被测的事实**，不是「请求不合法」 |
| **查询的窗口内没有数据** | ✅ **不是错误码**，返回 `points: []` 或 `avg: null` | 「没有数据」是**正常结果** —— 报 404 会让前端把它当异常 |
| **cAdvisor 不可达 / 未部署** | ✅ **不是错误码**，是 `degradations`（`impact = MONITOR_CADVISOR_UNAVAILABLE`） | 没人部署 cAdvisor 是**正常状态** —— 报错误码会让「没部署」与「接口坏了」不可区分（§2.6） |

---

## 五、与前端页面的对应（§34 的 8 项）

| §34 项 | 端点 | 说明 |
|---|---|---|
| Overview | 1 | |
| Server Metrics | 2 / 3 / 4 | |
| Network（**标签**） | 2（`kind` = `NETWORK_*`） | ⚠️ 不新增页面（`00-scope` §1.5） |
| Traffic（**标签**） | 2（`kind` = `NETWORK_*` / `TCP_CONNECTIONS`） | ⚠️ §42 的展示档位挂在**这里** |
| Applications | 5–9 | 探测项 + 记录 |
| **Containers** | **15**（§2.6） | ✅ 来源已定（cAdvisor，D5）；**后端已就绪**，⚠️ **前端页面待做**（`00-scope` §9.5） |
| Alerts | 10–12 | |
| Rules | 13–14 | |

---

## 六、下一步

1. ⚠️ **前端 `/monitor/containers` 页面**（后端已就绪 —— `00-scope` §9.5 第 1 条）；
2. ⚠️ 容器监控的其余登记项（housekeeping 调大时的速率偏差 / 每服务器端口 / 与 M11 清单合并）——
   逐条见 `00-scope` §9.5。
