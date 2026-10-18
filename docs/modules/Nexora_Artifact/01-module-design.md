# Nexora_Artifact（M16）　01　模块设计

> 承接 `00-scope.md`。本文档定 **12 条决策**（D201–D212）与包结构。
> ⚠️ 决策编号与 `00` 的 D 编号**独立**（`00` 的 §二/§三 是归位表，不是决策）。

---

## 一、包结构（照 M14/M15 的既有分层）

```text
com.nexora.artifact
├── domain
│   ├── ArtifactErrorCode.java              20 个码（02 §七）
│   ├── model
│   │   ├── Artifact.java                   聚合 1（登记 + 版本 + 校验和 + 来源）
│   │   ├── ArtifactRepository.java         聚合 2（租户内的仓库）
│   │   ├── ArtifactKind.java               OCI / FILE
│   │   ├── FileType.java                   JAR / ZIP / TAR / BINARY / APK / DEB / RPM
│   │   ├── ArtifactStatus.java             AVAILABLE / EXPIRED / DELETED
│   │   ├── RepositoryName.java             值对象（1–64，租户内唯一）
│   │   ├── ArtifactVersion.java            值对象（1–64，同仓库内唯一）
│   │   ├── Checksum.java                   值对象（sha256，64 位小写 hex）
│   │   ├── OciCoordinate.java              值对象（registry / project / repo / tag / digest）
│   │   ├── SizeBytes.java                  值对象（0 ≤ n ≤ 上限）
│   │   └── ArtifactShapes.java             package-private 形状的家
│   ├── repository
│   │   ├── ArtifactRepositoryStore.java    ⚠️ 名字避开 domain.model 的同名聚合
│   │   └── ArtifactStore.java
│   └── service
│       ├── OciReference.java               `oci:` 形态的解析与拼装（纯函数）
│       └── FileReference.java              `file:` 形态
├── application
│   ├── ArtifactWriteSupport.java           审计 5 动作 + 乐观锁翻译
│   ├── ArtifactRepositoryCommandService.java / ArtifactRepositoryQueryService.java
│   ├── ArtifactCommandService.java / ArtifactQueryService.java
│   ├── ArtifactView.java / ArtifactRepositoryView.java / ExpiryView.java
│   └── command/…                           4 个命令
├── adapter
│   ├── input/web/                          3 个 Controller + dto/
│   └── output/persistence/                 2 实体 + 2 Mapper + 2 仓储实现
└── infrastructure
    ├── ArtifactConfigKeys.java             3 个键
    └── ArtifactSettings.java
```

⚠️ **没有 `api` 包**（D212）；**没有 `events` 包**（`06` 核过）。

---

## 二、12 条决策

### D201　分层与「形状的家」

- 领域层**纯 Java**（无 Spring 容器）—— 值对象 / 引用拼装 / 过期计算都可直测；
- 形状（名称 / 版本 / sha256 / 尺寸）集中在 `ArtifactShapes`（package-private）——
  `RepositoryName` / `ArtifactVersion` / `Checksum` / `SizeBytes` 的规则有重叠，
  分四份实现就会在改规则时只改一处（`MEMORY.md` 1.8①）。

### D202　⚠️⚠️ 接受制品 = **三段式**（签发 → 回传 → 接受）

```text
① 前端调 M19 Storage 预分配 key（POST /storage/objects）→ 得到 uploadUrl + key
② 前端把字节**直传**对象存储（不经过本平台）
③ 前端调 M19 的 verify / complete（让 Storage 知道字节到了）
④ 前端调本模块 POST /artifacts（带 storageKey + sha256 + sizeBytes + …）
⑤ 本模块：StorageFacade.requireIssued(key, tenantId) + findSnapshot(tenantId, key)
   → 键不是本平台签发 / 属于别的租户 / 已删除 / 字节没到齐 → **400**
```

⚠️ **为什么必须走到第 ⑤ 步**（`MEMORY.md` 4.8）：
只把「生成权」收到服务端是**做了一半** —— 不校验「这个 key 是不是我们签发的」，
攻击面只是从「自选任意 key」变成「**自选别人签发的 key**」。
→ **`requireIssued` 是「认可权」的落点**，M16 是它的第一个真实消费方（M07/M08/M09 是登记附件）。

⚠️ **M19 不可用时写必须失败**（400 `ARTIFACT_STORAGE_UNAVAILABLE`）——
不能「没校验就接受」（`MEMORY.md` 4.3：读可降级、写必须失败）。

### D203　⚠️ 不自建 OCI Registry（上游硬约束）

- `kind=OCI` 的制品**只有坐标**：`registry` / `project` / `repository` / `tag` / `digest`；
- 平台**不**去 registry 核对 digest 存在（需要 Harbor 凭据）；
- **不**做 tag 列表 / 扫描 / 删除 / 拉取（`00` §四）。

⚠️ **如实登记的风险**：写错 digest 不会被拦。它换来的是「不引入 Harbor 凭据管理」——
而凭据管理（加密存储 + 轮换 + 每租户一份）是另一个模块的体量。

### D204　⚠️⚠️ 保留期**只标记，不自动删**

- 仓库级 `retention_days`（`0` = 永久）；
- 过期是**派生值**：`expiresAt = createdAt + retentionDays`，读取时与 `now` 比较 → `EXPIRED`
  （⚠️ **不落库、不需要调度器** —— D209）；
- 清理是**显式动作**：`POST /artifacts/purge?repositoryId=&confirmed=true`
  → 删 Storage 对象 + 软删记录 + 审计（高危）；
- ⚠️ **为什么不能自动删**：制品是「能不能回滚」的前提（M15 的回滚依赖上一个成功版本）。
  自动删会**静默破坏回滚能力**，而本模块**无法知道**哪个版本被部署引用
  （那是 M15 的数据，反向依赖不允许）→ 把「不可逆」交回给人（`MEMORY.md` 4.3 fail-closed）。

### D205　⚠️ 版本不可变（同仓库内 `(repository, version)` 唯一）

- 同一版本**不能覆盖**（`409 ARTIFACT_VERSION_EXISTS`）——「覆盖」会让「这个版本到底是哪个字节」
  变成不可回答的问题；
- 要改内容 → **发一个新版本**（这是制品管理的基本纪律，与 Harbor / Maven 一致）；
- 软删后名字**释放**（部分唯一索引）——「删掉重发」是允许的，且它是一次**新的登记**（有审计）。

### D206　权限点 **4 个**（`artifact:` 前缀 —— **第 8 次注册**）

| 点 | 用途 | 高危 |
|---|---|---|
| `artifact:view` | 看仓库 / 制品 / 元数据 / 校验和 | 否 |
| `artifact:manage` | 建 / 改仓库，登记 / 删除制品 | **是**（登记 = 让别人下载到「不是我们构建的东西」） |
| `artifact:download` | **签发下载跳转**（外带字节） | **是**（与 `storage:download` 同一判据：外带 ≠ 看元数据） |
| `artifact:purge` | 批量清理过期制品（**不可逆**） | **是** |

⚠️ **`download` 与 `view` 分开**：M19 已经这么做了（`storage:download`）——
「能看清单」与「能把字节拿走」是两个危险面（`MEMORY.md` 1.8②：形状相同 ≠ 语义相同）。

### D207　唯一性 / 并发

| 对象 | 唯一键 | 冲突 |
|---|---|---|
| 仓库名 | `(tenant_id, name)`（**环境式**：仓库不可删？见下） | 409 `ARTIFACT_REPOSITORY_NAME_DUPLICATE` |
| 制品版本 | `(tenant_id, repository_id, version) WHERE deleted_at IS NULL` | 409 `ARTIFACT_VERSION_EXISTS` |
| 仓库 | ⚠️ **不可删、只停用**（`enabled=false`）—— 有制品引用（`MEMORY.md` 4.14） | —— |

⚠️ 仓库**停用后**：不能登记新制品（409 `ARTIFACT_REPOSITORY_DISABLED`）；已登记的可读可下载
（停用是「不再往里放」，不是「下架」）。

### D208　`artifactRef` 的**规范形态**（供 M15 填）

```text
OCI  ：oci:<registry>/<project>/<repository>:<tag>
例   ：oci:harbor.example.com/app/web:1.2.3
FILE ：file:<artifactId>
例   ：file:1024
```

- ⚠️ 这只是**建议形态**：M15 的 `artifactRef` 是自由字符串（已交付，本模块**不改 M15**）；
- 本模块在**详情页**显示「复制 artifactRef」按钮（按上表拼），并在 `04` §3 给出形态说明；
- ⚠️ **不做校验**：M16 不解析 M15 的字段（那是 M15 的数据）。

### D209　⚠️ 没有定时任务（过期是派生值）

`expiresAt` 由 `created_at + retention_days` 算出，**读取时**比较 —— 因此：
- 不需要调度器（`MEMORY.md`：设计里写「到期清理」而**没有执行者**是最常见的缺口之一）；
- 改保留期**立即生效**（包括「缩短后立刻有一批过期」）；
- 过期**不影响**读取与下载（`EXPIRED` 只是「该清理了」的提示，不是「不可用」）。

⚠️ 这一点与 M14 的保留期（**真删**）**刻意不同**：日志可以删，制品不能（D204）。

### D210　审计动作 **5 个**（清单进 `ArtifactWriteSupport`）

| 常量 | 何时 |
|---|---|
| `ARTIFACT_REPOSITORY_SAVE` | 建 / 改仓库（含改保留期 —— **缩短保留期 = 让一批制品进入待清理**） |
| `ARTIFACT_REGISTER` | 登记制品（含 OCI 坐标） |
| `ARTIFACT_DELETE` | 删除单个制品（软删 + 删存储对象） |
| `ARTIFACT_PURGE` | **批量清理过期**（不可逆，**永远高危**） |
| `ARTIFACT_DOWNLOAD_ISSUED` | 签发下载跳转（⚠️ 与 M19 的 `storage.download` 分工：本模块记「谁要了哪个制品」） |

⚠️ 数量守卫进 `09`（「恰好 5 个」）。

### D211　与 M19 的边界：**字节不经过本模块**

- 上传：前端直传（D202）；
- 下载：本模块返回 `storageKey`，前端调 M19 的 `download-url`；
- ⚠️ **本模块不代理字节**：代理要处理大文件流 / 断点续传 / 超时，而 M19 已经做完了；
- ⚠️ **下载权限是两道**：本模块的 `artifact:download`（证明「你能要这个制品」）+
  M19 的 `storage:download`（证明「你能拿这个对象」）——
  两道都在，不是冗余：前者是**业务判断**（这个制品能不能给），后者是**存储判断**。

### D212　没有 `api` 包（v1 无跨模块消费者）

- M15 只记 `artifactRef` **字符串**（不反向依赖本模块）；
- 将来若要「部署时校验制品存在」，那是 M15 消费 M16 —— **先有调用方再建包**
  （`MEMORY.md` 2.18：零调用方的契约无法被边界测试验证）。

---

## 三、跨模块契约面（本模块**消费**的）

| 契约 | 用途 | 缺失时 |
|---|---|---|
| `StorageFacade.requireIssued(key, tenantId)` | 证明 key 是本平台签发的 | **写失败**（400） |
| `StorageFacade.findSnapshot(tenantId, key)` | 证明字节到了（`isReady()`） | **写失败**（400） |
| `CiRunFacade.findResult(tenantId, runId)` | 校验 `sourceRunId` 归属 | 跳过 + WARN（溯源信息，不是安全边界） |

⚠️ 两个 `ObjectProvider` 注入（M19 / M14 被禁用时本模块**仍能启动**）。

---

## 四、配置键（`ArtifactConfigKeys`，**恰好 3 个**）

| 键 | 默认 | 用途 |
|---|---|---|
| `nexora.artifact.file.max-size-bytes` | 2147483648（2 GiB） | 单文件大小上限（**登记时校验**，不读字节） |
| `nexora.artifact.retention.max-days` | 3650 | 保留期上限（10 年 —— 防止「填 999999」） |
| `nexora.artifact.page.max-size` | 100 | 分页上限（防 `pageSize=100000`） |

⚠️ **不登记「不打算接线」的键**（M14 的 `O-54` 教训）。
⚠️ 上限类配置**读处夹取**（`MEMORY.md` 4.16）。

---

## 五、已知边界（与 `00` §六 一致，不重复）

见 `00` §六。**最要紧的三条**：① OCI 只有坐标（不核对 digest）；
② 保留期只标记（不自动删）；③ 下载字节不经过本模块。

---

## 六、下一步

`02-domain-model.md`：2 聚合 + 6 值对象 + **20 个错误码** + 3 个配置键 + 状态机（3 态）。
