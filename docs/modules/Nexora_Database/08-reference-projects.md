# Nexora_Database　M17　参考项目

> 依据：实施文档 **§53**（参考规则：只用于产品交互 / 领域建模 / 数据结构 / API 思路 / 架构 / 状态机 / UI 信息架构；
> **禁止无授权复制代码**）与 **§54**（清单——本模块**有条目**：Appsmith / ToolJet）。
> ⚠️ 许可证均自 **LICENSE 正文**核验（2026-10-13，一手来源），不采信二手转述。

---

## 一、Appsmith

```text
项目：        Appsmith
模块：        M17 Nexora_Database（数据库连接与只读查询）
参考项目：    Appsmith（Internal Tool / Database Query）
GitHub：     https://github.com/appsmithorg/appsmith
License：    Apache-2.0（LICENSE 正文首行：「Apache License Version 2.0, January 2004」）
```

| # | 参考（§53 的 5 项） | 具体采纳 |
|---|---|---|
| 1 | **Domain（领域建模）** | 「**数据源（DataSource）与查询（Query）分离**」的两层模型——映射为 `DatabaseConnection`（含凭据）与「Query 是动作不是实体」（`02` §一）；查询**不落库、历史落库**的切分 |
| 2 | **UI（信息架构）** | 连接管理 → 查询工作台的动线：**连接先测通、再进工作台**（`07` §四 的「失败态 → 去测试连接」按钮即此动线）；结果表格的「列类型 → 对齐/样式」手法 |
| 3 | **API（思路）** | 「**查询在服务端执行、前端只拿结果**」的边界——前端永不持有凭据/URL（`01` D113 的强化版） |
| 4 | **Workflow（流程）** | 无采纳（Appsmith 的编排器不在本模块范围） |
| 5 | **Data Model** | 无采纳（其元数据为自建快照；本模块**实时读**——`00` D8 的相反取舍，理由：快照是会撒谎的副本） |

**不采用**：
1. **低代码拖拽画布**（本平台是固定页面，不是内部工具生成器——`00` §二 的定位）；
2. Dashboard / Chart / 多工具泛化（那是 M18 Report 的场景）；
3. **前端直连数据源的能力**（Appsmith 有自托管前端代理的形态；本平台**一律服务端执行**——凭据永不落地浏览器）。

**原因**：本模块要的是**受控只读的数据库工作台**，不是「内部工具平台」——采纳其**动线与边界**，其余的形态与本平台架构（模块化单体 + 固定页面）互相排斥。

---

## 二、ToolJet

```text
项目：        ToolJet
模块：        M17 Nexora_Database
参考项目：    ToolJet（DataSource / Query / Permission）
GitHub：     https://github.com/ToolJet/ToolJet
License：    AGPL-3.0（LICENSE 正文首行：「GNU AFFERO GENERAL PUBLIC LICENSE Version 3」）
```

⚠️⚠️ **AGPL 铁律**（同 M13 对 Loki、M19 对 MinIO 的处置）：**只参考产品与架构，不复制任何代码、
不链接其代码**。本模块对其的参考仅在**领域词汇与权限划分的对照**层面。

| # | 参考 | 具体采纳 |
|---|---|---|
| 1 | **领域建模** | 「连接配置（DataSource）↔ 查询（Query）↔ 权限」的三分——本模块权限点划分（`05`：查看 / 配置 / 执行 三张牌）与其「Datasource 配置权 vs 查询执行权」的切分同构 |
| 2 | **权限（Permission）** | 「能不能**配**数据源」与「能不能**查**数据」是两个能力——`05` §一 的 `connection:manage` 与 `query:execute` 分列即此判据 |
| 3 | **UI 信息架构** | 查询页「连接选择器 → 编辑器 → 结果」的三段布局（`07` §5.1 同形） |
| 4 | **API / Data Model** | 无采纳（其查询编排 DSL 与本模块的「单条只读 SQL」范围不同） |

**不采用**：全部实现代码与前端框架形态（AGPL + 本平台架构）；多数据源泛化（MySQL/PG 两族够 v1——`00` D2）。
**原因**：同上——**对照领域划分，不复用实现**。

---

## 三、§54 之外的补充做法参考（**不进 §54 清单**——它们是「技术做法」不是「产品对标」）

### 3.1 ⭐ 「JDBC URL 是攻击面」的公开研究（本模块 URL 白名单的依据）

| 来源 | 要点 | 我们的落点 |
|---|---|---|
| Black Hat Europe 2019《New Exploit Technique In Java Deserialization Attack》 | 攻击者**注入 JDBC URL 参数**（`autoDeserialize=true` 等）+ 伪造恶意 MySQL 服务端 → 客户端反序列化 RCE | `01` D103：**结构化字段拼 URL + 参数白名单**，绝不接受用户传整条 URL |
| **CVE-2022-44645**（Apache Linkis） | 「可配置 JDBC URL」直接连通恶意 MySQL → 反序列化链 | 同上 + `HostName` 值对象禁 `?`（host 里夹参数的最短路径） |
| MySQL 家族的 `allowLoadLocalInfile` / `allowUrlInLocalInfile` / `ServerStatusDiffInterceptor` 类参数 | 各自的加载/拦截面 | 白名单**不含**这些参数；MySQL 8 只需 `allowPublicKeyRetrieval`（`00` D2 实测必需项——**它自己也是一个受控默认**，随 SSL 档位） |

⚠️ 这批来源**印证**了一个常被跳过的判据：**「连接目标的字符串」与「SQL 文本」同级的注入面**——
本模块把它们放在**同一个设计章节**里（`01` D103 vs D104）。

### 3.2 ⭐ 「只读三层防御」的公开实践 **与我们的实测订正**

公开做法（Java 生态常见方案）：① 解析器校验语句类型；② **`Connection.setReadOnly(true)`**；③ 只读库账号。

⚠️ **我们的 E2 实测推翻了第②层的默认写法**（2026-10-13，PG 18.6 + MySQL 8.0.45）：
- **PG JDBC 的 `setReadOnly(true)` 什么都不发给服务器**（写账号下 DELETE 真的执行了）；
- MySQL 驱动反而会发（两库行为相反）。
→ 本模块的订正：**平台显式发会话只读语句**（两方言各一条，`01` D102），
`setReadOnly` 不作为防线。**这是本模块对公开做法的一次实测级修正**——参考项目教做法，**实测决定写法**。

### 3.3 SSH 隧道的形态参考（第二阶段——`00` D1 的登记）

Navicat / DBeaver / CloudBeaver 等数据库客户端把「SSH 隧道」做成一等连接选项——
**形态参考**（第二阶段若做：连接页多一组「经服务器隧道」配置；需要 M10 增加端口转发能力）。
⚠️ 均为带商业许可的闭源产品（Navicat）/ 各自开源许可（DBeaver Apache-2.0 / CloudBeaver Apache-2.0）——
本模块**只看交互形态**，无任何代码与资产引用。

---

## 四、许可证边界汇总（本模块的「可复制性」分级）

| 依赖 | 许可 | 边界 |
|---|---|---|
| Appsmith | Apache-2.0 | 参考无碍；仍**不抄代码**（§53） |
| ToolJet | **AGPL-3.0** | **只参考产品与架构**（与 Loki/MinIO 同款处置） |
| PostgreSQL JDBC | BSD 式（jar 内 LICENSE 正文核过） | 可依赖（`00` D2） |
| MariaDB Connector/J | LGPL-2.1-or-later（官方 pom 核过） | 可依赖（未修改、动态使用） |
| JSqlParser | LGPL-2.1（同族处置） | 可依赖（未修改） |
| MySQL Connector/J | GPLv2 + FOSS 例外 | **不采用**（闭源产品不适用 FOSS 例外——`00` D2） |

---

## 五、与 `00`/`01` 的衔接

- `00` §四 的结论表由本文定稿（Appsmith=参考、ToolJet=仅对照）；
- `01` D103 的注入面论证引用本文 §3.1；`01` D102 的会话只读论证引用本文 §3.2（含 E2 订正）。
