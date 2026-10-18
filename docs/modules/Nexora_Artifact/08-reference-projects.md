# Nexora_Artifact（M16）　08　参考项目

> 按 §53 的模板填写。⚠️ **§53 的纪律**：「参考项目只用于产品交互 / 领域模型 / API 形态 /
> 工作流 / 数据模型」，**禁止无授权复制代码**（§53 的「不采用」清单）。
> ⚠️ **License 一手核实**：`https://raw.githubusercontent.com/goharbor/harbor/main/LICENSE`
> → **Apache-2.0**（`Copyright Project Harbor Authors`，2026-10-19 读取）。

---

## 一、模板（§53 要求逐项填写）

```text
项目：Nexora
模块：M16 Artifact（制品）
参考项目：Harbor（CNCF）
GitHub：https://github.com/goharbor/harbor
License：Apache-2.0（一手 LICENSE 正文核实；§54 已登记该字段）

参考：
1. Domain    —— Project → Repository → Artifact → Tag 的**四层**（本模块映射为三层，见 §二）
2. UI        —— 列表 + 详情 + 「复制 pull 命令」/「复制引用」
3. API       —— RESTful + 资源路径含层级（`/projects/{p}/repositories/{r}/artifacts/{ref}`）
4. Workflow  —— **保留策略（retention policy）** 与垃圾回收（GC）
5. Data Model —— 仓库归属「项目」；tag 可设为不可变（immutable）

不采用：
1. 自建 OCI Registry / 实现 OCI Distribution Spec
2. **自动**垃圾回收（GC job）
3. 复制（replication，多 registry 同步）
4. 漏洞扫描（Trivy）
5. 标签不可变（tag immutability）作为独立机制
6. 直接复制其代码（任何形式）

原因：见 §三「不采用」逐条。
```

---

## 二、参考了什么（逐条落到本模块的位置）

### 2.1 Domain：四层 → **三层**

Harbor 的层级是 `Project → Repository → Artifact → Tag`（一个 artifact 可有多个 tag）。

本模块**少一层**：

| Harbor | 本模块 | 为什么少 |
|---|---|---|
| Project | `ArtifactRepository`（仓库） | 我们的「仓库」已经带租户隔离，不需要再套一层 project |
| Repository | 同上是**同一个** `ArtifactRepository` | 我们不做「一个仓库里多种制品名」—— 一个仓库 = 一类制品 |
| Artifact | `Artifact` | ✅ 对应 |
| Tag | **`artifact.version` 字段** | ⚠️ 本模块**一个版本一个制品**（`(repository, version)` 唯一，D205）—— 不做「同一 artifact 多个 tag」 |

⚠️ **这个简化是有代价的**，如实登记（`00` §六）：
Harbor 里 `web:1.2.3` 与 `web:latest` 是**同一个 artifact 的两个 tag**；
本模块里它们是**两条独立记录**（各带自己的 sha256）。对 OCI 来说，用户得自己保证
「latest 与 1.2.3 是同一个 digest」—— 而平台**不校验**（`01` D203）。

### 2.2 UI：三处直接照搬

| Harbor 的做法 | 本模块 |
|---|---|
| 列表 → 详情（点 tag 进去） | ✅ `/artifacts` → `/artifacts/:id` |
| 详情页给「**复制 pull 命令**」 | ✅ 详情页给 `docker pull …`（`04` §3.4 的 `hint`） |
| 过期 / 待清理的制品**在列表里可见** | ✅ 「已过期」badge + `expired` 筛选（`07` §3.2） |

### 2.3 API：RESTful + 资源路径含层级

Harbor 的形态：`GET /api/v2.0/projects/{p}/repositories/{r}/artifacts/{ref}`。

本模块**部分借鉴**：路径扁平 + 用 query 过滤（`/artifact/artifacts?repositoryId=`）——
理由：平台的既有形状是「扁平资源 + query 过滤」（M14/M15 一致），
路径嵌层级会让「按仓库过滤」与「按版本搜索」变成两种不同的调用形态。

### 2.4 Workflow：**保留策略**（参考了「规则化」，没参考「自动执行」）

Harbor 的 retention policy 是「按规则定期删」（如「保留最近 10 个 tag，其余删」）。

本模块**借鉴了「规则挂在仓库上」**（`retention_days` 是仓库级字段），
但**刻意不自动执行**（`01` D204）—— 理由见 §三 #2。

### 2.5 Data Model：仓库归属 + 不可变

- Harbor 的 tag immutability（防止 `latest` 被覆盖）→ 本模块用**版本唯一 + 不可改**
  达到同一效果（D205），不引入独立的「不可变开关」；
- Harbor 的 `project` 概念（配额 + RBAC 边界）→ 本模块**不做**（配额见 `00` §五 #8）。

---

## 三、「不采用」逐条给理由（⚠️ 这一节比「参考」更重要）

| # | 不采用 | 理由 |
|---|---|---|
| 1 | **自建 OCI Registry** | 上游 §26 的**硬约束**（「Docker/OCI 相关能力优先使用 Harbor，而不是自己重新实现 Registry」）。技术上：OCI Distribution Spec 的分块上传 / manifest / GC 是另一个产品的体量；而且 Harbor 已经通过 **OCI conformance tests**（其 README 的 CI 徽章），自建达不到同等兼容性 |
| 2 | **自动 GC / 自动删** | ⚠️ **本模块最重要的一个「不采用」**：制品是「能不能回滚」的前提（M15 的回滚依赖上一个成功版本的 `versionLabel`）。自动删会**静默破坏回滚能力**，而本模块**无法知道**哪个版本被部署引用（那是 M15 的数据，反向依赖不允许）。Harbor 的 GC 是给「dangling manifests / unreferenced blobs」用的，而我们的制品**没有「引用计数」这个概念** → 无法判断「未引用」。→ 改为**标记 + 人工清理**（D204） |
| 3 | **复制（replication）** | 需要「多 registry 实例 + 凭据 + 调度」；本模块 v1 连一个 registry 的凭据都没有（D203）。登记为 v1.1 |
| 4 | **漏洞扫描** | Harbor 自带 Trivy 扫描且**扫描结果属于 Harbor**；本模块去调 Harbor API 需要凭据（D203 不做）。本模块只给「打开 Harbor 页面」的链接 |
| 5 | **tag immutability 作为独立机制** | 本模块**版本不可覆盖**（D205）已经覆盖了它的目的；再加一个开关会让「同一个约束有两个实现」（`AGENTS.md` 硬约束②） |
| 6 | **复制其代码** | §53：「参考项目只用于产品交互 / 领域模型 / API 形态 / 工作流 / 数据模型」。⚠️ Apache-2.0 **允许**复制，但 §53 的规则**比 License 严** —— 因此本模块**一行 Go 代码都没有参考**，只参考了上表列出的**概念** |

---

## 四、⚠️ 另一处「不参考」但需要说明的：OCI 坐标的形态

本模块的 OCI 坐标是 4 段（`registry` / `project` / `repository` / `tag`）+ 一个 `sha256`。

- **为什么不用 Harbor 的 `reference` 概念**（`tag` 或 `digest` 二选一）：
  我们的记录要能同时回答「tag 是什么」与「内容是什么」—— 只存 digest 用户看不懂，
  只存 tag 又无法校验内容（而 `sha256` 是必填的，`02` §3.1）；
- ⚠️ **代价**：用户要自己保证「tag 与 digest 对应」（`00` §六 #1）——
  平台不核对（没有 Harbor 凭据）。

---

## 五、License 核实的**方法**（为什么这条不能凭记忆）

⚠️ M14 的教训（`ROADMAP` M14 块）：曾凭记忆判断 MinIO 的 License，实测推翻。
→ 本次核实**读的是 LICENSE 正文**（不是 GitHub 侧栏的徽章）：

```text
Apache License
Version 2.0, January 2004
...
Copyright Project Harbor Authors
```

⚠️ 另注意 Harbor README 的一行：「This project uses open source components which have
additional licensing terms」（Photon OS 等）—— 本模块**不内嵌** Harbor 的任何组件，
因此这些附加条款不适用（如实登记，避免「以为整包都是 Apache-2.0」）。

---

## 六、下一步

`09-test-plan.md`：**用例清单 + 未覆盖项如实登记**。
