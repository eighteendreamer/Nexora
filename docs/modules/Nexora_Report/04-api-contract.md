# Nexora_Report（M18）　04　API 契约

> 承接 `01`/`02`/`03`。信封与分页照全平台既有形状（`Result<T>` / `PageResult<T>` / ISO-8601 / 428）。
> 前缀：**`/api/v1/report/*`**；**没有无会话端点**。

---

## 一、通用约定（只列本模块特有处）

| 约定 | 落点 |
|---|---|
| 二次确认（428） | **9 处**：Dataset 建 / 改 / 删、Chart 建 / 改 / 删、Dashboard 建 / 改 / 删 |
| 幂等 | `validate` 幂等（重复校验）；**`delete` 不幂等**（第二次 409） |
| 乐观锁 | 三张表的 `PATCH` 都带 `version`（冲突 409 `REPORT_VERSION_CONFLICT`） |
| ⚠️ 渲染（`/data`）**不要 428** | 它是**读**动作（不改任何状态），确认位放在「建 / 改 / 删」上 |
| ⚠️ 渲染需要 `report:run` | 与「看定义」（`report:view`）分开 —— 看 SQL ≠ 允许把数据搬出来 |
| ⚠️ 导出是 `text/csv` | 不是 `Result<T>` 信封（文件下载不能套信封）；失败时仍返回 `Result` 形状的 JSON |

---

## 二、端点清单（**20 条**）

### 2.1 数据集（6 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 1 | GET | `/report/datasets?page=&pageSize=&q=` | `report:view` | | 分页；行含 `chartCount` 与 `validated` |
| 2 | POST | `/report/datasets` | `report:manage` | **是** | 建（201）；⚠️ 建完**必须校验**才能渲染 |
| 3 | GET | `/report/datasets/{id}` | `report:view` | | 详情（含 SQL 正文与列快照） |
| 4 | PATCH | `/report/datasets/{id}` | `report:manage` | **是** | 改名 / 改描述 / 改 SQL / 换连接（`version` 必填） |
| 5 | DELETE | `/report/datasets/{id}?confirmed=` | `report:manage` | **是** | 软删（⚠️ 有图表引用 → 409 `DATASET_IN_USE`） |
| 6 | POST | `/report/datasets/{id}/validate` | **`report:run`** | | **试跑**（`SELECT * FROM (<sql>) t LIMIT 1`）并记列快照 |

⚠️ **#6 的权限是 `report:run` 而不是 `manage`**：它**真的连库**（`MEMORY.md` 4.9：
「校验」是执行动作，不是编辑动作）。⚠️ 没有 `run` 的人能改 SQL 但不能验证 ——
`07` §三 在编辑框里说明（按钮不渲染）。

⚠️ **#6 的试跑 SQL 由本模块包一层** `SELECT * FROM (<用户 SQL>) nx_probe LIMIT 1` ——
⚠️ 这是**唯一**由本模块拼接的 SQL 结构（参数替换是另一处，`01` §十一）。
⚠️ 包一层的目的：**拿到列元数据**（M17 的快照本来就带 `columns`），同时**不取全量数据**。

### 2.2 图表（7 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 7 | GET | `/report/charts?datasetId=&page=&pageSize=` | `report:view` | | 分页（含 `datasetName`） |
| 8 | POST | `/report/charts` | `report:manage` | **是** | 建（201） |
| 9 | GET | `/report/charts/{id}` | `report:view` | | 详情 |
| 10 | PATCH | `/report/charts/{id}` | `report:manage` | **是** | 改名 / 改描述 / **重配**（类型 + 维度 + 度量 + 选项） |
| 11 | DELETE | `/report/charts/{id}?confirmed=` | `report:manage` | **是** | 软删（⚠️ 不检查看板引用 —— 见 §五） |
| 12 | GET | `/report/charts/{id}/data?<参数>` | **`report:run`** | | **渲染数据**（§3.1） |
| 13 | GET | `/report/charts/{id}/export.csv?<参数>` | **`report:export`** | | **导出 CSV**（§3.2，写审计） |

### 2.3 看板（6 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 14 | GET | `/report/dashboards?page=&pageSize=` | `report:view` | | 分页 |
| 15 | POST | `/report/dashboards` | `report:manage` | **是** | 建（201） |
| 16 | GET | `/report/dashboards/{id}` | `report:view` | | 详情（含布局） |
| 17 | PATCH | `/report/dashboards/{id}` | `report:manage` | **是** | 改名 / 改描述 / **整体替换布局** |
| 18 | DELETE | `/report/dashboards/{id}?confirmed=` | `report:manage` | **是** | 软删 |
| 19 | GET | `/report/dashboards/{id}/data` | **`report:run`** | | 多图数据（§3.3） |

### 2.4 限额（1 条）

| # | 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|---|
| 20 | GET | `/report/limits` | `report:view` | `{maxRows, maxGroups, pageMaxSize}` |

---

## 三、关键形状

### 3.1 `GET /report/charts/{id}/data`

```json
{ "chartId": 12, "chartType": "LINE",
  "columns": [{"name":"region","kind":"TEXT"},{"name":"合计","kind":"NUMBER"}],
  "rows": [["华东","1200"],["华南","980"]],
  "totalRows": 2, "sourceRows": 5000,
  "truncated": false, "sourceTruncated": true,
  "skippedRows": 0,
  "elapsedMillis": 143, "historyId": 8891 }
```

| 字段 | 含义 |
|---|---|
| `sourceRows` | M17 返回的原始行数（**聚合前**） |
| `truncated` | **本模块**的分组数超限被截断 |
| `sourceTruncated` | ⚠️ **M17** 的行数帽截断 —— 必须单独透出（`00` §六 #1：聚合的是「前 N 行」） |
| `skippedRows` | 因非数字被跳过的行数（`02` §6.2 规则 3） |
| `historyId` | M17 的查询历史 id（可追溯） |

⚠️ **`TABLE` 类型**：`rows` 是**原始行**（不聚合），`columns` 来自 M17 的列元数据，
`skippedRows` 恒为 0（不做数字解析）。

### 3.2 `GET /report/charts/{id}/export.csv`

```text
Content-Type: text/csv; charset=utf-8
Content-Disposition: attachment; filename="chart-12.csv"

region,合计
华东,1200
华南,980
```

⚠️ **CSV 的三条纪律**：
1. **UTF-8 BOM 开头**（`\uFEFF`）—— 否则 Excel 打开是乱码（用户会以为导出坏了）；
2. 字段含 `,` / `"` / 换行 → **双引号包裹 + `""` 转义**；
3. ⚠️ **以 `=` `+` `-` `@` 开头的值前置单引号** —— 防 Excel 公式注入
   （`=cmd|...` 是真实的攻击面，不是理论问题）。

⚠️ **导出的行数上限 = `maxRows`**（与渲染一致）；超限时**不截断静默** ——
响应头 `X-Nexora-Truncated: true`（页面在导出前就提示「数据被截断」）。

### 3.3 `GET /report/dashboards/{id}/data`

```json
{ "dashboardId": 3, "charts": [ { "chartId": 12, "ok": true, "data": { …§3.1… } },
                               { "chartId": 13, "ok": false, "errorCode": "REPORT_COLUMN_NOT_FOUND",
                                 "message": "列 amount 不在数据集的列快照里" } ] }
```

⚠️ **单图失败不拖垮整个看板**：`ok=false` + 该图的错误码/消息，其余图照常返回。
⚠️ 理由：一个图表的列被改名，不该让**整块看板**变成一张错误页。

### 3.4 `POST /report/datasets`（请求体）

```json
{ "name": "订单按区域", "description": "…", "connectionId": 7,
  "sqlText": "select region, amount from orders where region = :region",
  "parameters": [{"name":"region","type":"TEXT","label":"区域","required":true,"defaultValue":"华东"}],
  "confirmed": true }
```

### 3.5 `POST /report/charts`（请求体）

```json
{ "name": "区域销售额", "datasetId": 3, "chartType": "BAR",
  "groupBy": ["region"],
  "metrics": [{"field":"amount","aggregate":"SUM","label":"销售额"}],
  "options": {"limit": 20, "sortBy": "DESC"},
  "confirmed": true }
```

### 3.6 `PATCH /report/dashboards/{id}`（**整体替换布局**）

```json
{ "name": "运营看板", "items": [{"chartId":12,"x":0,"y":0,"w":6,"h":4}], "version": 2, "confirmed": true }
```

⚠️ **`items` 是整体替换**（`MEMORY.md` 4.18）：传进来的就是最终列表 ——
删掉一项 = 它不在列表里。⚠️ 因此持久化**先删后插**（否则「移除某个图表」静默失效）。

---

## 四、错误码 HTTP 映射（**22 个** —— `02` §八 的落点）

| 码 | HTTP |
|---|---|
| `REPORT_DATASET_NOT_FOUND` / `REPORT_CHART_NOT_FOUND` / `REPORT_DASHBOARD_NOT_FOUND` / `REPORT_CONNECTION_NOT_FOUND` | 404 |
| `REPORT_DATASET_NAME_DUPLICATE` / `REPORT_CHART_NAME_DUPLICATE` / `REPORT_DASHBOARD_NAME_DUPLICATE` / `REPORT_DATASET_IN_USE` / `REPORT_VERSION_CONFLICT` / `REPORT_ALREADY_DELETED` | 409 |
| `REPORT_DATASET_NOT_VALIDATED` / `REPORT_DASHBOARD_ITEM_INVALID` / `REPORT_NAME_INVALID` / `REPORT_SQL_INVALID` / `REPORT_PARAMETER_INVALID` / `REPORT_PARAMETER_MISSING` / `REPORT_METRIC_INVALID` / `REPORT_METRIC_NOT_NUMERIC` / `REPORT_CHART_TYPE_INVALID` / `REPORT_COLUMN_NOT_FOUND` / `REPORT_LAYOUT_INVALID` | 400 |
| `REPORT_DATABASE_UNAVAILABLE` | **502** |

⚠️ **M17 自己的码原样透出**（`DATABASE_QUERY_TIMEOUT` / `DATABASE_QUERY_REJECTED` / `FORBIDDEN` 等）——
不翻译（`MEMORY.md` 4.5：同一件事不能有两个码）。⚠️ `07` §四 对这几条有专门文案。

---

## 五、⚠️ 为什么删图表**不检查**看板引用

数据集被引用时要拒绝（`DATASET_IN_USE`），图表被引用时**不拒绝**。差别在哪：

| 对象 | 删了之后 | 处置 |
|---|---|---|
| Dataset | 引用它的 Chart **全部失效**（连 SQL 都没了） | 拒绝（409）—— 损失太大且不可自愈 |
| Chart | 看板里那一格变成「图表已删除」占位 | **允许删**，看板渲染时跳过（§3.3 的 `ok=false`） |

⚠️ 若图表也拒绝删除，用户要先**逐个打开看板**把它摘下来 —— 而「看板有几块」用户并不记得。
「一格占位」比「删不掉」更容易处理。

---

## 六、下一步

`05-permission-matrix.md`：4 个权限点 + **M03 第 9 次四处注册**（`report:` 前缀）+ 端点逐条映射。
