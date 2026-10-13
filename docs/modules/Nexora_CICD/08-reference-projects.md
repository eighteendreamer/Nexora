# Nexora_CICD（M14）　08　参考项目

> 依据：实施文档 **§53**（开源项目参考规则）/ **§54**（主要开源参考项目——Woodpecker 段）/ **§23**（M14 的技术清单）。
> ⚠️ 本稿的 License 全部**一手核实**（2026-10-13）——⚠️ **且核出的结果推翻了 `00-scope` 的预判**
> （见 §二：预判 AGPL-3.0，实测 **Apache-2.0**）。

---

## 一、先复述 §53 的规则（它比 License 更严）

§53 逐字要求开发前记录：`项目 / 模块 / 参考项目 / GitHub / License / 参考(5 类) / 不采用 / 原因`，
并规定参考项目**只用于**：产品交互、领域建模、数据结构、API 思路、架构思路、状态机、UI 信息架构。

> **禁止无授权复制代码。**

⚠️ 因此本模块的「参考」结论是「**逐条写出来参考了什么**」，不是「参考了 Woodpecker」——
笼统的「参考某项目」**无法被评审**（`MEMORY.md` 4.1 的同族）。

---

## 二、⭐⭐ License 核对（**一手文件**）——⚠️ 推翻了预判

| 项目 | 核实方式（2026-10-13） | 逐字 | 结论 |
|---|---|---|---|
| **Woodpecker** | `main` 分支 `LICENSE` 正文（raw.githubusercontent） | 第 1–2 行：`Apache License` / `Version 2.0, January 2004`；附录版权行：`Copyright 2018 Drone.IO Inc.` / `Copyright 2020 Woodpecker Authors` | **Apache-2.0** ✅ |
| **Woodpecker**（第二来源） | `README.md` 的 License 段 + 徽章 | 「Woodpecker is Apache 2.0 licensed.」+ 徽章 `License: Apache-2.0` | **Apache-2.0** ✅（双来源互相印证） |

⚠️⚠️ **与 `00-scope` 的原预判相反**：`00` §1.4 与 §四 都预判「AGPL-3.0，只可思路参照」——
**实测是 Apache-2.0**。这是「**License 必须一手核验**」的又一例：M20 的 O-48 是「把相邻项目的
License 注记**归错了对象**」，本稿躲开的是同一族的另一种玩法（**凭印象预判许可**——
⚠️ 且预判者正是本模块自己的设计稿）。
→ 两处预判**已就地更正**（`00-scope` §1.4 / §四，见 §六 回写清单）。

⚠️ **一处真实的义务差异**（如实写，防止将来有人误读「Apache 就可以随便搬」）：

| 面 | AGPL-3.0（对照：M13 的 Loki） | **Apache-2.0（本模块的 Woodpecker）** |
|---|---|---|
| 抄代码 | ❌ 传染，一行都不能抄 | ⚠️ **法律上允许**（保留归属声明与许可副本即可）——但**本模块仍然不抄**，理由见 §三 的「不采用 1」（语言与形态不匹配 + 平台单一实现纪律，与许可无关） |
| 抄文档正文 | ❌ 同样不可 | ❌ **也不可**——其 `docs/` 目录是 **CC-BY-SA-4.0**（README 逐字：「Everything in `docs/` is licensed under the Creative Commons Attribution-ShareAlike 4.0 International Public License.」）——share-alike 对小节引用也有传染 |
| 本模块的实际接触面 | — | **零接触**（不引其代码/镜像/CLI/agent）→ **两项义务都不触发** |

---

## 三、参考：**Woodpecker**（§53 格式）

```text
项目：Nexora
模块：M14 CI/CD
参考项目：Woodpecker CI
GitHub：https://github.com/woodpecker-ci/woodpecker
License：Apache-2.0（一手核实：main 分支 LICENSE 第 1–2 行 + README「License」段，2026-10-13）

参考：
1. Domain      —— pipeline / workflow / step 的分层词汇与「步骤串行 + 非零即停」的默认语义（见 3.1）
2. UI          —— 「仓库 → pipeline → run → 日志」的信息架构与「实时看日志」的期望（见 3.2）
3. API         —— —（外形态不采用：25 个端点是平台自己的契约）
4. Workflow    —— 「触发条件 = 事件 + 分支过滤」的意图（见 3.3）
5. Data Model  —— 「运行必须可解释到当时的定义」的快照思想；env 注入的命名空间手法（见 3.4）

不采用：
1. 一行代码 / 文档正文（见 3.5 第 1 条）
2. 自建 runner / agent 与容器执行模型（见 3.5 第 2 条——D2）
3. 「从仓库读定义」（`.woodpecker.yaml`）（见 3.5 第 3 条——D3）
4. workflow DAG（depends_on / matrix / services）（见 3.5 第 4 条——D4）
5. `failure: ignore`（允许失败的步骤）（见 3.5 第 5 条——D4）
6. 用 YAML 锚点 / 别名做变量复用（见 3.5 第 6 条——D103/E2）
7. CI Plugin 市场 / 注册表（见 3.5 第 7 条）

原因：见 3.5
```

### 3.1 ⭐ Domain：分层模型 +「步骤串行、非零即停」的默认语义（**引文来自其官方文档**）

其 Workflow 语法文档逐字：

> "The steps are executed serially in the order in which they are defined. **If a step returns a
> non-zero exit code, the workflow and therefore the entire pipeline terminates immediately and
> returns an error status.**"

> "The names of these steps are completely arbitrary."

→ **本模块的落点**：D4 的「stage 串行 + step 串行 + 失败即停（fail-fast）」与它是**同一默认语义**
（⚠️ 这是我们**自己选的默认**——我们的默认与业界默认一致，不是照它抄的实现）；step 名自由
（我们只要求「pipeline 内唯一」——`02` §3.3 不变式 2，为了日志与状态按名寻址）。

⚠️ **但执行环境刻意不同**（本模块与其最大的分野）：它逐字：

> "Woodpecker pulls the defined image and uses it as environment to execute the workflow step
> commands, for plugins and for service containers."

——**步骤在拉取的容器镜像里跑**；我们是**目标机的系统 shell**（`02` §九 第 1 条：无容器隔离，
如实登记的代价）——执行在 M10 的 SSH 通道里（D2）。

### 3.2 UI：「仓库 → pipeline → run → 日志」的信息架构

- 参考的是**信息架构与期望**：「有一处能看仓库/pipeline/运行/日志」；
- → **本模块的落点**（`07-ui-pages`）：仓库 → 流水线 → 运行 → 分段日志；
- ⚠️ **一处刻意不同（第一屏）**：它以**仓库列表**为第一屏（与外部 Git 平台集成很深）；
  我们以**流水线列表**为第一屏——定义是平台的资产（D3），仓库是支撑对象（所以仓库页排在第三）；
- ⚠️ **如实标「未核实」**：它运行详情页的**步骤分组/折叠的细节形态**本稿**没有**逐字核对其前端
  ——本模块的**线性分段流 + 步骤分隔行**是与我们日志模型（append-only 分段，`02` §六）同构的
  自然形态；「步骤分组折叠」登记为将来的增强，不冒充「参照了它的形态」。

### 3.3 Workflow：触发条件 = 事件 + 分支过滤；「跟随日志」的期望

其文档逐字（`when` 块）：

> "If all conditions in the `when` block evaluate to true the workflow is executed, otherwise it is
> not included in the pipeline."

→ **本模块的落点**：D5 的 `triggers.webhook.{events, branches}` 是**同一意图的更窄实现**——
只做「事件名 + 分支」两种过滤（`04` §3.4）；⚠️ **不做**它的 `evaluate` 表达式
（在 YAML 里放条件表达式 = 又一种「查询语言」——平台倾向把配置收进结构化表单，`07` §4.4）。

- **「实时看日志」**：参考的是**期望**（用户要看到在跑的步骤）；**机制不同且如实登记**：
  我们用**轮询**（3 s、`afterSeq` 增量、步骤级——D6），不引入 SSE / WebSocket；
- ⚠️ 它**自动配一个默认 clone 步骤**（"Woodpecker automatically configures a default clone step…"）；
  我们**不自动 checkout**——脚本自己 `git clone`（`00` §5.3 第 4 条：平台不托管代码）。

### 3.4 Data Model / 机制：快照思想 + env 命名空间

- **「运行必须可解释到当时的定义」**：它的运行与仓库提交关联；我们的对应物 = `revisionNo` 快照
  （D3）+ 运行记录的快照字段（`02` §4.1）——**参考的是问题意识**（旧 run 不改史），
  数据结构是我们自己的（`ci_*` 七表，`03`）；
- **env 命名空间手法**：它用 `CI_*` 内建变量 + 每步 `environment:` 传值；我们用
  `NX_VAR_*` / `NX_SECRET_*`（D12，E1a 定型：POSIX 单引号转义 + 前缀让脚本侧可判别）——
  **同一手法（前缀命名空间 + 注入）**；取值面不同：我们做**平台级秘密托管 + 写侧日志脱敏**（D105）。
- **插件念想**：它的插件 = **没有 commands 的容器步骤**（文档逐字：「Only build steps can define
  commands. You cannot use commands with plugins or services.」）——「用环境变量配置一个黑盒步骤」
  的思想我们**只取了皮毛**（`NX_SECRET_` 注入）；**插件注册表 v1 不做**（3.5 第 7 条）。

### 3.5 不采用的七条（**逐条给理由**）

| # | 不采用 | 原因 |
|---|---|---|
| 1 | **一行代码 / 文档正文** | ① 语言与形态不匹配（Go + 容器 agent vs Java + M10 SSH）；② 平台纪律（`AGENTS.md` 硬约束：同一规则只有一个可信实现——vendor 别人的调度器进平台 = 第二套执行语义）；③ ⚠️ **与许可无关**：即使 Apache-2.0 允许带归属的复制，**零接触 = 零义务**（归属副本、docs 的 CC-BY-SA 传染都不用碰） |
| 2 | **自建 runner / agent 与容器执行模型** | D2 已定：**Runner = M10 的服务器**（SSH 执行）。理由之①工程量=另一个模块；②与 M10 的服务器/凭据/心跳体系**重复**；③无容器隔离的代价已登记（`02` §九 第 1 条）。容器化 runner 登记第二阶段 |
| 3 | **「从仓库读定义」（`.woodpecker.yaml`）** | D3 已定：**定义入库**（平台是资产的家）。它文档逐字：「In case there is a single configuration in `.woodpecker.yaml` Woodpecker will create a pipeline with a single workflow.」——⚠️ **如实登记这条哲学差异**：支持「改仓库即改 CI」（GitOps），代价是「想运行必须先能读到那个仓库」（凭据/可达性耦合）+ 平台看不见定义没法校验/审计；我们选**平台托管**：保存时校验 + 修订号 + 审计（`01` D103/D111）。**两条路都通，我们写明选哪条** |
| 4 | **workflow DAG（`depends_on` / `matrix` / `services`）** | D4：v1 只有串行。它文档逐字：「Woodpecker supports to define multiple workflows for a repository. Those workflows will run independent from each other.」+ `depends_on` 组 DAG——**并行/矩阵/边车都是「多 runner 调度」的形态**，与 D2（服务器即 runner）冲突；登记第二阶段 |
| 5 | **`failure: ignore`（允许失败的步骤）** | D4 逐字：「`continue-on-error` 类语法 **v1 不做**（登记）」。它的 `failure: ignore` 是同一能力的另一名——**fail-fast 是 v1 唯一语义**；⚠️ 注意 `SKIPPED` 不是「允许失败」——它是失败后的**下游形态**（`02` §4.2） |
| 6 | **YAML 锚点 / 别名做变量复用** | 它文档逐字：「Woodpecker supports using **YAML anchors & aliases** as variables in the workflow configuration.」——⚠️ **我们相反**：E2 实测（`01` D103）在平台解析配置下**别名被静默扁平化**（`*c` → 字面 `"c"`，**不报错**）= 最危险的「不报错的错」→ **原文预检拒绝**。**同一需求（复用的写法）我们用「平台变量」解决**（`NX_VAR_`）——语言特性做配置复用，安全面更小、可审计 |
| 7 | **CI Plugin 市场 / 注册表** | §54 用途里有 CI Plugin——它的形态是「镜像即插件」（见 3.4）；我们 v1 的步骤是**用户脚本**，**没有插件注册表**（登记：若第二阶段做容器 runner，插件模型那时再评估） |

### 3.6 ⚠️ 本模块的强化（与它刻意不同——**平台治理面**）

| # | 强化 | 它没有 / 不这样做的理由（如实） |
|---|---|---|
| 1 | **危险命令 fail-closed（`CommandPolicy`，CONFIRM 也拒）** | 它面向「自己人自由跑码」的自托管用户（甚至提供 `Privileged mode`——文档：仅限 trusted 仓库）；平台面向**多租户 SaaS**——「触发=在别人的机器上执行」必须有治理闸门（D8/D102）。⚠️ **这是本模块与它最本质的产品差异** |
| 2 | **平台级并发闸门**（同一 pipeline 至多 1 个活跃 run；409 不排队） | 它允许多 run 并行（agent 池语义）；我们 v1 的构建步骤常操作**同一目标机的同一工作目录**——并发会互踩（D107 的 fail-safe；排队语义留第二阶段） |
| 3 | **审计 + 权限 + 租户隔离的接线**（M03/M05） | 它的用户/权限模型面向小团队自托管；平台是**租户隔离 + 全量审计**（D111；被拒步骤永远写审计） |

⚠️ **强化列表以「我们查证过的差异」为限**——它的**秘密掩码实现细节等本稿未逐条核实**，
不在这里冒充比对结论（4.7：不确定的标「未核实」）。

---

## 四、外部课题引用：**YAML 解析安全**（D103 的外部依据）

- **公开课题的源头**：SnakeYAML 的 **CVE-2022-1471**（unsafe `Constructor` 反序列化，CVSS 9.8；
  classic snakeyaml `< 2.0` 受影响，2.0 起向 `SafeConstructor` 收敛；官方立场是「库只应喂**可信**
  数据源」）——这就是「**YAML 不只是数据格式**」的公开证据，也是 D103 把 YAML 当**不可信输入**
  对待的外部依据；
- ⚠️ **平台的实际栈与其不同**（`01` D103 已核）：Jackson 3 的 yaml 模块传递的是
  **snakeyaml-engine 3.0.1**（不是 classic snakeyaml）——⚠️ **引用 ≠ 照抄结论**：
  引擎不同、配置不同，行为就能不同；
- → 所以 **E2 用真实依赖实测了四件事**（锚点被静默扁平化 / 重复键取后者 / 未知字段被忽略 /
  类型标签不被实例化——`01` §2.3 逐条）——**三层防护是按实测定型的，不是读 CVE 后假设的**
  （「外部事实看一手文件 + 判定实验优先于推理」的同族纪律）。

---

## 五、真正引入的依赖（§53 要求记 License）

| 层 | 依赖 | License | 说明 |
|---|---|---|---|
| **后端** | `tools.jackson.dataformat:jackson-dataformat-yaml:3.1.5`（**新增**） | **Apache-2.0**（Jackson 同族——与平台既有 Jackson 3.1.5 同源同版；`00` §开工前核对已确认中央仓存在） | 唯一新增的直接依赖；⚠️ 它传递拉入 `snakeyaml-engine:3.0.1`（Apache-2.0）；参数逐条见 `01` D103 |
| 前端 | **无新增** | — | YAML 编辑器 = 等宽 `textarea`（TD-15 的上提 = 抽共享组件，也不新增依赖） |
| **外部运行时组件** | **无** | — | ⚠️ **与 M13 的对照**：M13 引入了 Loki 容器（网络边界调用）；**M14 一个都不引**——「CI 引擎**就是这个模块自己** + M10 已有的 SSH 通道」（D2 的直接结果） |

⚠️ **反例（刻意不引入）**：Woodpecker 本体（容器 / 二进制）、其 CLI、任何 agent / runner 镜像、
任何 CI SDK —— **全部零接触**。

---

## 六、本稿的回写清单

| # | 对象 | 回写内容 | 状态 |
|---|---|---|---|
| 1 | §54（权威文档） | Woodpecker 段**补 `License：Apache-2.0`** + M14 日期注记（双来源、`docs/` 的 CC-BY-SA、另两条缺 License 的条目 Coolify / QA Studio 留给将来模块） | ✅ |
| 2 | `00-scope.md` §1.4 | 「预判 AGPL-3.0」→「**已一手核验：Apache-2.0**（推翻预判）」 | ✅ |
| 3 | `00-scope.md` §四 | 同上（预判 → 实测结论 + 指向 `08` §二/§三） | ✅ |
| 4 | `00-scope.md` §六 跨模块改动登记 | —（本稿无新增跨模块改动；§54 的补字段属权威文档回写，已在第 1 条） | — |

---

## 七、下一步

`09-test-plan.md`（**最后一份**）——用例编号分配 + 判定实验（E1a/E2 已做；E1b/E3/E4/E5 的
归位与验收方式）+ **页面用例必须「从侧栏进入」**（`07` §2.2）+ 未覆盖项的如实登记。
