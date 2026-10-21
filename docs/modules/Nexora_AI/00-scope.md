# Nexora_AI（M22）　00　范围与边界

> 权威来源：实施文档 **§32 M22 AI**（1453–1500 行）+ §53（参考项目规则）+ §54（参考项目清单）
> + §34（页面清单 —— ⚠️ **本模块是第 4 次同型缺口**：没有「智能」段）。
> 模块短名 `ai` / 对外名 `Nexora_AI` / `order: 230`（`application.yml` 实测）。

---

## 一、§32 逐条归位（**4 项能力** —— 不概括，逐条写落点）

| # | §32 原文 | 归位 | 落点 |
|---|---|---|---|
| 1 | **AI Gateway**（OpenAI / Anthropic / Gemini / Local / Custom 五类 Provider） | ✅ 本模块 | `domain/model/AiProvider` + `domain/port/ChatCompletionPort` + `adapter/output/llm/OpenAiCompatibleClient`（⚠️ **v1 只做一种协议**，见 §三 #1） |
| 2 | **AI Ops**（输入 Metric/Log/Deployment/Server/Git/Database → 输出 Anomaly/RootCause/Recommendation/Risk/SuggestedAction） | ✅ 本模块 | `application/AnalysisCommandService` + `domain/model/AiAnalysis`（⚠️ **输入由调用方给**，见 §三 #2） |
| 3 | **AI SQL**（自然语言 → Schema Context → SQL → **Validation** → **ReadOnly** → Execute → Result） | ✅ 本模块 | `application/SqlProposalCommandService` + `domain/model/SqlProposal` + 执行走 **M17 的 `DatabaseQueryFacade`**（见 §三 #3） |
| 4 | **AI Report**（自然语言 → Dataset/Dimension/Metric/Chart） | ✅ 本模块 | `application/ReportDraftCommandService` + `domain/model/ReportDraft`（⚠️ **只产出草稿，不落 M18 的表**，见 §三 #4） |

⚠️ **§32 的每一张图都是一个「数据流」而不是「一个页面」** ——
原文第一句就是「AI 不是独立聊天窗口，而是平台能力」。
→ 因此本模块**没有会话（conversation）聚合、没有聊天页**（见 §三 #5）。

---

## 二、本模块**明确不做**的 8 件事（每条都有理由，不是「来不及」）

| # | 不做 | 理由（⚠️ 结论 + 理由都要能核实） |
|---|---|---|
| 1 | **流式（SSE / chunk）** | 全仓实测：`grep -rn "SseEmitter\|text/event-stream\|Flux<"` **0 命中** —— 平台至今没有任何流式通道。为 AI 单独引入一套（含前端消费、断线重连、超时语义）是**新基础设施**，不是本模块的内部实现。→ v1 阻塞式调用；⚠️ 长输出靠 `max-output-tokens` 夹住 |
| 2 | **工具调用（function/tool calling）** | 它会让模型**直接触发平台动作**（「帮我重启这台服务器」）。那需要「模型意图 → 权限点 → 二次确认」的完整链路 —— 与 M15 的「发起/审批/执行」三点同级，**不是 v1 能塞进一个模块的东西** |
| 3 | **RAG / 向量库** | 需要向量存储（平台没有）+ 切片/召回/重排策略。v1 的「上下文」由调用方直接给（见 §三 #2），**没有检索层** |
| 4 | **多轮对话 / 会话持久化** | §32 第一句就否掉了「独立聊天窗口」。→ 无 `conversation` 表、无 `message` 表 |
| 5 | **自动/定时分析** | 平台**没有调度器**（M16/M18/M21 同一判断，`00-scope` 三次记过）。「每分钟分析一次指标」在这里**没有执行者** |
| 6 | **模型微调 / 本地推理** | 那是模型侧的事。`Local Model` 在 v1 里等价于「一个 OpenAI 兼容的 base_url」（Ollama / vLLM 都提供该协议） |
| 7 | **成本结算 / 计费联动** | ⚠️ 与 M21 的边界：本模块**记录** token 用量（`ai_invocation`），但**不生成账单**。要按 AI 用量计费，得先有「按量计费」——那是 M21 `00-scope` §三 明确推到 v2 的能力 |
| 8 | **内容审核 / 敏感词** | 需要词库与策略（平台没有）。⚠️ 本模块只保证「**不回显密钥**」与「**输出当不可信输入**」两条 |

---

## 三、四个「v1 边界」的取舍（⚠️ 每条都是「不做完整版，但要说清代价」）

### 3.1 Provider 协议：只做 **OpenAI 兼容** 一种

§32 列了 5 类。⚠️ 但「5 类」是**产品清单**，不是「5 套协议」：

| 类 | 实际协议 |
|---|---|
| OpenAI / Custom / Local（Ollama、vLLM、LM Studio） | **OpenAI `/chat/completions`** |
| DeepSeek / 通义（DashScope 兼容模式）/ Moonshot / 智谱 | **OpenAI 兼容** |
| Anthropic / Gemini | 各自的 HTTP 形状（v1 **不接**） |

→ **v1 用「一个适配器 + 可配 base_url」覆盖绝大多数**（`AiProviderKind = OPENAI_COMPATIBLE`），
`ChatCompletionPort` 是端口，接 Anthropic/Gemini 时**加一个实现**（与 M21 的 `PaymentProvider` 同款）。
⚠️ **代价**：v1 用不了 Anthropic/Gemini 的独有特性（如 cache_control、thinking）；
⚠️ **收益**：不为「还没人用的两个协议」写两套 JSON 映射与两套错误码翻译。

### 3.2 AI Ops 的输入：**调用方给上下文**，本模块不读别的模块

§32 说输入是 Metric/Log/Deployment/Server/Git/Database。
⚠️ 若本模块去读这 6 个模块，它会变成**全平台的汇聚点**（任何模块的表结构变化都会波及 AI），
而且「读什么、读多少」变成 M22 替每个模块做决定。

→ **v1：请求体里带 `context`（有界文本 + 结构化摘要）**，由**调用方**（前端页 / 将来的自动化）决定送什么。
⚠️ 代价：调用方要自己组装上下文（前端在 M12/M13 的页面上「把当前视图发给 AI」很自然）；
⚠️ 收益：**0 个新的跨模块依赖**，且「AI 看到了什么」在请求里可查（`ai_invocation.request_digest`）。

### 3.3 AI SQL：**执行**复用 M17，**生成**只产出「提案」

链路（§32 的 7 步）拆成两个动作，**中间必须有人点一次**：

```
POST /ai/sql/proposals        → 生成 + 本地校验（只读白名单）→ 落 SqlProposal(PROPOSED)
POST /ai/sql/proposals/{id}/execute → 二次确认 + 走 M17 的 DatabaseQueryFacade → EXECUTED
```

⚠️⚠️ **为什么不能「生成即执行」**：模型输出是**不可信输入**。
「只读白名单校验」能挡住 `DROP TABLE`，但挡不住「`SELECT * FROM 用户表` 把 PII 拉出来」——
后者只有人看一眼 SQL 才能判断。→ 执行**必须是独立动作 + 二次确认 + 独立权限点**。

⚠️ **Schema Context 也由调用方给**（M17 的 `api` 包只有 `execute`，**没有 schema 门面** —— 实测）。

### 3.4 AI Report：只产出**草稿**，不写 M18 的表

§32 说生成 Dataset/Dimension/Metric/Chart。
⚠️ 但 M18 的 `Dataset` 需要 `connectionId` + SQL + 参数定义 + **校验过**（`REPORT_DATASET_NOT_VALIDATED`）——
AI 生成的东西**必然未校验**，直接落库会立刻产出一批「点了就 400」的脏数据。

→ **v1：返回一个 `ReportDraft`（内存对象 + 一条 invocation 记录）**，
前端拿它**预填** M18 的新建表单，由用户确认后走 M18 自己的端点（含校验）。
⚠️ 收益：M22 **完全不依赖 M18**（0 跨模块契约）；且「AI 生成的东西没被校验过」这件事在 UI 上是显式的。

---

## 四、与其它模块的边界

| 事 | 谁做 |
|---|---|
| 租户是否存在 / 是否有权调用 AI | **M01 / M03**（本模块只存 `tenant_id`，权限点走 `ai:*`） |
| SQL 的**只读执行**与超时 | **M17**（`DatabaseQueryFacade.execute`，它自己就有只读检查器 + 只读会话） |
| 数据集/图表的**创建与校验** | **M18**（本模块只给草稿） |
| 指标/日志/部署的**数据本身** | **M12 / M13 / M15**（本模块不读，由调用方送上下文） |
| 密钥的**加密存储** | **Core 的 `SecretCipher`**（M10/M14/M17 同款：密文存本模块的列里） |
| 按 AI 用量**收费** | **M21**（v1 只记录 token，不生成账单） |
| 通知「分析完成」 | **M20**（`ObjectProvider`，缺失 → 跳过 + WARN） |

---

## 五、本模块的风险面（设计时就要说清）

| # | 风险 | v1 的处置 |
|---|---|---|
| 1 | **密钥泄露** | `SecretCipher` 加密存列；⚠️ 响应体**永不返回**密钥（连掩码都不给，只给「已配置/未配置」） |
| 2 | **数据外发**（把租户数据发给第三方模型） | 调用需要 `ai:invoke`（高危）+ 二次确认；`ai_invocation.request_digest` 记录**摘要**（不存原文） |
| 3 | **模型输出当指令** | 输出**只**用于「填表单 / 展示」，**永不**被当作可执行动作（无工具调用，见 §二 #2） |
| 4 | **token 爆炸 / 费用失控** | `max-context-chars` + `max-output-tokens` + **租户级日调用上限**（`ai:daily-call-limit`） |
| 5 | **上游不稳定** | 超时（`ai:timeout-seconds`）+ 上游 5xx → `AI_UPSTREAM_ERROR`（502，可重试）+ 调用记录留 `error_code` |
| 6 | **模型输出不是合法 JSON** | **本地按 schema 校验**（不信 `response_format` 的承诺）→ 不合法 = `AI_OUTPUT_INVALID`（502，可重试） |

---

## 六、§34 的缺口（**第 4 次同型**）

§34 的段落是：工作台 / 企业 / 项目 / 测试 / 运维 / CI/CD / 部署 / 数据 / 计费（M21 补的）——
**没有「智能」段**。

⚠️ 前三次：M13 日志、M16 制品、M21 计费。**这是第 4 次**。
→ 本稿新增 **3 页** 并**回写 §34**（`07` §八）：

| 路由 | 页面 |
|---|---|
| `/ai` | AI 概览（Provider 状态 + 调用记录 + 用量） |
| `/ai/ops` | AI 运维分析（送上下文 → 看结论 → 历史） |
| `/ai/sql` | AI SQL（自然语言 → 提案 → 校验结果 → 执行/拒绝） |

⚠️ **AI Report 没有独立页面**：它是 M18 新建表单上的一个「AI 起草」按钮（`07` §五）。
→ 页面数 3（不是 4）。

---

## 七、下一步

`01-module-design.md`：决策编号 **D2201–D2214**（与 `00` 的编号**互相独立**）。
