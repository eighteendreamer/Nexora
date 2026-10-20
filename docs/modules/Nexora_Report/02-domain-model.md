# Nexora_Report（M18）　02　领域模型

> 承接 `01`。本文档定稿 **3 聚合 + 7 值对象 + 1 领域服务 + 22 个错误码 + 3 个配置键**。

---

## 一、聚合清单

| # | 聚合 | 表 | 一句话 |
|---|---|---|---|
| 1 | `Dataset` | `data.dataset` | 一条只读 SQL + 参数定义 + **列快照**（校验过才有） |
| 2 | `Chart` | `data.chart` | 数据集 + 图表类型 + 维度（分组列）+ 度量（聚合） |
| 3 | `Dashboard` | `data.dashboard` | 名字 + 若干图表的**网格布局** |

⚠️ **没有 `Report` 表**（`00` §三：Report 是「一次渲染」，不是实体）。
⚠️ **没有 `DataSource` 表**（归 M17）。
⚠️ **没有 `Version` 表**（Dataset 的 SQL 不做版本化 —— `01` D1808 已登记代价）。

---

## 二、`Dataset` 聚合

### 2.1 字段

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` | bigserial | —— |
| `tenant_id` | bigint | NOT NULL |
| `name` | varchar(64) | 租户内唯一（**软删后释放**） |
| `description` | varchar(200) | 可空 |
| `connection_id` | bigint | NOT NULL（⚠️ **M17 的 id，不建 FK** —— 模块自持数据库对象） |
| `sql_text` | text | 1–20000 字符、非空白、无 NUL |
| `parameters` | jsonb | `[{name, type, label, required, defaultValue}]`（可空 = 无参数） |
| `columns_snapshot` | jsonb | `[{name, typeName, kind}]`；⚠️ **未校验时为 NULL** |
| `validated_at` | timestamptz | 可空（校验通过的时刻） |
| `version` | bigint | 乐观锁 |
| `created_at` / `updated_at` / `deleted_at` | timestamptz | —— |

### 2.2 不变式（构造器断言）

1. `name`：1–64，trim 非空，无控制字符；
2. `sql_text`：trim 后非空、≤ 20000、**不含 NUL**；
3. `parameters`：名字 `^[A-Za-z_][A-Za-z0-9_]{0,31}$`、**不重复**、最多 20 个、类型 ∈ `{TEXT, NUMBER}`；
4. ⚠️ **SQL 里的 `:name` 必须都在 `parameters` 里声明**（反之允许：声明了但没用 = 无害）；
   —— 否则运行时 `REPORT_PARAMETER_MISSING` 会晚一步才暴露。

⚠️ 不变式 4 的检查是**文本扫描**（`:[A-Za-z_][A-Za-z0-9_]*`），不是 SQL 解析 ——
本模块**不解析 SQL**（`01` §十一）。⚠️ 它可能把字符串字面量里的 `:x` 误当参数（罕见），
因此**只做「声明缺失」告警，不做拒绝**：真实校验发生在替换时（替换不到 → 400）。

### 2.3 行为

| 方法 | 语义 |
|---|---|
| `rename(name, now)` | 改名 |
| `changeDescription(text, now)` | 改描述（空 → 清空） |
| `changeSql(sql, params, now)` | ⚠️ **改 SQL 或参数 → 清空 `columnsSnapshot` + `validatedAt`**（`01` D1808） |
| `changeConnection(connectionId, now)` | 同上（换连接 = 换数据源） |
| `applyValidation(columns, now)` | 记下列快照与校验时刻 |
| `softDelete(now)` | 软删（⚠️ **有 Chart 引用时由应用层拒绝** —— `REPORT_DATASET_IN_USE`） |

### 2.4 ⚠️ 为什么「未校验不能渲染」

`Chart` 的维度 / 度量**按列名引用**。没有列快照就不知道列存不存在 →
渲染只能等 M17 报「列不存在」，而那是一个**数据库错误**（用户看不懂）。
→ 渲染前要求 `validatedAt != null`（否则 `400 REPORT_DATASET_NOT_VALIDATED`，
消息里给「先点校验」）。这是**把错误提前到用户能修的地方**（`MEMORY.md` 4.19）。

---

## 三、`Chart` 聚合

### 3.1 字段

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` | bigserial | —— |
| `tenant_id` | bigint | NOT NULL |
| `name` | varchar(64) | 租户内唯一（软删后释放） |
| `description` | varchar(200) | 可空 |
| `dataset_id` | bigint | NOT NULL（FK → `data.dataset`，**同模块内**建 FK） |
| `chart_type` | varchar(16) | 8 种（见 §3.3） |
| `group_by` | jsonb | 列名数组（`TABLE` / `KPI` 可为空） |
| `metrics` | jsonb | `[{field, aggregate, label}]`，**1–5 个** |
| `options` | jsonb | `{limit, sortBy, order}`（可空 → 默认） |
| `version` / 时间戳 / `deleted_at` | —— | 同 Dataset |

### 3.2 不变式

1. `name` / `description` 同 Dataset；
2. `metrics`：1–5 个；`aggregate ∈ {SUM, AVG, COUNT, MIN, MAX}`；`label` 可空 → 默认
   `"<AGG>(<field>)"`；`field` 非空且无空白；
3. `group_by`：0–3 列；每项非空、无重复；
4. ⚠️ **`chart_type` 与 `group_by` / `metrics` 的搭配**：

| 类型 | `group_by` | `metrics` |
|---|---|---|
| `TABLE` | **必须为空**（原始行，不分组） | **必须为空** |
| `KPI` | **必须为空**（全部行聚合） | **恰好 1 个** |
| `PIE` / `FUNNEL` | **恰好 1 列** | **恰好 1 个** |
| `LINE` / `BAR` / `AREA` | 1–2 列 | 1–5 个 |
| `RANKING` | **恰好 1 列** | **恰好 1 个** |

⚠️ 这张表是**拒绝无效组合**的唯一实现（`09` 有 8 例穷举）。只写「类型合法」而不管搭配，
会让用户配出「饼图 + 两个度量」→ 前端只能画一个（另一个静默丢掉）。

### 3.3 图表类型（8 种）

`TABLE` / `LINE` / `BAR` / `AREA` / `PIE` / `FUNNEL` / `KPI` / `RANKING`

### 3.4 行为

`rename` / `changeDescription` / `reconfigure(type, groupBy, metrics, options, now)` / `softDelete`。

⚠️ **没有 `changeDataset`**：换数据集 = 换图表的全部语义（列都变了）。
→ 要换就**新建一个图表**（`09` 有反射守卫断言该方法不存在）。

---

## 四、`Dashboard` 聚合

### 4.1 字段

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` / `tenant_id` / `name` / `description` | —— | 同 Chart |
| `items` | jsonb | `[{chartId, x, y, w, h}]`，**0–24 项** |
| `version` / 时间戳 / `deleted_at` | —— | —— |

### 4.2 不变式

1. 布局是 **12 列网格**：`x ∈ [0, 11]`、`w ∈ [1, 12]`、`y ≥ 0`、`h ∈ [1, 12]`、
   **`x + w ≤ 12`**（否则图会溢出画布）；
2. `chartId` **不重复**（同一图表在同一个看板里出现两次 = 用户看不出哪个是哪个）；
3. ⚠️ **不做重叠检测**：网格允许重叠（用户自己摆），前端按 `y` 顺序叠 —— 检测重叠会
   让「拖动过程中短暂重叠」变成一堆 409。**如实登记**（`00` §六 #5 的补充）。

### 4.3 行为

`rename` / `changeDescription` / `relayout(items, now)` / `softDelete`。

⚠️ **`relayout` 是「整体替换」语义**（`MEMORY.md` 4.18）：传进来的列表就是最终列表 ——
删掉一项 = 它不在列表里。⚠️ 因此**持久化必须「先删后插」**（否则「取消勾选某个图表」静默失效）。

---

## 五、值对象族

| 值对象 | 规则 | 错误码 |
|---|---|---|
| `ReportName` | 1–64，trim，无控制字符 | `REPORT_NAME_INVALID` |
| `SqlText` | 1–20000，trim 非空，无 NUL | `REPORT_SQL_INVALID` |
| `DatasetParameter` | 名字正则 + 类型枚举 + 不重复（集合级） | `REPORT_PARAMETER_INVALID` |
| `MetricSpec` | `field` 非空无空白 + 5 种聚合 + `label ≤ 64` | `REPORT_METRIC_INVALID` |
| `ChartType` | 8 种（解析大小写不敏感） | `REPORT_CHART_TYPE_INVALID` |
| `ChartLayout`（`DashboardItem`） | `x/w/y/h` 边界 + `x+w ≤ 12` + 不重复 | `REPORT_LAYOUT_INVALID` |
| `ChartOptions` | `limit ∈ [1, 5000]`、`sortBy ∈ {NONE, ASC, DESC}` | `REPORT_METRIC_INVALID`（复用） |

⚠️ `ChartOptions` 复用 `REPORT_METRIC_INVALID` 是**有意的**：它是图表配置的一部分，
单独造一个码会让前端多一条「这个码是什么意思」的映射，而两者的下一步动作相同（改配置）。

---

## 六、领域服务 `ChartAggregator`（纯函数）

### 6.1 签名

```text
aggregate(columns, rows, groupBy, metrics, maxGroups) -> AggregationResult
AggregationResult(columns, rows, totalRows, skippedRows, truncated)
```

### 6.2 语义（逐条，`09` 有对应用例）

| # | 规则 |
|---|---|
| 1 | 分组键 = `groupBy` 各列的值（**保留 null**，不把 null 变成 `""`）；`LinkedHashMap` 保序 |
| 2 | 无 `groupBy` → 单个分组（全部行） |
| 3 | `SUM` / `AVG` / `MIN` / `MAX`：值用 `BigDecimal` 解析；**解析失败 → 跳过该行该度量** + `skippedRows++` |
| 4 | `COUNT`：数**非 null** 的值（解析失败也算「有值」？⚠️ **不算** —— 与 SQL 的 `COUNT` 语义对齐：`COUNT` 数的是「这一列有值」，而 `"N/A"` 是**有值**的 → **计入**） |
| 5 | `AVG` = `sum / count`，`MathContext.DECIMAL64`，`stripTrailingZeros`；`count == 0` → 该格为 `null` |
| 6 | 输出列 = `groupBy` 列名 + 每个度量的 `label` |
| 7 | 分组数 > `maxGroups` → 截断 + `truncated = true`（**不报错** —— `MEMORY.md` 4.5：正常但没数据/被截断不是错误码） |
| 8 | `TABLE` 不走本服务（应用层直接返回原始行） |

⚠️ 规则 4 是**容易写反**的一处：`COUNT` 与 `SUM` 对「解析失败」的处置**不同**。
理由：`COUNT` 问「有多少条有值」，`"N/A"` 是值；`SUM` 问「加起来多少」，`"N/A"` 加不进去。

---

## 七、状态机

**没有状态机** —— 三张表都是「活着 / 已软删」两态，与 M16 的 `Artifact` 同形：

```text
（活着） ──softDelete──> DELETED（终态，deleted_at 必填）
```

⚠️ 对已软删再删 → 409 `REPORT_ALREADY_DELETED`（「谁删的」是事实，重复删除不算成功）。

---

## 八、错误码族（**22 个**）

| # | 码 | 场景 | HTTP |
|---|---|---|---|
| 1 | `REPORT_DATASET_NOT_FOUND` | 数据集不存在 / 跨租户 / 已软删 | 404 |
| 2 | `REPORT_DATASET_NAME_DUPLICATE` | 租户内重名 | 409 |
| 3 | `REPORT_DATASET_NOT_VALIDATED` | 未校验就渲染 | 400 |
| 4 | `REPORT_DATASET_IN_USE` | 删还有图表引用的数据集 | 409 |
| 5 | `REPORT_CHART_NOT_FOUND` | 图表不存在 | 404 |
| 6 | `REPORT_CHART_NAME_DUPLICATE` | 重名 | 409 |
| 7 | `REPORT_DASHBOARD_NOT_FOUND` | 看板不存在 | 404 |
| 8 | `REPORT_DASHBOARD_NAME_DUPLICATE` | 重名 | 409 |
| 9 | `REPORT_DASHBOARD_ITEM_INVALID` | 看板引用了不存在 / 已删的图表 | 400 |
| 10 | `REPORT_VERSION_CONFLICT` | 乐观锁 | 409 |
| 11 | `REPORT_ALREADY_DELETED` | 对已删再删 | 409 |
| 12 | `REPORT_NAME_INVALID` | 名字形状 | 400 |
| 13 | `REPORT_SQL_INVALID` | SQL 形状（空 / 超长 / NUL） | 400 |
| 14 | `REPORT_PARAMETER_INVALID` | 参数定义非法 | 400 |
| 15 | `REPORT_PARAMETER_MISSING` | 运行时缺参数值 | 400 |
| 16 | `REPORT_METRIC_INVALID` | 度量 / 图表选项非法 | 400 |
| 17 | `REPORT_METRIC_NOT_NUMERIC` | 度量列不是数字列 | 400 |
| 18 | `REPORT_CHART_TYPE_INVALID` | 图表类型不在 8 种 / 类型与配置不搭 | 400 |
| 19 | `REPORT_COLUMN_NOT_FOUND` | 维度 / 度量引用的列不在列快照里 | 400 |
| 20 | `REPORT_LAYOUT_INVALID` | 网格布局越界 / 图表重复 | 400 |
| 21 | `REPORT_CONNECTION_NOT_FOUND` | `connectionId` 在 M17 不存在（门面返回空） | 404 |
| 22 | `REPORT_DATABASE_UNAVAILABLE` | **M17 模块缺失**（平台侧问题） | **502** |

⚠️ **21 与 22 分开**：前者是「连接被删了 / 不是你的」（用户可换一个连接），
后者是「平台缺模块」（用户改不了）—— 下一步动作不同（`MEMORY.md` 4.5）。

⚠️ **不做成错误码的三件事**：
① 聚合被截断（`truncated` 标志，正常）；
② 有非数字被跳过（`skippedRows` 计数，正常但要说）；
③ 数据集没有参数（正常）。

---

## 九、配置键（`ReportConfigKeys`，**恰好 3 个**）

| 键 | 默认 | 用途 |
|---|---|---|
| `nexora.report.rows.max` | 2000 | 一次取数的行数上限（⚠️ 还会被 M17 的 10000 夹取） |
| `nexora.report.groups.max` | 500 | 聚合分组数上限 |
| `nexora.report.page.max-size` | 100 | 列表分页上限 |

⚠️ 上限类配置**读处夹取**（`MEMORY.md` 4.16）：三个都有硬上限常量（2000 / 500 / 500），配置只能收紧。

---

## 十、下一步

`03-database-design.md`：`data` schema、`V1800`、3 表 + **「真插一条」预实测**
（重点验 jsonb 数组的形状约束与部分唯一索引）。
