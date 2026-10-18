# Nexora_Artifact（M16）　00　范围与边界

> 权威来源：实施文档 **§26 M16 Artifact**（9 项业务 + 8 种格式 + Harbor 约束）、
> §34（页面清单）、§53（参考项目规则）、§54（Harbor 条目）、§36（schema 分区）。
> ⚠️ 本文档的职责是**逐条归位**（上游给 N 项就列 N 行），不是概括。

---

## 一、上游 §26 的原文（逐字，避免凭记忆）

```text
# 26. M16 Artifact

## 业务
- Artifact
- Version
- Repository
- Build
- Upload
- Download
- Distribution
- Retention
- Release

## 支持
- Docker Image
- JAR
- ZIP
- TAR
- Binary
- APK
- DEB
- RPM

## Harbor
Docker/OCI 相关能力优先使用 Harbor，而不是自己重新实现 Registry。
参考：Project / Repository / Tag / Artifact / Scan / Audit / API
```

---

## 二、⚠️ 9 项业务逐条归位（**这是本文档最重要的一张表**）

| # | 上游业务 | 归位 | 落点 |
|---|---|---|---|
| 1 | **Artifact** | 本模块聚合 1 | `Artifact`：一次构建产物的**登记**（类型 / 版本 / 校验和 / 来源 run） |
| 2 | **Version** | 本模块的**字段**（不是实体） | `artifact.version`（`varchar(64)`，同仓库内唯一）—— ⚠️ **不建 Version 表**（D3） |
| 3 | **Repository** | 本模块聚合 2 | `ArtifactRepository`：租户内的制品仓库（名字 / 类型 / 保留期 / 是否 OCI） |
| 4 | **Build** | 本模块的**字段** + 消费 M14 门面 | `artifact.source_run_id`（可空）；登记时用 `CiRunFacade.findResult` 校验**归属**（D6） |
| 5 | **Upload** | **归位到 M19 Storage**（本模块只做「接受」） | 三段式：Storage 签发 key → 前端直传 → 本模块 `POST /artifacts` 用 `StorageFacade.requireIssued` + `findSnapshot` 接受（D11） |
| 6 | **Download** | 本模块**只签发跳转**，字节不经过本模块 | `FILE`：返回 `storageKey`，前端调 `GET /storage/objects/download-url?key=`（**复用 M19 的 `storage:download` 权限点**）；`OCI`：返回 Harbor 页面链接 |
| 7 | **Distribution** | v1 = **「下载 + 复制命令」**（D5） | 详情页给 `docker pull <registry>/<project>/<repo>:<tag>` 与文件下载；⚠️ **不做多节点分发**（需要 agent，登记 v1.1） |
| 8 | **Retention** | 本模块**标记 + 人工批量清理**（D4） | 仓库级 `retention_days`；到期 → 标 `EXPIRED`（**不删字节**）；清理是**显式动作**（端点 + 审计 + 二次确认） |
| 9 | **Release** | ⚠️ **归位到 M15**（本模块不建表） | 本模块只定义 `artifactRef` 的**规范形态**（`oci:…` / `file:<artifactId>`），供 M15 发起发布时填（D7） |

⚠️ **第 9 项是「上游替下游做决定」的典型**（`MEMORY.md` 4.1）：§26 把 `Release` 列在 M16 下，
但**发布单的语义已经在 M15 交付了**（八态 + 审批 + 五段）。再建一张 `artifact_release` 表
会产生**两个「发布」概念**，而用户只认一个。
→ **决定**：不建表；改为「M16 定义 `artifactRef` 形态 + M15 填它」（`04` §3.1 已给形态）。

---

## 三、⚠️ 8 种格式逐条归位

| # | 格式 | 归位 | 说明 |
|---|---|---|---|
| 1 | **Docker Image** | `kind=OCI` | ⚠️ **不自建 registry**（上游硬约束）—— 只记坐标（registry / project / repository / tag / digest） |
| 2 | JAR | `kind=FILE` + `fileType=JAR` | 字节在 M19 Storage |
| 3 | ZIP | `kind=FILE` + `fileType=ZIP` | 同上 |
| 4 | TAR | `kind=FILE` + `fileType=TAR` | 同上（含 `.tar.gz` / `.tgz`） |
| 5 | Binary | `kind=FILE` + `fileType=BINARY` | 同上（无扩展名的可执行文件） |
| 6 | APK | `kind=FILE` + `fileType=APK` | 同上 |
| 7 | DEB | `kind=FILE` + `fileType=DEB` | 同上 |
| 8 | RPM | `kind=FILE` + `fileType=RPM` | 同上 |

⚠️ **`fileType` 是「登记者的声明」，不是平台嗅探的结果**：平台**不解析**文件内容
（不读 JAR 的 manifest、不读 DEB 的控制段）。理由：解析每种格式需要各自的库，
而它们<strong>没有一个</strong>是本模块的业务（`MEMORY.md` 1.11：不要用「猜」代替「不做」）。
→ 登记时校验「声明值与扩展名是否一致」**只做提示**（`04` 的 `warnings`），**不做拒绝**——
扩展名与实际内容不一致是真实存在的（CI 产物常常这样）。

---

## 四、⚠️ Harbor 约束的落地（上游唯一的一条硬约束）

**「Docker/OCI 相关能力优先使用 Harbor，而不是自己重新实现 Registry」**

| 能力 | 归位 | 理由 |
|---|---|---|
| 镜像存储 / 拉取 | **Harbor**（本模块只存坐标） | OCI Distribution Spec 的分块上传、manifest、GC 是**另一个产品**的体量 |
| Tag 列表 | **不做**（v1） | 需要调 Harbor API + 存凭据；登记为 v1.1（`00` §六 #2） |
| 镜像扫描（Scan） | **不做** | Harbor 自带 Trivy 扫描；本模块给「打开 Harbor 页面」的链接 |
| 镜像审计（Audit） | **不做** | Harbor 自己有审计；本模块的审计只记「谁登记了坐标」 |
| 删除镜像 | **不做** | 删 Harbor 里的镜像需要 Harbor 凭据 —— v1 不引入（登记 v1.1） |

→ **结论**：M16 对 OCI 制品是**「目录 / 索引」**，不是 registry。这与「制品管理」的定位一致：
用户要的是「这个版本在哪、能不能拉、谁发的」，而不是「再跑一个 Harbor」。

---

## 五、⚠️ 明确**不做**的事（以及理由）

| # | 不做 | 理由 |
|---|---|---|
| 1 | 自建 OCI Registry | 上游硬约束；且它是另一个产品的体量 |
| 2 | 解析制品内容（JAR manifest / DEB 控制段 / 镜像层） | 每种格式一个库，且都不是本模块的业务 |
| 3 | **自动删除**过期制品 | ⚠️ 制品是「能不能回滚」的前提（M15 的回滚依赖上一个成功版本的 `versionLabel`）。自动删会**静默破坏回滚能力**，且本模块**无法知道**哪个版本被部署引用（那是 M15 的数据，反向依赖不允许）→ 只标记 + 人工清理（D4） |
| 4 | 语义化版本比较 / 排序 | `1.10` vs `1.9` 的比较是另一个坑；v1 按 `created_at` 倒序（如实登记，`00` §六 #3） |
| 5 | 多节点分发（P2P / 边缘缓存） | 需要 agent 与调度；登记 v1.1 |
| 6 | 制品签名 / 验签（cosign / GPG） | 需要密钥管理（M19 的 Secret Service 是给流水线用的，不是给制品签名的）；登记 v1.1 |
| 7 | 跨租户共享制品 | 租户隔离是平台硬约束；共享需要「公共仓库」语义（配额 + 审批），登记 v1.1 |
| 8 | 配额（租户级存储上限） | 需要统计所有对象大小 + 执行点；M19 自己也没有（`O-54` 同族）。⚠️ **不登记「看起来可配、实际无效」的键** |

---

## 六、已知边界与登记（如实，不冒充已覆盖）

| # | 边界 | 说明 |
|---|---|---|
| 1 | **OCI 只有坐标，没有内容校验** | digest 由登记方提供；平台**不**去 registry 核对它存在（需要 Harbor 凭据）→ 写错 digest 不会被拦 |
| 2 | **Tag 列表 / 扫描 / 删除都不做** | 见 §四；v1.1 |
| 3 | **版本不排序** | 按 `created_at` 倒序；「哪个是最新版本」由用户看时间（D3） |
| 4 | **不自动清理** | 见 §五 #3 |
| 5 | **`fileType` 是声明值** | 见 §三 |
| 6 | **下载字节不经过本模块** | 预签名 URL 由 M19 签发；本模块**不代理**字节（否则要处理大文件流与断点续传） |
| 7 | **`artifactRef` 形态是「建议」** | M15 的字段是自由字符串（已交付），本模块**不改 M15**；只给规范形态供前端提示 |
| 8 | **无定时任务** | 过期标记在**读取时**按 `retention_days` 计算（派生值），不落库、不需要调度器 |
| 9 | ⚠️⚠️ **实际单文件上限是 8 MiB，不是配置的 2 GiB** | M19 的**分片上传尚未接通**（其 `use-presigned-upload` 在 `>8 MiB` 时明确抛错）。这是**跨模块的真实约束**，不是本模块的疏漏 → `07` §3.4 在对话框里明说，`09` §八 #3 登记 |

---

## 七、跨模块依赖面（逐条核实过）

| 依赖 | 方向 | 用途 | 缺失时 |
|---|---|---|---|
| **M19 Storage** | 本模块 → `StorageFacade` | `requireIssued`（证明 key 是本平台签发的）+ `findSnapshot`（字节到了没有） | ⚠️ **写必须失败**（400 `ARTIFACT_STORAGE_UNAVAILABLE`）—— 不能「没校验就接受」 |
| **M14 CICD** | 本模块 → `CiRunFacade.findResult` | 校验 `sourceRunId` 的**归属**（同租户存在） | 跳过校验 + WARN（run 只是溯源信息，不是安全边界） |
| **M10 Server** | ❌ 不依赖 | 制品与服务器无关（下载走对象存储 / Harbor） | —— |
| **M03 IAM** | 平台层 | 4 个权限点（`artifact:` 前缀，**第 8 次注册**） | 全 403 |
| **M05 Audit** | Core 端口 | 5 个审计动作 | —— |

⚠️ **本模块不发领域事件**（`06` 逐条核过）：候选 `artifact.registered` / `artifact.deleted`
的订阅方**一个都不存在**（M15 只记 `artifactRef` 字符串，不订阅；M20 的通知不关心制品）。

---

## 八、§34 的缺口（与 M14/M15 同型）

**事实**（2026-10-19 逐行核实）：§34 的段是
`工作台 / 企业 / 项目 / 测试 / 运维 / CI-CD / 部署 / 监控 / …`——**没有「制品」段**。

```text
新租户打开侧栏 → 有「流水线 / 运行 / 发布 / 部署目标 …」→ **没有「制品」**
→ 制品仓库建不出来 → 制品无从登记 → M15 的 artifactRef 只能手填字符串
```

→ **处置**：新增 **3 页**（`07` §二），并**回写 §34**（新增 `## 制品` 段）。

---

## 九、下一步

`01-module-design.md`：定 12 条决策（D201–D212），含「三段式接受」「保留期只标记」
「不自建 registry」「`artifactRef` 形态」。
