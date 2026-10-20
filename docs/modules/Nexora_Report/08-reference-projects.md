# Nexora_Report（M18）　08　参考项目

> 权威来源：§54（参考项目清单）+ **§53（规则比 License 严）**。
> ⚠️ §28 原文另有一句硬约束：**「不要直接照搬低代码 Builder」**。

---

## 一、一手 License 核实（2026-10-20，逐个读 LICENSE 正文）

| 项目 | License | 核实方式 | 结论 |
|---|---|---|---|
| **Appsmith** | **Apache-2.0** | `raw.githubusercontent.com/appsmithorg/appsmith/release/LICENSE` 前 5 行（`Apache License / Version 2.0, January 2004`） | 可参考概念；**仍不复制代码**（§53） |
| **ToolJet** | ⚠️ **AGPL-3.0** | `raw.githubusercontent.com/ToolJet/ToolJet/develop/LICENSE` 前 3 行（`GNU AFFERO GENERAL PUBLIC LICENSE / Version 3, 19 November 2007`） | ⚠️ **一行代码都不看**（见 §三） |
| **Metabase** | ⚠️ **AGPL + 商业双许可** | `raw.githubusercontent.com/metabase/metabase/master/LICENSE.txt`：`enterprise` 目录外 AGPL，目录内商业许可 | ⚠️ **一行代码都不看** |

⚠️ **这一节是本模块最重要的合规事实**：§54 把 ToolJet / Metabase 列为参考项目，
但**它们的 License 比 Apache-2.0 严得多**。项目既有纪律（M19 的 MinIO 先例）：
**AGPL 只可「网络调用」，不可链接、不可复制代码**。

---

## 二、参考什么（**只参考概念，不参考代码**）

| 概念 | 来自 | 本模块的落点 | 差异 |
|---|---|---|---|
| **Dataset 是「一条查询 + 列元数据」** | 三家都有 | `data.dataset`（`sql_text` + `columns_snapshot`） | ⚠️ 我们**不存连接**（归 M17），只存 `connection_id` |
| **Chart = Dataset + 维度 + 度量 + 类型** | Appsmith / Metabase | `data.chart`（`group_by` + `metrics` + `chart_type`） | ⚠️ 我们**不做「计算字段」**（表达式引擎 = 半个 SQL 解析器，而 `01` §十一 明确不解析 SQL） |
| **Dashboard = 图表的网格布局** | 三家都有 | `data.dashboard.items`（12 列网格） | ⚠️ **不做自由画布**（§28 明确禁止照搬 builder） |
| **8 种基础图表** | Metabase 的 visualization 类型 | `ChartType` 8 种 | ⚠️ 我们**不做地图 / 桑基 / 仪表盘**（v1 只要 §28 列的 8 种） |
| **CSV 导出** | 三家都有 | `GET /export.csv` | ⚠️ 我们加了两条它们没强调的：**UTF-8 BOM** + **公式注入前缀**（`04` §3.2） |
| **「三层权限」** | ⚠️ **§61 是本平台自己的要求** | `report:*` + 数据集归属 + M17 的连接 | 三家都没有这个分层（它们的数据源权限更粗） |

---

## 三、⚠️ 不参考什么（逐条给理由）

| # | 不参考 | 理由 |
|---|---|---|
| 1 | **低代码 Builder（拖拽画布 / 组件树 / 事件绑定）** | ⚠️ §28 原文禁止；且它会把「报表」变成「应用开发平台」，那是另一个产品 |
| 2 | **任何 ToolJet / Metabase 的代码** | ⚠️ **AGPL** —— 复制即传染（`enterprise` 目录还是商业许可）。**连片段都不看**，避免「无意识复制」 |
| 3 | **Appsmith 的代码** | Apache-2.0 允许，但 §53「禁止无授权复制代码」比 License 严；且本模块的形状是**从 §28 推出来的**，不需要抄 |
| 4 | **SQL 生成器 / 查询构建器（可视化 WHERE）** | 需要 SQL 解析与方言适配（M17 明确「不解析 SQL」）；且它会把「报表」变成「半个 BI」 |
| 5 | **结果缓存 / 物化视图** | `00` §五 #7：报表必须实时 |
| 6 | **自定义表达式（计算字段）** | 见 §二 第 2 行 |
| 7 | **订阅 / 定时推送** | `00` §五 #5：没有调度器 |

---

## 四、⚠️ 从「不参考」里学到的一条纪律

三家里**只有 Metabase 明确区分了「数据源权限」与「集合权限」**，但它没有 §61 那样的
**三层**（Report → Dataset → DataSource）强制链。

→ 本模块因此**不能靠参考项目来论证三层权限**，只能靠 §61 原文。
⚠️ 这条写在这里是为了提醒：**「别家这么做」不是理由**（`MEMORY.md` 1.11：结论对但理由错更麻烦）。

---

## 五、License 合规结论

| 结论 | 内容 |
|---|---|
| 代码 | **零复制**（三家都没抄，含 Apache-2.0 的 Appsmith） |
| 依赖 | **零新增依赖**（前端用已有的 `echarts`；后端不引入任何报表库） |
| 概念 | 参考「Dataset / Chart / Dashboard 的分层」与「8 种基础图表」—— 这些都是**行业通用形状**，不构成侵权 |
| 风险 | ⚠️ ToolJet / Metabase 的 AGPL 是本模块**唯一**的合规敏感点 → 已在 §三 #2 明确「连片段都不看」 |

---

## 六、下一步

`09-test-plan.md`：用例 1801–1899 + 架构守卫 + **未覆盖项如实登记**。
