# Nexora_AI（M22）　09　测试计划

> 用例编号 **2200–2258**。⚠️ 每条都要有**落点**；未覆盖的**如实登记**（§八）。
> ⚠️ 本模块的核心风险是「**我们以为模型会给对的 JSON**」与「**我们以为只读校验挡住了写**」——
> 这两件事各有一条**故意失败**的用例（2209 / 2212）。

---

## 一、领域单测（2200–2215，`Nexora_AI/src/test`）

| # | 用例 | 断言要点 |
|---|---|---|
| 2200 | `ProviderCode` 合法/非法 | `openai-main` ✅；`OpenAI` / `a` / `a_b` ❌ |
| 2201 | `BaseUrl` 不以 `/` 结尾 | `https://x.com/v1` ✅；`https://x.com/v1/` ❌；`ftp://` ❌ |
| 2202 | ⚠️ **`ApiKey.toString()` 不含明文** | `assertThat(key.toString()).doesNotContain("sk-")` —— 防日志泄露 |
| 2203 | `PromptBudget` 按 **code point** 截断 | 用 emoji（代理对）构造，断言结果**不含孤立代理**且 `length ≤ 上限` |
| 2204 | `PromptBudget` 超限**报错**（不是静默截断） | `AI_CONTEXT_TOO_LARGE`（D2208） |
| 2205 | `ReadOnlySqlGuard` 放行 | `select 1` / `WITH t AS (SELECT 1) SELECT * FROM t` / `EXPLAIN SELECT 1` / 前置注释 |
| 2206 | `ReadOnlySqlGuard` 拒绝写 | `drop table t` / `update t set a=1` / `insert into t values(1)` |
| 2207 | ⚠️ **拒绝多语句** | `select 1; drop table t` ❌（分号分隔） |
| 2208 | ⚠️ **拒绝「注释前置的写」** | `/* hi */ drop table t` ❌（去注释后再判首关键字） |
| 2209 | ⚠️⚠️ **拒绝「CTE 里的写」** | `WITH x AS (INSERT INTO t VALUES(1) RETURNING *) SELECT * FROM x` ❌ —— ⚠️ 首关键字是 `WITH`，**只看首词会放行**，必须额外扫写关键字 |
| 2210 | `InvocationStatus` 自转换被拒 | `SUCCEEDED → SUCCEEDED` ❌ |
| 2211 | `ProposalStatus` 非法转换 | `EXECUTED → EXECUTED` / `REJECTED → EXECUTED` / `FAILED → EXECUTED` ❌（`AI_ILLEGAL_TRANSITION`） |
| 2212 | ⚠️⚠️ **`JsonContract` 对「坏 JSON」报 `AI_OUTPUT_INVALID`** | 喂 `{"findings": []}`（空）与 `not json at all`，两例都要拒 |
| 2213 | `AiAnalysis` findings 为空被拒（领域层） | 与库层 CHECK 双保险 |
| 2214 | `SqlProposal` 执行未校验的提案被拒 | `AI_SQL_NOT_READ_ONLY`（**即使落库时 `validationPassed=true` 也要在 execute 时重判**） |
| 2215 | `TokenUsage` 的 `estimated` 标记 | 上游有 `usage` → `false`；无 → `true`（D2206） |

---

## 二、架构守卫（2216–2222，`BillingArchitectureTest` 同款位置）

| # | 规则 |
|---|---|
| 2216 | 分析范围非空（`> 30` 类 + `AiWriteSupport` 在内） |
| 2217 | 领域层不依赖 application / adapter / infrastructure；不依赖 Spring |
| 2218 | ⚠️ **`ChatCompletionPort` 的实现恰好 1 个**（`OpenAiCompatibleClient`）—— 加 Anthropic 实现会红，逼人改 `00` §3.1 |
| 2219 | ⚠️ **15 条端点每条都有 `@RequiresPermission`**，且**扫到的条数 == 15**（只断言「非空」时漏写整个控制器仍绿） |
| 2220 | ⚠️ 动数据的 5 条端点绑定**正确**的权限点（`POST /ops/analyses`→`ai:invoke`、`POST /sql/proposals`→`ai:invoke`、`execute`/`reject`→`ai:sql:execute`、`PATCH /providers/{id}`→`ai:platform:manage`） |
| 2221 | ⚠️ 审计动作**恰好 6 个**（`AiWriteSupport` 的常量，`MEMORY.md` 1.6） |
| 2222 | ⚠️ **没有 `api` 包 / 没有 `events` 包**（v1 零跨模块契约、0 事件） |

⚠️ 2218/2219/2221 三条都要做**红验证**（临时破坏 → 精确变红 → 复原）。

---

## 三、MockMvc（2223–2232，`Nexora_App/src/test`）

⚠️ **`ChatCompletionPort` 用 `@MockitoBean` 替身**：本类**不测真模型**（那需要外部网络与密钥），
只测「拿到模型输出之后本模块怎么处理」。

| # | 用例 | 断言 |
|---|---|---|
| 2223 | 建 provider 缺 `confirmed` → 428 | `CONFIRMATION_REQUIRED` |
| 2224 | 建 provider → 201，**响应里没有 `apiKey`** | `jsonPath("$.data.apiKey").doesNotExist()` + `hasApiKey=true` |
| 2225 | 分析 → 201 + findings 分组 | 桩返回 3 条 findings |
| 2226 | ⚠️ 上下文超上限 → **400 `AI_CONTEXT_TOO_LARGE`**（不是截断） | 传超长 context |
| 2227 | ⚠️ 日上限 → **429 `AI_CALL_LIMIT_EXCEEDED`** | 把上限配成 1，第二次调用 429 |
| 2228 | ⚠️ 桩返回**坏 JSON** → **502 `AI_OUTPUT_INVALID`** | 且**不产生** `ai_analysis` 行（失败不产出结论） |
| 2229 | 生成 SQL 提案 → 201 `PROPOSED` | 校验通过 |
| 2230 | ⚠️ 桩返回 `DROP TABLE` → 提案落库但 `validationPassed=false` | **仍然 201**（人能看见模型写了什么），执行时 400 |
| 2231 | ⚠️ 重复执行同一提案 → **409 `AI_ILLEGAL_TRANSITION`** | 状态机是闸门，不是幂等键 |
| 2232 | ⚠️ 成员（只有 `ai:view`）调 invoke → 403；调 GET 列表 → 200 | 两个方向都断言 |

---

## 四、持久化集成（2233–2240，真库）

| # | 用例 | 断言 |
|---|---|---|
| 2233 | provider 唯一 code | 第二次插入 → 409 翻译 |
| 2234 | provider 乐观锁 | 旧 version 更新 → 空（→ 409） |
| 2235 | ⚠️ **日上限计数只数本租户当日** | 造 3 条（今天 2 + 昨天 1 + 别的租户 1）→ 计数 = 2 |
| 2236 | invocation **一次写定**（没有 PENDING） | `SUCCEEDED` 落库且 `error_code` 为空；`FAILED` 落库且 `error_code` 非空 |
| 2237 | ⚠️ **`FAILED` 必须有 `error_code`** | 直接插非法组合 → 库层拒（P14 已验，这里验**仓储层**也会翻译） |
| 2238 | analysis findings jsonb 往返 | 读回来 `kind` 与 `summary` 完全一致（⚠️ 不用字符串相等断言，`MEMORY.md` 2.11） |
| 2239 | proposal 跨租户隔离 | 租户 B 查不到租户 A 的提案 |
| 2240 | ⚠️ **执行后 `executed_rows` 非空** | 状态与行数的库层约束在**仓储写入路径**上也成立 |

---

## 五、前端（2241–2248）

| # | 用例 |
|---|---|
| 2241 | `formatTokens`：千分位 + `estimated` 时带 `~` 前缀 |
| 2242 | `describeFindingKind` 五类都有文案（缺一类 = 页面上一个空白标签） |
| 2243 | `describeAiError` 覆盖 16 个码（与后端枚举对齐由 `error-message-parity` 的 `AI_` 前缀守） |
| 2244 | 路由装配：3 条都能解析 + 都包 `RequirePermission` + 菜单不指向 404 |
| 2245 | 模块描述符：`name/artifact/displayName/order` 与 `application.yml` 一致 |
| 2246 | ⚠️ 上下文输入框**显示字符数与上限**（超限时按钮禁用 + 文案） |
| 2247 | ⚠️ `SUGGESTED_ACTION` 的卡片**必须**带「不会自动执行」标注 |
| 2248 | ⚠️ 校验不通过的提案：执行按钮 `disabled`（不是隐藏） |

---

## 六、真实 HTTP 冒烟（2249–2258，`.workbuddy-ai/e2e/m22_smoke.py`）

⚠️ **外部依赖从哪来**（`skill` §四 #1）：**一个本地 OpenAI 兼容的假上游**。
→ 用 Python 起一个 20 行的 `http.server`，`POST /chat/completions` 返回固定 JSON。
⚠️ 这样验的是**真的 HTTP 客户端 + 真的 JSON 解析 + 真的落库**，而不是 MockMvc 的替身。

| # | 步骤 |
|---|---|
| 2249 | 起假上游（127.0.0.1:18099），建 provider 指向它 → 201 |
| 2250 | `GET /ai/limits` → 四个字段 |
| 2251 | 分析 → 201 + 3 条 findings + **落库可查**（`GET /analyses/{id}`） |
| 2252 | ⚠️ 假上游返回**坏 JSON** → 502 `AI_OUTPUT_INVALID`，且 `GET /analyses` 条数**没增加** |
| 2253 | 生成 SQL 提案 → 201 `PROPOSED` + `validationPassed=true` |
| 2254 | ⚠️ 假上游返回 `delete from t` → 提案 `validationPassed=false` + 执行 → 400 `AI_SQL_NOT_READ_ONLY` |
| 2255 | ⚠️ 执行合法提案 → `EXECUTED` + `executedRows` 有值（走**真 M17**，真库 `nexora_e2e`） |
| 2256 | ⚠️ 再执行一次 → 409 `AI_ILLEGAL_TRANSITION` |
| 2257 | 报表草稿 → 201 + `draft.chartType` 在 8 种之内 |
| 2258 | ⚠️ 调用记录：`GET /ai/invocations` 的条数 == 上面成功+失败的次数（**失败也计次** —— D2207） |

---

## 七、DDL 探针（**24/24 已跑**，`03` §四）

`.workbuddy-ai/e2e/m22_probe.sql` —— 5 条闸门正反各验 + 断言 `mismatches = 0` / `total = 24`。

### 7.1 已落地：枚举 / 值对象与库层 `CHECK` 的一致性守卫（19 项）

> `AiEnumConsistencyTest`（`domain/model` 包内）。本模块 **18 条唯一命名 `CHECK`** 逐条被引用
> （`grep` 反向核过）。首跑即绿 —— 守卫类测试的红只能由**变异**证明（见下表 30 条）。

| # | 用例 | 覆盖的库层约束 / 交叉断言 |
|---|---|---|
| 1 | 编码正则逐字同源，**最小长度 2** | `ck_ai_provider_code`（`{1,31}` 是闭区间：`a` 被拒） |
| 2 | 类型是单值域 | `ck_ai_provider_kind`（枚举也只有 1 个常量） |
| 3 | 基地址：`http(s)` + 不以 `/` 结尾 + 500 | `ck_ai_provider_base_url`（两侧边界） |
| 4 | 超时 1–120 / 输出上限 1–32768 | `ck_ai_provider_timeout` + `ck_ai_provider_max_tokens` + **列默认值落在区间内** |
| 5 | 平台级：`tenant_id` 恒 0 | `ck_ai_provider_platform` |
| 6 | 密钥：空白归一成 `NULL`、`toString` 不泄明文 | `encrypted_api_key` 可空 + `ApiKey` |
| 7 | 调用目的三态 | `ck_ai_invocation_purpose` |
| 8 | **调用状态只有两态，没有 `PENDING`** | `ck_ai_invocation_status`（append-only 的直接后果） |
| 9 | token 与延迟非负 | `ck_ai_invocation_tokens` + `ck_ai_invocation_latency` |
| 10 | 摘要 64 位小写 hex | `ck_ai_invocation_digest`（探针等价 + `PromptDigest.of` 产物） |
| 11 | **错误码与状态是双条件** | `ck_ai_invocation_error`（四象限 × `isConsistent()`） |
| 12 | **`findings` 必须是非空数组** | `ck_ai_analysis_findings`（`jsonb_array_length` 而非 `array_length`） |
| 13 | 主题 / 结论非空白，主题列宽 200 | `ck_ai_analysis_subject` + `ck_ai_analysis_summary` |
| 14 | `FindingKind` 无库层约束（在 JSONB 里） | 如实登记，不编假守卫 |
| 15 | 提案四态 + 迁移闭包（3 条出边） | `ck_ai_proposal_status` + `allowedTargets()` |
| 16 | **执行行数与状态是双条件** | `ck_ai_proposal_rows`（四态产出行全部放行） |
| 17 | 校验不通过必须有原因（单向，刻意） | `ck_ai_proposal_validation` + `requireExecutable()` |
| 18 | 提案上限：自然语言 2000 / SQL 20000 | `varchar(2000)` + 两个常量 |
| 19 | 结构：跨模块软引用 / 两张表 append-only / 编码全局唯一 / 无占位符 | `provider_id`/`connection_id` 无外键；无 `ai_conversation`/`ai_message`；`uk_ai_provider_code UNIQUE (code)` 不带 `tenant_id` |

#### ⚠️ 两条「必须按这个姿势测」的判据

1. **双条件必须写成布尔等值 `(A) = (B)`，不是单向 `OR`。**
   `ck_ai_invocation_error` 若是 `status <> 'FAILED' OR error_code IS NOT NULL`，只挡住
   「失败没原因」这一半，**「成功却带错误码」照样落库** —— 界面同时显示「成功」和一条失败原因。
   用例 11 断言块里是 `=` 形态且不含 ` OR `，并用 `isConsistent()` 在四象限上逐格比对真值
   （这个判据目前只有本测试在用，它是库层约束的领域侧镜像，改任一侧都必须红）。
2. **空数组判据要选对函数。** `array_length(arr, 1)` 对空数组返回 `NULL`，而 `CHECK` 只在
   `FALSE` 时判违反 ⇒ 空数组**静默通过**（M20 的真实事故）；`jsonb_array_length` 返回 **0**，
   配 `> 0` 才生效。用例 12 用 `doesNotContainPattern("(?<!jsonb_)array_length\\(")` 防止
   有人「顺手统一写法」把闸门改回失效版本。

#### 一处「库层管不了」，如实登记

| 位置 | 现状 | 方向 |
|---|---|---|
| `FindingKind`（JSONB 数组元素的种类） | 库层只能校验「是数组且非空」，管不了元素种类 | 只有领域层能拦；不编假守卫，只钉住「迁移里确实没有种类约束」这个现状 |

#### 变异表（**30 次 30 红**，首轮即全红）

| # | 变异 | 结果 |
|---|---|---|
| 1–6 | Provider：编码 `{1,31}`→`{0,31}` / 类型多一值 / 基地址放过尾斜杠 / 超时 120→60 / 输出上限 32768→16384 / 平台闸门 `= 0`→`>= 0` | 各 1 红 |
| 7–11 | 调用：目的少一值 / 状态多 `PENDING` / token 只校验 prompt / 延迟允许负 / 摘要允许 63 位 | 各 1 红 |
| 12 | **错误码双条件退化成单向 `OR`** | 1 红 |
| 13–15 | 分析：findings `> 0`→`>= 0` / 主题允许空白 / 结论允许空白 | 各 1 红 |
| 16–18 | 提案：状态少 `REJECTED` / **行数双条件退化成单向 `OR`** / 校验原因单向改双向 | 各 1 红 |
| 19–23 | 领域层：`ProviderCode` 正则 / `BaseUrl` 尾斜杠 / 超时常量 / 输出上限常量 / 密钥归一 | 各 1 红 |
| 24–30 | `isConsistent()` 恒真 / 失败调用允许空白错误码 / 允许空 `findings` / 允许负行数 / token 只校验 prompt / `PromptDigest` 允许 63 位 / 不通过校验可不写原因 | 各 1 红 |

迁移的 18 次变异全部**字节级还原**，`git diff --stat -- src/main` 为空。

#### 本轮踩到的两个坑（都是探针错，不是实现错）

1. **`restore(...)` 不校验** —— 边界探针若用 `AiProvider.restore(...)` / `AiInvocation.restore(...)`
   构造，永远不会抛异常，断言「必须拒」直接失败。**读路径的工厂绕过校验，探针必须走 `create` /
   `succeeded` / `failed`。**
2. **`jsonb_array_length` 里含 `array_length` 子串** —— `doesNotContain("array_length(findings")`
   对正确的实现也报红。要加负向先行断言 `(?<!jsonb_)array_length\(`。

---

## 八、⚠️ 未覆盖项（**如实登记，不用折衷冒充**）

| # | 未覆盖 | 为什么 | 影响 |
|---|---|---|---|
| 1 | **真模型**（OpenAI / DeepSeek）的输出质量 | 需要密钥与外网，且**不确定**（同一 prompt 两次不同） | 「结论好不好」未被验证；「管线对不对」由 2249–2258 覆盖 |
| 2 | **流式** | v1 不做（D2202） | —— |
| 3 | **Anthropic / Gemini 协议** | v1 不做（D2201）；由 2218 守卫挡着 | 加了实现会红 |
| 4 | **多租户并发打日上限的精确性** | 有意的竞态（D2207），不写分布式锁 | 可能多 1–2 次；「绝不超」不是目标 |
| 5 | **M18 的「AI 起草」按钮** | ✅ **已实现 + 视觉 e2e 已做**（2026-10-20）：组件在 `modules/ai/components/AiReportDraftButton.tsx`，M18 只 import 一个组件（**不 import `aiApi`**）。浏览器验证 **11/11**（`.workbuddy-ai/e2e/m22_ui_ai_draft.mjs`）：点开 → 填自然语言 → 生成 → **表单被预填**（名称/SQL/描述）→ 取消后**列表里没有这条**（草稿未落库） | ⚠️ 「预填后**保存**」这一段未验（它走 M18 自己的端点，且需要校验） |
| 6 | **`O-55`（老租户拿不到 `ai:*`）** | 那是 M03 的问题，不在本模块修 | 真实升级时**必须**手工授权，已在冒烟前置里写明 |

---

## 九、下一步

实现顺序：领域层 → 持久化 + 探针 → 应用层 → Web + MockMvc → 前端 → 冒烟。
