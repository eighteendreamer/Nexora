# §42 流量监控 / §43 AI 流量分析 —— 逐条落地对照表

> **用途**：实施文档 **§42**（9 项采集 + 8 档展示）与 **§43**（5 段链路 + 6 项输入 + 5 项输出）
> 的**逐条对照**。建此表的理由与 `UI-PAGE-INVENTORY.md` 同：这两章**从未被逐条核对过** ——
> M12 的 `00-scope` 做的是 **§22 的逐条归位**（`## 一、§22 的原文逐条归位`），
> 而 §42/§43 只在文件头被「依据」引了一句。
>
> **最后更新**：2026-10-25（首次建立，全表实测）
> **守卫**：`backend/Nexora_App/.../TrafficMonitoringContractGuardTest`（§42 采集面 + 档位）

---

## 一、§42「流量监控」

### 1.1 采集 9 项 —— **7 有落点，2 无落点**（逐项实测）

> ✅ **2026-10-31 拍板（O-62）：`HTTP requests` 与 `Application traffic` <u>第一阶段不采集</u>，理由已写明。**
>
> 不是「忘了接线」，而是**新增能力**：两者都拿不到 OS 计数器，
> 要么引入 Prometheus 类中间件（与 M12 `00-scope` **D2「第一阶段不引入 Prometheus」直接冲突**），
> 要么新增应用侧埋点协议（需要先定「谁上报、上报到哪个端点」）。
> ⇒ **先把 D2 这条冲突解开，才谈得上实现**；在那之前它们是**已知缺口**，不是缺陷。
>
> ⚠️ **§42 的 8 档展示不受影响** —— 8 档**已全部实现**（§1.2），不依赖这两项。

| # | §42 原文 | 落点 | 判据 |
|---|---|---|---|
| 1 | **RX bytes** | ✅ `MetricKind.NETWORK_RX`（`B/s`，COUNTER） | `MonitorConfigKeys` / `MetricKind` |
| 2 | **TX bytes** | ✅ `MetricKind.NETWORK_TX` | 同上 |
| 3 | **Packets** | ✅ `NETWORK_RX_PACKETS` / `NETWORK_TX_PACKETS`（`pkt/s`） | 同上 |
| 4 | **TCP connections** | ✅ `TCP_CONNECTIONS`（GAUGE） | 同上（M10 用 `ss -H -tn \| grep -c ESTAB`） |
| 5 | **HTTP requests** | ❌ **全仓零实现** | `grep -rniE "httpRequests\|http_requests\|requestCount"` 在 `modules/*/src/main/java` **0 命中** |
| 6 | **Response time** | ✅ `ProbeResult.latencyMs`（**探测**面） | ⚠️ 是**主动探测**的耗时，不是「服务被调用的响应时间」——语义有别，见 §1.3 |
| 7 | **HTTP status** | ✅ `ProbeResult.statusCode`（**探测**面） | 同上（仅 HTTP 探测） |
| 8 | **Container network** | ✅ cAdvisor 的 `container_network_receive/transmit_bytes_total` | `HttpContainerMetricAdapter` 的 `NETWORK_RX_FAMILY` / `NETWORK_TX_FAMILY` |
| 9 | **Application traffic** | ❌ **全仓零实现** | `grep -rniE "traffic\|流量"` 在 `Nexora_Resource`/`Nexora_Monitor` 的 `src/main/java` **0 命中** |

### 1.2 展示 8 档 —— **8 档全部实现**

`frontend/src/modules/monitor/pages/ServerMetricsPage.tsx` 的注释**直接写着**「§42 的 8 档」，
逐档给出 `minutes` + `maxPoints`：

```text
实时(15min/2000) / 5分钟 / 15分钟 / 1小时 / 6小时 / 24小时 / 7天 / 30天
```

⚠️ **「展示档位」与「存储档位」是两件事**（`Granularity` 的类注释**逐字论证**）：
- **§42 的 8 档** = **查询参数**（前端时间范围选择器），服务端按 `maxPoints` **选档**；
- **`Granularity`（M5/H1/D1）** = **存储结构**，对应 §59 的保留期。
- ⚠️ 「把两者当成一个会得到『按展示档位建表』的荒谬设计（8 张表）」；且**没有 `RAW`**
  —— raw 就是 M10 的 7 天表，本模块**不重复保留**（`00-scope` D6）。

### 1.3 ⚠️ 两项「无落点」的性质不同（不要混为一谈）

| 项 | 性质 | 为什么 |
|---|---|---|
| **HTTP requests**（请求量） | ⚠️ **需要应用侧埋点或网关指标** | 「这台服务器上被请求了多少次」在任何采集方式下都**不来自 OS 计数器** —— 它要么由**应用自己上报**，要么由**网关上按路径统计**。M12 的采集通道是「**读 OS 计数器**」（`/proc/net/dev`、`ss`、cAdvisor），**结构上拿不到**这一项 |
| **Application traffic** | ⚠️ **需要「应用」这个概念 + 埋点** | M11 有「应用」（按 compose/nginx 聚合），但那是**资源归属**；「应用的流量」需要按应用维度的**网络字节统计**，而 cAdvisor 给的是**按容器**、`/proc/net/dev` 给的是**按网卡** —— 需**再聚合一层**，且 M11/M12 目前**没有这条聚合链路** |

> ⇒ 两项都是「**属新增能力**」而不是「接线漏了」（对比：§四十八 的 `processName` 是接线漏了 ——
> 数据在契约里承诺、采集侧却不采）。
> ⚠️ **本轮只登记，不实现**：实现它们要么引入 Prometheus 类中间件（`00-scope` D2 **明确不引入**），
> 要么新增应用侧埋点协议 —— 两者都**超出「接线」的边界**，且会与 D2 冲突。
>
> ✅ **O-62 已结案（2026-10-31）**：口径固定为「**第一阶段不采集**」。
> 若将来要做，**先解 D2 冲突**（要么允许引入指标中间件，要么给出不引入的替代协议），
> 再补「谁上报 / 上报到哪个端点 / 如何与 `MetricKind` 对齐」三件事；
> 在那之前**不要**在 §42 对照表里把它们改成「已实现」—— 那会让缺口从台账里消失。

---

## 二、§43「AI 流量分析」

### 2.1 五段链路 —— ✅ **架构禁令成立**

§43 的第一句是硬约束：「**AI 不直接读取原始高频指标**」，链路是
`Metric Aggregator → Feature Extraction → Anomaly Detection → AI Context → LLM`。

**实测**：M22（AI）的 `src/main/java` 里 **`MetricSample` / `monitor` / `MetricKind` 零命中**
⇒ **M22 完全不 import 监控模块**，输入是 `AiRequests.AnalyzeOps(subject, context, confirmed)`
—— **上下文由调用方给**（`00-scope` §三 #2 有登记）。
⇒ 「AI 不直接读原始指标」这条**成立**，且**判据是「零 import」**（比「文档说它不读」可靠）。

### 2.2 输入 6 项 —— **不含在 M22 的职责内**（由调用方给）

| # | §43 原文 | 谁给 |
|---|---|---|
| 1 | 过去 24h 流量 | 调用方（**M12 的读接口**） |
| 2 | 历史基线 | 调用方（M12 的聚合档） |
| 3 | 异常时间点 | 调用方（M12 的告警） |
| 4 | 部署记录 | 调用方（M15 的发布单） |
| 5 | 日志 | 调用方（M13） |
| 6 | 服务器负载 | 调用方（M10/M12） |

⚠️ **M22 只接收 `context`（自由文本）**，**不逐项校验**这六项 —— 那是**刻意的**
（`00-scope` §三 #2「**输入由调用方给**」；理由：这六项分属六个模块，
让 M22 去逐个 import 会把它变成**跨模块聚合器**，且每引入一个依赖就多一处耦合）。
⇒ **本节不判缺口**：契约把「谁给」的责任划给了调用方，而**调用方（前端）确实是把上下文拼好后传的**。

### 2.3 输出 5 项 —— ✅ **逐条对上**

| # | §43 原文 | 落点 |
|---|---|---|
| 1 | 异常等级 | ✅ `FindingKind.ANOMALY` |
| 2 | 异常原因 | ✅ `FindingKind.ROOT_CAUSE` |
| 3 | 相关部署 | ⚠️ **无独立枚举值** —— 归入 `ROOT_CAUSE` 的 `summary` 文本（见下） |
| 4 | 相关服务 | ⚠️ 同上 |
| 5 | 建议处理 | ✅ `FindingKind.SUGGESTED_ACTION`（另有 `RECOMMENDATION` / `RISK`） |

⚠️ **「相关部署 / 相关服务」没有独立字段**：`AnalysisFinding(kind, summary)` 只有**两个分量**
（`kind` + `summary` 文本，上限 2000 字符）。
⇒ 「相关部署」是**写在 `summary` 里的一句话**，不是结构化字段。
**不判缺口**：模型输出本就是**自由文本**，把它结构化需要**约束模型的输出格式**
（`JsonContract` 那类裁判），而 §43 给的是**输出清单**而不是「必须结构化」——
⚠️ 但**如实登记这个差异**（下一个人若需要「按部署聚合异常」会发现做不到）。

---

## 三、与其它文档的关系

| 文档 | 回答什么 |
|---|---|
| **§42 / §43（实施文档）** | 流量监控与 AI 分析的**要求** |
| **本文件** | 这些要求的**逐条落点**与**未落点项的性质** |
| `Nexora_Monitor/00-scope.md` | ⚠️ 做的是 **§22** 的逐条归位（**不是 §42**） |
| `Nexora_AI/00-scope.md` | **§32** 的逐条归位 + 「明确不做的 8 件事」 |
| 守卫 `TrafficMonitoringContractGuardTest` | 把 §42 的采集面与档位**钉住**（防漂移） |