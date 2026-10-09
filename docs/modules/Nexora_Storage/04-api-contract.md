# Nexora_Storage　M19　API 契约

> 承接前四份。依据：§44（API 规范）/ §45（API 返回规范）/ §29。
> **URL 前缀**：`/api/v1/`。**响应信封**：`{code, message, data, traceId}`。
> **分页**：`{records, page, pageSize, total}`（与 M06–M11 一致）。

---

## 一、⚠️ 先定一件影响**全部**端点的事：**`object_key` 含 `/`，不能做路径变量**

`object_key` 的形状是 `t{tenantId}/{yyyy}/{MM}/{ULID}`（`02-domain-model` §4.1），
**它本身含 3 个 `/`**：

```
t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A
└────┬───┘└─┬─┘└┬┘└───────────┬────────────┘
  租户前缀  年   月         ULID
```

### 1.1 三个候选，只有一个是安全的

| # | 做法 | 结论 |
|---|---|---|
| 1 | 路径变量 `/storage/objects/{key}` | ❌ **不可行** —— Spring 的路径匹配**按 `/` 分段**，`t9920001/2026/10/ULID` 会被切成 4 段 |
| 2 | URL 编码 `%2F` | ❌ **不可行** —— **Spring / Tomcat 默认拒绝路径里的编码斜杠，直接返回 `400`**（不是「有时失败」，是**默认行为**）。要让它工作必须改容器的 `ALLOW_ENCODED_SLASH` —— **为了一条路径去改全局容器配置**，代价与风险都不成比例 |
| 3 | **用行 `id`（bigint）** | ✅ **采用** |

> ⚠️ **第 2 条已核实**（2026-10-06 检索）：Spring MVC 的 `@PathVariable` 收到含 `%2F` 的路径
> **普遍表现为 `400 Bad Request`**，需显式配置 Tomcat 才可绕过。
> ⚠️ **这条是「不确定就去查」的实例** —— 我最初写的理由是「代理在路由前解码」，
> **那个理由不准确**（真实机制是容器/框架**主动拒绝**）。
> **理由错了，结论却对** —— 而只写结论不写理由的话，下一个人会照着错理由去「修」。

### 1.2 采用：**HTTP 层一律用 `id`，`key` 只出现在<u>响应</u>里**

- **`id`** 是 `storage_object.id`（`bigserial`），**唯一且不含 `/`**；
- **`key`** 由响应返回，供消费方（M07/M08/M09）存进自己的 `*_attachment.storage_key` 列；
- ⚠️ **`key` 永远不作为请求路径的一部分**。

> ⚠️ **这条同时解释了一个看起来多余的字段**：预分配响应里**同时**返回 `id` 与 `key` ——
> **`id` 给本模块的后续端点用，`key` 给消费方存**。两个都不能少。

#### 1.2.1 ⚠️ 一处**显式例外**：端点 10 的 `key` 走 query

**例外**：`GET /storage/objects/download-url?key=…`（端点 10）把 `key` 放在**查询参数**里。

**为什么必须开这个口**（{@code OPEN-DECISIONS} **O-46**）——三条路各被一条既有规则堵死：

| 做法 | 被谁堵死 |
|---|---|
| 消费方（M07/M08/M09）**调本模块的 Facade** | `StorageFacade` 的类注释：**门面不提供「HTTP 端点已有」的能力**，否则两个入口迟早在一处漏掉权限检查 |
| 消费方**存本模块的对象 id** | §1.2 自己写着「`id` 给本模块的后续端点用，`key` 给消费方存」—— 那是有意的分工 |
| `key` 走**路径** | §1.1：含 `/` 的 key 做不了路径变量 |

→ 剩下唯一不违反**任何正文规则**的形态：**消费方的前端**用它已经持有的 `storageKey`
直接调本端点（与它调「预分配」「核实」是同一个形状），**权限检查仍走本模块的拦截器**。

**边界（这条例外的范围）**：
- ✅ 只用于**只读**的「签发下载地址」；**写路径一律仍用 `id`**；
- ✅ `key` **仍不作路径变量**（§1.1 的结论不变）；
- ✅ 仍带租户上下文 —— 查找在 SQL 里带 `tenant_id`，跨租户一律 **404**。

### 1.3 ⚠️ 本模块**没有**「上传字节」的端点

字节**从不经过本模块的 HTTP 接口**（`00-scope` D5/D6）：
客户端拿预签名 URL **直传对象存储**。

| 看起来该有但**没有** | 为什么 |
|---|---|
| `POST /storage/objects/{id}/content` | ❌ 会让应用服务器成为大文件通道 |
| `GET /storage/objects/{id}/content` | ❌ 同上；且会绕过 `Content-Disposition` 的强制附件语义 |

**因此本模块的 API 全是「元数据 + 签名」操作，没有一个传输字节。**

---

## 二、端点清单（**9 个** + 1 个按 key 的下载入口 = **10 条路由**）

> ✅ **2026-10-09：9 个端点全部实现。**
>
> 此前（2026-10-08）只实现了 6 个（端点 1 / 2 / 3 / 7 / 8 / 9），
> 未实现的 3 个是**分片续签 / 列出已上传分片 / 完成分片**（端点 4 / 5 / 6）。
> 当时未实现的理由是「只对 >8 MiB 可达，且是对 provider 端口的纯委托，
> 而适配器卡在选型上」。
>
> ⚠️ **当时本表<u>没有</u>改成「6 个」** —— 契约是承诺，不是实现进度的描述。
> 而那个刻意的差异**起了作用**：`RouteRegistrationTest` 当时断言「恰好 6 个」，
> 并注明「加回那三个时必须回来改这里」，改的时候会看到这条注释。
> 现在断言已改为「恰好 9 个」。

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 1 | `POST` | `/storage/objects` | `storage:upload` | | **预分配**：建 `PENDING` 行 + 返回预签名上传 URL |
| 2 | `GET` | `/storage/objects` | `storage:view` | | 列表（**本租户**） |
| 3 | `GET` | `/storage/objects/{id}` | `storage:view` | | 详情 |
| 4 | `POST` | `/storage/objects/{id}/parts` | `storage:upload` | | 分片预签名（仅 multipart） |
| 5 | `GET` | `/storage/objects/{id}/parts` | `storage:view` | | 已上传分片（**断点续传**用） |
| 6 | `POST` | `/storage/objects/{id}/complete` | `storage:upload` | | 完成 multipart |
| 7 | `POST` | `/storage/objects/{id}/verify` | `storage:upload` | | **核实**（服务端 `stat()`） |
| 8 | `GET` | `/storage/objects/{id}/download-url` | `storage:download` | | 下载预签名 URL |
| 9 | `DELETE` | `/storage/objects/{id}` | `storage:delete` | ✅ | 删除（软删 + 真删） |
| **10** | `GET` | `/storage/objects/download-url?key=…` | `storage:download` | | ⚠️ **按 key 签发下载地址**（供消费方前端用；**§1.2.1 的显式例外**，O-46） |

> ⚠️ **端点 4 / 5 / 6 都要求对象<u>真的是分片上传</u>**（有 `uploadId`）——
> 否则 `409 STORAGE_OBJECT_NOT_MULTIPART`。
> ⚠️ 判据是「有分片会话」，**不是**「申报大小超过阈值」：
> 一个申报 100 MiB、实际走单次 PUT 的对象也满足后者。
>
> ⚠️ **端点 6（完成）之后对象<u>仍是</u> `PENDING`** ——
> 「合并成功」不等于「字节已核实」，还要调端点 7。

> ⚠️ **`POST /storage/objects` 的语义是「预分配」，不是「创建已完成的对象」** ——
> 它返回的是**一次上传的入场券**，而对象在存储里**还不存在**。
> 这个命名容易误读，所以端点 1 的响应里 `status` **恒为 `PENDING`**。

---

## 三、请求与响应形状

### 3.1 端点 1：`POST /storage/objects`（预分配）

**请求**：

```json
{
  "declaredSize": 10485760,
  "contentType": "application/pdf"
}
```

| 字段 | 必填 | 规则 |
|---|---|---|
| `declaredSize` | ✅ | `> 0` 且 `≤ 5 GiB`（5368709120）。⚠️ **必填** —— 它决定走单次还是分片（`01` D6） |
| `contentType` | | `≤ 255`；**不做白名单**（`02-domain-model` §4.2） |

**响应**：

```json
{
  "id": 1234,
  "key": "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
  "status": "PENDING",
  "expiresAt": "2026-10-06T15:18:00Z",
  "multipart": false,
  "upload": {
    "url": "http://127.0.0.1:9000/nexora/t9920001/…?X-Amz-Signature=…",
    "method": "PUT",
    "headers": { "Content-Type": "application/pdf" },
    "expiresAt": "2026-10-06T15:18:00Z"
  }
}
```

**`multipart = true` 时** `upload` 换成：

```json
{
  "multipart": true,
  "uploadId": "2~abc…",
  "partSize": 8388608,
  "parts": [
    { "partNumber": 1, "url": "…", "expiresAt": "…" },
    { "partNumber": 2, "url": "…", "expiresAt": "…" }
  ]
}
```

⚠️ **`parts` 一次返回全部**（不是「要一个给一个」）：
100 MB / 8 MiB ≈ 13 个分片，一次给完**省 13 次往返**；
而预签名 URL 有 TTL，**一次给完不会让它们提前过期**。

⚠️ **`headers` 里的 `Content-Type` 是签名的一部分** ——
客户端**必须**原样带上，否则对象存储会拒绝（`SignatureDoesNotMatch`）。

### 3.2 端点 4：`POST /storage/objects/{id}/parts`（分片续签）

**请求**：`{ "partNumbers": [3, 4, 5] }`

**用途**：TTL 过期后**只重签要重传的那几个分片**（不是全部重来）。

⚠️ **已上传的分片不需要重签** —— 客户端先用端点 5 查哪些已上传。

### 3.3 端点 6：`POST /storage/objects/{id}/complete`（完成分片）

**请求**：`{ "parts": [ {"partNumber":1,"etag":"\"…\""}, … ] }`

⚠️ **`etag` 是每个分片的**，由对象存储在上传该分片的响应头里给 ——
**客户端必须收集**，否则完成不了（`InvalidPart`）。

**响应**：同端点 3 的详情（此时 `status` 可能仍是 `PENDING`，见 3.4）。

### 3.4 ⚠️ 端点 7：`POST /storage/objects/{id}/verify`（核实）

**请求**：无 body。

**服务端做**：调 `provider.stat(key)`（`01` D4）。

| `stat` 结果 | 响应 |
|---|---|
| 有值 | `200`，`status = "READY"`，`size` / `etag` / `verifiedAt` 被写入 |
| 为空 | **`400 STORAGE_OBJECT_ABSENT`** |

**响应**：

```json
{ "id": 1234, "key": "…", "status": "READY", "size": 10485760, "etag": "\"d41d8…\"", "verifiedAt": "…" }
```

> ⚠️ **这一步不能省**：若客户端直接去 M07 登记元数据，
> 附件会在**「存储里没有字节」**的情况下被登记成 `READY`（`01` D4/D10）。

### 3.5 端点 8：`GET /storage/objects/{id}/download-url`

**查询参数**：`fileName`（可选，默认用 `id` 拼一个安全的文件名）。

**响应**：

```json
{
  "url": "http://127.0.0.1:9000/nexora/…?X-Amz-Signature=…",
  "expiresAt": "2026-10-06T15:08:00Z",
  "fileName": "设计文档.pdf"
}
```

⚠️ **`fileName` 只是「建议文件名」** —— 真正的响应头
`Content-Disposition: attachment; filename*=UTF-8''…` 由**签名时**写死（`01` D7），
客户端改不了它。**这是刻意的**：见 3.6。

### 3.6 ⚠️ 为什么下载 URL 必须**强制附件语义**（不能只靠 `fileName` 参数）

若下载 URL 不带 `Content-Disposition: attachment`，
浏览器会**内联渲染**它认识的内容类型 —— 而 **HTML / SVG 会执行脚本**。
于是「上传一个 `.html` 附件，把链接发给同事」= **存储型 XSS**，
且**全程不报错**（上传成功、下载 200）。

⚠️ 因此 `Content-Disposition` 必须**写进签名**（响应头覆盖参数），
**不能做成客户端可选的参数** —— 否则「不传就不带」等于没做。

### 3.7 端点 9：`DELETE /storage/objects/{id}`（删除）

**查询参数**：`version`（乐观锁，**必填**）、`confirmed`（**必填 `true`**）。

**两步**（`03-database-design` §7.2）：

| 步 | 动作 |
|---|---|
| ① | 置 `status = 'DELETED'` + `deleted_at`（**可审计、可回滚**） |
| ② | 调 `provider.delete(key)` 真删字节 |

⚠️ **本端点做两步**（同步）。**到期删除**（Lifecycle）**只做第 ① 步**，
真删由独立动作做 —— 因为批量真删失败时，标记过的东西还在，可以重跑。

---

## 四、错误码清单

| 错误码 | HTTP | 说明 |
|---|---|---|
| `STORAGE_OBJECT_NOT_FOUND` | 404 | 不存在**或不属于本租户** —— ⚠️ **刻意不区分**（区分会外泄「这个 id 存在」） |
| `STORAGE_KEY_NOT_ISSUED` | 400 | `key` 不是本模块签发的（`01` D3 的 `requireIssued`） |
| `STORAGE_OBJECT_ABSENT` | 400 | 核实失败：存储里没有字节 |
| `STORAGE_OBJECT_NOT_PENDING` | 409 | 当前状态不是 `PENDING`（不能核实 / 完成分片） |
| `STORAGE_OBJECT_NOT_MULTIPART` | 409 | ⚠️ 该对象**不是分片上传**（没有分片会话）。**不能复用 `NOT_PENDING`**：一个单次 PUT 的对象**也是** `PENDING`，但处置完全不同（前者等状态，后者改用单次上传） |
| `STORAGE_OBJECT_NOT_READY` | 409 | 当前状态不是 `READY`（不能取下载 URL） |
| `STORAGE_OBJECT_DELETED` | 409 | 已删除（终态） |
| `STORAGE_DECLARED_SIZE_REQUIRED` | 400 | 预分配缺 `declaredSize` |
| `STORAGE_SIZE_OUT_OF_RANGE` | 400 | `declaredSize` ≤ 0 或 > 5 GiB |
| `STORAGE_CONTENT_TYPE_TOO_LONG` | 400 | `> 255` |
| `STORAGE_DOWNLOAD_NAME_INVALID` | 400 | `fileName` 含控制字符 / 路径分隔符 |
| `STORAGE_UNAVAILABLE` | **503** | 对象存储不可达（`01` D9：**写必须失败**） |
| `CONFIRMATION_REQUIRED` | 428 | **取自 `Nexora_Core.ErrorCode`** —— 与 M08/M09/M10/M11 同一个 code，**本模块不新造** |

> ⚠️ **`CONFIRMATION_REQUIRED` 不是本模块的错误码**（`MEMORY.md` 4.7）：
> 平台已有同义 code（`CommandSupport.requireConfirmed` 抛的就是它），
> **复用**，不要造 `STORAGE_CONFIRMATION_REQUIRED`。

---

## 五、二次确认（`confirmed`）

| 操作 | 需要 `confirmed` | 为什么 |
|---|---|---|
| **删除对象** | ✅ | 不可逆（真删字节） |
| 预分配 / 核实 / 下载 URL | ❌ | 可逆或只读 |
| 完成分片 | ❌ | 尚未产生可见后果 |

⚠️ **`confirmed` 走 query 参数**（与 M09/M10/M11 一致）：
部分客户端与代理**会丢弃 `DELETE` 的 body**。

---

## 六、⚠️ 本模块**没有**的端点（逐条说明为什么）

| # | 没有的端点 | 为什么 |
|---|---|---|
| 1 | **上传 / 下载字节**（`PUT` / `GET …/content`） | `00-scope` D5/D6 —— 字节直传对象存储，不经应用 |
| 2 | **Bucket 的增删改查** | `00-scope` D2 —— 桶是**平台配置**，租户无权操作 |
| 3 | **目录（Folder）的 CRUD** | `00-scope` D4 —— 目录是**前缀**，不是实体 |
| 4 | **对象的公开分享链接** | `00-scope` D8 —— 需要单独的产品决定（涉及外泄风险） |
| 5 | **对象级 ACL 的设置** | `00-scope` D8 —— 权限走平台权限点 |
| 6 | **对象的版本历史** | `00-scope` 五.8 —— 三个消费方的附件**不需要历史版本** |
| 7 | **跨租户的对象查询** | `03-database-design` §2.1 —— 本模块**没有**跨租户读端点（平台级审计在 M05） |
| 8 | **按 `createdBy` 查** | 本模块**没有这个查询**（「谁上传的」由消费方的附件表回答） |

---

## 七、⚠️ 对 M07 / M08 / M09 的**契约影响**（**本模块不改它们，先登记**）

`01-module-design` §四 已登记 5 项；本稿补充**契约层的具体形状**：

| # | 模块 | 现在的契约 | 要改成 |
|---|---|---|---|
| 1 | M07/M08/M09 | `POST …/attachments` 的 `storageKey` **由前端生成**（M07 决策 D67） | 改为**回传本模块签发的 key**；登记时调 `StorageFacade.requireIssued(key, tenantId)` |
| 2 | M07/M08/M09 | `PATCH …/attachments/{id}` 可**由客户端**置 `uploadStatus = READY` | 改为**由本模块的核实结果驱动**（`01` D4/D10 第 ④⑤ 步） |
| 3 | M07/M08/M09（前端） | `buildStorageKey(requirementId, file.name)` | **删掉** —— 前端不该拼 key |
| 4 | `docs/modules/Nexora_Requirement/04-api-contract.md` | D67 标着「**待 M19 裁决**」 | 标为「**已由 M19 裁决：服务端预分配**」（`01` D2） |

> ⚠️ **第 1、2 项是本模块开工后最贵的一批改动** ——
> 跨 **3 个已交付模块**的接口 + 前端。**必须在 M19 交付前完成**，
> 否则「预分配」形同虚设（客户端仍可自选 key）。

---

## 八、下一步

1. **本稿待你确认** —— 特别是：
   - **§一** 用 `id` 而不是 `key` 做路径变量（含「为什么 `%2F` 不可靠」）；
   - **§3.6** 强制 `Content-Disposition`（不可做成可选参数）；
   - **§七** 对三个已交付模块的契约影响；
   - **§四** 的错误码清单（有没有该合并的）。
2. 确认后写 `05-permission-matrix.md`（权限点 × 角色）。
3. ⚠️ **迁移文件（`V1900`）在契约确认后才写** —— 本稿定了字段，但**权限点与事件**还没定。

> ⚠️ **本稿只定 HTTP 契约，不含 Facade（模块间）契约** ——
> `StorageFacade` 的形状见 `01-module-design` §一 与 `06-event-contract.md`。
