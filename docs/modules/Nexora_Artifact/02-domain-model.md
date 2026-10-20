# Nexora_Artifact（M16）　02　领域模型

> 承接 `01` 的 D201–D212。本文档定稿 **2 个聚合 + 6 个值对象**、**20 个错误码**、
> **3 个配置键**、**2 态状态机**（⚠️ `EXPIRED` 不是状态 —— 见 §三）。

---

## 一、聚合清单

| # | 对象 | 表 | 一句话 |
|---|---|---|---|
| 聚合 1 | `ArtifactRepository` | `devops.artifact_repository` | 制品仓库 = 名字 + 类型（`OCI` / `FILE`）+ 保留期 + 启用态 |
| 聚合 2 | `Artifact` | `devops.artifact` | 一次构建产物的**登记**（版本 / 校验和 / 坐标或存储键 / 来源 run） |

⚠️ **没有 `Version` 表**：版本是 `Artifact` 的一个字段（`00` §二 #2 —— 上游列了 `Version`，
但它在本模块里是**属性**，不是实体）。
⚠️ **没有 `Release` 表**：归位到 M15（`00` §二 #9 / D208）。

---

## 二、`ArtifactRepository` 聚合

### 2.1 字段

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` | bigserial | —— |
| `tenant_id` | bigint | NOT NULL |
| `name` | varchar(64) | 租户内唯一（**仓库不可删** → 普通唯一索引） |
| `kind` | varchar(8) | `OCI` / `FILE`（**建时定死**，D207） |
| `retention_days` | int | `[0, maxRetentionDays]`；`0` = 永久 |
| `description` | varchar(200) | 可空 |
| `enabled` | boolean | 停用后**不能登记新制品**（已登记的仍可读 / 可下载） |
| `version` | bigint | 乐观锁 |
| `created_at` / `updated_at` | timestamptz | —— |

### 2.2 不变式

1. `name`：1–64，trim 非空，无控制字符（与 M15 的环境名同尺）；
2. `kind`：**创建后不可改**（`409 ARTIFACT_REPOSITORY_KIND_LOCKED`）——
   一个仓库里混 OCI 坐标与文件，会让「怎么下载」没有统一答案；
3. `retention_days`：`[0, maxRetentionDays]`；⚠️ **缩短保留期会让一批制品立刻进入「待清理」**
   → 审计必须写明新旧值（D210）；
4. ⚠️ **不可删、只停用**（`MEMORY.md` 4.14：有历史引用的实体不删）。

### 2.3 行为

| 方法 | 语义 |
|---|---|
| `rename(name, now)` | 改名（不变式 1） |
| `changeRetention(days, now)` | 改保留期（不变式 3） |
| `changeDescription(text, now)` | 改描述 |
| `setEnabled(target, now)` | 停用 / 启用（幂等） |

⚠️ **没有 `delete()`**：有制品引用 → 只停用。

---

## 三、`Artifact` 聚合

### 3.1 字段

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` | bigserial | —— |
| `tenant_id` | bigint | NOT NULL |
| `repository_id` | bigint | NOT NULL（FK） |
| `version` | varchar(64) | **同仓库内唯一**（软删后释放） |
| `kind` | varchar(8) | `OCI` / `FILE`（⚠️ **必须与仓库的 `kind` 一致**） |
| `file_type` | varchar(16) | `JAR`/`ZIP`/`TAR`/`BINARY`/`APK`/`DEB`/`RPM`；⚠️ `kind=FILE` 时必填，`OCI` 时必须为空 |
| `storage_key` | varchar(512) | ⚠️ `kind=FILE` 时**必填**，`OCI` 时必须为空（M19 的对象键） |
| `sha256` | char(64) | `^[0-9a-f]{64}$`（**必填** —— 两种类型都要，OCI 用 digest 的 sha256 部分） |
| `size_bytes` | bigint | `[0, maxSizeBytes]`；⚠️ `OCI` 可为 0（坐标不带大小） |
| `oci_registry` | varchar(255) | `kind=OCI` 必填 |
| `oci_project` | varchar(255) | `kind=OCI` 必填 |
| `oci_repository` | varchar(255) | `kind=OCI` 必填 |
| `oci_tag` | varchar(128) | `kind=OCI` 必填 |
| `source_run_id` | bigint | 可空（**M14 的 id，只存 id 不建 FK**） |
| `description` | varchar(200) | 可空 |
| `status` | varchar(16) | `AVAILABLE` / `DELETED`（⚠️ **只有两态** —— §3.2） |
| `created_at` / `updated_at` / `deleted_at` | timestamptz | —— |

⚠️ **没有 `version`（乐观锁）列**：制品登记后**不可改**（D205 版本不可变）——
要改就发新版本。唯一会变的是 `status`（删除），用**条件更新**（`WHERE status='AVAILABLE'`）。

### 3.2 ⚠️⚠️ 只有两态：`AVAILABLE` / `DELETED` —— `EXPIRED` **不是状态**

```text
AVAILABLE ──delete / purge──> DELETED (终态)
```

- **过期是派生值**：`expiresAt = created_at + retention_days`，
  读取时与 `now` 比较 → 视图上的 `expired: true`（D204 / D209）；
- ⚠️ **为什么不做成状态**：状态需要**有人去写**它 —— 而本模块**没有定时任务**（D209）。
  一个「永远没人设」的状态会让界面永远显示「未过期」（`MEMORY.md` 1.3：状态类一律实测）。
- ⚠️ **过期不影响可用性**：`expired=true` 只是「该清理了」的提示，
  制品**仍可读、仍可下载**（清理是人的决定，D204）。

### 3.3 不变式（构造器里断言）

1. `version`：1–64，`^[A-Za-z0-9._+-]{1,64}$`（与 M15 的 `VersionLabel` 同尺 —— 它会进 URL / 命令行）；
2. `sha256`：恰好 64 位小写 hex；
3. `sizeBytes`：`0 ≤ n ≤ maxSizeBytes`（配置）；
4. **类型与载荷一致**（双向）：
   - `kind=FILE` → `fileType` 非空 **且** `storageKey` 非空 **且** 四个 `oci_*` 全空；
   - `kind=OCI` → 四个 `oci_*` 全非空 **且** `fileType` / `storageKey` 为空；
5. `kind` 必须**等于仓库的 kind**（`400 ARTIFACT_KIND_MISMATCH`）；
6. `sourceRunId`：给了就必须是**本租户存在的 run**（D6 —— 校验归属，**不**校验状态）。

⚠️ 不变式 4 是**双向**的（`MEMORY.md` 5.5）：只写「FILE 必须有 storageKey」而漏
「OCI 不能有 storageKey」，会让一条 OCI 记录带一个孤立的存储键 —— 那个键永远不会被清理。

### 3.4 行为

| 方法 | 前置 | 语义 |
|---|---|---|
| `softDelete(now)` | `AVAILABLE` | → `DELETED`（⚠️ **不删存储对象** —— 那由调用方在事务外做，见 §3.5） |

⚠️ **没有 `update(...)`**：制品不可改（D205）。

### 3.5 ⚠️ 删除的两段（顺序不能反）

```text
① 软删记录（事务内，条件更新 WHERE status='AVAILABLE'）→ 0 行 = 已被删（幂等/409）
② 删存储对象（**事务外**，M19 的删除动作）
```

⚠️ **为什么不能反**：先删字节再删记录，若第二步失败 → 记录指向一个**不存在的对象**
（用户点下载得到 404，而界面说「可用」）。
先软删记录再删字节，若第二步失败 → 记录是 `DELETED`、字节残留（**可接受的浪费**，
且 `purge` 会再试）。`MEMORY.md` 5.14：**不可逆副作用先记账后执行**。

### 3.6 ⚠️⚠️ 实现期修正（2026-10-20）：第 ② 段**不做** —— 本模块不删字节

**实测**：M19 的 `StorageFacade` 只有 `requireIssued` / `findSnapshot`，**没有删除方法**；
而它自己的删除端点 `DELETE /storage/objects/{id}` 要求 `objectId + version`（乐观锁）
且需要 `storage:delete` 权限 —— 本模块手里只有 `key`。

**三条独立理由**（任何一条都足够）：

| # | 理由 |
|---|---|
| 1 | **没有可用的契约**：门面上没有删除方法，本模块拿不到 `objectId` / `version` |
| 2 | ⚠️ **给了就是跨模块提权**：若给门面加「按 key 删」，本模块的 `artifact:manage` 持有者就能删字节 —— **绕过 M19 的 `storage:delete`**（而这是两个不同的危险面：一个说「这个制品不该在目录里」，一个说「这份字节该销毁」） |
| 3 | **字节的生命周期属 M19**（`01` D211：字节不经过本模块）—— 它有自己的对象、状态与删除端点 |

**因此实现是**：软删记录（条件更新）+ 审计 + **在响应里明说「字节仍在」**
（`PurgeResultView.bytesRetained = true` + `hint`）。
→ 这是**已知的、可接受的浪费**，不是静默缺陷：`07` §4.3 的删除确认文案与
`07` §5.3 的清理结果都写明「需在存储页清理」，`09` §八 把它登记为未覆盖项。

---

## 四、值对象族

| 值对象 | 规则 | 违反的错误码 |
|---|---|---|
| `RepositoryName` | 1–64，trim 非空，无控制字符 | `ARTIFACT_NAME_INVALID` |
| `ArtifactVersion` | `^[A-Za-z0-9._+-]{1,64}$` | `ARTIFACT_VERSION_INVALID` |
| `Checksum` | `^[0-9a-f]{64}$`（**小写**；大写 → 归一化而不是拒绝） | `ARTIFACT_CHECKSUM_INVALID` |
| `SizeBytes` | `0 ≤ n ≤ maxSizeBytes` | `ARTIFACT_SIZE_INVALID` |
| `OciCoordinate` | 4 段都非空、无空白、无 `..`、各段长度上限 | `ARTIFACT_OCI_COORDINATE_INVALID` |
| `FileType` | 7 个枚举值 | `ARTIFACT_FILE_TYPE_INVALID` |

⚠️ **`Checksum` 归一化大写为小写**（而不是拒绝）：`SHA256` 的大写形式是同一件事，
拒绝它只会让用户困惑（与 M15 的 `VersionLabel` 不同 —— 那里大小写是**两个版本号**）。

⚠️ **`OciCoordinate` 不校验「registry 是否可达」**（D203）：那是网络动作，
不是形状校验；且平台没有 Harbor 凭据。

---

## 五、状态机（2 态，一张表）

| 当前 | 允许的动作 | 结果 |
|---|---|---|
| `AVAILABLE` | `softDelete` | `DELETED` |
| `DELETED` | ❌ 任何动作都拒（`409 ARTIFACT_ALREADY_DELETED`） | —— |

⚠️ 删除**幂等**：对已 `DELETED` 再删 → 409（不是 200）——
「谁删的」是事实，重复删除不该被当成成功（与 M15 的 `approve` 同一判据）。

---

## 六、错误码族（**20 个**；HTTP 码在 `04` 定稿）

| # | 码 | 场景 | HTTP |
|---|---|---|---|
| 1 | `ARTIFACT_REPOSITORY_NOT_FOUND` | 仓库不存在 / 跨租户 | 404 |
| 2 | `ARTIFACT_REPOSITORY_NAME_DUPLICATE` | 租户内重名 | 409 |
| 3 | `ARTIFACT_REPOSITORY_DISABLED` | 对停用仓库登记 | 409 |
| 4 | `ARTIFACT_REPOSITORY_KIND_LOCKED` | 改仓库类型 | 409 |
| 5 | `ARTIFACT_NOT_FOUND` | 制品不存在 / 跨租户 / 已软删 | 404 |
| 6 | `ARTIFACT_VERSION_EXISTS` | 同仓库同版本已存在（**不可覆盖**） | 409 |
| 7 | `ARTIFACT_ALREADY_DELETED` | 对已删除制品再删 | 409 |
| 8 | `ARTIFACT_NAME_INVALID` | 仓库名形状 | 400 |
| 9 | `ARTIFACT_VERSION_INVALID` | 版本号形状 | 400 |
| 10 | `ARTIFACT_CHECKSUM_INVALID` | sha256 形状 | 400 |
| 11 | `ARTIFACT_SIZE_INVALID` | 大小越界 | 400 |
| 12 | `ARTIFACT_FILE_TYPE_INVALID` | 文件类型不在 7 种里 / FILE 缺类型 | 400 |
| 13 | `ARTIFACT_OCI_COORDINATE_INVALID` | OCI 坐标形状 | 400 |
| 14 | `ARTIFACT_KIND_MISMATCH` | 制品类型 ≠ 仓库类型 | 400 |
| 15 | `ARTIFACT_STORAGE_KEY_REQUIRED` | `FILE` 缺 `storageKey` | 400 |
| 16 | `ARTIFACT_STORAGE_NOT_READY` | 字节没到齐（`findSnapshot` 的 `isReady()` 为假） | 400 |
| 17 | `ARTIFACT_STORAGE_UNAVAILABLE` | **M19 模块缺失**（平台侧问题） | **502** |
| 18 | `ARTIFACT_SOURCE_RUN_NOT_FOUND` | `sourceRunId` 不存在 / 跨租户 | 404 |
| 19 | `ARTIFACT_RETENTION_INVALID` | 保留期越界 | 400 |
| 20 | `ARTIFACT_VERSION_CONFLICT` | 乐观锁冲突（**仓库**的 PATCH） | 409 |

⚠️ **17 是 502、16 是 400**：前者是「**平台缺了一个模块**」（配置/部署问题，用户改不了），
后者是「**你还没把字节传完**」（用户的下一步动作不同 —— `MEMORY.md` 4.5）。

⚠️ **不做成错误码的三件事**：
① 「没有过期制品可清理」→ `200 + purged:0`（**正常但没数据**，不是错误）；
② 「制品已过期」→ 状态位 `expired`（不是错误 —— 它仍可用）；
③ 「`fileType` 与扩展名不一致」→ `warnings`（`00` §三：只提示不拒绝）。

---

## 七、配置键（`ArtifactConfigKeys`，**恰好 3 个**）

| 键 | 默认 | 用途 |
|---|---|---|
| `nexora.artifact.file.max-size-mib` | 2048（= 2 GiB） | 单文件上限（登记时校验，**不读字节**） |
| `nexora.artifact.retention.max-days` | 3650 | 保留期上限 |
| `nexora.artifact.page.max-size` | 100 | 分页上限 |

⚠️⚠️ **实现期修正（2026-10-20）：第一个键的单位从「字节」改为「MiB」**。
原定 `nexora.artifact.file.max-size-bytes = 2147483648`，但 M04 的
`SystemConfigFacade` **只有 `findInt`**（`findString` / `findBoolean`），**没有 `findLong`**；
而 `Integer.MAX_VALUE = 2147483647` —— **比 2 GiB 小 1**。
也就是说：**默认值本身就读不出来**（截断成负数或被 M04 拒），
而这个坑不会在编译期暴露，只会在「第一次有人去 M04 配这个键」时以「值莫名变成负数」出现。
→ 改成 MiB：默认 `2048`，读取后 `× 1024 × 1024` 得字节数（`ArtifactSettings.maxSizeBytes`）。

⚠️ **上限类配置读处夹取**（`MEMORY.md` 4.16）：`sizeBytes` 与 `retentionDays` 的
**硬上限是常量**（库层 CHECK），配置只能收紧。

---

## 八、已知边界（与 `00` §六 一致）

见 `00` §六。本文档新增的两条：
1. **`EXPIRED` 不是状态**（§3.2）—— 它是派生值，因为本模块没有定时任务；
2. **删除是两段**（§3.5）—— 软删记录在事务内、删字节在事务外，顺序不能反。

---

## 九、下一步

`03-database-design.md`：`V1600` 起（M15 占 1500–1599），`devops` schema；
写完 DDL 立刻在**临时 schema** 里做「真插一条」（逐条验双向 CHECK / 部分唯一索引 /
`kind` 与载荷的一致性约束）。
