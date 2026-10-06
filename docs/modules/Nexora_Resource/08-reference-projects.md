# Nexora_Resource　M11　参考项目

> 承接前八份。依据：§54（参考项目清单）/ §53（开源合规）/ §21（本模块明列 **1Panel + Coolify**）。
> ⚠️ **本稿的核实程度逐条标注** —— 「一手核对」与「二手转述」在本文里**必须区分**。

---

## 一、⚠️ 先复述 §53 的规则（**它比 License 更严**）

§53 原文（M10 的 `08-reference-projects.md` §1.2 已引用过，本稿沿用）：

> **不复制任何参考项目的代码，无论它的 License 是什么。**

**判据**：**License 决定「法律上能不能抄」，项目规则决定「工程上该不该抄」。**

**这样做的好处**：不必逐个记住四个项目的 License 差异 ——
**一律不抄代码，只借「思路 / 数据模型 / 交互」**。

> ⚠️ **本稿因此不包含任何代码片段**（连「改写过的」也不含）。
> 所有内容都是**结论性的描述**，且标注了它的核实来源。

---

## 二、License 核对（**沿用 M10 的结论，并标注核实方式**）

| 项目 | License | Copyleft | M10 的核实方式 |
|---|---|---|---|
| **1Panel** | **GPL-3.0** | ✅ **强** | 读 `1Panel-dev/1Panel/dev/LICENSE` |
| **Coolify** | **Apache-2.0** | ❌ 宽松 | 读 `coollabsio/coolify/main/LICENSE`（`Copyright [2025] [Andras Bacsai]`） |

**⚠️ 本稿没有重新核对 License** —— M10 在 2026-10-01 核对过，
且**它不在本模块的交付范围内**。若需重新确认，去看 M10 的那一份。

**合规结论（对 SaaS 的影响）**：

| 项目 | 能否把代码并入本平台 |
|---|---|
| 1Panel（GPL-3.0） | ❌ **不能** —— GPL-3.0 明确不允许并入专有程序 |
| Coolify（Apache-2.0） | ⚠️ **技术上可以**（保留声明即可） |

> ⚠️ **但本项目另有更严的规则**（§一）—— **两个都不抄代码**。

---

## 三、⭐ Coolify 的资源模型（**本次一手核实，且它是本模块最重要的参照**）

### 3.1 核实方式与**核实程度的如实标注**

| 项 | 说明 |
|---|---|
| 来源 | `deepwiki.com/coollabsio/coolify/4-resource-management`（2026-10-03 抓取） |
| 该页的**性质** | ⚠️ **第三方生成的文档**（不是 Coolify 官方文档，也不是源码本身） |
| 但它**引用了源码文件与行号** | `app/Models/Project.php`、`app/Models/Environment.php`、`app/Models/StandaloneDocker.php`、`bootstrap/helpers/constants.php`、`bootstrap/helpers/databases.php` 等 |
| **本稿的核实程度** | ⚠️ **二手（有源码行号引用，但我没有逐个打开源码验证）** |

> ⚠️ **为什么要标注**：M10 的 `08-reference-projects.md` 里 1Panel/Coolify 的结论是
> **一手核对**的（读了仓库的 LICENSE 与 README）。
> 本稿这一节的来源是**二手**，因此**它不能被当作「已核实的源码事实」引用** ——
> 只能当作「一个需要进一步验证的方向」。
> **判据：「我读到的转述」与「我读到的原文」在文档里必须是不同的可信度等级。**

### 3.2 它的模型（原文要点）

> 「Coolify organizes all managed entities in a multi-tier ownership hierarchy
> starting from **projects** down to **environments** and individual deployable resources.」

> 「Resources span **applications**, **standalone databases**, and **multi-container services**,
> all governed by a **strict hierarchical ownership model** spanning
> teams, projects, environments, and infrastructure destinations.」

层级：**Team → Project → Environment → Resource**（`Application` / `Standalone*` / `Service`）。

**⚠️ 同一页还有一条关键信息**：

> 子页「Resource Deletion and Cleanup」提到 **`CleanupStuckedResources`** 与
> **「orphaned container cleanup」**。

### 3.3 ⭐⭐ 因此 Coolify 的模型与 M11 **方向相反**

| | **Coolify** | **M11** |
|---|---|---|
| 资源的**来源** | **平台创建**（用户先建 Application / Service，再部署） | **从机器上发现**（机器上**已有什么**） |
| 资源的**归属** | **出生即归属**（属于某个 Project / Environment） | **发现后人工确认**（`linkSource`） |
| **不是平台创建的容器** | ⚠️ **「孤儿」—— 要清理**（`orphaned container cleanup`） | ✅ **正常的一等公民**（用户手工 `docker run` 起来的服务**当然要管**） |
| 需要「关联到项目」这个动作吗 | ❌ **不需要** —— 它本来就属于某个项目 | ✅ **需要** —— 这是本模块的**核心动作** |

> ⚠️⚠️ **这是本模块最重要的一条参考结论**：
> **M11 不能照搬 Coolify 的资源模型**，因为两者的**起点相反**：
> Coolify 从「我要部署什么」出发（declarative），M11 从「机器上有什么」出发（discovery）。
>
> **它直接解释了为什么 M11 需要 `linkSource` 而 Coolify 不需要**：
> Coolify 的资源**不需要被关联**（它们出生就有归属）；
> 而 M11 的资源**必须被关联**，且**只能靠人**（`00-scope` D3）。

> ⚠️ **反过来说，这条结论也**验证**了 M11 的一个设计**：
> 若 M11 照抄 Coolify 的「严格归属」，那么用户手工起的容器会被当成**孤儿** ——
> 而用户会**找不到它们**（「我明明在机器上起了个 redis，平台上怎么没有」）。
> **这正是 §21 说的「自动发现」与「平台创建」的分野。**

### 3.4 取什么（**三条**）

| # | 取什么 | 落点 |
|---|---|---|
| 1 | **「资源有层级」这个形状** —— 即使 M11 的层级是**推出来的**而不是**声明出来的** | `00-scope` §二 的 Resolver 链（`Project → Application → Container → Port → Nginx → Domain`） |
| 2 | **「多容器应用」是一等资源**（Coolify 的 `Service`） | M11 的 `ResourceApplication`（一个 Compose 项目 = 一个应用） |
| 3 | **「孤儿资源」这个概念值得有** —— 但**语义相反** | ⚠️ Coolify 的孤儿是**要清理的**；M11 的「未关联应用」是**待用户认领的**。**同一个词，两种处置** |

> ⚠️ **第 3 条是本稿最有价值的一条**：
> **「同一个词在不同产品里可以是相反的处置」** ——
> 照抄一个词（「orphan」）而不看它的处置，会得到一个**语义相反的功能**。

### 3.5 不取什么

| # | 不取 | 原因 |
|---|---|---|
| 1 | **它的代码**（任何部分） | §53 + Apache-2.0 的声明义务 |
| 2 | **「严格层级归属」** | 与 M11 的「发现」起点相反（§3.3） |
| 3 | **它的 Team / RBAC 模型** | 那是 M03（IAM）的领域，M11 **不碰权限模型** |
| 4 | **它的 Service Template 目录** | §21 没有「应用商店」；那是 M11 边界外（M10 的参考文档也已记录同一判断） |

---

## 四、1Panel（**如实标注：资源模型未核实**）

### 4.1 已知的（**来自 M10 的一手核对**）

| 项 | 内容 | 来源 |
|---|---|---|
| License | **GPL-3.0** | M10 读 `1Panel-dev/1Panel/dev/LICENSE` |
| 技术栈 | Go + React | M10 |
| **部署形态** | ⚠️ **面板装在被管机器上**（本地面板），**不是中心化 SaaS** | M10 |
| 用途（§54） | Server / Docker / Application / Nginx / Resource / File / Monitoring | §54 |

### 4.2 ⚠️ 本稿**未能核实**它的资源模型

**核实尝试**：2026-10-03 做了一次搜索
（`1Panel docker container management existing containers import adopt`），
**返回的 5 条结果全部是「如何用 Docker 部署 1Panel」的教程**，
**没有一条讲它的资源数据模型**。

**因此本稿对它只有一条推论**（并标注是推论）：

> ⚠️ **推论（未核实）**：1Panel 的 Docker 页面管理的是**机器上已有的 Docker** ——
> 因为它是**装在那台机器上的面板**，它的 Docker 页面读的就是**本机的 Docker**。
> **若这个推论成立**，那么 1Panel 与 M11 的起点**相同**（都是「机器上有什么」），
> 而它的「资源归属」处理方式**值得进一步核实**。

> ⚠️ **为什么不写「大概是这样」就过**：
> M10 的参考文档在这一处是**一手核对**的，而本稿这一处**只有推论**。
> **若把它写成结论，下一个人会以为它被核实过** ——
> 而它没有。**这正是 MEMORY §1.2 记的「已核实三个字会让后人跳过核实」。**

### 4.3 取什么（**两条，且都不依赖上面那条推论**）

| # | 取什么 | 落点 |
|---|---|---|
| 1 | **Docker 五类资源（容器/镜像/卷/网络/Compose）作为并列的页面** —— 与 §21 的清单**逐条对应** | `07-ui-pages` §2.2 的 5 个 Tab |
| 2 | **「服务器」是一等实体，资源挂在它下面** | `03-database-design` 的复合外键 `(tenant_id, server_id)` |

### 4.4 不取什么

| # | 不取 | 原因 |
|---|---|---|
| 1 | **它的代码** | GPL-3.0（**最强 copyleft**） |
| 2 | **「面板装在被管机上」的形态** | M10 的 `00-scope` D9 已定：Nexora 是**中心化 SaaS**，被管机器上**不装东西**。<br>⚠️ **形态不同 ⇒ 信息架构不能照搬**（1Panel 可以直接读本机 Docker socket，M11 必须走 SSH） |

> ⚠️ **第 2 条是本模块与 M10 的同一结论**：
> **「形态不同 ⇒ 能借的只有最上面那一层」**。
> M10 借的是「一台服务器有哪些属性」；M11 借的是「Docker 五类资源怎么并列」。

---

## 五、⚠️ 本模块**没有**新增参考项目（**说明理由**）

§21 只列了 **1Panel + Coolify** 两个，本稿**没有引入第三个**。

| 候选 | 为什么不引入 |
|---|---|
| **Portainer** | 它是**容器管理面板**（与 1Panel 同类）。⚠️ **引入它不会带来新信息** —— 而且 §21 没列它 |
| **Dozzle / LazyDocker** | 它们是**日志 / TUI 工具**，不含「资源归属」模型 |
| **Komodo / Dockge** | 同上（Compose 管理），与 Coolify 重叠 |

> ⚠️ **判据：参考项目的数量不是质量指标。**
> §54 的清单是**经过挑选**的（每个都对应一类问题）；
> **「再多看一个同类项目」的边际收益接近零，而它会让文档变长、结论变散。**
> （M10 的参考文档只用了 3 个 + 1 个变体，本稿用 2 个 —— 都是 §54/§21 明列的。）

---

## 六、⚠️ 与 M10 参考文档的关系（**避免两份真相**）

| 项 | 归属 | 说明 |
|---|---|---|
| 1Panel / Coolify 的 **License** | **M10 的文档** | 本稿**只引用不重写**（§二 已标注来源） |
| 1Panel / Coolify 的**技术栈与部署形态** | **M10 的文档** | 同上 |
| **Coolify 的资源模型** | ⚠️ **本稿** | M10 没分析过它（M10 关注的是「连接通道」） |
| **1Panel 的资源模型** | ⚠️ **本稿（未核实）** | 同上 |

> ⚠️ **「License 只在一处写」是刻意的**：
> 若 M11 的文档也抄一份 License 表，那么 Coolify 改 License 时
> **两份文档会分叉**，而**哪一份是对的**没人知道。
> **判据：同一事实只在一处维护，其它地方引用它。**

---

## 七、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–8 | `00`–`07` | ✅ |
| 9 | `08-reference-projects.md` | ✅ **本稿** |
| 10 | `09-test-plan.md` | ⬜ |

### 7.1 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **Coolify 的资源模型与 M11 方向相反**（§3.3，**二手来源已标注**） | 采用（**它解释了 M11 为什么需要 `linkSource`**） |
| 2 | **1Panel 的资源模型未核实**（§4.2，**只有推论**） | **如实标注**，不写成结论 |
| 3 | **License 只引用 M10 的那一份**（§六） | 采用（避免两份真相） |
| 4 | **不引入第三个参考项目**（§五） | 采用 |
