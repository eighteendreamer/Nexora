# Nexora_AI（M22）　01　模块设计

> 承接 `00-scope.md`。决策编号 **D2201–D2214**（与 `00` 的编号互相独立）。
> ⚠️ 每条决策写「是什么 + 为什么」，**理由也要能核实**（`MEMORY.md` 1.11）。

---

## 一、架构分层

```
adapter/input/web        AiProviderController / AiOpsController / AiSqlController / AiReportController / AiLimitsController
application              ProviderCommandService / AnalysisCommandService / SqlProposalCommandService
                         / ReportDraftCommandService / AiQueryService
domain/model             AiProvider / AiInvocation / AiAnalysis / SqlProposal / ReportDraft（值对象若干）
domain/port              ChatCompletionPort（模型调用）/ ChatMessage / ChatRequest / ChatResponse
domain/service           PromptBudget（上下文裁剪）/ ReadOnlySqlGuard（只读校验）/ JsonContract（结构化输出校验）
adapter/output/llm       OpenAiCompatibleClient（唯一实现）
adapter/output/persistence  5 实体 + 5 Mapper + 5 仓储
infrastructure           AiConfigKeys / AiSettings / AiSecretPort（包 `SecretCipher`）
```

⚠️ **没有 `api` 包、没有 `events` 包**（与 M21 同一判断）：v1 零跨模块消费者、0 领域事件。
→ 由架构守卫断言（`09` 2150）。

⚠️ **依赖方向**：`domain` 不依赖 Spring；`ChatCompletionPort` 在 `domain/port`，
`OpenAiCompatibleClient` 在 `adapter/output/llm` —— **端口/适配器**，与 M21 的 `PaymentProvider` 同款。

---

## 二、决策

### D2201　Provider 协议：只做 **OpenAI 兼容**，但端口留全

- **是什么**：`AiProviderKind` 枚举 v1 **只有 `OPENAI_COMPATIBLE`**；
  `ChatCompletionPort` 是接口，`OpenAiCompatibleClient` 是**唯一实现**。
- **为什么**：`00` §3.1 —— 5 类 Provider 里 4 类讲同一种协议（OpenAI / Custom / Local(Ollama、vLLM) /
  DeepSeek、通义、Moonshot 的兼容模式）。
- **守卫**：架构测试断言「`ChatCompletionPort` 的实现**恰好 1 个**」——
  将来加 Anthropic 实现会**变红**，逼人回来改本文与 `00` §3.1（与 M21 的 `2158` 同款）。

### D2202　**不做流式**：阻塞式 + 输出上限

- **是什么**：一次调用 = 一次 HTTP 请求 → 一次完整响应；`ai:max-output-tokens` 夹住长度。
- **为什么**：全仓 0 处 `SseEmitter`/`Flux`（实测）。流式不是「本模块内部实现」，
  它要前端消费循环、断线重连、超时语义 —— **新基础设施**。
- **代价（如实写）**：长报告会让用户等 10–30 秒（浏览器默认超时够用，但体感差）。
  → 前端必须给**明确的进行中状态**（`07` §四）。

### D2203　**不做工具调用**：输出永不触发动作

- **是什么**：请求体里不带 `tools`；模型输出**只**用于「填表单 / 展示」。
- **为什么**：工具调用 = 模型直接触发平台动作，需要「意图 → 权限点 → 二次确认」完整链路（`00` §二 #2）。
- **反面判据**：本模块的**所有**写操作（执行 SQL）都是**人**点的，不是模型点的。

### D2204　⚠️ 结构化输出：**优先 `json_schema`，退回 `json_object`，但**一律本地校验**

- **是什么**：
  1. 请求带 `response_format`：
     - Provider 支持时 → `{"type":"json_schema","json_schema":{"name":…,"schema":…,"strict":true}}`
     - 否则 → `{"type":"json_object"}`，**且 prompt 里必须出现 "JSON" 这个词**（DeepSeek 等硬性要求）；
  2. **无论哪种**，响应都过 `JsonContract` 校验（字段齐全 + 类型正确 + 枚举值在集合内）；
  3. 校验失败 → `AI_OUTPUT_INVALID`（**502**，可重试），并把**原始输出摘要**写进 invocation。
- **为什么**：`json_object` 只保证「是合法 JSON」，**不保证符合 schema**；
  而 `strict: true` 也有模型/版本差异（参考项目实测：同一 `json_schema` 在不同模型上支持度不同）。
  → **不能把「provider 说它支持」当作「输出一定对」**（`MEMORY.md` 2.2②：守卫要分两层）。
- **参考**：见 `08-reference-projects.md`（OpenAI Structured Outputs 文档 / LiteLLM 的 provider 归一化）。

### D2205　密钥：`SecretCipher` 加密存列，**响应里连掩码都不给**

- **是什么**：`ai_provider.encrypted_api_key`（密文，`v1:base64(nonce||ct||tag)`）；
  响应体只有 `hasApiKey: true/false`。
- **为什么**：掩码（`sk-****abcd`）会泄露**长度与前缀**，且前端一旦有了「部分密钥」的字段，
  下一个人就会拿它做「回显式编辑」（把掩码当值提交 → 把真密钥覆盖成 `sk-****`）。
- **形状保证**：`ProviderView` **没有** `apiKey` 字段（不是「有但不填」）→ 由守卫断言字段集合。

### D2206　每次调用都落 `ai_invocation`（含 token 与错误码），但**不存原文**

- **是什么**：`purpose` / `provider_id` / `model` / `prompt_tokens` / `completion_tokens` /
  `latency_ms` / `status` / `error_code` / `request_digest`（SHA-256 十六进制）。
- **为什么**：
  1. 「这次花了多少、慢在哪」只能从这里回答（M21 的审计纪律同款）；
  2. **不存原文**：租户数据一旦进库，就多了一份「AI 相关」的副本要治理；
     要复盘用 `request_digest` 对齐调用方日志即可。
- **⚠️ token 的来源**：优先用上游响应里的 `usage`；缺失时用**估算**（字符数/4）并标 `estimated=true`。
  → 「估算」与「实测」不可混为一谈（`MEMORY.md` 5.14 同族）。

### D2207　租户级**日调用上限**：资源帽，不是正确性防线

- **是什么**：`nexora.ai.daily-call-limit`（默认 200/日/租户）；超限 → **429 `AI_CALL_LIMIT_EXCEEDED`**。
- **为什么**：AI 调用**按次花钱**，一个跑飞的前端循环能在几分钟内烧掉一个月的预算。
- **⚠️ 有意的竞态**：计数与插入之间不加锁（与 M21 D? / M14 的租户并发帽同款）——
  上限允许偶尔多一两次；**不做**「绝不多」的分布式锁。
- **⚠️ 计数口径**：数 `ai_invocation` 当日的行数（含失败）—— 失败的调用**也花了钱**
  （上游已经生成 token 才报错）。

### D2208　AI Ops：上下文由**调用方**给，本模块不读别的模块

- **是什么**：`POST /ai/ops/analyses` 的请求体带 `context`（有界文本）+ `subject`（如「prod 集群过去 1 小时」）。
- **为什么**：`00` §3.2 —— 读 6 个模块会让 AI 变成全平台汇聚点。
- **⚠️ 上限**：`context` 超过 `ai:max-context-chars` → **400 `AI_CONTEXT_TOO_LARGE`**（**不静默截断**：
  静默截断会让模型基于残缺数据给出「像是对的」结论，比报错危险得多）。

### D2209　AI SQL：**生成**与**执行**是两个动作、两个权限点、两次确认

- **是什么**：
  - `POST /ai/sql/proposals`（`ai:invoke` + 确认）→ 生成 → 本地只读校验 → 落 `SqlProposal(PROPOSED)`
  - `POST /ai/sql/proposals/{id}/execute`（**`ai:sql:execute`** + 确认）→ 走 M17 门面 → `EXECUTED`
  - `POST /ai/sql/proposals/{id}/reject`（`ai:sql:execute`）→ `REJECTED`
- **为什么**：模型输出是不可信输入。「只读白名单」挡得住 `DROP TABLE`，
  挡不住「`SELECT * FROM 员工表` 把 PII 拉出来」——后者**只有人看一眼**才能判断（`00` §3.3）。

### D2210　只读校验：**本模块自己判一次**，再交给 M17 判一次

- **是什么**：`ReadOnlySqlGuard` 只放行 `SELECT` / `WITH` / `EXPLAIN` 开头（去注释、去 `--`、
  禁多语句 `;`）；通过后**才**调 M17 的 `DatabaseQueryFacade`。
- **为什么**：**不是重复实现**，是两层不同目的的门：
  - 本模块这层是「**在花掉一次数据库连接之前**就拒掉」+「给用户一句能看懂的话」；
  - M17 那层是**语义裁判**（它的检查器还管 `pg_sleep` / `nextval` / 只读会话）。
- **⚠️ 不许把 M17 的检查器抄过来**：那是「同一规则两套实现」。
  本模块只做**白名单首关键字**这一件事，其余交给 M17（`MEMORY.md` 1.8①）。

### D2211　AI Report：只产出草稿，**不写 M18 的表、不依赖 M18**

- **是什么**：`POST /ai/reports/drafts` → 返回 `ReportDraft`（datasetName / sql / dimensions / metrics / chartType），
  前端用它预填 M18 的新建表单。
- **为什么**：M18 的 `Dataset` 必须**校验过**才能被图表渲染（`REPORT_DATASET_NOT_VALIDATED`）——
  AI 生成的东西必然未校验，直接落库 = 批量产出「点了就 400」的脏数据（`00` §3.4）。

### D2212　Provider 配置是**平台级**（`tenant_id = 0`）

- **是什么**：`ai_provider` 只有平台一份；租户看到的是「平台配了哪些模型」。
- **为什么**：模型与密钥是**平台采购的资产**（一个租户一套 key 会让密钥数量随租户线性增长，
  且租户无从自证「我的数据只发给了哪家」）。
- **⚠️ 但调用记录是**租户级**：`ai_invocation.tenant_id` 是真的租户（谁花的钱、谁发的数据）。

### D2213　**没有调度器 / 没有自动分析**

- **是什么**：所有分析都是人点出来的。
- **为什么**：平台没有调度器（M16/M18/M21 三次同型判断）。写了「定时分析」而没有执行者，
  是本项目记过的坑（`MEMORY.md` 7.x）。

### D2214　**不自动重试**：每次尝试都是一条独立 invocation

- **是什么**：上游超时 / 5xx / 输出不合 schema → 直接返回错误码，**不**在服务端重试。
- **为什么**：AI 调用**按次计费**且**非幂等**（同一 prompt 两次可能不同答案）。
  服务端静默重试 = 替用户多花钱 + 让「为什么账单翻倍」无从解释。
- **代价**：前端要自己给「重试」按钮（`07` §四），且每次点击都新增一条 invocation（**这是对的**）。

---

## 三、领域服务（三个纯函数式裁判）

| 类 | 职责 | 为什么是领域服务 |
|---|---|---|
| `PromptBudget` | 按 `max-context-chars` 判「超了就拒」，并**按 code point** 截断（不切半个代理对） | 不变式，与 HTTP/Spring 无关（`MEMORY.md` 2.25） |
| `ReadOnlySqlGuard` | 白名单首关键字 + 禁多语句 | 同上；且它要能被**单测直接打**（不走数据库） |
| `JsonContract` | 按「期望形状」校验模型输出 | 同上；且它是**唯一**决定「输出算不算合格」的地方 |

---

## 四、⚠️ 三个「容易写成假的」地方

| # | 陷阱 | 正确做法 |
|---|---|---|
| 1 | 把 `response_format` 当保证 | 本地再校验一次（D2204）；⚠️ 守卫要有一个**故意返回坏 JSON 的桩**来证明校验真的生效 |
| 2 | 用 `System.currentTimeMillis()` 算 latency 却把「排队时间」也算进去 | 只在**发请求前**取起点；且记录 `status` 区分「超时」与「上游报错」 |
| 3 | 日上限用「当天 0 点」但服务器时区与 DB 时区不同 | 统一用 **UTC 日界**（`created_at >= date_trunc('day', now() AT TIME ZONE 'UTC')`）——⚠️ 与 M21 的 `timestamptz` 判定同族（`MEMORY.md` 3.1⑧） |

---

## 五、下一步

`02-domain-model.md`：5 个聚合 / 3 个状态机 / 值对象清单 / 非法转换清单。
