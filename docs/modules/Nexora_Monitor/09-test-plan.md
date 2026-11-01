# Nexora_Monitor　M12　测试计划

> 承接前八份。依据：§47（开发顺序）/ §49（测试要求）/ `02-domain-model.md`（状态机与不变式）/
> `03-database-design.md`（库层 CHECK，**已在临时 schema 实测 27 条插入**）/
> `04-api-contract.md`（14 端点 + 18 错误码）/ `05-permission-matrix.md`（4 权限点）/
> `06-event-contract.md`（0 事件）/ `07-ui-pages.md`（6 页面）/ `08-reference-projects.md`。
>
> ⚠️ **用例编号从 <u>300</u> 起** —— 它是一份**跨模块共享**的编号池
> （实测：M07 到 299、M10 到 257、M09 到 259、M11 到 229、M08 到 245、M20 到 199）。

---

## 一、⚠️ 本模块的测试重心：**不是 CRUD，是「计数器语义 + 时间桶 + 出站探测 + 去抖」**

M20 的重心是「幂等 + 隔离 + SSRF」。本模块**读的是别人的表**（M10 的样本），
**自己产生的数据只有两种**：聚合桶与探测记录。因此重心**完全不同**：

| 重心 | 为什么 | 用例区间 |
|---|---|---|
| **① ⚠️⚠️ 速率差分（计数器语义）** | ⚠️ **对累计值直接求平均会得到「单调增长的平均累计字节数」，而曲线<u>看起来完全正常</u>** —— 这是本模块**独有**的一类错误 | 300–315 |
| **② ⚠️⚠️ 时间桶对齐** | ⚠️ 实测出的 PG 陷阱：`extract(minute …)` 依赖会话时区（`03-database-design` §3.2） | 359–368 |
| **③ ⚠️⚠️ 「未知 ≠ 否」在聚合层** | 空桶必须是 `null` **不是 0** —— 否则「一台死掉的机器看起来 CPU 空闲」 | 300–315 / 376–400 |
| **④ ⚠️ 出站探测的 SSRF** | 探测打的是**用户给的地址**；策略在 Core，⚠️ **本模块要证明「真的调用了它」** | 346–358 |
| **⑤ ⚠️ 告警状态机的去抖与<u>自转换</u>** | ⚠️ 自转换的合法性**与 M20 相反**（`PENDING`/`FIRING` 允许，`RESOLVED` 不允许） | 316–330 |
| **⑥ 库层的形状不变式** | 只有**真插一条**才暴露（`MEMORY.md` 3.4）；⚠️ **已预实测 27 条** | 376–400 |
| **⑦ 租户隔离** | 监控数据**天然按租户隔离**，而读端点也要 `monitor:view` | 401–410 |

> ⚠️ **重心①是本模块<u>独有</u>的** —— M06–M20 都没有「累计计数器」这种数据类型。
> ⚠️ 而它**不报错**：一条错误实现画出来的曲线**看起来完全正常**（只是斜着涨）。

---

## 二、真实样本（**本机实测，2026-10-11**）

### 2.1 ⭐ 格式全部实测（本机 `bigdata-major` 容器就是 Linux）

| 文件 | 实测输出 | 用途 |
|---|---|---|
| `/proc/loadavg` | `0.16 0.27 0.22 **1/1420** 23341` | ⚠️ 第 4 字段 = `running/total`（**进程数的来源**） |
| `/proc/net/dev` | `eth0: 229595794 **460780** ... 1055162301 **445339** ...` | ⚠️ 第 2 列 = rx packets、第 10 列 = tx packets |
| `/proc/diskstats` | `8 0 sda 1291 447 **424490** 813 0 0 0 **0** 0 312 813 ...`（**20 列**） | ⚠️ `[2]` 设备名、`[5]` 读扇区、`[9]` 写扇区 |

### 2.2 ⚠️⚠️ 本机**没有 `ss`**、只有 `netstat`

```
$ command -v ss      → （空）
$ command -v netstat → /usr/bin/netstat
```

→ ⚠️ **采集脚本必须两种都兜**（`V1004` 已实现），而**测试必须覆盖「两种都没有」**
（那时必须得到 `null` 而**不是 0** —— 用例 349）。

### 2.3 ⚠️⚠️ 集成测试的**外部依赖**：**M10 从未跑过心跳**（实测）

| 查询 | 结果 |
|---|---|
| `SELECT count(*) FROM infra.server_metric_sample`（`nexora_e2e` / `nexora`） | **0** |
| `SELECT count(*) FROM infra.server`（同上） | **0** |

→ ⚠️ **不能假设「库里有真实样本」** —— 集成测试**必须自己造**：
**直接往 `infra.server_metric_sample` 插合成样本**。
⚠️ 这与 `00-scope` §5.3（「不直接查 M10 的表，必须经 `api`」）**有张力**，
处置：**测试里直插**（测试不是生产代码），且**在测试类里写明理由**；
**生产代码的读路径一律走 `api`**（已列入 `00-scope` §九 待确认）。

### 2.4 ✅ 聚合 SQL 的性能（**2026-10-11 已实测**）—— 结论：**性能不是问题**

100 万行 / 456 MB 的真实 SQL 实测（`01-module-design` §五 实验 1）：

| 场景 | 耗时 |
|---|---|
| 标量仪表 M5（100 万行 → 20 万桶） | **2.06 s** |
| jsonb 展开 + LAG 差分（同量级） | **3.98 s** |
| ⭐ **稳态**（只算最近 15 分钟） | ⭐ **10.6 ms** |
| H1 从 raw / 从 M5 加权卷 | 873 ms / 474 ms（**逐行一致**） |

⚠️ **但本实验<u>推翻了一处</u>**：**跨档卷上去必须<u>加权</u>** ——
`avg(avg)` 实测得到 **55.00**，而加权是 **19.00**（差近 3 倍，而两条曲线看起来都正常）。
→ 用例 316 已补。

---

## 三、单元测试（用例 300–375）

### 3.1 ⚠️⚠️ `MetricAggregator`：**计数器必须先差分**（用例 300–315）⭐ 本模块独有

| # | 用例 | 期望 |
|---|---|---|
| 300 | 仪表指标（CPU）直接聚合 | `avg` / `min` / `max` 正确 |
| 301 | **计数器指标（网络字节）先差分再聚合** | ⚠️ 结果是**速率**（B/s），**不是**「平均累计字节数」 |
| 302 | ⚠️⚠️ **反例：对计数器直接求平均** | 断言**不等于**那个值 —— ⚠️ **让「错误实现」明确地红**（否则它会绿着上线） |
| 303 | **窗口内第一个点没有前驱** | 该点速率 = **`null`**（不是 0） |
| 304 | **计数器回绕 / 重启归零**（差分为负） | 丢弃该点（`null`），**不是取绝对值** |
| 305 | ⚠️ **反例：取绝对值** | 断言**没有**出现那个巨大的假尖峰 |
| 306 | **采样间隔不均匀** | 速率 = Δ值 / **Δ实际时间**（不是除以「期望的 60 秒」） |
| 307 | **Δt 过大**（中间漏采 10 分钟） | 该点 = `null` |
| 308 | **窗口内一个样本都没有** | `sampleCount = 0` 且三个值**全 `null`** |
| 309 | **窗口内样本全是 `null`**（采不到） | `sampleCount > 0` 而三个值**全 `null`** |
| 310 | ⚠️ **反例：把 `null` 当 0** | 断言 `avg` **是 `null` 而不是 0** |
| 311 | **窗口内样本都是 0**（真的空闲） | `avg = 0`（⚠️ 与 309 **必须区分得开**） |
| 312 | 三档聚合的**边界对齐**（M5 的 12:00–12:05 落一个桶） | 桶起点 = `12:00` |
| 313 | ⚠️ **跨档一致性**：同一段数据在 M5 与 H1 上的均值 | 一致（差在允许误差内） |
| 314 | **按 `dimension` 分开聚合**（`/` 与 `/data` 两个挂载点） | 各成一个序列，**不混** |
| 315 | ⚠️ **反例：把不同 dimension 混在一起** | 断言两个序列**不相等** |
| 316 | ⚠️⚠️ **跨档卷上去必须<u>加权</u>**：两个样本数不等的桶 `(100.0, 1)` + `(10.0, 9)` | `H1` 的值 = **19.00**（不是 55.00） |
| 317 | ⚠️⚠️ **反例：`avg(value_avg)`** | 断言它得到 **55.00** → 证明不加权是错的 |
| 318 | ⚠️ **`min` / `max` 可以直接卷**（`min(min)` = `min`） | 与从 raw 算一致 |
| 319 | ⚠️ **「从 raw 算」与「从 M5 加权卷」逐行一致** | 最大差 = 0（**实测 16 800 行全一致**） |

### 3.2 ⚠️ `AlertState` 状态机（用例 316–330）

⚠️ **13 条转换逐条**（`02-domain-model` §5.2）—— 其中 **3 条自转换**是**合法**的：

| # | 从 → 到 | 期望 |
|---|---|---|
| 316 | `OK → PENDING` | ✅ |
| 317 | `PENDING → OK`（去抖窗口内恢复） | ✅ |
| 318 | ⚠️ **`PENDING → PENDING`** | ✅ **合法**（连续不满足的第 2..N−1 次） |
| 319 | `PENDING → FIRING` | ✅ |
| 320 | ⚠️ **`FIRING → FIRING`** | ✅ **合法**（沉默期内刷新状态） |
| 321 | `FIRING → RESOLVED` | ✅ |
| 322 | `RESOLVED → OK` | ✅ |
| 323 | `RESOLVED → PENDING` | ✅ |
| 324 | ⚠️ **`OK → FIRING`** | ❌ **非法**（必须经 `PENDING`） |
| 325 | ⚠️ **`FIRING → OK`** | ❌ **非法**（必须先到 `RESOLVED`，否则**恢复通知发不出去**） |
| 326 | ⚠️ **`FIRING → PENDING`** | ❌ 非法 |
| 327 | ⚠️ **`RESOLVED → FIRING`** | ❌ 非法 |
| 328 | ⚠️ **`RESOLVED → RESOLVED`** | ❌ **非法**（与 318/320 **刻意相反**） |
| 329 | ⚠️⚠️ **与 M20 的对照**：`NotificationStatus` **禁止**自转换，本模块 **`PENDING`/`FIRING` 允许** | ⚠️ 断言两个状态机的**自转换集合不同**（防「照抄 M20」） |
| 330 | ⚠️ **`consecutiveBreaches` 是持久证据**：状态从 `FIRING` 回退后仍能判断「曾经开始过」 | 断言读的是**列**，不是「当前状态 + 时间戳」推断 |

### 3.3 不变式（用例 331–345）

| # | 用例 | 期望 |
|---|---|---|
| 331 | `Probe`：`timeoutMillis >= intervalSeconds × 1000` | ❌ 抛异常 |
| 332 | `Probe`：`intervalSeconds` 越界（9 / 3601） | ❌ |
| 333 | `Probe`：`failureThreshold` 越界（0 / 11） | ❌ |
| 334 | `Probe`：`TCP` 缺 `serverId` | ❌ |
| 335 | `Probe`：`HTTP` 可以没有 `serverId` | ✅ |
| 336 | ⚠️ `ProbeTarget`：`HttpProbeTarget` 与 `SocketProbeTarget` **是两个值对象** | ⚠️ 断言**类不同**（防「合并成一个」） |
| 337 | `SocketProbeTarget`：端口 0 / 65536 | ❌ |
| 338 | `AlertRule`：`METRIC` 带 `probeId` | ❌ |
| 339 | `AlertRule`：`METRIC` 缺 `comparator` / `threshold` | ❌ |
| 340 | `AlertRule`：`PROBE` 带 `metricKind` | ❌ |
| 341 | ⚠️ `AlertRule`：**渠道重复** | ❌（⚠️ **库层拦不住** —— 用例 399 的对照） |
| 342 | `AlertRule`：渠道为空 | ❌ |
| 343 | `AlertRule`：`comparator` 与 `metricKind` 不相容（`!=`） | ❌ |
| 344 | `AlertRule`：`severity` 不在 `{WARNING, CRITICAL}` | ❌ |
| 345 | ⚠️ **`MetricKind` 恰好是那 15 个**（`01`/`02` §7.1，⚠️ 原文写「10 个」是 **D4 扩采集前的旧数**） | ⚠️ **「恰好」而不是「包含」** |

### 3.4 ⚠️ 出站探测（用例 346–358）—— **复用 Core 的策略，但要证明「真的调了」**

| # | 用例 | 期望 |
|---|---|---|
| 346 | 目标解析到 `127.0.0.1` | ❌ 被拒（**不发出站请求**） |
| 347 | 目标解析到 `169.254.169.254`（云元数据） | ❌ |
| 348 | `::ffff:127.0.0.1`（IPv4-mapped） | ❌ |
| 349 | ⚠️⚠️ **「一条公网 + 一条内网」** | ❌ **全部结果都要校验** |
| 350 | ⚠️ **域名只解析<u>一次</u>**（计数 resolver） | 断言解析次数 == 1 |
| 351 | ⚠️ **连接用的是<u>已校验</u>的那个 IP** | 断言（防「校验 A、连 B」） |
| 352 | ⚠️⚠️ **探针：把 Core 的策略改成恒 `false`** | ⚠️ **本模块的用例必须变红**（证明**真的在委托**，`MEMORY.md` 2.15） |
| 353 | HTTP 探测：2xx | `success = true` |
| 354 | HTTP 探测：5xx | `success = false` + `failureReason` |
| 355 | HTTP 探测：**超时** | `success = false`，且**在超时内返回** |
| 356 | ⚠️ **DNS 失败是「结果」不是「异常穿出」** | `failureReason = DNS_FAILED`，方法**正常返回** |
| 357 | TCP 探测：端口不通 | `success = false`（**不是异常**） |
| 358 | ⚠️ **探测失败也记一条 `probe_result`** | 断言仓储被调用 |

### 3.5 桶对齐与选档（用例 359–368）

| # | 用例 | 期望 |
|---|---|---|
| 359 | ⚠️⚠️ **桶对齐用 `epoch` 取模**（不是 `extract(minute …)`） | 断言**三个时区下结果相同**（`03-database-design` §3.2 的实测） |
| 360 | ⚠️ **反例：用 `extract(minute …)` 的实现** | 断言在 `Asia/Kathmandu` 下**会不同** → 证明它**不可用** |
| 361 | 选档：24h + `maxPoints=500` | → `M5`（288 个点） |
| 362 | 选档：7d + `maxPoints=500` | → `H1` |
| 363 | 选档：30d + `maxPoints=500` | → `H1` 或 `D1`（按实现，断言**是两者之一**） |
| 364 | ⚠️ **`maxPoints` 与 `granularity` 同时给** | ❌ 400 |
| 365 | `maxPoints` 越界（0 / 2001） | ❌ 400 |
| 366 | `from >= to` | ❌ 400 |
| 367 | ⚠️ **响应里回显 `granularity`** | 断言字段存在且与服务端选的一致 |
| 368 | ⚠️ **响应里回显 `aggregation`** | 计数器指标回显 `COUNTER` |

### 3.6 `MetricCatalog`（用例 369–375）

| # | 用例 | 期望 |
|---|---|---|
| 369 | ⚠️ **每个 `MetricKind` 都有对应的 M10 采集列** | 逐条断言（`01`/`02` §7.1 的映射表） |
| 370 | ⚠️ **每个 `MetricKind` 都标了 `GAUGE` / `COUNTER`** | 无遗漏 |
| 371 | ⚠️ **`COUNTER` 恰好是网络字节·包数与磁盘 IO** | ⚠️ **「恰好」** |
| 372 | 每个 `MetricKind` 都有单位 | 无空 |
| 373 | ⚠️ **`MetricKind` 与 `granularity` 的组合**：RAW 不在 rollup 里 | 断言 rollup 只接受 `M5`/`H1`/`D1` |
| 374 | 按 `dimension` 分类：哪些指标需要 dimension | 断言**需要**的是挂载点/网卡/设备三类 |
| 375 | ⚠️ **前端 `metric-kinds` 端点的响应恰好覆盖全部 `MetricKind`** | 集合相等 |

### 3.7 ⚠️ 保留期配置与清理循环（用例 516–521，**2026-10-12 补**，`00-scope` D9）

> ⚠️ **编号接全文件的末尾（516 起），不重排既有编号** ——
> 重排会让代码注释与文档里的「`09` 用例 xxx」引用**全部失效**
> （例：`02` §6.1 引「用例 309/310」、`02` §6.2 引「用例 316–319」）。

| # | 用例 | 期望 |
|---|---|---|
| 516 | 三档未配置 → 缺省（30 / 180 / 730） | `MonitorSettingsTest` |
| 517 | ⚠️⚠️ **危险值（0 / 负数）→ 夹回缺省** | ⚠️ 0 天保留期 = 一次删空且**不可逆**；断言**不按 0 执行** |
| 518 | 租户覆盖优先，且**每档读自己的键** | 键拼错会静默回落（逐键 `verify`） |
| 519 | M04 不可用 → 缺省值 + **不抛** | 清理绝不因「配置读不到」而停摆 |
| 520 | ⭐ 清理循环：逐租户 × 逐档，cutoff 用**各自**的保留期 | ⚠️ 断言**两个租户的 cutoff 具体值**（只看「调了 6 次」在「共用一份保留期」的实现下同样会绿） |
| 521 | 没有租户数据 → 0 次删除（空转不是错误） | `never()` |

### 3.8 ⚠️ 容器监控（用例 526–541，**2026-10-12 补**，`00-scope` D5）

> ⚠️ **编号接全文件的末尾，不重排既有编号**（同 §3.7 的说明）。

| # | 用例 | 期望 |
|---|---|---|
| 526 | 解析器：只保留带 `image` 的容器序列 | 机器根（`id="/"`）被排除（`PrometheusTextParserTest`） |
| 527 | 解析器：从 cgroup 名提取 64 位十六进制容器 id | 提取不到为 `null`（`/user.slice/...`） |
| 528 | ⚠️ 计数器多序列**求和**（多网卡 / 多设备） | `interface` / `device` 维度的序列相加 |
| 529 | ⚠️ 重启次数：标签在 = 值；**缺 = 0（真实值）**；坏值 = 0 | `container_label_restartcount`（cAdvisor 只在 > 0 时输出） |
| 530 | 内存：无上限哨兵（int64 附近）→ `null`；正常上限 → 原值 | 与「未设上限」语义对齐 |
| 531 | ⚠️ 标签值里的转义（引号 / 逗号 / 花括号）不破坏后续解析 | `image` 仍能解析出来 |
| 532 | 坏输入不炸：注释 / 空行 / `NaN` / 语法坏行跳过 | 只剩合法行 |
| — | （辅助）非 cAdvisor 文本由 `sawCadvisorFamily` 识别 | 「没有容器」与「端点不是 cAdvisor」分得开 |
| 533 | ⭐ 适配器：两次抓取算速率 | ⚠️ 断言**比值**（Δt 是真实墙钟）；重置 → `null`；新容器 → 速率 `null` |
| 534 | ⚠️ 第二次抓取失败 → 降级：仪表保留、速率全 `null` | 「读可降级」 |
| 535 | ⚠️ 端点不是 cAdvisor → `NOT_CADVISOR`，且**不再抓第二次** | 与「没有容器」分开 |
| 536 | 非 200 → 失败（状态码进原因码） | `HTTP_500` |
| 537 | ⚠️⚠️ 3xx **不跟随重定向** —— 目标地址从未被请求 | `HTTP_302` + 路径只碰过 `/metrics` |
| 538 | 连不上 → `CONNECT_REFUSED`（且不超时挂住） | 端口占后放 |
| 539 | ⚠️ 服务器不存在 → 404 `MONITOR_SERVER_NOT_FOUND` | **不是**降级、不是空列表 |
| 540 | cAdvisor 不可达 → 200 降级：空列表 + **稳定标识**的降级记录 | `impact = MONITOR_CADVISOR_UNAVAILABLE` |
| 541 | 可达 → 容器原样返回；⚠️ 端点 = 服务器 host + **租户配置**端口 | 端口用非缺省值（硬编码 8080 会红） |

---

## 四、集成测试（用例 376–455）

### 4.1 ⚠️⚠️ 库层的形状不变式（用例 376–400）—— **必须「真插一条」**

> ⚠️ **本组已<u>预先实测</u>**：`03-database-design` 的 5 张表在临时 schema 里做了
> **27 条插入**（合法 9 / 非法 18），每条非法插入都被**正确的**约束拒掉。
> ⚠️ **下面是把它们变成永久用例**。

| # | 用例 | 期望 |
|---|---|---|
| 376 | 合法 M5 桶（`bucket_start` 对齐） | ✅ 成功 |
| 377 | ⚠️ **未对齐的 M5 桶**（`04:07:00`） | ❌ `ck_rollup_bucket_aligned` |
| 378 | ⚠️⚠️ **重复插同一个桶**（`dimension = ''`） | ❌ `uk_rollup`（⚠️ **证明空串去重生效**） |
| 379 | ⚠️⚠️ **反例：把 `dimension` 写成可空** | ❌ 断言**会重复插入成功** → 证明「可空列进唯一索引去重失效」（`03` §3.3） |
| 380 | `sample_count = 0` 且三个值**全 `null`** | ✅（合法空桶） |
| 381 | `sample_count = 0` 但 `value_avg = 5` | ❌ `ck_rollup_empty_bucket` |
| 382 | ⚠️ **`sample_count = 3` 但三个值全 `null`** | ✅ **成功**（⚠️ **单向**约束 —— 「采了 3 次但一次也没读到」是**合法**状态；`03` §3.1 已于 2026-10-11 更正） |
| 383 | `value_min > value_max` | ❌ `ck_rollup_min_le_max` |
| 384 | `tenant_id = 0` | ❌ |
| 385 | `granularity = 'RAW'` | ❌ `ck_rollup_granularity` |
| 386 | 合法 HTTP 探测（`server_id` 为 `null`） | ✅ |
| 387 | ⚠️⚠️ **重复同一个 HTTP 目标**（`server_id` 都是 `null`） | ❌ `uk_probe_target`（⚠️ **证明 `COALESCE` 去重生效**） |
| 388 | `TCP` 但 `server_id` 为 `null` | ❌ `ck_probe_server_required` |
| 389 | `timeout_millis >= interval_seconds × 1000` | ❌ `ck_probe_timeout_lt_interval` |
| 390 | `probe_result`：`success = true` 却带 `failure_reason` | ❌ `ck_probe_result_shape` |
| 391 | `probe_result`：`success = false` 却无 `failure_reason` | ❌ 同上（**双向**） |
| 392 | `alert_rule`：`METRIC` 却带 `probe_id` | ❌ `ck_rule_source_fields` |
| 393 | `alert_rule`：`METRIC` 缺 `comparator` | ❌ 同上 |
| 394 | `alert_rule`：空渠道数组 | ❌ `ck_rule_channels_not_empty` |
| 395 | ⚠️ **`alert_rule`：重复渠道 `{EMAIL,EMAIL}`** | ⚠️ **库层<u>拦不住</u>** —— 如实断言「**插进去了**」（`03` §4.3 已实测） |
| 396 | `alert`：`FIRING` 但无 `started_at` | ❌ `ck_alert_state_shape` |
| 397 | ⚠️ **`alert`：`OK` 却带 `first_breach_at`** | ❌ 同上 |
| 398 | `alert`：`resolved_at < started_at` | ❌ `ck_alert_resolved_after_started` |
| 399 | ⚠️ **反例：`ck_rule_channels_no_dup` 能不能写出来** | ❌ **PG 报 `cannot use subquery in check constraint`**（⚠️ 断言这条限制，防后人再试） |
| 400 | **迁移真的跑过**（查 `flyway_schema_history` 的 `V1200`） | `success = true`（⚠️ **不是「Flyway 报成功」**，`MEMORY.md` 2.4） |

### 4.2 租户隔离（用例 401–410）

| # | 用例 | 期望 |
|---|---|---|
| 401 | 租户 A 查不到租户 B 的指标桶 | 空 |
| 402 | 租户 A 查不到租户 B 的探测项 | 404（**不区分「不存在」与「别人的」**） |
| 403 | 租户 A 查不到租户 B 的告警 | 404 |
| 404 | ⚠️ **`dimension` 相同但租户不同** | 互不可见 |
| 405 | ⚠️ **`uk_rollup` 不含 `tenant_id`？** | ⚠️ 断言**含**（否则跨租户的同一个 `serverId` 会撞） |
| 406 | 写端点不接受客户端传 `tenantId` | 传了被忽略（用服务端上下文） |
| 407 | ⚠️ **`monitor:view` 不足时读端点 403** | ✅ |
| 408 | ⚠️ **普通成员**（只有 `monitor:view`）调写端点 | 403 |
| 409 | ⚠️ **普通成员能读**（与 M20 的收件箱不同 —— `05` §2.2） | 200 |
| 410 | 平台管理员（租户 0） | ⚠️ 4xx（`04` §1.0：**这是设计**） |

### 4.3 ⭐ 聚合链路的端到端（用例 411–425）

| # | 用例 | 期望 |
|---|---|---|
| 411 | ⚠️⚠️ **插合成样本 → 跑聚合任务 → 查曲线** | 桶的值与手算一致（**这是本模块的核心闭环**） |
| 412 | ⚠️ **聚合任务重跑（幂等）** | 桶**不重复**、值不变 |
| 413 | ⚠️ **回看窗口补算**：先造 10 分钟前的样本，跑一次任务 | 那一段的桶**被补上** |
| 414 | ⚠️ **反例：只算「刚刚过去的一分钟」** | 断言「漏掉的那段是空的」→ 证明**回看窗口是必须的** |
| 415 | ⚠️ **窗口内全是 `null` 的样本** | 桶是 `null`（**不是 0**） |
| 416 | ⚠️ **窗口内没有任何样本** | `sample_count = 0` 且值为 `null` |
| 417 | ⚠️ **计数器：两轮样本 → 桶里是速率** | 与手算的 Δ/Δt 一致 |
| 418 | ⚠️ **计数器回绕**（第二个样本更小） | 该点 `null`，**不是**巨大的假尖峰 |
| 419 | ⚠️ **多 `dimension`**：两个挂载点 → 两个序列 | 各 1 条 |
| 420 | ⚠️ **三档一起算**（一个任务） | M5 / H1 / D1 都有 |
| 421 | ⚠️ **`granularity` 选择**（24h + maxPoints） | 返回 `M5` |
| 422 | ⚠️ **RAW 档直接读 M10 的表**（不经 rollup） | 与 `infra.server_metric_sample` 一致 |
| 423 | ⚠️ **`metric_rollup` 里**不存 raw**（`00-scope` D6） | 断言 `granularity` 里**没有** `RAW` |
| 424 | 清理：按保留期删（M5 30 天） | 超期行被删，未超期的**在** |
| 425 | ⚠️ **清理用 `make_interval`**（不拼字符串） | 断言 SQL 里**没有**字符串拼接 |

### 4.4 ⭐ 告警闭环（用例 426–440）

| # | 用例 | 期望 |
|---|---|---|
| 426 | ⚠️⚠️ **探测连续失败 N 次 → `FIRING` → 调 M20 → 记 `notifiedAt`** | 全链走通 |
| 427 | ⚠️ **未达阈值时不通知**（去抖） | `PENDING`，**没有**调用 M20 |
| 428 | ⚠️ **去抖窗口内恢复**（`PENDING → OK`） | **没有**通知 |
| 429 | ⚠️ **沉默期内重复触发** | 状态刷新，**不重复通知** |
| 430 | ⚠️ **沉默期外再次触发** | **通知** |
| 431 | ⚠️⚠️ **恢复时发恢复通知**（带持续时间） | `RESOLVED` + 载荷含 `durationSeconds` |
| 432 | ⚠️ **反例：`FIRING → OK` 直达** | ❌ **恢复通知发不出去** → 证明「必须经 `RESOLVED`」 |
| 433 | ⚠️ **确认（`ack`）不改变通知行为** | 沉默期外**仍会**通知 |
| 434 | ⚠️ **静默（`silence`）改变通知行为** | 沉默期内**不**通知 |
| 435 | ⚠️ **投递失败必须留痕迹**（`06` §3.3 第 2 条） | 断言有可查的记录 |
| 436 | ⚠️⚠️ **模板不存在时的行为**（`06` §3.3 第 1 条） | ⚠️ **必须能被发现**（不是「影响 0 行、不报错」） |
| 437 | 规则停用后不再求值 | 无新告警 |
| 438 | 告警状态与库层 CHECK 一致 | 每次迁移后 `alert` 行都合法 |
| 439 | ⚠️ **三个任务的顺序**：聚合 → 探测 → 求值（`06` §五） | 断言求值读到的是**本轮**的数据 |
| 440 | ⚠️ **反例：求值在聚合之前跑** | 断言它读到的是**上一轮**的值（证明顺序是必须的） |

#### ⚠️⚠️ 2026-11-01 补：O-59 之后，用例 436 的**前提变了**

O-59（`OPEN-DECISIONS`）让 M20 给每个租户**预置** `monitor.alert.fired` /
`monitor.alert.resolved` 两条工作流与两个模板 —— 于是「模板不存在」**不再是默认状态**。

| 变化 | 后果 |
|---|---|
| 用例 436「模板不存在时的行为」 | ⚠️ 现在的触发方式是**用户把工作流/模板停用**，不是「从没配过」。断言不变（必须能被发现），但**场景描述要改** |
| 用例 426「全链走通」 | ⚠️ **开箱就能走通** —— 这正是 O-59 要的结果。此前必须先手工配工作流，那一步不属于本模块 |

⚠️ **本模块与 M20 的字符串契约由 `Nexora_App` 的
`NotificationBootstrapContractTest` 跨模块守住**（3 项）：
1. M20 预置的 `eventCode` 必须与 `NotificationAlertNotifier.EVENT_ALERT_FIRED/RESOLVED` **逐字一致**；
2. M20 预置模板的**每个占位符**都必须由 `NotificationAlertNotifier#variablesOf` **真的产出**
   （多一个 ⇒ 渲染后残留 `${...}` ⇒ 发送 400）；
3. 两个预置模板必须说不同的话（防复制粘贴把「恢复」写成「触发」）。

⚠️ 这三条**只能**放在 `Nexora_App`：M12 依赖 M20，M20 反向引用会成环，
因此两侧各写一份字面量 —— **任何一侧写错，两边的单元测试都不会红**。

### 4.5 API 状态码（用例 441–455）—— 20 个错误码

| # | 用例 | 期望 |
|---|---|---|
| 441 | `MONITOR_PROBE_NOT_FOUND` | 404 |
| 442 | `MONITOR_PROBE_TARGET_INVALID` | 400 |
| 443 | `MONITOR_PROBE_TIMEOUT_INVALID` | 400 |
| 444 | `MONITOR_PROBE_SERVER_REQUIRED` | 400 |
| 445 | `MONITOR_PROBE_TARGET_DUPLICATE` | 409 |
| 446 | ⚠️ **`MONITOR_PROBE_TARGET_BLOCKED`**（内网目标） | 400 |
| 447 | `MONITOR_RULE_NOT_FOUND` / `MONITOR_RULE_NAME_DUPLICATE` | 404 / 409 |
| 448 | `MONITOR_RULE_SOURCE_MISMATCH` / `_CHANNEL_INVALID` / `_COMPARATOR_INVALID` | 400 |
| 449 | `MONITOR_SEVERITY_INVALID` | 400 |
| 450 | `MONITOR_ALERT_NOT_FOUND` / `MONITOR_ALERT_STATE_INVALID` | 404 / 409 |
| 451 | `MONITOR_METRIC_QUERY_INVALID` | 400 |
| 452 | `MONITOR_VERSION_CONFLICT` / ⚠️ **改探测类型**（`MONITOR_PROBE_KIND_IMMUTABLE`，2026-10-12 联调补） | 409 / 400 |
| 453 | ⚠️ **高危缺 `confirmed`** | **428 `CONFIRMATION_REQUIRED`**（平台码，**不新造**） |
| 454 | ⚠️ **端点 8（立即探测）即使失败也 200** | 200 + `success: false` |
| 455 | ⚠️ **异常路径断言「<u>不是</u> 500」** | `MEMORY.md` 4.6：`@ExceptionHandler(Exception.class)` 会吃掉本该专属处理的异常 |

### 4.6 ⭐ 保留期清理（**逐租户**，用例 522–525，**2026-10-12 补**，`00-scope` D9）

> ⚠️ **编号接全文件的末尾，不重排既有编号**（同 §3.7 的说明）。

| # | 用例 | 期望 |
|---|---|---|
| 522 | ⚠️⚠️ **只清本租户的过期行** | 另一个租户的**同类过期行不动** —— 旧的全删实现会返回 2，本用例把它钉红 |
| 523 | 未过期的行保留 | cutoff 是「现在 − 保留期」，不是「全删」 |
| 524 | ⚠️ **边界：`bucket_start` 恰好等于 cutoff 的行不删** | 严格 `<`（`MEMORY.md`：边界数据要真构成边界） |
| 525 | `findTenantIds`：去重、升序 | 同租户多行只出现一次 |

### 4.7 容器端点（**真实 HTTP 桩**，用例 542–544，**2026-10-12 补**）

> ⚠️ **编号接全文件的末尾，不重排既有编号**（同 §3.7 的说明）。

| # | 用例 | 期望 |
|---|---|---|
| 542 | ⚠️ 查**不存在服务器**的容器 → 404 `MONITOR_SERVER_NOT_FOUND` | **不是**空列表（与指标端点刻意不同） |
| 543 | ⭐ 可达（真实桩）：服务器行 → 配置端口 → 抓取 → 200 + 指标 | `containers[0]` 的字段与桩一致；**恰好抓两次**；无降级 |
| 544 | ⚠️ 不可达（端口没人监听）→ **200** + 空列表 + 降级 | `impact` / `dependency` 逐字段断言 |

⚠️ **542–544 的桩说明**：用 JDK 自带 `HttpServer` 起在 `127.0.0.1` 随机端口；
配置走**直插 SQL + 手动失效 Redis 缓存键**（模拟真实写路径的失效）——
⚠️ 直插若不失效缓存，第二次用例会**读到上一个用例的端口**（已实测过这个坑）。

---

## 五、架构测试（用例 456–470）

| # | 用例 | 期望 |
|---|---|---|
| 456 | `MonitorArchitectureTest`：领域层不依赖 Spring | ✅ |
| 457 | 领域层不依赖 `adapter` | ✅ |
| 458 | ⚠️ **本模块不直接依赖 M10 的 `adapter`**（只经 `api`） | ✅ |
| 459 | ⚠️ **`api` 包有 `@NamedInterface("api")`** | 读 `package-info.java` 断言那一行（`MEMORY.md` 2.18） |
| 460 | ⚠️ **`events` 包** —— ⚠️ 本模块**没有 events 包**（0 事件）→ 断言**不存在** | ✅ |
| 461 | `NexoraModulithTest`：本模块不依赖别的模块的非 `api` 类型 | ✅ |
| 462 | ⚠️ **每条 ArchUnit 规则配一条「非空守卫」** | 断言分析范围内本模块的类 > N（`MEMORY.md` 2.1） |
| 463 | ⚠️ **非空阈值不是「至少该有多少个」的规范** | 阈值取 10（不是 20） |
| 464 | ⚠️ **本模块复用 Core 的 `OutboundAddressPolicy`**（不自己写一份） | 断言**没有**同名的本模块类（TD-12 的守卫） |
| 465 | `RouteRegistrationTest`：14 个端点全部注册 | ⚠️ **恰好 14 条** |
| 466 | ⚠️ 路由**不以 `/api/v1` 开头**（前缀只有一处） | ✅ |
| 467 | 控制器不调控制器 | ✅（平台已有） |
| 468 | 控制器不依赖 Mapper | ✅（平台已有） |
| 469 | ⚠️ **本模块的类不在 `Nexora_Core` 的反向依赖里** | ✅（平台已有） |
| 470 | 服务类行数 ≤ 500（checkstyle） | ✅ |

---

## 六、守卫测试（用例 471–495）—— **回报最高的一组**

| # | 断言 | 落点 |
|---|---|---|
| 471 | `TENANT_MEMBER` 对 `monitor` **恰好**只有 `monitor:view` | 集合相等 —— 由 `IamPermissionCatalogTest.普通成员持有恰好那 16 个权限`（全集守卫，含 `monitor:view`）覆盖 |
| 472 | 不存在**四段**的 `monitor:*` | `IamPermissionCatalogTest.不存在四段的监控权限点`（2026-10-30 补）。⚠️ 无法做「加一个四段点」的红验证 —— `PermissionCode` 在构造期就拒绝，整个 Spring 上下文起不来（32 条全 ERROR）；因此它是**双保险**，真正挡住四段点的是编码约束 |
| 473 | ⚠️ `ORG_*` **一条** `monitor:*` 都没有（清单要加 `monitor:`） | `IamPermissionCatalogTest.企业级角色不持有任何系统管理权限` —— 排除清单已于 2026-10-12 补上 `monitor:`（该文件注释记着这是**第四次**踩「清单漏列」的坑） |
| 474 | `PLATFORM_ADMIN` 持有全部已注册的 `monitor:*` | 已有通用守卫 |
| 475 | ⚠️ `monitor:*` 的权限点**恰好是那 4 个** | `IamPermissionCatalogTest.监控权限点恰好四个`（2026-10-30 补；此前 M12 计划过但**从未落进代码**，抓到「`monitor:view` 被顶替」的是集成测试而非守卫） |
| 476 | ⚠️ `high_risk` **恰好**是 `probe:manage` 与 `rule:manage` | `IamPermissionCatalogTest.监控高危点恰好两个`（2026-10-30 补）。⚠️ `monitor:alert:handle` **刻意不是**高危 |
| 477 | 权限点描述不含 markdown 标记 | 已有通用守卫 |
| 478 | ⚠️ **错误码恰好是那 20 个** | `MonitorErrorCodeTest.exactlyTheTwentyContractCodes`（2026-10-30 新建；`containsExactlyElementsOf` 按 `04` §四 顺序逐条）+ `enumNameMatchesCode`（枚举名与 `code()` 逐字一致，防复制粘贴改错码）。⚠️ 变异：改错一个码字符串 → 478 与 479 同时红 |
| 479 | ⚠️ **错误码的 HTTP 状态与 `04` §四 一致** | `MonitorErrorCodeTest.httpStatusMatchesContract`（整张「码 → 状态」表比对 + 按 404/409 两类归纳）。⚠️ 变异：`ALERT_STATE_INVALID` 的 409 改 400 → 只有本行红 |
| 480 | ⚠️ **`MetricKind` 恰好 15 个**，且与 `04` 的 `metric-kinds` 响应一致 | `MonitorDomainInvariantsTest.345 exactlyFifteenKinds`（`containsExactly` 15 个）+ `MetricQueryServiceTest`（`metricKinds()` 条数 == `MetricKind.values().length`） |
| 481 | ⚠️ **`AlertState` 恰好 4 个** | `MonitorDomainInvariantsTest.alertStateClosedSet`（2026-10-30 补，`containsExactly` OK/PENDING/FIRING/RESOLVED）。⚠️ 与 M13 的两态**刻意不同** |
| 482 | ⚠️ **`ProbeKind` 恰好 3 个** | 同上 `probeKindClosedSet`（HTTP/TCP/PORT） |
| 483 | ⚠️ **`Granularity` 恰好 3 个**（`M5`/`H1`/`D1`，**不含 RAW**） | 同上 `granularityClosedSet` |
| 484 | ⚠️ **`AlertSeverity` 恰好 2 个** | 同上 `alertSeverityClosedSet`（WARNING/CRITICAL） |
| 485 | ⚠️ **`Comparator` 恰好 2 个**（`GT`/`LT`） | 既有 `MonitorDomainInvariantsTest.343 comparatorClosedSet` |
| 486 | ⚠️ **迁移目录里 `V1200` 是唯一的 `V12xx`** | 防「回填空号」（`ROADMAP` §5.2.1） |
| 487 | ⚠️ **已应用的迁移未被改动** | 校验和守卫 |
| 488 | ⚠️ **本模块没有 `events` 包**（0 事件） | 防「顺手加一个事件」 |
| 489 | ⚠️ **`ROADMAP` §5.2 自检第 3 条**：本模块**没有零调用方的领域方法** | 逐条 |
| 490 | ⚠️ **前端不硬编码后端错误消息**（O-33 守卫加 `MONITOR_` 前缀） | `error-message-parity.test.ts` |
| 491 | ⚠️ **前端不硬编码 `MetricKind` 清单**（来自 `metric-kinds` 端点） | 行为级由 507 覆盖：`ServerMetricsPage.test.tsx` 用**只存在于端点响应里**的 `GPU_UTIL` 证明图表选项来自端点 —— 页面若硬编码清单，`GPU_UTIL` 就不会出现。⚠️ **不另写源码扫描守卫**：`OverviewPage` 的 `OVERVIEW_METRICS`（4 个精选指标 + 中文标签）是**展示选集**不是「清单副本」，扫描会误报，而误报的守卫会被删掉 |
| 492 | ⚠️ **前端把 `null` 渲染成断点**（不是 0） | 组件测试 |
| 493 | ⚠️ **JSX 文本卫生** | 已有全仓守卫 |
| 494 | ⚠️ **`04` §二 的端点清单与 `RouteRegistrationTest` 的断言一致** | 集合相等 |
| 495 | ⚠️ **`03` 的库层约束清单与迁移文件一致** | 扫迁移文件里的 `CONSTRAINT` 名 |

### 6.1 ✅ 已落地：`MonitorEnumConsistencyTest`（21 项，2026-10-30）

**测试类不抄库层字面量，而是从迁移文件里解析出来比对。** 抄一份副本只能证明「我抄得对」。
本模块 **34 条唯一命名 `CHECK` 逐条被引用**（`grep` 反向核过，没有一条漏网）。

> 与用例 495 的关系：495 只断言「约束名集合一致」（少一个会红），本节断言
> 「**约束内容**与领域层同源」（改一处也会红）。两者是**两层**，缺一层有盲区。

| # | 用例 | 守的约束 |
|---|---|---|
| 1 | **★ 聚合档位与库层一致** | `ck_rollup_granularity` + `ck_rollup_bucket_aligned` 的三个模数 == `seconds()` |
| 2 | ★ 桶对齐与领域层一致 | 两侧边界 + `alignDown` 幂等 |
| 3 | **★★ 空桶形状是单向的** | `ck_rollup_empty_bucket` + 「有样本但三值全 NULL」必须被接受 |
| 4 | ★ 桶最小值不大于最大值 | `ck_rollup_min_le_max`（单边 NULL 时放行） |
| 5 | ★ 样本数非负 | `ck_rollup_count_non_negative` |
| 6 | ★ 维度形状与领域层一致 | 列宽 128、`null` → `''`、`needsDimension` **单侧** |
| 7 | ★ 探测类型与库层一致 | `ck_probe_kind` + `requiresServer()` 恰是「非 HTTP」+ 两处 server 约束 |
| 8 | **★★ 探测间隔与超时** | `ck_probe_interval` / `ck_probe_threshold` 的 `BETWEEN` 两侧边界 + `ck_probe_timeout_lt_interval` |
| 9 | ★ 探测结果形状是双向的 | `ck_probe_result_shape` 穷举 2×2 |
| 10 | ★ 探测耗时与失败原因长度 | `ck_probe_result_latency` + `varchar(64)` |
| 11 | ★ 规则枚举与库层一致 | `ck_rule_source` / `ck_rule_severity` / `ck_rule_comparator`（可空）+ `Comparator` 方向 |
| 12 | **★★ 规则条件字段与来源恰好匹配** | `ck_rule_source_fields` 穷举 2 来源 × 2 形态 + **领域层产出反查** |
| 13 | ★ 规则渠道非空且不重复 | `ck_rule_channels_not_empty` 用 `cardinality`；去重是**单侧** |
| 14 | ★ 连续触发次数与沉默期 | `ck_rule_breaches >= 1` / `ck_rule_silence >= 0`；上限只有领域层 |
| 15 | ★ 告警状态与库层一致 | `ck_alert_state` + 状态机 16 组合穷举（合法边 **8** 条） |
| 16 | **★★ 告警状态形状与库层一致** | `ck_alert_state_shape` 四分支穷举 2^3 + 真实 `transitionTo` |
| 17 | ★ 告警恢复不早于触发 | `ck_alert_resolved_after_started`（跨列，ORM 表达不了） |
| 18 | ★ 告警连续不满足次数非负 | `ck_alert_breaches` + `restore` 也校验形状 |
| 19 | ★ 告警对象键形状 | `varchar(64)` + `server:` / `probe:` 两种前缀 |
| 20 | ★ 租户与标识为正 | 五处 `tenant_id > 0` + 服务器 / 探测 / 规则标识 |
| 21 | ★ 唯一索引的 NULL 语义 | `dimension NOT NULL DEFAULT ''`、`COALESCE(server_id, 0)` 表达式索引 |

#### ★★ 用例 3：`ck_rollup_empty_bucket` 是**单向**的（设计稿原稿写反了）

`03-database-design` 的原稿写成**双向等值**：

```sql
(sample_count = 0) = (value_avg IS NULL AND value_min IS NULL AND value_max IS NULL)
```

它会禁掉 **「采了 3 次，但一次也没读到」** 这个**合法**状态 —— 而那正是
**「采不到」与「心跳没跑」唯一的区别**（本模块最重要的一条：**未知 ≠ 否**）。
迁移因此写成**单向**：`sample_count > 0 OR 三个值全 NULL`。

用例 3 做三件事，缺一条就会被改回去而没人发现：

1. 断言库层块**不含** `sample_count = 0`（双向等值的特征写法）；
2. 断言 `new MetricBucket(0, null, null, null, 3)` **被接受** ——「有样本没值」是合法的；
3. 断言 `new MetricBucket(0, 1, null, null, 0)` 被拒 —— 没样本却带着值。

> ⚠️ 只测第 3 条（「没样本却有值被拒」）的话，把约束改回双向**照样全绿** ——
> 变异 1 就是这条，它只在有第 1、2 条时才红。

#### ★ 用例 1：桶对齐必须用 **epoch 取模**

`extract(minute/hour/day …)` 被 PG 标成 `IMMUTABLE`（`CHECK` **不会**拒绝它），
但它的结果**依赖会话时区**（同一时刻 UTC→5 / Kolkata→35 / Kathmandu→50，而
`epoch % 300` 恒为 0）⇒ 于是**同一行「从一个连接插得进去、从另一个连接插不进去」**，
而两边都不报「约束有问题」。

用例 1 因此断言：块里只有 `extract(epoch FROM bucket_start)`、**不含** `extract(minute/hour/day`，
且三个档位的模数分别等于 `Granularity.seconds()`（300 / 3600 / 86400）。

#### ★ 用例 16：四分支穷举 + 真实状态机

四分支解析成 `Clause(required, forbidden)` → 穷举 `2^3 = 8` 种组合，断言每种状态放行的组合数
**恰好 `2^可选列数`**（OK / PENDING / FIRING 各 **1**，RESOLVED **2** —— 它刻意不约束
`first_breach_at`，因为恢复后「曾经第一次不满足」的时刻仍有意义）→ 再走**真实状态机**
`OK → PENDING → FIRING → RESOLVED → OK`，断言每一步产出的非空列都落在放行集合里，
最后断言回到 OK 时三个时刻**全部清空**。

> ⚠️ 我在这里写错过一次：先断言「合法边 **7** 条」，实际是 **8** 条
> （2 条自反：`PENDING→PENDING`、`FIRING→FIRING`；6 条跨状态）。
> 穷举断言把这条事实错误抓了出来 —— 它同时验证了「代码」与「我记忆里的规则」。

#### ⚠️ 用例 12 的教训：**计数断言抓不到「换了哪一列」**

首轮变异 9 把 `ck_rule_source_fields` 的 METRIC 分支从
`threshold IS NOT NULL AND probe_id IS NULL` 改成 `... AND probe_id IS NOT NULL`
（即「两种字段都填」被允许）—— 结果**全绿**：

- 放行组合数仍是 **1**（`2^0`），计数断言看不出「必填列换了一个」；
- 领域层的 METRIC 规则字段集合是写死的常量断言，与解析出的子句**没有交叉**。

修法：把领域层**真实产出**的字段集合拿去与解析出的子句比对（`assertRuleAccepted`：
`present ⊇ required` 且 `present ∩ forbidden = ∅`）。修好后变异 9 与**反向对照** 22
（PROBE 分支不再要求 `probe_id`）各 1 红。

> **判据：计数类断言只能发现「放行的数量变了」，发现不了「换了哪一列」。**
> 形状约束的守卫必须**两侧对齐**：库层解析出的子句 ↔ 领域层真实产出的那一行。

#### ⚠️ 四处「库层管不了」或**刻意单侧** —— 如实登记，不编假守卫

| 事 | 为什么库层管不了 | 落点 |
|---|---|---|
| `channels` 元素**去重** | PG 不许在 `CHECK` 里写子查询 | `AlertRule.normalizeChannels`（用例 13 反向断言「库层若开始去重就改双向」） |
| `dimension` 与 `metric_kind` 的「该有就有」 | `''` 是合法值，库层拦不住 | `MetricRollup#dimensionMatchesKind`（用例 6） |
| `consecutive_breaches` 是**持久证据** | 「曾经离开过某个状态」不能由当前状态推出 | 领域层读写（用例 15/18） |
| 沉默期上限 **10080** 分钟 | 库层只有 `>= 0` | `Alert.MAX_SILENCE_MINUTES`（用例 14 反向断言库层无上限） |

#### 变异验证：22 次，22 红

| # | 变异 | 红 |
|---|---|---|
| 1 | `V1200` 空桶改回**双向等值** | 1 |
| 2 | `V1200` M5 模数 300→600 | 1 |
| 3 | `V1200` 改用 `extract(minute …)`（时区依赖） | 1 |
| 4 | `V1200` 档位少 `D1` | 1 |
| 5 | `V1200` 探测类型多一个 `UDP` | 1 |
| 6 | `V1200` 探测间隔上界 3600→3601 | 1 |
| 7 | `V1200` 超时「短于」改成「不超过」 | 1 |
| 8 | `V1200` 探测结果形状去掉「失败必有原因」半边 | 1 |
| 9 | `V1200` METRIC 分支也要求 `probe_id`（**首轮假绿**） | 1（**修断言前 0**） |
| 10 | `V1200` 渠道非空改回 `array_length` | 1 |
| 11 | `V1200` 告警状态少 `RESOLVED` | 1 |
| 12 | `V1200` FIRING 分支不再要求 `started_at` | 1 |
| 13 | `V1200` 恢复「不早于」改成「严格大于」 | 1 |
| 14 | `Granularity.M5` 300→600 | 1 |
| 15 | `ProbeKind.requiresServer` 恒 `false` | 1 |
| 16 | `Probe` 允许「超时等于间隔」 | 1 |
| 17 | `MetricBucket` 改成双向（有样本必须有一个值） | 1 |
| 18 | `AlertState` 允许 `FIRING → PENDING` | 1 |
| 19 | `Alert` 的 FIRING 不要求 `startedAt` | 1 |
| 20 | `AlertRule` 渠道不去重 | 3 |
| 21 | `Comparator.GT` 改成 `>=`（相等也算超限） | 1 |
| 22 | `V1200` PROBE 分支不再要求 `probe_id`（**反向对照**） | 1 |

> 迁移变异必须**字节级还原**（读原字节 → 改 → 跑 → 写回原字节 → 断言字节一致），
> 否则 Flyway 报 `checksum mismatch`。每轮结束用 `git diff --stat -- src/main` 核验为空。

#### 解析陷阱（与 M05 / M10 / M13 / M14 / M20 同一族）

| 陷阱 | 本模块的落点 | 解法 |
|---|---|---|
| **约束名前缀重叠** | `ck_alert_state` / `ck_alert_state_shape`；`ck_rule_source` / `ck_rule_source_fields` | 词边界 `CONSTRAINT\s+<name>\b`（`_` 是词字符，边界不会误命中） |
| 多分支约束的切分 | `ck_alert_state_shape`（四条）、`ck_rule_source_fields`（两条） | 按 `\s+OR\s+\(` 切，**不能**按 `\nOR `（缩进不固定） |
| `BETWEEN` 解析 | `ck_probe_interval` / `ck_probe_threshold` | `BETWEEN\s+(\d+)\s+AND\s+(\d+)` |
| **两种拒绝异常** | 聚合抛 `NexoraException`，record 值对象抛 `IllegalArgumentException` | `accepts()` 两者都算「拒绝」，**其他异常必须冒出来**（否则 NPE 会被吞成「拒绝」= 假绿） |
| 块必须在语句边界截断 | 同 M20：只截到下一个 `CONSTRAINT` 会把 `COMMENT ON …` 吞进来 | `;` 与下一个 `CONSTRAINT` 取**近者** |

#### 验证

- `MonitorEnumConsistencyTest`：**21 条 / 0 失败**。
- `Nexora_Monitor` 全量单测：**192 条 / 0 失败**；16 份 XML / **192 个 `testcase` 元素**（与 console 一致）。
- 22 次变异全部定向还原，`git diff --stat -- src/main` 为空（含 `V1200` 的字节级还原）。
- 未跑集成组（本轮改动只有单元测试）。

---

## 七、前端测试（用例 496–515）

| # | 用例 | 期望 |
|---|---|---|
| 496 | Overview：**没有数据时显示「—」而不是 0** | `OverviewPage.test.tsx` 覆盖 `metrics[KIND] = null` / 缺键、真实 `0`，并区分未采样时的「无数据」状态 |
| 497 | ⚠️⚠️ **曲线：`avg: null` 画断点** | `MetricSeriesChart.test.tsx` 断言平均序列原样含 `null` 且 `connectNulls = false` |
| 498 | ⚠️ **反例：把 `null` 变成 0** | `MetricSeriesChart.test.tsx` 断言混合序列为 `[15, null, 0]`，区分缺失值与真实零值 |
| 499 | `points: []` → 显示「该时间范围内没有数据」 | `MetricSeriesChart.test.tsx` 断言空态文案且不初始化 ECharts |
| 500 | ⚠️ **时间范围选择器**：选 24h → 请求带正确的 `from`/`to`/`maxPoints` | `ServerMetricsPage.test.tsx` 验证查询窗口跨度 24h 且 `maxPoints = 500` |
| 501 | ⚠️ **Network / Traffic 是标签**（切换**不重新挂载页面**） | `ServerMetricsPage.test.tsx` 切换「网络」/「流量 / 连接」，断言 active tab 变化、pathname 不变且页面只挂载一次 |
| 502 | ⚠️ **权限不足时「新建」按钮不渲染** | `ProbesPage.test.tsx` 验证仅有 `monitor:view` 时新建、编辑和立即探测按钮均不渲染；有 `monitor:probe:manage` 时均显示 |
| 503 | ⚠️ **权限不足时「确认 / 静默」渲染为禁用 + Tooltip** | （`07` §4.2；`AlertsPage.test.tsx`） |
| 504 | 高危操作弹**二次确认** | （`AlertsPage.test.tsx`） |
| 505 | ⚠️ **确认与静默是两个动作**（不是「已处理」） | 断言两个按钮；独立 mutation（`AlertsPage.test.tsx`） |
| 506 | 告警列表按 `state` / `severity` 过滤 | （`AlertsPage.test.tsx`；筛选变化回到第 1 页） |
| 507 | ⚠️ **`metric-kinds` 端点驱动图表配置**（不硬编码） | `ServerMetricsPage.test.tsx` 用前端不认识的 `GPU_UTIL` 证明选项来自端点，选中后进入查询 |
| 508 | ⚠️ **计数器指标的 y 轴单位是速率**（`B/s`） | `ServerMetricsPage.test.tsx` 让响应回显 `COUNTER` + `B/s`，断言 y 轴单位取 `B/s` 而非 `%` |
| 509 | 探测「立即探测」的结果展示（**失败也是 200**） | `ProbesPage.test.tsx` 经 `onSuccess` 断言成功条含延迟与状态码；`success=false` 仍以「探测失败：原因」的结果条展示 |
| 510 | ⚠️ **`describeMonitorError` 回落后端 message**（无映射时） | `monitor-display.test.ts` 用带 `code` 的真实 `Error` 断言回落后端 `message`（既有覆盖，本轮补登记） |
| 511 | 空列表的渲染 | `ProbesPage.test.tsx` 空列表显示引导文案，且不渲染空表格 |
| 512 | ⚠️ **菜单可见性**：无 `monitor:view` 时不显示「监控」菜单 | `module.test.ts` 钉住五个入口都映射 `monitor:view`，缺该权限时侧栏一项都不显示 |
| 513 | 探测详情页的可用率（`probe_result` 聚合） | `ProbeDetailPage.test.tsx` 用当前页 20 条/总量 40 条验证 7/20 = 35% 且显示「当前页」口径；空记录不显示 0% |
| 514 | ⚠️ **轮询间隔可配**（`VITE_MONITOR_POLL_MS`，与 M20 同一手法） | |
| 515 | ⚠️ **`Container` 页已注册且<u>有侧栏入口</u>**（2026-10-12 改写：原措辞是 D5 未定时「不出现在路由里」——D5 已落地，本条的意图转为「**页面怎么被进入**」） | `module.test.ts` 用「恰好 5 项」钉住 |

### 7.1 ⚠️ 容器页（用例 545–550，**2026-10-12 补**）

> ⚠️ **编号接全文件的末尾，不重排既有编号**（同 §3.7 的说明）。

| # | 用例 | 期望 |
|---|---|---|
| 545 | ⚠️⚠️ **「两种空」是两句不同的话** | 降级时「未取得容器列表（见上方说明）」；无降级且空时「这台服务器上没有容器」（`ContainersPage`） |
| 546 | ⚠️ **速率 `null` → 「—」不许补 0** | `formatPercent` / `formatBytesPerSecond`（`monitor-display.test.ts`；`0` 是真实值，两者必须分得开） |
| 547 | ⚠️ **CPU% 单核口径**：>100 **不截断**且列头标明 | `formatPercent(250)` = `"250.0%"`；列头含「单核」 |
| 548 | ⚠️ **侧栏恰好 5 项入口**（加页面必须回来改这里） | `module.test.ts`；含 label 不与其它模块重名 |
| 549 | ⚠️ **降级文案只认本页的 `impact`** | 别的 `impact`（如 `DEPENDENCY_UNAVAILABLE`）→ **不提示** |
| 550 | 服务器切换：`serverId` 进查询 key | `monitor-keys.containers(serverId)`（切服务器不显示上一台的数据） |

---

## 八、⚠️ 本模块**不做**的测试（**如实登记，不冒充已覆盖**）

| # | 不做 | 为什么 |
|---|---|---|
| 1 | **真实 Prometheus / cAdvisor 的对接** | ⚠️ 第一阶段**不引入**（`00-scope` D2/D5） |
| 2 | **容器监控**（5 项） | ⚠️ **D5 待定** —— 来源未定则无法测 |
| 3 | **真实多实例并发跑聚合任务** | `01-module-design` D109：第一阶段**单实例**（**这是前提，不是缺口**） |
| 4 | **聚合 SQL 在 1 亿行上的性能** | ⚠️ 只做 100 万行的判定实验（§2.4）；**超过 5000 万行要分区**（`03` §六） |
| 5 | **告警历史的「过去 24h 响过几次」** | ⚠️ 第一阶段**不做历史表**（`03` §4.6 **如实登记了代价**） |
| 6 | **真实短信 / 电话告警** | §22 未列；通知渠道由 M20 决定 |
| 7 | **前端生产构建 / 响应式 / 深色主题观感** | 需人工目视 |
| 8 | **探测目标方的视角**（它会不会把探测当扫描） | ⚠️ 那是**运维策略**，不是代码 |

---

## 九、⚠️ 本模块已知的「坑」（**逐条，供实现时对照**）

| # | 坑 | 来源 |
|---|---|---|
| 1 | ⚠️⚠️ **对累计计数器直接求平均** | `02` §7.2 —— 曲线**看起来正常**（斜着涨） |
| 2 | ⚠️⚠️ **`extract(minute FROM timestamptz)` 依赖会话时区** | `03` §3.2 **实测**（5 / 35 / 50） |
| 3 | ⚠️⚠️ **可空列进唯一索引 → 去重失效** | `03` §3.3 / §4.1 **实测** |
| 4 | ⚠️ **CHECK 里不能写子查询** | `03` §4.3（PG 亲口：`cannot use subquery in check constraint`） |
| 5 | ⚠️ **等值约束要写双向** | `03` §3.1 **实测** |
| 6 | ⚠️ **自转换的合法性要与 M20 相反** | `02` §5.2 —— 别照抄 |
| 7 | ⚠️ **`consecutiveBreaches` 必须是持久列** | `02` §5.5（`MEMORY.md` 5.10） |
| 8 | ⚠️ **探测的失败是「结果」不是「异常」** | `04` §3.3 / `02` §4.1 |
| 9 | ⚠️ **`null` 与 `0` 不可混** | `02` §6.1 —— 唯一会误导运维判断的错误 |
| 10 | ⚠️ **改 record 分量后消费方的测试要强制重编** | `MEMORY.md` 2.1（本次 D4 踩到） |
| 11 | ⚠️ **M03 权限注册的<u>四处</u>**，漏掉后果各不相同 | `05` §三 |
| 12 | ⚠️ **三个定时任务的顺序**（聚合 → 探测 → 求值） | `06` §五 —— 错了只表现为「慢一拍」 |

---

## 十、下一步

1. **D5（容器监控的来源）仍待你定** —— 它决定用例 515 与 §八 第 2 条；
2. ⚠️ **开工前必须做**：§2.4 的**聚合性能判定实验**（它可能推翻聚合策略）；
3. ⚠️ **本稿的 7 条待拍板**见 `00-scope` §九 与 `06` §六、`07` §七、`08` §七；
4. **设计阶段结束** —— 9 份文档齐了（`00`–`09`）。下一步是**实现**（按 `ROADMAP` §4.2 第二批）。
