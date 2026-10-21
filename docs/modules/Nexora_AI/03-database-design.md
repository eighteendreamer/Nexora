# Nexora_AI（M22）　03　数据库设计

> 迁移：`backend/modules/Nexora_AI/src/main/resources/db/migration/ai/V2200__ai_core.sql`
> **版本段 2200–2299**（M21 占 2100–2199、M23 占 2300–2399 —— 实测 `find … | sort -V` 的下一段）。
> **Schema `platform`**（`V1__init_schemas.sql` 的注释原文：「通知、对象存储、计费、AI、插件（M19-M23）」）。

---

## 一、4 张表

| # | 表 | 归属 | 行数预期 |
|---|---|---|---|
| 1 | `platform.ai_provider` | 平台级（`tenant_id = 0`，有 CHECK 钉住） | 个位数 |
| 2 | `platform.ai_invocation` | 租户级，**append-only** | 随调用线性增长（**唯一会长的表**） |
| 3 | `platform.ai_analysis` | 租户级 | 与分析次数同阶 |
| 4 | `platform.ai_sql_proposal` | 租户级，有状态演进 | 与生成次数同阶 |

⚠️ **没有** `ai_conversation` / `ai_message`（`00` §二 #4）。
⚠️ **没有** `ai_report_draft`（D2211：草稿不落库）。

---

## 二、5 条库层闸门（每条都在探针里**正反各验一次**）

| # | 闸门 | 约束 | 为什么放在库层 |
|---|---|---|---|
| ① | `code` 形状 | `ck_ai_provider_code CHECK (code ~ '^[a-z][a-z0-9-]{1,31}$')` | 编码是**对外契约**（前端按 code 引用），任何写入路径都要过 |
| ② | `base_url` 形状 | `CHECK (base_url ~ '^https?://' AND base_url !~ '/$')` | 以 `/` 结尾会在拼 `/chat/completions` 时出 `//`（某些网关会 404）——**只在运行时才发现的错** |
| ③ | `request_digest` 形状 | `CHECK (request_digest ~ '^[0-9a-f]{64}$')` | 摘要错了就等于「复盘线索丢了」，而它**不会被任何逻辑读到**（只被人查） |
| ④ | `findings` 非空数组 | `CHECK (jsonb_typeof(findings)='array' AND jsonb_array_length(findings)>0)` | 「空结论」与「模型没答」不可区分 → 库层直接拒（`MEMORY.md` 5.7 同族） |
| ⑤ | 状态 × 行数一致 | `CHECK ((status='EXECUTED') = (executed_rows IS NOT NULL))` | 「执行了但没记行数」= 事后查不出影响面 |

另外三条**一致性**约束（不是「形状」但同样重要）：

| 约束 | 含义 |
|---|---|
| `ck_ai_provider_platform CHECK (tenant_id = 0)` | 平台级资产 —— 有人插入租户级 provider 会立刻炸 |
| `ck_ai_invocation_error CHECK ((status='FAILED') = (error_code IS NOT NULL))` | 「失败但没原因」与「成功却有错误码」都不允许 |
| `ck_ai_proposal_validation CHECK (validation_passed OR validation_message IS NOT NULL)` | 校验不通过必须有**人能看懂的那句话** |

---

## 三、⚠️ 索引（只有 3 个 —— 每张「会长的表」一个）

| 索引 | 服务谁 |
|---|---|
| `idx_ai_invocation_tenant_time (tenant_id, created_at DESC)` | ① 调用记录列表；② **日上限计数**（`tenant_id = ? AND created_at >= 今日 UTC 0 点`） |
| `idx_ai_analysis_tenant_time (tenant_id, created_at DESC)` | 分析历史 |
| `idx_ai_sql_proposal_tenant_time (tenant_id, created_at DESC)` | 提案列表 |

⚠️ `ai_provider` **只有** `uk_ai_provider_code`：它是十位数以内的平台配置表，
给它加「按 enabled 查」的索引是**过度设计**（全表扫 10 行比走索引快）。

⚠️ **日上限计数的时区**：`created_at >= date_trunc('day', now() AT TIME ZONE 'UTC')` ——
统一 UTC 日界。⚠️ 不要用 `now()::date`（那是**会话时区**的日期，随部署环境变；
`MEMORY.md` 3.1⑧ 同族）。

---

## 四、DDL 探针（**24/24**，2026-10-20 实测）

`.workbuddy-ai/e2e/m22_probe.sql` —— 把 `V2200` 的 DDL 复制到临时 schema `aiprobe`，
逐条跑「合法插入 / 非法插入」，把结果写进 `aiprobe.result` 再断言。

```
=== 断言：不匹配数必须为 0 ===
 mismatches
------------
          0
=== 断言：用例数必须为 24 ===
 total
-------
    24
```

24 条用例分布：

| 组 | 用例 | 覆盖 |
|---|---|---|
| ① code 形状 | P01–P04 | 合法 / 大写 / 单字符（`{1,31}` 下限）/ 重复 |
| ② base_url | P05–P06 | 以 `/` 结尾 / 非 http |
| ③ 上限 + 平台级 | P07–P10 | `timeout=0` / `max_tokens=40000` / `tenant_id=7` / `kind=ANTHROPIC` |
| ④ invocation | P11–P15 | 合法 / digest 非 hex / 成功带错误码 / 失败无错误码 / 失败带错误码 |
| ⑤ analysis | P16–P18 | 空数组 / 非数组 / 一条 |
| ⑥ proposal | P19–P24 | EXECUTED 无行数 / PROPOSED 带行数 / EXECUTED 带行数 / 无原因 / 有原因 / 未知状态 |

⚠️ **顺带验掉的三个「我不确定」**：
1. `{1,31}` 在 PG 的 POSIX 正则里**是闭区间**（`'a'` 被拒、`'openai-main'` 通过）；
2. `jsonb_typeof(...)='array'` 对**对象**返回 `object` → 非数组被拒（P17）；
3. 布尔等值约束 `(status='EXECUTED') = (executed_rows IS NOT NULL)` 在 PG 里**两边都管**
   （P19 拒「有状态没行数」、P20 拒「没状态却有行数」）—— 只写一半会漏。

---

## 五、与 M21 的迁移纪律对照（避免重复踩坑）

| 纪律 | 本模块的落点 |
|---|---|
| 只新增、不改已应用迁移 | `V2200` 是**新增**；`platform` schema 早已存在（`V1`），不需要 `CREATE SCHEMA` |
| 迁移里**不得**出现「美元符紧跟左花括号」 | 本文件无 `DO $$ ... $$`（探针才有，探针不在迁移里） |
| 可空列进唯一索引会去重失效 | 本模块**没有**「可空列唯一」需求（`uk_ai_provider_code` 是 `NOT NULL`） |
| `timestamptz` 判定用 `epoch` 算术 | 本模块**不做**「按天分桶的 SQL 聚合」——日上限只数行数 |

---

## 六、下一步

`04-api-contract.md`：14 端点 / 6 处二次确认 / 1 处幂等（执行）。
