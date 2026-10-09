# Nexora_Storage　M19　模块设计

> 承接 `00-scope.md`。依据：**§29**（M19 Storage，权威来源）/ §54（参考：**S3/MinIO**）/
> §57（Secrets）/ §56（租户隔离）/ §66（MVP 范围）。
>
> ⚠️ **本稿的功能清单以 §29 的原文为准**（M10 / M11 的教训）。
> 范围与「不做的事」见 `00-scope.md`，本稿只谈**怎么实现**。

---

## 一、分层与包结构

```
com.nexora.storage
├── api/                     对外契约（其它模块只能 import 这里）
│   ├── StorageFacade.java            被 M07/M08/M09 用：预分配键 / 核实对象 / 删除
│   └── package-info.java             ⚠️ 需 @NamedInterface("api")（M11 踩过）
│
├── domain/                  领域层（不依赖 application / adapter / infrastructure）
│   ├── model/               StorageObject / ObjectKey / ContentType / ObjectSize / ObjectEtag
│   ├── service/             ObjectKeyPolicy   ← **key 的签发与校验规则（唯一实现）**
│   ├── port/                StorageProvider   ← **端口**，实现放 adapter/output/storage
│   │                        PresignedUpload / PresignedPart / UploadedPart / ObjectStat
│   │                        ⚠️ 端口的**类型**也在这里，不放 api/（见下）
│   ├── repository/          StorageObjectRepository
│   ├── event/               3 个事件（见 06-event-contract.md）
│   └── StorageErrorCode.java
│
├── application/             应用层（编排 + 跨模块判定）
│   ├── StorageAccessGuard.java      可见性（同 M08/M09/M10/M11 的形状）
│   ├── StorageWriteSupport.java     乐观锁 + 审计（同形）
│   ├── ObjectUploadService.java     预分配 + 完成核实
│   ├── ObjectQueryService.java      列表 / 详情 / 下载 URL
│   ├── command/  query/
│   └── （本模块**没有**「业务归属」概念，见 D3）
│
├── infrastructure/          防腐层（跨模块调用只在这里）
│   ├── IamPermissionAdapter.java
│   ├── AuditEventAdapter.java
│   └── StorageFacadeImpl.java       ⚠️ 对外 Facade 的实现落点
│
└── adapter/
    ├── input/web/           控制器 + DTO
    └── output/
        ├── persistence/     实体 / Mapper / 仓储实现
        └── storage/         **对象存储适配器**
            └── S3CompatibleStorageProvider.java   ← **唯一的生产实现**（见 D1）
```

### 1.1 ⚠️ `adapter/output/storage` 与 `persistence` 平级

与 **M10 的 `adapter/output/transport`** 同形：M01–M09 的 `adapter/output` 只有 `persistence`
（数据库是唯一外部系统），而本模块的「外部系统」**有两类**：数据库**和**对象存储。

**因此 `storage` 与 `persistence` 平级**，不塞进 `persistence` 里。

### 1.2 ⚠️ `domain/port` 而不是 `domain/repository`

`StorageProvider` 是**端口**（hexagonal 的 port），不是仓储：
仓储管**聚合的持久化**，而它管**字节的存取**。
放 `domain/port/` 是为了让「领域层不知道 S3 存在」这件事在**目录结构上可见**。

**⚠️ 端口的<u>类型</u>（`PresignedUpload` / `PresignedPart` / `UploadedPart` / `ObjectStat`）
也放在 `domain/port/`，不放 `api/`**（初稿把它们放在 `api/`，已修正）。理由：

| 若放 `api/` | 放 `domain/port/`（采用） |
|---|---|
| `domain` 要 import `api` → **依赖方向反了**（`api` 应当依赖 `domain`，不是反过来） | `api` 的 `StorageFacade` import `domain/port` → **方向正确** |
| 端口的类型与端口分居两处，改一个要记得改另一个 | 端口与它的类型**同处一地** |

> ⚠️ **判据：一个类型该放哪一层，看<u>谁依赖谁</u>，不看「谁会被别的模块看到」。**
> `PresignedUpload` 确实会被 M07/M08/M09 看到 —— 但那是**经由 `StorageFacade` 看到**的，
> 而 `StorageFacade` 本来就在 `api/`。

---

## 二、十个关键设计决策

### 2.1 D1　**`StorageProvider` 是端口，只有一个生产实现**（`00-scope` D1 的实现层落点）

```java
public interface StorageProvider {
    /** 签发上传地址：单次 PUT，或（>8 MiB）先 CreateMultipartUpload 再逐分片签发。 */
    PresignedUpload presignUpload(String key, long declaredSize, ContentType contentType, Duration ttl);

    /** 为**已存在的**分片会话续签（TTL 过期后只重签要重传的那几个）。 */
    List<PresignedPart> presignParts(String key, String uploadId, List<Integer> partNumbers, Duration ttl);

    /** 列出**已上传**的分片（断点续传）。 */
    List<UploadedPart> listParts(String key, String uploadId);

    /** 完成分片上传，合并为一个对象。 */
    ObjectStat completeMultipart(String key, String uploadId, List<UploadedPart> parts);

    /** 放弃分片会话，释放已上传的分片。 */
    void abortMultipart(String key, String uploadId);

    /** 签发下载 URL（**必须带 Content-Disposition: attachment**，见 D7）。 */
    String presignDownload(String key, String downloadFileName, Duration ttl);

    /** 对象是否存在及其事实（size / contentType / etag）。 */
    Optional<ObjectStat> stat(String key);

    /** 删除对象。 */
    void delete(String key);
}
```

> ### ⚠️⚠️ 2026-10-08 修正：初稿写的是「四个方法」，**漏了分片上传的生命周期**
>
> 初稿的四个方法是 `presignUpload` / `presignDownload` / `stat` / `delete` ——
> 它把分片当成了「签一次 URL」，而分片是 **S3 的一条状态机**：
>
> ```
> CreateMultipartUpload → UploadPart×N → CompleteMultipartUpload
>                       ↘ ListParts（断点续传）/ AbortMultipartUpload（放弃）
> ```
>
> 而 `04-api-contract` 的**端点 4 / 5 / 6** 分别要「续签分片 / 列出已上传分片 / 完成分片」——
> **没有对应的端口方法，那三个端点就无处落地**。
>
> ⚠️ **这是「文档里逐条列出的清单要逐条问落点」（`MEMORY.md` 2.16）的又一实例**：
> 初稿的四个方法**看着自洽**，而它**没有对着 `04-api-contract` 的 9 个端点逐个核** ——
> **端点 4/5/6 就是那三个「没有落点的清单项」。**
>
> ⚠️ 另加 `abortMultipart`：**没有它，失败的分片上传会在对象存储里留下
> <u>不可见的残留</u>** —— 它们占空间、计费，而**本模块的 `storage_object` 表里看不出来**。
>
> ⚠️ **所有方法都<u>不</u>接收 `tenantId`**：租户隔离由 `ObjectKeyPolicy` 在**键的形状**里保证 ——
> 键的前缀就是租户，而端口只认键。**多一个 `tenantId` 参数会让「调用方传错租户」
> 变成一件可能的事**，而那是本模块最贵的错误。

⚠️ **刻意没有 `put(byte[])` / `get(): InputStream`**（`00-scope` D5/D6/D10）——
**一旦有了这两个方法，调用方会开始用它，而应用服务器会成为大文件通道。**
「不给」比「给了但不用」更可靠。**这条要写进接口 javadoc**（`MEMORY.md` 1.12）。

### 2.2 D2　⭐ **`storageKey` 由<u>服务端</u>预分配**（**裁决 M07 的 D67**）

**背景**：M07 的决策 D67 把这件事**明确留给了 M19**，原话：

> 「本项依赖「前端直传」这一**未被规定的假设**……**待 M19 裁决**」
> 备选方案：「**后端**（需要 M19 先提供「**预分配键**」接口）」

**本稿裁决：采用备选方案 —— 服务端预分配。** 理由：

1. ⚠️ **安全**：前端生成 key 意味着客户端可以自选**任意** key，
   包括 `t{其它租户}/...`。而**登记元数据不会校验它** ——
   于是「往别人的前缀里登记附件」是一件**不报错**的事（`MEMORY.md` 2.8 那一族）；
2. 前端当前用的是 `buildStorageKey(requirementId, file.name)` ——
   **它根本不知道租户前缀规则**，也没有义务知道；
3. M07 自己写了「**若评审认为键应由后端生成**，那需要 M19 先提供一个「预分配键」的接口」——
   那个接口就是本模块的 `POST /storage/uploads`。

**接口**：`POST /api/v1/storage/uploads` → 返回 `{ key, url, method, headers, expiresAt, multipart }`。

### 2.3 D3　⭐ **预分配时就落一行 `storage_object`（`PENDING`）** —— 这是 D2 能成立的前提

**决策**：`POST /storage/uploads` 在**返回预签名 URL 之前**，
先在 `infra.storage_object` 插一行 `status = 'PENDING'`。

**为什么必须有这一步**：D2 只是「服务端给 key」，但**「登记元数据」仍然要能判断
『这个 key 是不是我们签发的』**。否则客户端可以自己编一个 key 直接登记 —— 那 D2 等于没做。

有了这行记录，M07/M08/M09 的「登记元数据」就可以走
**`StorageFacade.requireIssued(key, tenantId)`**：
- 查不到 → **400 `STORAGE_KEY_NOT_ISSUED`**；
- 查到了但租户不符 → **404**（不是 403 —— 403 会外泄「这个 key 存在」）。

> ⚠️ **判据：只把「生成权」收到服务端是不够的，还要把「认可权」也收到服务端。**
> 两件事必须成对 —— 只做前一半，攻击面从「自选 key」变成「自选**别人签发的** key」。

### 2.4 D4　**「上传完成」用<u>惰性核实</u>判定，不听客户端的话**

**决策**：`POST /storage/objects/{key}/verify` 由**服务端**调 `provider.stat(key)`：
- `stat` 有值 → 记 `size` / `etag` / `contentType`，置 `READY`；
- `stat` 为空 → **400 `STORAGE_OBJECT_ABSENT`**（客户端说传完了，但存储里没有）。

**为什么不信客户端**：`uploadStatus` 的 `PENDING → READY` 若由客户端说了算，
则「传了一半失败」会被登记成 `READY`，**而下载时才发现是坏的**。
`stat` 是**唯一能证明字节真的在**的方式。

⚠️ **这也解释了 M07/M08/M09 为什么会有 `uploadStatus` 这个字段** ——
它的存在是因为「上传」与「登记」是两步，而**两步之间必须有一次核实**。

### 2.5 D5　**租户隔离：key 前缀 `t{tenantId}/`，且由<u>仓储层</u>强制**

**决策**：
1. key 形状固定为 `t{tenantId}/{yyyy}/{MM}/{ulid}` —— 前缀由 `ObjectKeyPolicy` 生成，
   **客户端无法影响**；
2. **所有**按 key 的查询在 SQL 里带 `tenant_id = ?`（不靠应用层过滤）；
3. 跨租户的 key 一律 **404**（不是 403 —— 见 D3）。

⚠️ **为什么前缀里带 tenantId**：S3 的桶是**共享**的（`00-scope` D2），
前缀是**唯一**能把两个租户的对象分开的东西。
⚠️ 而它**不是安全边界** —— 安全边界是第 2 条（仓储层强制）+ 第 3 条。

### 2.6 D6　**Multipart：阈值 8 MiB，分片 8 MiB**

**决策**：`size > 8 MiB` 时 `presignUpload` 返回 `multipart = true` 与分片信息；
分片大小固定 8 MiB，**不做自适应**。

**理由**：
- 单次 PUT 的实际上限由**代理与客户端**决定（不是一个常量）——
  8 MiB 是保守值；
- ⚠️ **不做分片的话**：M07 的 `file_size <= 104857600`（100MB）**允许了一件做不到的事**；
- 自适应分片（按文件大小调）会引入「不同文件不同分片」的分支，
  而收益只是省几次请求。

⚠️ **需你确认**：8 MiB 这个阈值是否要可配（本稿默认**硬编码**，
因为「配置项」会让三个消费方的行为随租户变化）。

### 2.7 D7　**预签名 TTL：上传 15 分钟 / 下载 5 分钟；下载强制 `Content-Disposition`**

**决策**：

| 用途 | TTL | 理由 |
|---|---|---|
| 上传 | **15 分钟** | 100MB 在慢网络下要几分钟；太短会让大文件必然失败 |
| 下载 | **5 分钟** | 够点开；⚠️ **短**是因为下载 URL 一旦泄露就是**可直接读取文件**的凭据 |

⚠️ **下载 URL 必须带 `Content-Disposition: attachment; filename*=UTF-8''…`**：
不带的话，浏览器会**内联渲染**（HTML / SVG 会**执行脚本**）——
那是一个**存储型 XSS** 的入口，而它**不报错**。
（`00-scope` 的「不做公开链接」在这里落地：**每次下载都要重新签，且强制附件语义**。）

### 2.8 D8　⚠️ **审计：记 key 与大小，<u>绝不记预签名 URL</u>**

**决策**：`storage.upload.presign` / `storage.upload.complete` /
`storage.download.presign` / `storage.object.delete` **四个动作**进审计，
`detail` 里只放 **key / size / contentType / 片号**。

> ⚠️ **2026-10-09 从 3 个增为 4 个**：补分片端点时发现「完成分片」**改变了存储里的东西**
> （它让对象存储真的合并出一个对象），而 `presign` 只是签发地址。
> 合并成一个动作会让审计里看不出「到底合过几次」。

⚠️ **预签名 URL 本身就是凭据**（含签名，有效期内可直接存取）——
把它写进审计表等于**把凭据复制到另一张表**，且审计表的保留期通常更长。
这与 `MEMORY.md` 的「Secrets 禁止明文进入日志」（§57）**同一条纪律**。

### 2.9 D9　**降级矩阵**（对象存储挂掉时各功能的表现）

| 依赖 | 挂掉时 | 表现 |
|---|---|---|
| 对象存储（S3 端点不可达） | **预分配失败** → **503 `STORAGE_UNAVAILABLE`** | ⚠️ **写必须失败**（`MEMORY.md` 4.5：「读可降级、写必须失败」） |
| 对象存储 | 列表 / 详情（读元数据） | ✅ **仍可用**（只读数据库，不碰存储） |
| 对象存储 | 下载 | ❌ 503（签不出 URL） |
| 数据库 | 全部 | ❌ 500 |

> ⚠️ **「预分配失败必须 503 而不是「先返回 URL 再补记录」」**：
> 后者会让「记录缺失」变成**静默**的 —— 而 D3 的前提正是那行记录必须存在。

### 2.10 D10　**与三个消费方的对接协议**（`uploadStatus` 的完整流转）

```
① 客户端  → M19  POST /storage/uploads            → { key, url, ... }     [落 PENDING 行]
② 客户端  → S3   PUT {url}（或 multipart）        → 200
③ 客户端  → M19  POST /storage/objects/{key}/verify → { size, etag }      [stat 核实 → READY]
④ 客户端  → M07  POST /attachments（带 key）      → 登记元数据
```

⚠️ **第 ③ 步不能省**（见 D4）—— 若跳过它直接做 ④，
则 M07 的附件会在**「存储里没有字节」**的情况下被登记为 `READY`。

**⚠️ 需同步修改 M07/M08/M09 的两处**：
1. 「登记元数据」要调 `StorageFacade.requireIssued(key, tenantId)`（见 D3）；
2. `uploadStatus` 的 `PENDING → READY` **改由 M19 的核实结果驱动**，
   而不是让客户端 `PATCH` 成 `READY`（现在的接口允许客户端直接置 `READY`）。

> ⚠️ **第 2 条会动到三个已交付模块的接口语义**，属**跨模块改动** ——
> 见 §四，**不在本模块内改**。

---

## 三、与其它模块的边界

### 3.1 M19 依赖谁

| 依赖 | 用途 | 形态 |
|---|---|---|
| `Nexora_Core` | `Result` / `PageResult` / `ErrorCode` / `CommandSupport` / `AuditEventPublisher` | 直接依赖 |
| `Nexora_IAM`（`api`） | 权限点 | `infrastructure` 适配 |
| 对象存储 | 字节存取 | **`StorageProvider` 端口**（唯一的外部系统，见 D1） |

### 3.2 谁依赖 M19

| 模块 | 依赖什么 | 状态 |
|---|---|---|
| **M07 Requirement** | 预分配键 + 核实对象 | ⚠️ **现有实现是「前端生成 key」，要改**（D67 由本稿裁决） |
| **M08 Task** | 同上 | ⚠️ 同上 |
| **M09 TestCase** | 同上 | ⚠️ 同上 |
| M13 Log | 日志归档（§59 / §2770） | 未开工 |
| M18 Report | 报表导出 | 未开工 |

### 3.3 模块边界规则（本模块必须遵守）

1. 其它模块**只能** import `com.nexora.storage.api`；
2. 其它模块**不得**直接读写 `infra.storage_object`（表归本模块）；
3. ⚠️ **其它模块不得自己拼 key** —— 这正是 D2 要禁掉的行为。
   若发现某模块在拼 key，那是**本模块的接口没给够**，而不是那个模块的错。

---

## 四、需同步修改的其它模块（**M19 自己不改，先登记**）

| # | 模块 | 改什么 | 为什么 | 风险 | 状态 |
|---|---|---|---|---|---|
| 1 | **M07 / M08 / M09** | 「登记元数据」的 `storageKey` 改为**服务端预分配**（调 M19 的接口），并在登记时校验 | ⚠️ **安全**：前端自选 key 可跨租户前缀，且**不报错** | 改 3 个模块的请求体语义（`storageKey` 从「客户端必填」变成「客户端回传服务端给的值」） | **M07 ✅ / M08 ✅ 2026-10-09**（M09 ⏸） |
| 2 | **M07 / M08 / M09** | `uploadStatus` 的 `PENDING → READY` 改由 M19 核实结果驱动 | 客户端能直接 `PATCH` 成 `READY`，等于**自证清白** | 动到三个模块的接口与前端 | **M07 ✅ / M08 ✅ 2026-10-09**（M09 ⏸） |
| 3 | M07 / M08 / M09（前端） | 删掉 `buildStorageKey(...)` | 它拼的 key **不知道租户前缀** | 前端改动 | **M07 ✅ / M08 ✅ 2026-10-09**（M09 ⏸ 它本来就没有） |
| ~~4~~ | ~~`application.yml`~~ | ✅ **不需要改** —— ⚠️ **本模块早已注册**（`00-scope` §九 已更正） | 实测：`application.yml` 的 `nexora.modules.storage`（`artifact: Nexora_Storage`、`display-name: 对象存储`、`order: 200`）+ `Nexora_App/pom.xml` 已依赖。**注册与否是「仓库现状」，必须查不能推** | — | ✅ |
| 5 | `docs/modules/Nexora_Requirement/04-api-contract.md` | 把 D67 标为「**已由 M19 裁决：服务端预分配**」 | 那条决策**明确写着「待 M19 裁决」** | 文档回写 | ✅ **2026-10-09** |

> **M07 的实际改法（2026-10-09，可作为 M08/M09 的模板）**：
>
> | 落点 | 改了什么 |
> |---|---|
> | `pom.xml` | 新增 `Nexora_Storage` 依赖（只 import 它的 `api` 与 `domain.event` 包） |
> | `RequirementAttachmentCommandService#register` | ① `StorageFacade.requireIssued(key, tenantId)`；② 查一次快照，**已核实则直接登记为 `READY`** |
> | `RequirementAttachmentCommandService#updateStatus` | 目标 `READY` → **400**（请求形状问题，放在加载附件之前） |
> | 新增 `StorageObjectEventListener`（`infrastructure/`） | 订阅 `StorageObjectVerifiedEvent` / `FailedEvent`，按 `storage_key` **幂等**置位 |
> | 仓储 | 新增 `updateStatusByStorageKey(tenantId, key, status)` |
> | `domain/event/package-info.java`（**M19 侧**） | ⚠️ 补上 `@NamedInterface("events")` —— 此前**没有**，而因为没有订阅方所以构建全绿 |
>
> ⚠️⚠️ **「订阅事件」与「登记时查快照」<u>两件都要做</u>**：
> D10 规定的顺序是「③ 核实 → ④ 登记」，也就是说**事件往往在附件行存在之前就发完了**
> （订阅者影响 0 行）。只做订阅 → 那种顺序下附件**永远停在 `PENDING`**。
> 反过来只做查快照 → 「先登记后核实」的顺序下也停在 `PENDING`。

> ⚠️ **第 1、2 项是本模块开工后最贵的一批改动**（跨 3 个已交付模块 + 前端），
> 且**必须在 M19 交付前完成**，否则「预分配」形同虚设。

---

## 五、下一步

1. **本稿待你确认** —— 特别是：
   - **D2**（服务端预分配，裁决 M07 的 D67）；
   - **D6** 的 8 MiB 阈值是否可配；
   - **§四 第 1、2 项**（跨 3 个已交付模块的改动）是否接受；
2. 确认后写 `02-domain-model.md`（`StorageObject` 聚合 + `ObjectKeyPolicy` 的规则）；
3. ⚠️ **在写 `03-database-design.md` 之前**要先定 `storage_object` 的状态机
   （`PENDING` / `READY` / `FAILED` / `DELETED`）—— 它与 §四 第 2 项直接相关。

> ⚠️ **本稿只谈实现，不含迁移与代码**。范围与「不做的事」见 `00-scope.md`。
