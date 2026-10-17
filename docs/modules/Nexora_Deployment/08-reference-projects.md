# Nexora_Deployment（M15）　08　参考项目

> 格式照 **§53**（比 License 更严）：参考项目只用于产品交互 / 领域建模 / 数据结构 /
> API 思路 / 架构思路 / 状态机 / UI 信息架构；**禁止无授权复制代码**。
> 清单来源：**§54**（`| M15 | Deployment | P2 | 发布、回滚、健康检查 | Coolify |`）。

---

## 一、Coolify

```text
项目：      Coolify
模块：      M15 Nexora_Deployment
参考项目：  Coolify（自托管 PaaS：部署应用 / 数据库 / 服务到自己的服务器）
GitHub：    https://github.com/coollabsio/coolify
License：   Apache License 2.0
```

### 1.1 ⚠️ License：**一手核验**（§54 该段**没有** License 字段）

- **核验方式**：直接读仓库的 `LICENSE` 正文
  （`https://raw.githubusercontent.com/coollabsio/coolify/main/LICENSE`），
  首行即 `Apache License / Version 2.0, January 2004`；
  `APPENDIX` 的版权行是 `Copyright [2025] [Andras Bacsai]`。
- **结论**：**Apache-2.0**（与 M14 的 Woodpecker 同族）。
- ⚠️ **但 §53 的规则比 License 更严**：即使 Apache-2.0 允许再分发，
  本仓库**不复制任何代码** —— 只取思路。**这一条不因 License 宽松而放宽**。
- ⚠️ **回写**：§54 的 Coolify 段应补 `License：Apache-2.0`（与 M14 给 Woodpecker 做的同一件事）。

### 1.2 一手事实（README 逐条摘，不凭记忆）

| 事实 | README 原文要点 |
|---|---|
| 定位 | 「open-source and self-hostable alternative to Heroku, Netlify, and Vercel」 |
| 连接方式 | 「**You only need an SSH connection**」（VPS / 裸金属 / 树莓派皆可） |
| 部署对象 | 「Deploy any application: … Nixpacks, Railpack, Dockerfile, Docker Compose, or a prebuilt Docker image」 |
| 回滚 | 「**roll back to retained application images**」 |
| 健康检查 | 「health checks」（在 networking 一栏，与反向代理并列） |
| 日志 | 「inspect **deployment and runtime logs**」 |
| 生命周期哲学 | 「Your configurations stay on your servers. **If you stop using Coolify, your running resources continue to work and remain manageable.**」 |

⚠️ **最后一条是本模块最重要的借鉴**：**平台不接管运行时**。
Nexora 的对应做法是：`deployCommand` 就是**普通 shell**，平台不在目标机装 Agent、
不接管进程管理 —— 停用 Nexora 后目标机上的东西照常跑（`00` §二 的定位一致）。

---

## 二、参考了什么（逐条）

| # | 维度 | 参考点 | 本模块的落点 |
|---|---|---|---|
| 1 | **Domain** | `Project → Environment → Resource → Deployment` 的**四层归属** | 取「**Environment 是分组 + 部署的归属**」这一层（`DeployEnvironment`），**砍掉 Resource 层** —— 见 §三 #3 |
| 2 | **Workflow** | 部署 = **多阶段流水**（build → deploy → healthcheck），每阶段有独立状态与日志 | 五段固定流程（`01` D201）+ `deployment_step` 每阶段一条（`02` §五） |
| 3 | **Workflow** | **健康检查失败 → 自动回滚** | `01` D205 + `02` §4.2 的 `ROLLED_BACK` 终态 |
| 4 | **UI 信息架构** | 部署详情以**阶段为单位**呈现日志（不是一整块 stdout） | 阶段时间线（`07` §4.4）—— 每段一条，同 stage 多条（重试）平铺 |
| 5 | **API 思路** | 部署是**一次有 id 的记录**，可查询、可看历史 | `DeploymentRelease` 聚合 + `/deployment/releases/{id}/steps` |
| 6 | **架构思路** | 「SSH 连接即可管理服务器」→ **不需要在目标机装常驻 Agent** | 复用 M10 的 `ServerExecutionFacade`（`00` D1）；**不新建 Agent** |
| 7 | **数据模型** | 部署记录**保留**（用于回溯「什么时候发的哪个版本」） | 发布与阶段**都不删**（`03` §五：无保留期，审计材料） |

---

## 三、**不采用**了什么（逐条，含理由）

| # | 不采用 | 理由 |
|---|---|---|
| 1 | **构建能力**（Nixpacks / Railpack / Dockerfile / Compose 构建） | 那是 **M14（CI）** 的职责；M15 只负责「把已经存在的东西换上去」（`00` D3）。把构建塞进部署 = 两个模块各有一套构建 |
| 2 | **「回滚到保留的镜像」**（retained images） | 需要**制品存储与版本栈** —— 那是 **M16** 的领域。v1 的回滚 = 执行 `rollbackCommand` + 传 `NX_ROLLBACK_TO`（`01` D8）。⚠️ **这是本模块与 Coolify 最大的能力差距**，已登记（`02` §九 #3） |
| 3 | **Resource 层的三种类型**（Application / Service / Database） | 需要三套「安装语义」（端口、卷、凭据生成）。v1 只有**一种 Target**（服务器 + 目录 + 脚本）。⚠️ 三类资源的差异被**推给用户的脚本** —— 这是 v1 的取舍，已登记 |
| 4 | **多服务器 / 集群级编排** | v1 一个发布对应**一个 Target**（`00` §六 #5）。批量发布需要「批次 + 部分失败」语义，那是 M16 的分发 |
| 5 | **PR 预览环境 / git push 自动部署** | 那是 **M14 的 webhook 触发**的领域；且与 §64 的「不能一键无审批发布」冲突（`00` D2） |
| 6 | **实时流式日志（WebSocket）** | 平台在本模块**不引入 SSE/WS**（与 M13/M14 一致）：部署日志是**阶段级快照**，轮询足够（阶段间隔以秒计） |
| 7 | **容器/反向代理/HTTPS 证书管理** | 那是 **M11（Resource）/ M10（Server）** 的领域，不是「发布」 |
| 8 | **团队权限模型** | 本模块沿用 M03 的权限点（5 个），不自造一套 |

---

## 四、⚠️ 本模块**超出**参考项目的地方（§64 的要求，不是抄来的）

| 能力 | Coolify（README 所见） | 本模块 | 来源 |
|---|---|---|---|
| **发布审批（四眼）** | README 只提到「team-based access controls」，**未提及发布审批流** | `PROTECTED` 环境必须**他人审批**，且**禁止自批** | **§64**（「生产环境不能默认：一键无审批发布」） |
| **审批与执行分离** | —— | `APPROVED` 是独立状态，执行由另一动作触发 | `00` D5 / `01` D206 |
| **危险命令闸门** | —— | 每阶段执行前过 M10 `CommandGateFacade`，非 ALLOW 即失败 | §58 + `01` D202 |

⚠️ **如实说明**：上表不是「我们比 Coolify 强」，而是**两个产品的约束不同** ——
Coolify 面向「自己的服务器、自己说了算」；Nexora 面向「企业里多人多环境、生产变更要留痕」。
**不要**把这条写成「参考项目的缺陷」。

---

## 五、⚠️ 参考的边界（写给自己看的）

1. **没有读过它的源码**：本节全部结论来自 **README + LICENSE**（一手文件）。
   任何「它内部怎么实现」的说法都**没有依据**，因此**不写**。
2. **没有复制代码**（§53 的硬要求）；也没有复制它的 UI 文案。
3. ⚠️ **一个反面提醒**：M14 的 `08` 曾**推翻**了自己 `00` 的预判（Woodpecker 的 License）。
   本次**没有预判** —— §54 该段本来就没有 License 字段，所以是「补」而不是「改」。
   这个差别值得记住：**「补一个缺失的事实」比「纠正一个错误的判断」安全得多**。

---

## 六、下一步

`09-test-plan.md`：用例编号 **1501 起**（M14 用到 1350）；含
「D207/D208/D209 三条已固化教训」的用例、`03` 抓到的 CHECK-NULL 缺陷的回归用例、
以及**如实登记**「真机 SSH 成功路径未覆盖」。
