# Nexora_Artifact（M16）　04　API 契约

> 承接 `01`（D201–D212）与 `02`/`03`。信封与分页照全平台既有形状
> （`Result<T>` / `PageResult<T>` / ISO-8601 / 428 二次确认）。
> 前缀：**`/api/v1/artifact/*`**；**没有无会话端点**（本模块全部需要登录）。

---

## 一、通用约定（只列本模块的特有处）

| 约定 | 本模块的落点 |
|---|---|
| 信封 | `Result<T>`；制品列表用 `PageResult<T>`；**仓库列表例外**：个位数，返回 `List`（与 `/deployment/environments` 同款） |
| **返回列** | 仓库 / 制品全字段回显（含 `storageKey` —— ⚠️ 它是**下载的凭据**，见 §3.4） |
| 二次确认（428） | **共 5 处**：**#2** 建仓库 / **#3** 改仓库 / **#5** 登记制品 / **#7** 删除制品 / **#11** 批量清理 |
| 幂等 | `verify` 幂等（重复核对）；**`delete` 不幂等**（第二次 → 409，因为「谁删的」是事实） |
| 乐观锁 | **仓库**的 `PATCH` 带 `version`（冲突 409 `ARTIFACT_VERSION_CONFLICT`） |
| ⚠️ **没有 `version` 的写** | **制品**（登记后不可改 —— 只有删除这一个动作，用条件更新） |
| ⚠️⚠️ **过期是查询参数不是状态** | 列表支持 `expired=true/false`（**服务端派生**）；⚠️ **没有 `status=EXPIRED`**（`02` §3.2） |
| ⚠️ **下载是 GET 且不要 428** | 与 M19 的 `download-url` 同款：它是**读动作**，确认位放在「删除 / 清理」这类不可逆动作上 |

---

## 二、端点清单（**12 条**）

### 2.1 制品仓库（3 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 1 | GET | `/artifact/repositories` | `artifact:view` | | **不分页**（个位数）；含 `artifactCount` 与 `expiredCount` |
| 2 | POST | `/artifact/repositories` | `artifact:manage` | **是** | 建仓库（`201`）；⚠️ `kind` 建时定死 |
| 3 | PATCH | `/artifact/repositories/{id}` | `artifact:manage` | **是** | 改名 / 改保留期 / 改描述 / 启停（`version` 必填；⚠️ **不能改 `kind`**） |

⚠️ **没有 DELETE**：仓库不可删（`02` §2.2 不变式 4 —— 有制品引用）。

### 2.2 制品（7 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 4 | GET | `/artifact/artifacts?repositoryId=&kind=&status=&expired=&sourceRunId=&q=&page=&pageSize=` | `artifact:view` | | 分页（租户 + `created_at DESC`）；`q` 模糊匹配 `version` |
| 5 | POST | `/artifact/artifacts` | `artifact:manage` | **是** | **登记**（`201`）；⚠️ 三段式的第三段（§3.1） |
| 6 | GET | `/artifact/artifacts/{id}` | `artifact:view` | | 详情（含 `storageKey` / 坐标 / 校验和） |
| 7 | DELETE | `/artifact/artifacts/{id}?confirmed=` | `artifact:manage` | **是** | 软删记录（⚠️ **不删字节** —— `02` §3.6 的实现期修正） |
| 8 | GET | `/artifact/artifacts/{id}/download` | **`artifact:download`** | | 签发下载跳转（§3.4） |
| 9 | GET | `/artifact/artifacts/{id}/reference` | `artifact:view` | | 规范 `artifactRef`（§3.5） |
| 10 | POST | `/artifact/artifacts/{id}/verify` | `artifact:view` | | **重新核对**存储快照（字节还在吗 —— §3.6） |

⚠️ **#10 用 `view` 而不是 `manage`**：它不改任何状态，只是「再问一次存储」
（返回的是**事实**，不是动作）。⚠️ 它存在的原因：对象可能被别处删掉（M19 的保留期、
运维手工清理），而本模块的记录不会自动知道。

### 2.3 运维（1 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 11 | POST | `/artifact/artifacts/purge?repositoryId=&confirmed=` | **`artifact:purge`** | **是** | **批量清理过期**（⚠️ 不可逆；`repositoryId` 可空 = 全部仓库） |

⚠️ **返回 `{purged: n, failed: m, bytesRetained: true, hint}`** —— 部分失败**不报错**
（每个失败单独记 WARN + 审计），因为「删了 9 个、第 10 个报错」不该让用户以为一个都没删。
⚠️ **`bytesRetained` 恒为 `true`**：本模块**只删登记记录，不删字节**（`02` §3.6 的实现期修正）。
⚠️ **单次最多 200 条**（`ArtifactCommandService.PURGE_BATCH_LIMIT`）——
不「一次删光」：单请求删 10 万条会让连接占满，且中途失败时用户无法判断删到哪了；
分批发让「再点一次」成为自然的重试。
⚠️ **没有可清理的 → `200 {purged:0}`**（`02` §六：「正常但没数据」不是错误码）。

### 2.4 限额（1 条）

| # | 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|---|
| 12 | GET | `/artifact/limits` | `artifact:view` | `{maxFileSizeBytes, maxRetentionDays, pageMaxSize}` |

---

## 三、关键形状

### 3.1 `POST /artifact/artifacts`（登记 —— ⚠️ 三段式的第三段）

```json
// FILE 制品
{ "repositoryId": 3, "version": "1.2.3", "kind": "FILE", "fileType": "JAR",
  "storageKey": "tenant-1/artifact/9f2c….jar",
  "sha256": "9f2c…（64 位小写 hex）", "sizeBytes": 1048576,
  "sourceRunId": 42, "description": "订单服务", "confirmed": true }
// OCI 制品（⚠️ 没有 storageKey / fileType）
{ "repositoryId": 4, "version": "1.2.3", "kind": "OCI",
  "sha256": "…", "sizeBytes": 0,
  "ociRegistry": "harbor.example.com", "ociProject": "app",
  "ociRepository": "web", "ociTag": "1.2.3", "confirmed": true }
// 响应 201
{ "id": 1024, "repositoryId": 3, "version": "1.2.3", "kind": "FILE",
  "fileType": "JAR", "storageKey": "…", "sha256": "…", "sizeBytes": 1048576,
  "status": "AVAILABLE", "expired": false, "expiresAt": "…", "artifactRef": "file:1024", … }
```

**服务端做的四件事**（顺序即失败顺序）：

| # | 动作 | 失败 |
|---|---|---|
| 1 | 仓库存在 + **启用** + `kind` 与请求一致 | 404 / 409 `REPOSITORY_DISABLED` / 400 `KIND_MISMATCH` |
| 2 | 形状校验（版本 / sha256 / 大小 / fileType / 坐标） | 400（各自的码） |
| 3 | ⚠️ **`FILE`：`StorageFacade.requireIssued(key, tenantId)`** | 400（M19 的 `STORAGE_KEY_NOT_ISSUED` 原样透出） |
| 4 | ⚠️ **`FILE`：`findSnapshot` → `isReady()`** | 400 `ARTIFACT_STORAGE_NOT_READY` |

⚠️ **第 3 步的失败码是 M19 的**（原样透出）：它是「键不是我们签发的」这个事实的**唯一权威**。
本模块**不**翻译它 —— 翻译会让同一件事有两个码（`MEMORY.md` 4.5）。

⚠️ **`sourceRunId` 给了就校验归属**：`CiRunFacade.findResult` 为空 → 404 `SOURCE_RUN_NOT_FOUND`。
⚠️ **不校验 run 的状态**（失败的构建也可能要留产物 —— `02` §3.3 不变式 6）。

### 3.2 `GET /artifact/artifacts`（列表）

```
?repositoryId=3&kind=FILE&status=AVAILABLE&expired=true&sourceRunId=42&q=1.2&page=1&pageSize=20
```

- `expired`：⚠️ **服务端派生**（`created_at + retention_days < now()`）；`true` 只返回已过期的；
- `q`：`version` 的**模糊匹配**（`ILIKE %q%`）；⚠️ **不搜 `storageKey`**（键里有租户前缀，搜它等于泄漏别人的键形状）；
- `pageSize` 超过 `pageMaxSize` → **夹取**（不是 400 —— 分页参数不是业务形状，`MEMORY.md` 4.16 的「夹取」）。

### 3.3 `PATCH /artifact/repositories/{id}`

```json
{ "name": "releases", "retentionDays": 30, "description": "…", "enabled": true, "version": 2, "confirmed": true }
```

- ⚠️ **`null` = 不改**（`MEMORY.md` 2.14）—— 「只改描述」不该顺手把保留期改回 0（永久）；
- ⚠️ **请求里带 `kind` → 400**（`ARTIFACT_REPOSITORY_KIND_LOCKED` 是 409；
  但**形状上就不接受**这个字段更干净 —— 决策：**不接受**，D207「建时定死」的落点）。
  → 若客户端传了，Jackson 忽略未知字段（平台默认），**不会**改到它。
- 缩短 `retentionDays` → 一批制品**立刻**变成 `expired=true`（⚠️ 审计写明新旧值）。

### 3.4 `GET /artifact/artifacts/{id}/download`（签发跳转）

```json
// FILE
{ "kind": "FILE", "storageKey": "tenant-1/…/a.jar",
  "downloadUrl": null,
  "hint": "请用 storageKey 调 GET /storage/objects/download-url?key=… 取预签名地址" }
// OCI
{ "kind": "OCI", "storageKey": null,
  "downloadUrl": "https://harbor.example.com/harbor/projects/2/repositories/web/artifacts/1.2.3",
  "hint": "镜像请用 docker pull harbor.example.com/app/web:1.2.3" }
```

⚠️⚠️ **为什么 `FILE` 的 `downloadUrl` 是 `null` 而不是「本模块代理下载」**（`01` D211）：
代理要处理大文件流 / 断点续传 / 超时，而 M19 已经做完了；本模块代理等于**第二条下载路径**
（而两条路径必然有一条漏掉权限检查）。

⚠️⚠️ **实现期修正（2026-10-20）：`OCI` 的 `downloadUrl` 也是 `null`**。
设计稿原写「按配置的 registry 基址拼 Harbor 页面地址」，实现时否掉了，两条理由：
1. **没有权威路由来源**：Harbor 的 `/harbor/projects/<段>` 里那一段**既可能是 project 名字、
   也可能是 project id**（取决于版本与 API）—— 拼错了就是让用户点到一个 404，
   而「点到 404」比「给一条 docker pull 命令」更糟；
2. **「registry 基址」会是第 4 个配置键**，而 `02` §七 定的是**恰好 3 个**
   （`MEMORY.md`：不登记「不打算接线」的键）。
→ 改为只给**精确可推导**的 `pullReference`（由坐标逐字拼成，不可能错）+ `hint`（`docker pull …`）。
⚠️ 该 Harbor 实例是否可达仍**不保证**（`00` §六 #1）—— 本平台不持有 Harbor 凭据。

⚠️ **本端点写一条审计**（`ARTIFACT_DOWNLOAD_ISSUED`）—— 「谁要了哪个制品」是合规材料
（与 M19 的 `storage.download` 分工：那里记「哪个对象被签发」，这里记「哪个**制品**被要」）。

### 3.5 `GET /artifact/artifacts/{id}/reference`

```json
{ "artifactId": 1024, "artifactRef": "file:1024",
  "hint": "M15 发起发布时可把它填进 artifactRef（本平台不解析该字段）" }
```

- `OCI` → `oci:<registry>/<project>/<repository>:<tag>`
- `FILE` → `file:<id>`

⚠️ 这是**只读的拼装**，不是契约：M15 的字段是自由字符串（`01` D208）。

### 3.6 `POST /artifact/artifacts/{id}/verify`

```json
{ "id": 1024, "storageKey": "…", "objectStatus": "READY", "ready": true,
  "checkedAt": "…" }
```

- `FILE`：调 `StorageFacade.findSnapshot` → `ready` / `objectStatus`；
- `OCI`：⚠️ **不核对**（没有 Harbor 凭据）→ `ready: null` + `hint`；
- M19 不可用 → `502 ARTIFACT_STORAGE_UNAVAILABLE`（这是「平台缺模块」，不是「制品没了」）。

---

## 四、错误码 HTTP 映射（**20 个** —— `02` §六 的落点）

| 码 | HTTP | 场景 |
|---|---|---|
| `ARTIFACT_REPOSITORY_NOT_FOUND` / `ARTIFACT_NOT_FOUND` / `ARTIFACT_SOURCE_RUN_NOT_FOUND` | 404 | 不存在 / 跨租户 / 已软删（**不区分**） |
| `ARTIFACT_REPOSITORY_NAME_DUPLICATE` / `ARTIFACT_REPOSITORY_DISABLED` / `ARTIFACT_REPOSITORY_KIND_LOCKED` / `ARTIFACT_VERSION_EXISTS` / `ARTIFACT_ALREADY_DELETED` / `ARTIFACT_VERSION_CONFLICT` | 409 | 各类冲突与状态竞争 |
| `ARTIFACT_NAME_INVALID` / `ARTIFACT_VERSION_INVALID` / `ARTIFACT_CHECKSUM_INVALID` / `ARTIFACT_SIZE_INVALID` / `ARTIFACT_FILE_TYPE_INVALID` / `ARTIFACT_OCI_COORDINATE_INVALID` / `ARTIFACT_KIND_MISMATCH` / `ARTIFACT_STORAGE_KEY_REQUIRED` / `ARTIFACT_STORAGE_NOT_READY` / `ARTIFACT_RETENTION_INVALID` | 400 | 形状 / 载荷缺失 / 字节没到 |
| `ARTIFACT_STORAGE_UNAVAILABLE` | **502** | **平台缺模块**（M19 未启用） |

⚠️ 平台码复用：`CONFIRMATION_REQUIRED`(428) / `FORBIDDEN`(403) / `TENANT_REQUIRED`(400) / `UNAUTHORIZED`(401)；
⚠️ **M19 自己的码原样透出**（`STORAGE_KEY_NOT_ISSUED` 等）—— 不翻译（§3.1）。

---

## 五、⚠️ 状态不能由客户端置位

| 想做的事 | 为什么没有入口 |
|---|---|
| 「把制品标成 DELETED」 | 只有 `DELETE`（它同时删存储对象 + 审计）—— 单独置位会留下**孤儿字节** |
| 「把制品标成 EXPIRED」 | ⚠️ 过期是**派生值**，不是状态（`02` §3.2） |
| 「改制品的版本 / 校验和」 | 制品不可变（`02` §3.4）—— 要改就发新版本 |

---

## 六、下一步

`05-permission-matrix.md`：4 个权限点的逐条论证 + **M03 第 8 次四处注册**（`artifact:` 前缀）
+ 端点 ↔ 权限点逐条映射（12 条全覆盖）。
