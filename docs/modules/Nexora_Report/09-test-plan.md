# Nexora_Report（M18）　09　测试计划

> 用例编号 **1801–1899**。每个用例都有**落点**（哪一层、哪个文件）——
> 「列了但没实现」是本项目最常见的缺陷（`MEMORY.md` 2.13）。

---

## 一、领域单测（`Nexora_Report` 模块内）

### 1.1 `DatasetTest`

| # | 用例 | 断言 |
|---|---|---|
| 1801 | 合法建（无参数） | `validatedAt == null`、`columns == null` |
| 1802 | 合法建（有参数） | 参数被规范化（trim、去重检查） |
| 1803 | 名字空白 / 带控制字符 / 超 64 | 400 `REPORT_NAME_INVALID` |
| 1804 | SQL 空白 / 超 20000 / 含 NUL | 400 `REPORT_SQL_INVALID` |
| 1805 | 参数名非法（`1abc` / `a-b`） | 400 `REPORT_PARAMETER_INVALID` |
| 1806 | 参数重名 | 400 `REPORT_PARAMETER_INVALID` |
| 1807 | 参数 21 个 | 400 `REPORT_PARAMETER_INVALID` |
| 1808 | ⚠️ **改 SQL → 列快照与 validatedAt 都被清空** | `changeSql` 后两者皆 null |
| 1809 | ⚠️ 换连接 → 同样清空 | 同上 |
| 1810 | 改描述不影响列快照 | 快照保留 |
| 1811 | `applyValidation` 后 `validatedAt != null` | —— |
| 1812 | ⚠️ SQL 里用了未声明的 `:x` → **告警不拒绝**（`01` §二 不变式 4） | 建成功 + `warnings` 含该参数名 |

### 1.2 `ChartTest`

| # | 用例 | 断言 |
|---|---|---|
| 1813 | 8 种类型 × 合法配置（8 例） | 全部建成功 |
| 1821 | `TABLE` 带度量 | 400 `REPORT_CHART_TYPE_INVALID` |
| 1822 | `KPI` 带 2 个度量 | 400 |
| 1823 | `KPI` 带维度 | 400 |
| 1824 | `PIE` 带 2 个维度 | 400 |
| 1825 | `LINE` 无维度 | 400 |
| 1826 | `LINE` 带 3 个维度 | 400 |
| 1827 | 度量 6 个 | 400 `REPORT_METRIC_INVALID` |
| 1828 | 度量 0 个（非 TABLE） | 400 |
| 1829 | 聚合 `MEDIAN`（不在 5 种） | 400 `REPORT_METRIC_INVALID` |
| 1830 | `options.limit = 0` / `5001` | 400 |
| 1831 | ⚠️ **反射断言：`Chart` 没有 `changeDataset` 方法**（`02` §3.4） | 不存在 |
| 1832 | `label` 默认值 = `SUM(amount)` | —— |

### 1.3 `DashboardTest`

| # | 用例 | 断言 |
|---|---|---|
| 1833 | 合法布局（2 项） | —— |
| 1834 | `x = 12` / `w = 0` / `x + w = 13` | 400 `REPORT_LAYOUT_INVALID` |
| 1835 | `chartId` 重复 | 400 `REPORT_LAYOUT_INVALID` |
| 1836 | 25 项 | 400 |
| 1837 | ⚠️ **`relayout` 是整体替换**：传空列表 → `items` 为空 | —— |

### 1.4 `ChartAggregatorTest`（**本模块的核心**，12 例）

| # | 用例 | 断言 |
|---|---|---|
| 1838 | `SUM` 按 1 列分组 | 每组一行，顺序 = 首次出现顺序 |
| 1839 | `AVG` | `sum/count`，`stripTrailingZeros` |
| 1840 | `COUNT` | 数非 null 值（⚠️ `"N/A"` **计入**） |
| 1841 | `MIN` / `MAX` | 数值比较（不是字典序：`9 < 10`） |
| 1842 | ⚠️ **非数字值 → 跳过 + `skippedRows`** | `SUM` 不含它，计数 +1 |
| 1843 | 分组键含 `null` | `null` 保留（不变成 `""`），与 `""` **不同组** |
| 1844 | 无 `groupBy` | 单行结果（全部行） |
| 1845 | `count == 0`（全被跳过） | 该格为 `null` |
| 1846 | 分组数 > `maxGroups` | 截断 + `truncated = true` |
| 1847 | 大整数精度（`9007199254740993`） | `BigDecimal` 不失真（⚠️ 用 `double` 会变 `9007199254740992`） |
| 1848 | 多度量（SUM + AVG） | 两列都在，顺序与 `metrics` 一致 |
| 1849 | 输出列名 = 维度 + 度量 label | —— |

### 1.5 `SqlParametersTest`（**注入面**，7 例）

| # | 用例 | 断言 |
|---|---|---|
| 1850 | `:region` → `'华东'` | 单引号包裹 |
| 1851 | 值含 `'` → `''` | `O'Brien` → `'O''Brien'` |
| 1852 | ⚠️ 值 `'; DROP TABLE x; --` | 变成**一个字符串字面量**（语句数仍为 1） |
| 1853 | `NUMBER` 类型 + 合法数字 | **不加引号** |
| 1854 | `NUMBER` 类型 + 非数字 | 400 `REPORT_PARAMETER_INVALID` |
| 1855 | 缺必填参数 | 400 `REPORT_PARAMETER_MISSING` |
| 1856 | ⚠️ `${x}` 表达式 | 400（**不支持表达式**） |

### 1.6 已落地：枚举 / 值对象与库层 `CHECK` 的一致性守卫（10 项）

> `ReportEnumConsistencyTest`（`domain/model` 包内）。本模块 **12 条唯一命名 `CHECK`**
> 逐条被引用（`grep` 反向核过）。首跑即绿 —— 守卫类测试的红只能由**变异**证明（见下表 27 条）。

| # | 用例 | 覆盖的库层约束 / 交叉断言 |
|---|---|---|
| 1 | **名字形状在三张表上逐字相同** | `ck_report_dataset_name_shape` / `..._chart_...` / `..._dashboard_...` + `ReportName` 的 trim 归一与控制字符 |
| 2 | SQL 形状：非空 + ≤20000；NUL **只有领域层管** | `ck_report_dataset_sql_shape` + `SqlText.MAX_LENGTH`（单侧登记） |
| 3 | 参数：null 或数组且 ≤20 | `ck_report_dataset_parameters` + `DatasetParameter.MAX_PARAMETERS` + **重名是集合级** |
| 4 | 列快照：null 或**非空**数组 | `ck_report_dataset_columns` + `applyValidation(空)` 必须抛 |
| 5 | **校验时刻 ⟺ 列快照（双向）**，改 SQL / 换连接必须同时清空 | `ck_report_dataset_validated_shape` + `changeSql` / `changeConnection` |
| 6 | 图表类型 8 种 == `ChartType`，且 8 种**全部出现在搭配矩阵里** | `ck_report_chart_type` + `ck_report_chart_type_payload` 的类型覆盖 |
| 7 | **★ 类型 × 载荷矩阵：280 组穷举** | `ck_report_chart_type_payload` 解析出的 4 个分支 vs `ChartType#requirePayload` |
| 8 | 维度 ≤3 / 度量 ≤5 | `ck_report_chart_group_by` + `ck_report_chart_metrics` + `Chart.MAX_*` |
| 9 | 看板布局：数组且 ≤24 | `ck_report_dashboard_items` + 图表不重复 / `x + w ≤ 12`（单侧） |
| 10 | 结构：三条唯一索引都是部分索引、同模块 FK 建了、跨模块不建 | `uk_report_*_name` 的 `WHERE deleted_at IS NULL`、`dataset_id` FK、`connection_id` 无 FK |

#### ⚠️ 本模块最重要的一条：矩阵的镜像**必须从 SQL 解析**，不能手抄

`ck_report_chart_type_payload` 是 4 个 `OR` 分支覆盖 8 种类型 × 维度数 × 度量数的搭配表。
两个方向的错**都静默**：漏一种类型 ⇒ 那种类型**永远插不进去**；放宽一格 ⇒
用户配出「饼图 + 两个度量」，前端只能画一个，另一个**静默丢掉**。

用例 7 把 SQL 块解析成 `Branch(类型集合, 维度区间, 度量区间)`，再与 `requirePayload`
在 **8 × 5 × 7 = 280 格**上逐格比对（取值域**越过**领域层上界各一格）。**镜像一旦手抄，就与库层各改各的** ——
变异打在库层上时镜像不会跟着变，测出来是全绿（这是本测试第一版差点犯的错）。

#### 两处如实登记（不编假守卫）

| 位置 | 现状 | 方向 |
|---|---|---|
| `metrics` 里的 `aggregate` | JSONB 内部字段，库层只能数个数 | 应用层单侧（`AggregateType` 五个取值只有领域层管） |
| 看板 `items` 的 `x + w ≤ 12`、`chartId` 不重复 | 逐元素判断，`CHECK` 表达不了 | 应用层单侧；库层只管「是数组且 ≤24」 |
| `SqlText` 的 NUL | PG 的 `text` 存不进 `chr(0)` | 领域层单侧（库层这条**无从表达**） |

#### 变异表（**27 次 27 红**；首轮 **15 红 + 1 假绿 + 1 次构建失败**，补齐后全红）

| # | 变异 | 结果 |
|---|---|---|
| 1–2 | 数据集名字去掉 `btrim(name) = name` / 图表名字的控制字符类被改（三处不再相同） | 各 1 红 |
| 3–5 | SQL 上限 20000→20001 / 参数上限 20→21 / 参数改用 `array_length` | 各 1 红 |
| 6–7 | 列快照允许 0 列 / 校验时刻形状改单向 | 各 1 红 |
| 8–9 | 图表类型少 `RANKING` / 多 `SCATTER` | 各 1 红 |
| 10–13 | 矩阵：`TABLE` 放宽度量 / `PIE` 放宽维度 / `LINE` 度量上界 5→6 / **删掉 `KPI` 分支** | 各 1 红 |
| 14–16 | 维度上限 3→4 / 度量上限 5→6 / 看板上限 24→25 | 各 1 红 |
| 17–20 | 领域层：`ReportName` 不 trim / 上限 65 / `SqlText` 上限 / 参数上限 | 各 1 红 |
| 21–24 | `PIE` 放宽维度 / `MAX_DIMENSIONS` 4 / 看板上限 25 / 不再校验 `x + w` | 各 1 红 |
| 25–27 | `applyValidation` 允许空快照 / `changeSql` 不清快照 / `changeConnection` 不清快照 | 各 1 红 |

#### 五个坑

1. **矩阵的镜像不能手抄**（见上）—— 这是本轮唯一「写之前就想清楚」的一条。
2. ⚠️ **取值域必须越过边界各一格。** 第一版矩阵只枚举 `dims 0–3 / metrics 0–5`，
   于是「库层把 `LINE` 的度量上界从 5 放宽到 6」**观察不到** —— 6 根本不在枚举范围内，
   变异穿过去是**全绿**。改成 `0–4 / 0–6`（领域层上界 +1）后才抓住。
   **判据：穷举的取值域要覆盖「被测规则可能被放宽到的边界」，不是「合法范围」。**
3. **`statementEnd` 要取「`;` 与下一个 `CONSTRAINT` 的近者」**：`CREATE TABLE` 里最后一条
   `CHECK` 的 `;` 是整条建表语句的结尾，直接截到 `;` 会把 `)` 也吞进来；而
   `checkExpression` 用**括号配对**截断，两种情况都对。
4. **三处逐字相同要用「括号配对后的表达式」比，不能比整块**：整块里包含各自的约束名与
   行尾逗号，永远不相等。
5. ⚠️ **变异把一行代码删空时，会先撞上 checkstyle 的「行尾空白」** ——
   构建在 checkstyle 阶段就失败、没有 `Tests run` 行，脚本会报「未解析到结果」而不是「红」。
   修法：用 `value = value;` 这类**保留语句**的写法做变异。

---

## 二、持久化集成（真库，`Nexora_App` 内）

| # | 用例 | 断言 |
|---|---|---|
| 1857 | 三表往返（含 jsonb） | 列 / 度量 / 布局读回一致 |
| 1858 | ⚠️ jsonb 往返用**数据库自己比**（`SELECT ?::jsonb = ?::jsonb`） | `MEMORY.md` 2.11 |
| 1859 | 重名 409（三表各一） | —— |
| 1860 | ⚠️ 软删后同名可重发 | 部分唯一索引 |
| 1861 | 乐观锁：过期 version → 0 行 | —— |
| 1862 | ⚠️ 条件删除：第二次 → false | —— |
| 1863 | ⚠️ **改 SQL 后列快照真的被清空**（落库验证） | `columns_snapshot IS NULL` |
| 1864 | 删数据集被 FK 拒绝（有 chart 引用） | 409（应用层先查，FK 是第二道） |
| 1865 | 跨租户读不到（三表各一） | 空 |

---

## 三、架构守卫（`ReportArchitectureTest`，`Nexora_App` 内）

| # | 规则 |
|---|---|
| 1866 | 分析范围非空（`> 30` 个类 + 审计常量类在内） |
| 1867 | 领域层不得依赖 application / adapter / infrastructure |
| 1868 | 领域层不得依赖 Spring 容器（`stereotype` / `context` / `transaction`） |
| 1869 | 不得依赖其它模块的非 `api` 包（⚠️ 只允许 `com.nexora.database.api` / `system.api` / `audit`） |
| 1870 | 控制器必须在 `adapter.input.web` |
| 1871 | **没有 `api` 包**（v1 零跨模块消费者） |
| 1872 | **没有 `events` 包**（0 事件） |
| 1873 | ⚠️ 审计动作**恰好 5 个**（改数字必须先改 `01` D1811） |
| 1874 | ⚠️ 20 条端点**每条都有 `@RequiresPermission`**（反射扫控制器方法） |

⚠️ **1874 是本模块新增的一条**：M17 的教训是「权限点没有端点落点 = 死配置」，
反向（端点没有权限点 = 裸奔）更严重。**红验证**：临时去掉一个注解 → 必须变红。

---

## 四、API 集成（真库 + MockMvc）

| # | 用例 | 断言 |
|---|---|---|
| 1875 | 建数据集缺 `confirmed` → 428 | —— |
| 1876 | 建 → 201，`validated=false` | —— |
| 1877 | ⚠️ 未校验就渲染 → 400 `DATASET_NOT_VALIDATED` | —— |
| 1878 | 校验（M17 桩）→ 列快照写入 | —— |
| 1879 | 渲染 `LINE` → 聚合行 | —— |
| 1880 | ⚠️ 度量列不存在 → 400 `COLUMN_NOT_FOUND` | —— |
| 1881 | 删除有引用的数据集 → 409 `DATASET_IN_USE` | —— |
| 1882 | ⚠️ 导出 CSV：`Content-Type` + **BOM** + 公式注入前缀 | 三个断言分开 |
| 1883 | ⚠️ 看板渲染：一图失败 → `ok=false`，其余 `ok=true` | —— |
| 1884 | 权限：无 `report:run` 调 `/data` → 403 | —— |
| 1885 | 权限：无 `report:export` 调 `/export.csv` → 403 | —— |

---

## 五、前端（`frontend/src/modules/report`）

| # | 用例 |
|---|---|
| 1886 | `module.test.ts`：描述符三处一致 + navItems **恰好 3 项** |
| 1887 | `routes.test.tsx`：3 页可解析 + 每条带 `RequirePermission` + 菜单不指向 404 |
| 1888 | `report-display.test.ts`：8 种类型文案 / 5 种聚合文案 / `null → —` / 三条警告文案 |
| 1889 | ⚠️ **警告渲染**：`sourceTruncated` / `truncated` / `skippedRows` 三种各自出现（不合并） |
| 1890 | O-33 文案守卫纳入 M16 的 19 条之外 → M18 的差异逐条登记 |

---

## 六、真实 HTTP 冒烟（真库）

| # | 步骤 |
|---|---|
| 1891 | 限额（3 个字段） |
| 1892 | 数据集 428 / 201 / 409 重名 / 400 SQL 空白 |
| 1893 | ⚠️ 未校验渲染 → 400（**这条最要紧**：证明「先校验」的闸门真的在） |
| 1894 | 校验 → 列快照写入（⚠️ 需要 M17 的连接；若 e2e 库可用则真连） |
| 1895 | 图表 8 种类型各建 1 个（合法配置） |
| 1896 | 渲染 `LINE` → 聚合正确 |
| 1897 | 导出 CSV → BOM + 行数 |
| 1898 | 看板建 + 布局 + 渲染（含一图失败的 `ok=false`） |
| 1899 | 软删后 404 + 名字释放 |

---

## 七、未覆盖项（如实登记 —— 这一节不许写「已覆盖」）

| # | 未覆盖 | 为什么 | 风险 |
|---|---|---|---|
| 1 | **真实目标库的查询**（MySQL / PostgreSQL 各一） | e2e 只有平台自己的 PG；M17 的连接需要凭据 | 本模块只经 M17 取数，风险主要在 M17；⚠️ 但「列 `kind` 的判定」由 M17 给，**未在真 MySQL 上验过** |
| 2 | **超大结果集（> 1 万行）的聚合性能** | 未造数据 | 聚合是内存 `HashMap`，1 万行 × 5 度量应在百毫秒级 —— **未实测** |
| 3 | **ECharts 的**像素级**视觉正确性** | 无浏览器 e2e | ✅ **option 级已覆盖**（`ChartRenderer.test.tsx` 9 例：8 种类型的 series type / data / null 语义）；⚠️ **像素级**（颜色 / 间距 / 标签重叠）仍未覆盖 |
| 4 | **CSV 在 Excel 里的实际打开效果** | 无 Excel | 只验 BOM 与转义（字节级） |
| 5 | **多租户并发写同一名字** | 唯一索引兜底 | 409 的 message 不带「已有那条的 id」 |
| 6 | **看板布局重叠** | 有意允许（`02` §4.2 #3） | 视觉上可能互相遮挡 —— 用户自己调整 |

⚠️ **第 1 条最要紧**：本模块的「数据正确性」**完全依赖 M17**。
→ 已登记为**跨模块风险**，M17 的 `09` 里已有「真 MySQL / PG」的覆盖情况（本轮不重复）。

---

## 八、下一步（开工顺序）

```text
① M03 第 9 次四处注册（4 点 / 3 高危 / member 恰好 15）
② V1800 迁移（已「真插一条」26/26）
③ 领域层（值对象 → 3 聚合 → ChartAggregator → SqlParameters）+ 单测（1801–1856）
④ 持久化（实体 / Mapper / 仓储）+ 集成测试（1857–1865）
⑤ 应用层（写支持 / 命令 / 查询 / 取数编排）+ M17 缺失路径
⑥ Web 层（20 端点 + CSV 导出）+ API 集成（1875–1885）
⑦ 架构守卫（含「恰好 5 个审计动作」+「每条端点有权限点」）+ 红验证
⑧ 前端 3 页 + 3 菜单 + 4 个测试文件（1886–1890）
⑨ 真实 HTTP 冒烟（1891–1899）+ 清理
```

---

## 十、⚠️ 实现结果（2026-10-20，后端部分）

| 层 | 用例数 | 结果 |
|---|---|---|
| 领域单测（`ChartAggregatorTest` 12 / `SqlParametersTest` 8） | **20** | 全绿 |
| 架构守卫（`ReportArchitectureTest`） | **8** | 全绿（含「每条端点都有权限点」+「恰好 5 个审计动作」+「图表无 changeDataset」） |
| 持久化集成（真库 `ReportRepositoryIntegrationTest`） | **10** | 全绿（jsonb 往返 / 部分唯一索引 / 乐观锁 0 行 / 条件删除 / 跨租户隔离 / **改 SQL 清空列快照**） |
| IAM 权限守卫 | **29** | 全绿（member 14 → **15**；report 恰好 4 点 / 高危恰好 3） |
| DDL「真插一条」 | **26** | 全绿 |

⚠️ **实现期抓到 3 个真缺陷**（全部回写文档）：
1. `02` §3.2 要求 `TABLE` 的度量为空，而 DDL 写「metrics 必须 1–5」→ **TABLE 图表永远插不进去**
   → 改 `0–5` + 新增 `ck_report_chart_type_payload`（8 种全覆盖）；
2. `ChartAggregator` 用 `List.copyOf` 做分组键 → **NPE**（它拒绝 null 元素），
   而分组键里的 null 是合法值 → 改 `unmodifiableList`（用例 1843 抓到）；
3. 集成测试用 `JdbcTemplate` 断言 → **看不到未提交写入**（`FlexTransactionManager` 下
   jdbc 与 MyBatis 不共享连接，`MEMORY.md` 2.23）→ 断言一律走仓储读回。

### 10.1 真实 HTTP 冒烟（`nexora_e2e` + **M17 真连 `nexora_m17_demo`**）—— **26/26**

脚本 `.workbuddy-ai/e2e/m18_smoke.py`。**这条链是单测覆盖不到的部分**（单测里 M17 是替身）：

- 限额；数据集 428 / 201（未校验 → `columns` 为空）/ 400 SQL 空白 / 409 重名；
- 图表 201；**`PIE` 两维度 → 400**（类型×载荷矩阵的运行时落点）；
- ⚠️ **未校验就渲染 → 400 `NOT_VALIDATED`**（本模块的闸门真的在）；
- ⚠️ **校验真连 M17**：返回 2 列，`name → TEXT`、`id → NUMBER`；
- ⚠️ **渲染（服务端聚合）**：3 组、`sourceRows=3`、**SUM 合计 = 6**（1+2+3）；
  **参数生效**（`excluded=alice` → 2 组）；
- 对**文本列** `SUM` → 400 `METRIC_NOT_NUMERIC`；
- **导出 CSV**：UTF-8 BOM + 表头 `name,合计` + 3 行数据；
- 看板 201 / 引用不存在图表 400 / **渲染 1 块 `ok=true`**；
- **删被引用的数据集 → 409 `DATASET_IN_USE`**；
- 清理后详情 404 / 看板 404。

⚠️ 另用 `psql` 独立核对了 `columns_snapshot` 的**真实落库形状**：
`[{"kind":"TEXT","name":"name","typeName":"text"}, …]` —— ⚠️ **键序被 PG 重排**
（这正是「不能拿字符串比 jsonb」的实证；集成测试因此改为仓储读回）。

⚠️ 登录账号的 `report:*` 4 点与 `database:*` 3 点**运行时可见** —— M03 第 9 次注册真的生效。
⚠️ 冒烟数据已物理清理（3 表归零），后端已停。

### 10.2 前端（`frontend/src/modules/report`）—— **已交付**

3 页 + 3 菜单项 + `ChartRenderer`（8 种：ECharts 按需引入 5 种 + TABLE/KPI/RANKING 纯前端）
+ 3 份 lib + 3 个测试文件（**12 例**：描述符 4 / 路由 4 / 展示 4）。

⚠️ **三处「必须说出来」的警告**在页面上**各自独立**渲染（`describeWarnings` 返回数组，
测试钉住「三条各自出现、不合并」）。

⚠️ 前端全量 **601 例**全绿、typecheck / lint（0 error）/ format:check 全过。

### 10.3 Web 层集成（MockMvc，`ReportApiIntegrationTest`）—— **7/7**

与冒烟的分工：冒烟验「真库 + 真 M17」，本类验 **Web 层契约细节**（冒烟里难构造或断言很脆的部分）：

- 428（缺 `confirmed`）；未校验渲染 → **400 `NOT_VALIDATED`**；
- 渲染 → 聚合 2 组 + `sourceRows=3` + **`skippedRows=1`**（非数字被跳过）；
- ⚠️ **CSV**：`Content-Disposition: attachment` + `text/csv` + **BOM** + 表头 + **公式注入前置单引号**（`'=cmd|calc`）；
- ⚠️ **看板单图失败**：`charts[0].ok=true`、`charts[1].ok=false` + `REPORT_CHART_NOT_FOUND`；
- ⚠️ **无 `report:run` 的成员调 `/data` → 403**，而同一成员**能看定义**（`GET /charts/{id}` → 200）——
  这条把「view ≠ run」从文档变成了实测。

### 10.4 ECharts 8 种渲染（`ChartRenderer.test.tsx`）—— **9/9**

⚠️ **如实标注边界**：验的是「喂给 ECharts 的 option 对不对」（series type / data / null 语义），
**不是**「画出来好不好看」。9 例：LINE/BAR/AREA（line + areaStyle）/PIE/FUNNEL 五种走图表库，
TABLE/KPI/RANKING 三种**不碰 ECharts**（断言 `setOption` 未被调用 + DOM 形状），
外加「null 传给 ECharts 仍是 null（不连线），不是 0」。

⚠️ **仍未做**：像素级视觉 e2e（颜色 / 间距 / 标签重叠）—— 需要真浏览器 + 截图比对。
