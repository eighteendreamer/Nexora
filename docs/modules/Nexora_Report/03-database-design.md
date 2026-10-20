# Nexora_Report（M18）　03　数据库设计

> 承接 `02`。迁移：`backend/modules/Nexora_Report/src/main/resources/db/migration/report/V1800__report_core.sql`
> （版本段 **1800–1899**；schema **`data`** —— 读自 `V1__init_schemas.sql` 的
> 「数据集、报表、Dashboard（M18）」，不是猜的）。

---

## 一、三张表

| 表 | 聚合 | 行数量级 | 生命周期 |
|---|---|---|---|
| `data.dataset` | `Dataset` | 十–百 | 软删（名字释放） |
| `data.chart` | `Chart` | 百 | 软删 |
| `data.dashboard` | `Dashboard` | 十 | 软删 |

⚠️ **没有 `report` 表**（`00` §三）；⚠️ **没有 `datasource` 表**（归 M17）。

---

## 二、索引（每条都有消费它的查询）

| 索引 | 表 | 服务的查询 |
|---|---|---|
| `uk_report_dataset_name`（部分） | dataset | 重名判定 + 按名查；**软删后释放** |
| `idx_report_dataset_list`（部分） | dataset | 列表页（租户 + 时间倒序） |
| `uk_report_chart_name`（部分） | chart | 重名判定 |
| `idx_report_chart_dataset`（部分） | chart | 「这个数据集被哪些图表引用」（删前检查 + `chartCount`） |
| `idx_report_chart_list`（部分） | chart | 图表列表 |
| `uk_report_dashboard_name`（部分） | dashboard | 重名判定 |
| `idx_report_dashboard_list`（部分） | dashboard | 看板列表 |

⚠️ **为什么三张表都用部分唯一索引**：它们都可软删（`01` D1806）。
用普通唯一索引会让「删掉的那个名字」永久占位 —— 用户会得到「名字已存在」却看不到它
（`MEMORY.md` 3.1⑥ 同族）。

---

## 三、CHECK 清单（逐条与 `02` 对账）

| 约束 | 表 | 内容 | 与领域层的关系 |
|---|---|---|---|
| `ck_report_dataset_name_shape` | dataset | `btrim` 非空、无首尾空白、无控制字符 | 值对象 trim 后落库 |
| `ck_report_dataset_sql_shape` | dataset | 非空白 + `char_length ≤ 20000` | `SqlText` 同源 |
| `ck_report_dataset_parameters` | dataset | `null` 或数组且 ≤ 20 | `DatasetParameter` 集合级（元素形状在应用层） |
| `ck_report_dataset_columns` | dataset | `null` 或数组且 ≥ 1 | 「校验过就至少一列」 |
| **`ck_report_dataset_validated_shape`** | dataset | ⚠️ **双向**：`validated_at` 与 `columns_snapshot` 同时有 / 同时无 | `02` §2.4 |
| `ck_report_chart_name_shape` | chart | 同上 | —— |
| `ck_report_chart_type` | chart | 8 种枚举 | `ChartType` |
| `ck_report_chart_group_by` | chart | `null` 或数组 ≤ 3 | —— |
| `ck_report_chart_metrics` | chart | 数组、0–5 个 | —— |
| **`ck_report_chart_type_payload`** | chart | ⚠️⚠️ **类型 × 载荷矩阵**（8 种全覆盖） | `02` §3.2 的**第二道** |
| `ck_report_dashboard_name_shape` | dashboard | 同上 | —— |
| `ck_report_dashboard_items` | dashboard | 数组、≤ 24 项 | 元素形状（`x+w ≤ 12`）在应用层 |

### ⚠️⚠️ `ck_report_chart_type_payload` 是本表最重的一条

它把 `02` §3.2 的**五组搭配**写进库层：

```text
TABLE  → group_by 空 + metrics 空
KPI    → group_by 空 + metrics 1
PIE/FUNNEL/RANKING → group_by 1 + metrics 1
LINE/BAR/AREA      → group_by 1–2 + metrics 1–5
```

**为什么应用层已经校验了还要写一遍**：应用层是**唯一给得出可读消息**的地方，
而库层这条挡的是「绕过应用层直接写库」与「将来某个新入口忘了调校验」
（`MEMORY.md` 3.6：领域层可比库层严，反向危险 —— 这里两者**同宽**）。
⚠️ **8 种类型必须全部出现在这条约束里** —— 漏一种会让那种类型**永远插不进去**，
而错误只会表现为「保存图表失败」。第 16–20 条实测就是在验这件事。

### ⚠️ 库层**不做**的（如实登记）

| # | 不做 | 为什么 |
|---|---|---|
| 1 | `parameters` 里**每个元素**的形状（`name` 正则 / `type` 枚举） | CHECK **不能带子查询**；`jsonb_path_exists` 可以，但写出来的正则与 Java 那份必然漂移 → 元素形状**只在应用层**校验 |
| 2 | `dashboard.items` 的 `x+w ≤ 12` / `chartId` 不重复 | 需要逐元素算 —— 同上 |
| 3 | `chart.metrics[].field` 是否在列快照里 | 跨列（jsonb 之间）的引用，且列快照会变 |
| 4 | `dataset.connection_id` 的外键 | **跨模块**（M17）—— 只存 id（AGENTS.md） |

---

## 四、⚠️⚠️ 「真插一条」预实测（2026-10-20）

在临时 schema `m18probe` 里建同结构的三张表（`data.` → `m18probe.`），
用 `DO $$ … EXCEPTION WHEN others … $$` 逐条试插并记录实际结果。

```text
 total | matched | mismatched
-------+---------+------------
    26 |      26 |          0
```

**分五组**：

| 组 | 用例 | 结果 |
|---|---|---|
| **dataset 合法**（3） | 无参数未校验 / 有参数已校验 / **跨租户同名** | 全部插入成功 |
| **dataset 形状**（6） | 名带前导空格 / SQL 空白 / SQL 20001 字符 / 参数 21 个 / 只有校验时刻 / 只有列快照 / 空列快照数组 | 全部被拒 |
| **dataset 唯一**（2） | 同租户重名 / **软删后同名可重发** | 前拒后成 |
| **chart 合法**（4） | TABLE（空维度空度量）/ KPI（1 度量）/ LINE（1 维度 2 度量）/ PIE（1 维度 1 度量） | 全部成功 |
| **chart 非法**（8） | 类型 `HEATMAP` / TABLE 带度量 / PIE 两维度 / KPI 带维度 / LINE 无维度 / 度量 6 个 / 引用不存在的 dataset / 重名 | 全部被拒 |
| **dashboard**（2） | 2 项布局 / 25 项布局 | 前成后拒 |

⚠️ **第 12 条是本轮抓到的一个真缺陷的证据**：最初 DDL 写的是
`metrics` **必须 1–5 个**，而 `02` §3.2 要求 `TABLE` 的度量为空 ——
两者**直接矛盾**，`TABLE` 图表会**永远插不进去**。
→ 改成 `0–5` + 新增逐类型约束（`ck_report_chart_type_payload`）。
⚠️ 这类矛盾**只有「真插一条」能发现**：编译通过、单测也能过（单测不落库）。

⚠️ 顺带验过的「我不确定」的写法：
- `jsonb_array_length(NULL)` → **NULL**（不是 0）→ 所以 `group_by` 的可空列必须用
  `COALESCE(jsonb_array_length(group_by), 0)`，否则整个 CHECK 求值成 NULL 而**放行**；
- `jsonb_typeof(metrics) = 'array'` 在 `metrics` 为 NULL 时是 NULL → CHECK 放行
  → 因此 `metrics` 列**必须 NOT NULL**（已加）；
- `'[]'::jsonb` 是合法数组 → 「空度量」是**可表达**的（TABLE 需要它）。

---

## 五、迁移的四条既有约定（逐条核对）

| 约定 | 落点 |
|---|---|
| 不得出现「美元符紧跟左花括号」 | 本文件没有 `DO $$`（那是探针，不进迁移）✅ |
| `LIKE` 是整串匹配 → 优先 `~ '^…'` | 只用 `!~ '[[:cntrl:]]'` ✅ |
| 可空列进唯一索引 → 去重失效 | 唯一索引是 `(tenant_id, name)`，谓词 `deleted_at IS NULL` ✅ |
| `timestamptz` 判定用 `epoch` 算术 | 本表没有时间区间 CHECK ✅ |

---

## 六、下一步

`04-api-contract.md`：**17 条端点**、二次确认 4 处、错误码 HTTP 映射（22 个）。
