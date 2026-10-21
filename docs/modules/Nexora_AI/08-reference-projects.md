# Nexora_AI（M22）　08　参考项目

> 依据 §53（**记录格式**：项目 / 模块 / 参考项目 / GitHub / License / 参考内容）+ §54（清单）。
> ⚠️ **License 全部一手核实**（2026-10-20，`api.github.com/repos/<owner>/<repo>/license`），
> 不凭记忆写「MIT / Apache」。
> ⚠️ **一律不抄代码**：本模块是 Java 21 + 平台既有分层，参考的是**形状与坑**。

---

## 一、核实结果（一手）

| 项目 | GitHub | License（实测） | 核实方式 |
|---|---|---|---|
| **LiteLLM** | `BerriAI/litellm` | ⚠️ **GitHub SPDX = `NOASSERTION`**；`LICENSE` 正文：`enterprise/` 目录按 `enterprise/LICENSE`，**其余部分 MIT** | `api.github.com/repos/BerriAI/litellm/license`（`license.spdx_id` = `NOASSERTION`，`content` base64 解码后逐行读） |
| **Spring AI** | `spring-projects/spring-ai` | **Apache-2.0** | 同上（`LICENSE.txt`，11360 字节，标准 Apache 2.0 全文） |
| **LangChain4j** | `langchain4j/langchain4j` | **Apache-2.0** | 同上 |
| **openai-java** | `openai/openai-java` | **Apache-2.0** | 同上 |
| **OpenAI 结构化输出文档** | platform.openai.com/docs | 文档（引用，不复制） | 见 §三 |

⚠️ **LiteLLM 的 `NOASSERTION` 必须如实写**：这与 M20 的 Novu 完全同型（open-core，仓库根 MIT + 企业目录另许可）。
→ 判据沿用那次结案的口径：**能读能参考，但不能假设「整个仓库都 MIT」**。

⚠️ **本模块没有引入任何新依赖**（不引 Spring AI / LangChain4j / openai-java）——
只用 JDK 的 `java.net.http.HttpClient` + 平台已有的 Jackson。
→ **License 风险为 0**（不链接、不打包）。这一点是刻意选的：见 §四。

---

## 二、参考了什么（逐条对应本模块的设计）

### 2.1 LiteLLM —— 「provider 归一化」的形状

| 参考点 | 本模块的落点 | 不参考什么 |
|---|---|---|
| 把 N 家模型**收敛到一个请求/响应形状**（`/chat/completions` 风格） | `ChatCompletionPort` + `ChatRequest`/`ChatResponse`（`01` D2201） | ❌ 它的 Python 实现与大量 provider 分支 |
| 「provider 能力差异用**配置项**表达，不用子类」 | `supportsJsonSchema` 布尔（D2204） | ❌ 它的 fallback / 路由 / 重试策略（我们**不自动重试**，D2214） |
| 统一错误分类（超时 vs 上游错） | `AI_TIMEOUT`(504) / `AI_UPSTREAM_ERROR`(502) | ❌ 它的成本核算模型 |

### 2.2 Spring AI —— 「ChatClient / 端口分层」的形状

| 参考点 | 落点 |
|---|---|
| `ChatModel` 是**接口**，具体实现（OpenAI 等）在适配器层 | `domain/port/ChatCompletionPort` ↔ `adapter/output/llm/OpenAiCompatibleClient` |
| 结构化输出用「**请求带 schema + 本地解析**」两步 | D2204 的 `JsonContract` |
| Advisor 链（日志、重试、指标） | ⚠️ **不参考**：v1 只要「一次调用 + 一条记录」，引入 advisor 链会让「到底调了几次」变模糊（D2214） |

### 2.3 LangChain4j —— 「结构化输出 API」的形状

| 参考点 | 落点 |
|---|---|
| `responseFormat` / `JsonSchema` 的**显式类型**（而不是拼字符串） | `JsonContract` 的期望形状用 Java 记录描述，序列化成 JSON Schema |
| 「输出解析失败要能区分『不是 JSON』与『JSON 但字段不对』」 | ⚠️ v1 统一成 `AI_OUTPUT_INVALID`，但**明细里区分**（`detail` 写原因） |

### 2.4 openai-java —— **HTTP 字段名**的权威形状

| 参考点 | 落点 |
|---|---|
| `POST {baseUrl}/chat/completions` 的请求字段：`model` / `messages[{role,content}]` / `max_tokens` / `temperature` / `response_format` | `OpenAiCompatibleClient` 的请求构造 |
| 响应字段：`choices[0].message.content` / `usage.prompt_tokens` / `usage.completion_tokens` | 响应解析（⚠️ `usage` **可能缺失** → `estimated=true`，D2206） |
| 错误响应：`{"error":{"message","type"}}` | 翻译成 `AI_UPSTREAM_ERROR`，**不把上游 message 直接透给用户**（可能含内部信息） |

---

## 三、⚠️ 结构化输出的「现实」（这是本模块最不确定的一处，已查证）

| 事实 | 来源 | 本模块的处置 |
|---|---|---|
| OpenAI `response_format` 支持 `{"type":"json_schema", "json_schema":{...,"strict":true}}` | OpenAI 官方文档 + Azure OpenAI 结构化输出文档 | `supportsJsonSchema=true` 时走这条 |
| **`json_object` 只保证「是合法 JSON」，不保证符合 schema** | Azure 文档原文（「舊有的 JSON 模式…無法確保嚴格遵守所」） | 所以**必须本地校验**（D2204） |
| DeepSeek 等用 `{"type":"json_object"}`，且**prompt 里必须出现 "json" 字样** | DeepSeek 文档（经 2026-10 的中文实测文汇总） | `supportsJsonSchema=false` 时：请求体用 `json_object`，**且在 system prompt 末尾追加一句含 "JSON" 的指令** |
| 同一 `json_schema` 在不同模型/版本上支持度不同 | 2026-10 的多模型实测文 | 所以 `supportsJsonSchema` 是**每个 provider 自己配**的，不是按模型名猜 |

→ **结论：`response_format` 是「尽力而为」，`JsonContract` 是「最后一道」**。
⚠️ 这也是 `09` 里那条「故意返回坏 JSON 的桩」用例存在的原因 ——
**不测它，就等于相信 provider 的承诺**（`MEMORY.md` 2.2②）。

---

## 四、⚠️ 为什么不引 Spring AI / LangChain4j / openai-java

| 理由 | 说明 |
|---|---|
| **协议只有一种** | v1 只做 OpenAI 兼容（D2201）。为一种协议引入一整套抽象（advisor / memory / embedding / vectorstore）是**用不到的复杂度** |
| **依赖会带进 Spring 版本耦合** | Spring AI 会带它自己的一套 starter 与自动配置，与本仓 Boot 4 + 手工装配的风格冲突 |
| **「一次调用一条记录」是硬要求** | 框架的重试/缓存会**改变调用次数**，而我们的 `ai_invocation` 与日上限都**依赖真实次数**（D2206/D2207） |
| **License 风险** | 不链接 = 0 风险；参考形状 = 0 成本 |

⚠️ 若将来要接 Anthropic / Gemini 的**独有特性**（cache_control / thinking），
那时再评估引入 SDK —— 判据是「手写映射的成本是否已超过引入成本」，而不是「有个库就用」。

---

## 五、下一步

`09-test-plan.md`：用例 **2200–2230**（单测 / 架构守卫 / MockMvc / 持久化 / 前端 / 冒烟）。
