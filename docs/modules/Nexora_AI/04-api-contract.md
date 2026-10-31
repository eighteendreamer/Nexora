# Nexora_AI（M22）　04　API 契约

> 承接 `01`/`02`/`03`。前缀 **`/api/v1/ai/*`**；信封与分页照全平台既有形状。
> ⚠️ 本模块**没有无会话端点**（没有回调、没有 webhook —— 模型是我们**主动调**的）。

---

## 一、通用约定

| 约定 | 落点 |
|---|---|
| 二次确认（428） | **7 处**：建 provider / 改 provider / 分析 / 生成 SQL 提案 / **执行提案** / 拒绝提案 / 生成报表草稿 |
| 幂等 | ⚠️ **0 处幂等键** —— 执行提案靠**状态机**（`PROPOSED → EXECUTED` 只能走一次），不靠幂等键 |
| 乐观锁 | provider / proposal 的 `PATCH`/状态变更带 `version` |
| ⚠️ 密钥 | 请求里收**明文**（一次性），响应里**永不返回**（只有 `hasApiKey`） |
| ⚠️ token | 每个响应里的用量都带 `estimated` 标记（估算 ≠ 实测） |

---

## 二、端点清单（**15 条**）

### 2.1 Provider 与限额（5 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 1 | GET | `/ai/providers` | `ai:view` | | 平台级列表（⚠️ 不含密钥） |
| 2 | POST | `/ai/providers` | `ai:platform:manage` | **是** | 建 provider（201） |
| 3 | PATCH | `/ai/providers/{id}` | `ai:platform:manage` | **是** | 改 base_url / model / 超时 / 上限 / 启停 / **换密钥** |
| 4 | GET | `/ai/limits` | `ai:view` | | `{maxContextChars, maxOutputTokens, dailyCallLimit, pageMaxSize}` |
| 15 | GET | `/ai/usage` | `ai:view` | | 今日用量 `{todayCalls, dailyCallLimit, todayFailed}` |

⚠️ **#15 是 2026-10-20 实现期补的**：`07` §二 的概览页要显示「今日调用 M 次（上限 L）· 失败 K 次」，
而调用记录端点（#14）是**分页**的 —— 前端拿它数总数只能靠翻页。与 M21 补 4 条端点同型：
**页面要、契约漏写**。

⚠️ **#3 的密钥是「有则替换、无则不动」**：`apiKey` 字段**缺省** = 不改；
要清空用 `"apiKey": ""`（显式空串）。⚠️ **不用 `null` 表示清空** ——
`null` 在 PATCH 里的通行语义是「不改」（`MEMORY.md` 2.14）。

### 2.2 AI Ops（3 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 5 | POST | `/ai/ops/analyses` | **`ai:invoke`** | **是** | 分析（201） |
| 6 | GET | `/ai/ops/analyses` | `ai:view` | | 历史（分页） |
| 7 | GET | `/ai/ops/analyses/{id}` | `ai:view` | | 详情（含 findings） |

请求（#5）：

```json
{ "subject": "prod 集群 · 过去 1 小时", "context": "cpu: 92% (峰值 98%)\nmem: 61%\n...", "confirmed": true }
```

响应（201）：

```json
{ "id": 7, "subject": "…", "summary": "CPU 在 14:02 出现尖刺…",
  "findings": [
    {"kind": "ANOMALY", "summary": "CPU 在 14:02–14:06 达到 98%"},
    {"kind": "ROOT_CAUSE", "summary": "与 14:01 的部署批次时间吻合"},
    {"kind": "SUGGESTED_ACTION", "summary": "回滚 release-2026-10-20-3 或扩容 2 核"}
  ],
  "invocationId": 31 }
```

⚠️ `context` 超过 `maxContextChars` → **400 `AI_CONTEXT_TOO_LARGE`**（**不静默截断** —— D2208）。

### 2.3 AI SQL（5 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 8 | POST | `/ai/sql/proposals` | **`ai:invoke`** | **是** | 自然语言 → SQL 提案（201） |
| 9 | GET | `/ai/sql/proposals` | `ai:view` | | 提案列表（分页） |
| 10 | GET | `/ai/sql/proposals/{id}` | `ai:view` | | 详情（含校验结果） |
| 11 | POST | `/ai/sql/proposals/{id}/execute` | **`ai:sql:execute`** | **是** | 执行（走 M17） |
| 12 | POST | `/ai/sql/proposals/{id}/reject` | **`ai:sql:execute`** | **是** | 拒绝（终态） |

请求（#8）：`{ "connectionId": 3, "naturalLanguage": "查询过去 7 天每天的下单量", "confirmed": true }`

响应（201）：

```json
{ "id": 12, "connectionId": 3, "naturalLanguage": "…",
  "generatedSql": "select date_trunc('day', created_at) d, count(*) c from orders where created_at >= now() - interval '7 day' group by 1 order by 1",
  "validationPassed": true, "validationMessage": null,
  "status": "PROPOSED", "executedRows": null, "version": 0, "invocationId": 33 }
```

执行（#11）响应：

```json
{ "proposal": { "...": "status=EXECUTED, executedRows=7" },
  "result": { "columns": [{"name":"d","typeName":"timestamptz","kind":"DATETIME"}],
              "rows": [["2026-10-14T00:00:00Z","128"]], "truncated": false } }
```

⚠️⚠️ **判断顺序：先状态、后版本**（2026-10-20 实现期由用例 2231 抓出）：
反过来的话，用户在自己那次「执行失败」之后重试会拿到 **409 `AI_VERSION_CONFLICT`** ——
而**没有人**改过它（是他自己刚把它置成 `FAILED`）。终态是**可行动**的信息（「这条已经结束了」），
版本冲突则会误导他去刷新重试。→ `execute` / `reject` 都是**先过状态机，再比 version**。

⚠️ **#11 只对 `PROPOSED` 且 `validationPassed=true` 的提案可用**：
- 状态不是 `PROPOSED` → 409 `AI_ILLEGAL_TRANSITION`；
- 校验没通过 → 400 `AI_SQL_NOT_READ_ONLY`；
- M17 执行报错 → 400 `AI_SQL_EXECUTION_FAILED`（并把提案置 `FAILED`）。

### 2.4 AI Report（1 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 13 | POST | `/ai/reports/drafts` | **`ai:invoke`** | **是** | 自然语言 → 报表草稿（201） |

请求：`{ "connectionId": 3, "naturalLanguage": "按地区看本月销售额，用柱状图", "schemaText": "orders(id, region, amount, created_at)", "confirmed": true }`

响应（201，⚠️ **草稿不落库**）：

```json
{ "draft": { "datasetName": "本月各地区销售额", "sql": "select region, sum(amount) ...",
             "dimensions": ["region"],
             "metrics": [{"column": "amount", "aggregation": "SUM", "label": "销售额"}],
             "chartType": "BAR" },
  "invocationId": 34 }
```

⚠️ 前端用它**预填** M18 的新建表单；保存与校验走 M18 自己的端点（D2211）。

### 2.5 调用记录（1 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 14 | GET | `/ai/invocations?purpose=` | `ai:view` | | 调用记录（分页，含 token 与错误码） |

---

## 三、关键形状

### 3.1 `POST /ai/providers`

```json
{ "code": "openai-main", "baseUrl": "https://api.openai.com/v1", "model": "gpt-4o-mini",
  "apiKey": "sk-…", "timeoutSeconds": 30, "maxOutputTokens": 2048,
  "supportsJsonSchema": true, "confirmed": true }
```

响应（201，⚠️ **没有 `apiKey` 字段**）：

```json
{ "id": 1, "code": "openai-main", "baseUrl": "https://api.openai.com/v1",
  "model": "gpt-4o-mini", "hasApiKey": true, "timeoutSeconds": 30,
  "maxOutputTokens": 2048, "supportsJsonSchema": true, "enabled": true, "version": 0 }
```

### 3.2 `PATCH /ai/providers/{id}`

```json
{ "model": "gpt-4o", "apiKey": "sk-新…", "version": 2, "confirmed": true }
```

⚠️ `apiKey` **缺省 = 不改**；`""` = 清空（本地 Ollama 场景）。

### 3.3 ⚠️ 为什么 Provider 没有 DELETE

停用（`enabled=false`）就够了：历史 `ai_invocation` 里有 `provider_id` 与 `provider_code` 快照，
但**删掉 provider 会让「这条记录当时用的是哪个 base_url」永久丢失**（`MEMORY.md` 4.14：有历史引用的实体只停用）。

---

## 四、错误码 HTTP 映射（**16 个** —— `02` §五 的落点）

| 码 | HTTP |
|---|---|
| `AI_PROVIDER_NOT_FOUND` / `AI_INVOCATION_NOT_FOUND` / `AI_ANALYSIS_NOT_FOUND` / `AI_SQL_PROPOSAL_NOT_FOUND` | 404 |
| `AI_PROVIDER_DUPLICATE` / `AI_PROVIDER_DISABLED` / `AI_ILLEGAL_TRANSITION` / `AI_VERSION_CONFLICT` | 409 |
| `AI_CALL_LIMIT_EXCEEDED` | **429** |
| `AI_CONTEXT_TOO_LARGE` / `AI_SQL_NOT_READ_ONLY` / `AI_SQL_EXECUTION_FAILED` | 400 |
| `AI_PROVIDER_UNAVAILABLE` / `AI_UPSTREAM_ERROR` / `AI_OUTPUT_INVALID` | 502 |
| `AI_TIMEOUT` | **504** |

⚠️ **429 是本模块唯一的「你被限流了」**：前端文案必须写「明天再来或找管理员调上限」，
不能写「重试」——重试**一定**还是 429。

⚠️ **502 vs 504 的分工**：502 = 上游坏了（稍后重试可能好）；504 = 太慢（重试大概率还是慢，该减上下文）。

---

## 五、下一步

`05-permission-matrix.md`：4 个点（`view` / `manage` / `invoke` / `sql:execute`）+ **M03 第 11 次四处注册**。
