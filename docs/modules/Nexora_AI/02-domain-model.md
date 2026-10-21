# Nexora_AI（M22）　02　领域模型

> 承接 `01` 的 D2201–D2214。**5 个聚合 / 3 个状态机**。
> ⚠️ 所有金额类概念本模块**没有**（token 不是钱）；所有时间统一 `Instant`（UTC）。

---

## 一、聚合总览

| # | 聚合 | 表 | 说明 |
|---|---|---|---|
| 1 | `AiProvider` | `platform.ai_provider` | 平台级模型配置（base_url / model / **密文密钥** / 超时 / 上限） |
| 2 | `AiInvocation` | `platform.ai_invocation` | 每次调用的**事实记录**（token / 延迟 / 状态 / 错误码 / 请求摘要） |
| 3 | `AiAnalysis` | `platform.ai_analysis` | AI Ops 的**产出**（结论 + 风险 + 建议动作） |
| 4 | `SqlProposal` | `platform.ai_sql_proposal` | NL→SQL 的**提案**（含本地校验结果与执行结果） |
| 5 | `ReportDraft` | ⚠️ **无表** | AI Report 的**草稿**（只回给前端，不落库 —— D2211） |

⚠️ `ReportDraft` 是**唯一没有表的聚合**：它是「一次调用的返回值」，不是需要演进的状态。
→ 它只有 `ai_invocation` 那一条事实记录（`purpose = REPORT_DRAFT`）。

---

## 二、值对象

| 值对象 | 不变式（**构造器里拒**） |
|---|---|
| `ProviderCode` | `^[a-z][a-z0-9-]{1,31}$`（与库层 CHECK 同源） |
| `BaseUrl` | 必须 `http(s)://` 开头；**禁止**以 `/` 结尾（拼 `/chat/completions` 时会出现 `//`）；长度 ≤ 500 |
| `ModelName` | 非空、≤ 100、不含空白 |
| `ApiKey` | 明文**只在内存里存活**；`length ≥ 8`；`toString()` **必须**返回 `ApiKey(***)`（防日志泄露） |
| `ChatMessage` | `role ∈ {SYSTEM, USER, ASSISTANT}`；`content` 非空、≤ 200_000 code points |
| `TokenUsage` | `promptTokens ≥ 0` / `completionTokens ≥ 0` / `estimated` 布尔 |
| `PromptDigest` | 64 位小写十六进制（SHA-256） |
| `AnalysisFinding` | `kind ∈ {ANOMALY, ROOT_CAUSE, RECOMMENDATION, RISK, SUGGESTED_ACTION}`；`summary` 非空 ≤ 2000 |
| `SqlText` | 非空、≤ 20_000；**去首尾空白后**做白名单判断（见 `ReadOnlySqlGuard`） |

⚠️ `ApiKey.toString()` 这一条不是洁癖：`record` 的默认 `toString` 会把分量打印出来，
而 `log.info("provider={}", provider)` 在本仓出现过多次（`MEMORY.md` 1.1 同族：日志泄露）。

---

## 三、状态机（3 个，含**非法转换**清单）

### 3.1 `InvocationStatus`（2 态，**且没有状态机**）

| 值 | 说明 |
|---|---|
| `SUCCEEDED` | 成功（⚠️ `errorCode` 必为空） |
| `FAILED` | 失败（⚠️ `errorCode` 必非空） |

⚠️⚠️ **没有 `PENDING`**（2026-10-20 实现期更正 —— 本稿初版写了 3 态）：
调用是**同步**的，记录在拿到结果后才落库。写一条 `PENDING` 再改成 `SUCCEEDED`
只有一种效果 —— 把 `ai_invocation` 变成**可变表**，而它的价值恰恰是**不可变的事实记录**（§4.2 append-only）。
→ 因此**没有 `requireTransitionTo`**：两个值都是终态，配一套转移表只会让人以为「有地方会改它」。

⚠️ **代价（如实写）**：进程在调用中途被杀 → **不会留下任何记录**。
有意取舍：一条永远 `PENDING` 的僵尸行会让「今日调用数」与「实际花掉的钱」从此对不上。

⚠️ 状态机只用在真正有演进的地方：§3.3 的 `ProposalStatus`。

### 3.2 `AnalysisStatus`（2 态）

| 从 | 允许到 |
|---|---|
| `COMPLETED` | ——（终态） |
| `FAILED` | ——（终态） |

⚠️ 分析**不是**「先建后改」：模型返回什么就是什么。
→ 没有 `PENDING`：**失败的调用不产生 `AiAnalysis`**（只产生 `AiInvocation(FAILED)`）。
⚠️ 这条区别很重要：`ai_analysis` 里**每一行都是成功的结论**，前端不必过滤。

### 3.3 `ProposalStatus`（4 态）—— 本模块唯一「有演进」的状态机

```
PROPOSED ──execute──> EXECUTED
   │
   ├──reject──> REJECTED
   └──execute 失败──> FAILED
```

| 从 | 允许到 | 说明 |
|---|---|---|
| `PROPOSED` | `EXECUTED` / `REJECTED` / `FAILED` | 只能走一次 |
| `EXECUTED` | —— | 终态 |
| `REJECTED` | —— | 终态 |
| `FAILED` | —— | 终态（执行报错，**不回到** `PROPOSED`：要重跑请重新生成提案） |

⚠️ **非法转换**（必须被拒，`AI_ILLEGAL_TRANSITION` 409）：
- `EXECUTED → 任何`（已经跑过了）
- `REJECTED → EXECUTED`（人已经拒了）
- `FAILED → EXECUTED`（同一条 SQL 失败过就不该再自动重试）
- **自转换**（`PROPOSED → PROPOSED` 等）—— 全部拒绝（`MEMORY.md` 5.10：自转换最易漏）

### 3.4 ⚠️ 「本地校验失败」不是状态

生成时若只读校验**不通过**：
- **仍然落**一条 `SqlProposal`，但 `validationPassed = false` + `validationMessage`（人能看懂的原因），
  状态**仍是 `PROPOSED`**（人可以 reject 它，也可以看看模型到底写了什么）；
- ⚠️ **`execute` 时必须再判一次** `validationPassed`（不信「落库时是对的」）→ 否则 `AI_SQL_NOT_READ_ONLY`。

---

## 四、聚合细节

### 4.1 `AiProvider`（平台级，`tenant_id = 0`）

| 字段 | 约束 |
|---|---|
| `code` | `ProviderCode`，唯一 |
| `kind` | v1 只有 `OPENAI_COMPATIBLE` |
| `baseUrl` | `BaseUrl` |
| `model` | `ModelName` |
| `encryptedApiKey` | **密文**（`SecretCipher` 产出）；可空（本地 Ollama 不需要密钥） |
| `timeoutSeconds` | `[1, 120]` |
| `maxOutputTokens` | `[1, 32768]` |
| `supportsJsonSchema` | 布尔（决定 D2204 走哪条 `response_format`） |
| `enabled` | 停用后不能发起新调用（已有 invocation 不受影响） |
| `version` | 乐观锁 |

⚠️ **没有 `setApiKey` 之外的写密钥方式**；`changeApiKey` 之外**没有** `clearApiKey` 之外的入口
（形状保证：不给「顺手清空密钥」的便捷方法）。

### 4.2 `AiInvocation`（租户级，append-only）

| 字段 | 约束 |
|---|---|
| `tenantId` | 真实租户 |
| `providerId` / `model` | 快照（provider 改名/删了，历史仍可读） |
| `purpose` | `OPS_ANALYSIS` / `SQL_GENERATION` / `REPORT_DRAFT` |
| `status` | `InvocationStatus` |
| `promptTokens` / `completionTokens` | `≥ 0`；`estimated` 标记 |
| `latencyMs` | `≥ 0` |
| `errorCode` | 可空（成功时为空） |
| `requestDigest` | `PromptDigest`（**不存原文** —— D2206） |

⚠️ **append-only**：接口上**没有** update / delete（`MEMORY.md` 1.8④ 形状保证）。

### 4.3 `AiAnalysis`

| 字段 | 约束 |
|---|---|
| `tenantId` | |
| `subject` | 非空 ≤ 200（如「prod 集群 · 过去 1 小时」） |
| `findings` | **≥ 1 条** `AnalysisFinding`（空结论 = 模型没给出东西 → 算 `AI_OUTPUT_INVALID`） |
| `summary` | 非空 ≤ 4000（模型的自然语言结论） |
| `invocationId` | 指向产生它的调用 |

⚠️ `findings` 的 `kind` 允许重复（三条 `RECOMMENDATION` 是正常的），但**不允许空列表**。

### 4.4 `SqlProposal`

| 字段 | 约束 |
|---|---|
| `tenantId` / `connectionId` | `connectionId` 是 **M17 的 id**（不建跨模块外键） |
| `naturalLanguage` | 非空 ≤ 2000 |
| `generatedSql` | `SqlText` |
| `validationPassed` | 布尔 |
| `validationMessage` | 可空（通过时为 null） |
| `status` | `ProposalStatus` |
| `executedRows` | 可空（`EXECUTED` 时填） |
| `version` | 乐观锁 |

### 4.5 `ReportDraft`（**无表**）

| 字段 | 约束 |
|---|---|
| `datasetName` | 非空 ≤ 64 |
| `sql` | `SqlText` |
| `dimensions` | 1–5 个列名 |
| `metrics` | 1–5 个 `{column, aggregation, label}`（聚合限 `SUM/AVG/COUNT/MIN/MAX`） |
| `chartType` | M18 的 8 种之一（⚠️ **实测 M18 的 `ChartType`**：`TABLE/LINE/BAR/AREA/PIE/FUNNEL/KPI/RANKING`） |

⚠️ **不落库**（D2211）；它**不是** M18 的 `Dataset` —— 缺 `connectionId`、缺参数、未校验。

⚠️ **更正（2026-10-20，实现期）**：本稿初版把第 8 种写成 `SCATTER`，
**实测 M18 没有 `SCATTER`，第 8 种是 `FUNNEL`**。→ 「按印象写枚举」只有去读源码才能发现。

⚠️ **本模块复制了这两个枚举**（`DraftChartType` / `DraftAggregation`）而**不 import M18**（D2211）；
→ 由 `09` 的 **2245b** 守卫断言「两边名字集合相等」，M18 加第 9 种时它会红
（否则 AI 永远生成不出那种图，且**没有任何报错**）。

---

## 五、错误码（**16 个**）

| # | 码 | HTTP | 触发 |
|---|---|---|---|
| 1 | `AI_PROVIDER_NOT_FOUND` | 404 | provider 不存在 |
| 2 | `AI_PROVIDER_DUPLICATE` | 409 | code 重复 |
| 3 | `AI_PROVIDER_DISABLED` | 409 | 停用后仍发起调用 |
| 4 | `AI_PROVIDER_UNAVAILABLE` | 502 | 平台一个可用 provider 都没有 |
| 5 | `AI_INVOCATION_NOT_FOUND` | 404 | |
| 6 | `AI_ANALYSIS_NOT_FOUND` | 404 | |
| 7 | `AI_SQL_PROPOSAL_NOT_FOUND` | 404 | |
| 8 | `AI_CALL_LIMIT_EXCEEDED` | **429** | 日上限（D2207） |
| 9 | `AI_CONTEXT_TOO_LARGE` | 400 | 上下文超 `max-context-chars`（D2208） |
| 10 | `AI_UPSTREAM_ERROR` | 502 | 上游 5xx / 连接失败 |
| 11 | `AI_TIMEOUT` | **504** | 超时（与 502 分开：一个是「慢」，一个是「坏」） |
| 12 | `AI_OUTPUT_INVALID` | 502 | 模型输出不合 schema / findings 为空 |
| 13 | `AI_SQL_NOT_READ_ONLY` | 400 | 只读校验不过 |
| 14 | `AI_SQL_EXECUTION_FAILED` | 400 | M17 执行报错（SQL 语法/权限/超时） |
| 15 | `AI_ILLEGAL_TRANSITION` | 409 | 状态机拒绝（含自转换） |
| 16 | `AI_VERSION_CONFLICT` | 409 | 乐观锁冲突 |

⚠️ **`AI_TIMEOUT` 与 `AI_UPSTREAM_ERROR` 必须分开**：前者用户该「减少上下文或换模型」，
后者该「稍后重试」。合成一个 502 会让排查方向错（`MEMORY.md` 4.5 同族）。

⚠️ **没有**「正常但没数据」的错误码：分析历史为空 = `200 + []`（`MEMORY.md` 4.5）。

---

## 六、与库层 CHECK 的逐条对应

| 领域层不变式 | 库层 CHECK / 约束 |
|---|---|
| `ProviderCode` 正则 | `ck_ai_provider_code CHECK (code ~ '^[a-z][a-z0-9-]{1,31}$')` |
| `BaseUrl` 协议 + 不以 `/` 结尾 | `ck_ai_provider_base_url CHECK (base_url ~ '^https?://' AND base_url !~ '/$')` |
| `timeoutSeconds ∈ [1,120]` | `ck_ai_provider_timeout` |
| `maxOutputTokens ∈ [1,32768]` | `ck_ai_provider_max_tokens` |
| token / latency 非负 | `ck_ai_invocation_tokens` / `ck_ai_invocation_latency` |
| `requestDigest` 64 位 hex | `ck_ai_invocation_digest CHECK (request_digest ~ '^[0-9a-f]{64}$')` |
| `AnalysisFinding.kind` 5 值 | ⚠️ **库层管不了**（jsonb 数组内元素）→ 靠领域层 + 守卫 |
| `findings` 非空 | `ck_ai_analysis_findings CHECK (jsonb_array_length(findings) > 0)` |
| `SqlProposal` 状态 4 值 | `ck_ai_proposal_status` |
| 执行过就必须有行数 | `ck_ai_proposal_rows CHECK (status <> 'EXECUTED' OR executed_rows IS NOT NULL)` |

⚠️ 「领域层可比库层严，反向危险」→ 上表每一行都要**双向对一遍**（`MEMORY.md` 3.6）。

---

## 七、下一步

`03-database-design.md`：`platform` schema / `V2200` / 4 张表 / 5 条闸门 / **真插一条**。
