# Nexora_Storage　M19　领域模型

> 承接 `00-scope.md` / `01-module-design.md`。
> 依据：§29（业务清单）/ §54（S3/MinIO）/ §56（租户隔离）/ §57（Secrets）。

---

## 一、聚合清单（**只有 1 个**）

| # | 聚合根 | 为什么是聚合 | 事务边界 |
|---|---|---|---|
| 1 | **`StorageObject`** | 「一个对象」的**全生命周期**（签发 → 上传 → 核实 → 删除），四步之间有不变式 | 单条 `storage_object` 行 |

**非聚合**：

| 实体 | 形态 | 理由 |
|---|---|---|
| `StorageBucket` | **配置项，不是表** | `00-scope` D2 —— 桶由**平台**管理，租户不可见（桶名全局唯一，租户建桶会互相阻塞） |
| `Folder` | **不存在** | `00-scope` D4 —— 前缀不是实体；不建 `folder` 表 |
| `MultipartUpload` | **不是实体** | 分片状态由 **provider**（S3）维护；本模块只记 `uploadId`（可空） |
| 「对象属于哪个需求/任务/用例」 | **不在本模块** | `00-scope` D3 —— 归属归各模块的 `*_attachment` 表；本模块只回答「字节在不在、多大、什么类型」 |

> ⚠️ **只有 1 个聚合是本模块的结构特点，不是遗漏。**
> 因为「归属」被 D3 排除出去了，而 Bucket / Folder 被 D2/D4 收缩掉了 ——
> 剩下的就只有「对象」这一个有不变式的东西。

---

## 二、`StorageObject` 聚合

### 2.1 字段

| 字段 | 类型 | 不变式 |
|---|---|---|
| `id` | `long` | 数据库生成 |
| `tenantId` | `long` | **> 0** |
| `key` | `ObjectKey` | 形状**固定**（见 §四）；**租户内唯一**（`uk_storage_object_key`） |
| `status` | `StorageStatus` | `PENDING` / `READY` / `FAILED` / `DELETED`（见 §三） |
| `declaredSize` | `ObjectSize` | **预分配时客户端申报的大小** —— 用来决定走单次还是分片（`01` D6） |
| `size` | `ObjectSize` | **可空**（`PENDING` 时还不知道）；`READY` 时 **> 0** |
| `contentType` | `ContentType` | 可空；≤ 255 |
| `etag` | `ObjectEtag` | **可空**；`READY` 时**必填**（它是「字节真的在」的证据之一） |
| `uploadId` | `String` | 可空；**仅分片上传时有值** |
| `createdBy` | `String` | 操作者（来自会话） |
| `createdAt` | `Instant` | 预分配时刻 |
| `verifiedAt` | `Instant` | 可空；核实通过的刻 |
| `deletedAt` | `Instant` | 可空 |
| `expiresAt` | `Instant` | 可空；`00-scope` D9 的到期删除 |
| `version` | `long` | 乐观锁 |

### 2.2 不变式（**全部在构造器或领域方法里强制**）

| # | 不变式 | 违反时 |
|---|---|---|
| 1 | **`key` 的租户前缀 == `tenantId`** | 构造期抛 `STORAGE_KEY_TENANT_MISMATCH` |
| 2 | ⚠️ **形状**：`READY` ⟹ `size > 0` ∧ `etag` 非空 ∧ `verifiedAt` 非空；<br>`PENDING` / `FAILED` ⟹ 三者**都不存在**；<br>`DELETED` ⟹ **不校验**（保留生前证据） | 库层 CHECK（`ck_storage_object_ready_shape`，**V1901 修正后**） |
| 3 | `status = DELETED` **⟹** `deletedAt` 非空 | 库层 CHECK |
| 4 | **`PENDING → READY` 只能由 `markVerified(...)` 驱动** | ⚠️ **没有 `setStatus(...)`** —— 编译期保证（见 §三） |
| 5 | `declaredSize ≤ 8 MiB` **⟹** `uploadId` 为空 | 库层 CHECK |
| 6 | `key` **一旦 `READY` 就不可变**（对象不可变，见 §三） | 没有「改 key」的方法 |

> ⚠️ **第 4 条是本模块最重要的一条不变式**（`01-module-design` D4）：
> `uploadStatus` 的推进**不能由客户端驱动** —— 若给一个 `setStatus`，
> 调用方（或控制器）就会用它，而「客户端说传完了」**不是证据**。
> **「不给这个方法」比「给了但约定不用」可靠**（`MEMORY.md` 1.12）。

---

## 三、状态机

| from | to | 触发 | 允许 |
|---|---|---|---|
| `PENDING` | `READY` | **服务端 `stat()` 核实成功**（`markVerified`） | ✅ |
| `PENDING` | `FAILED` | 核实发现对象不存在（`markAbsent`） | ✅ |
| `PENDING` | `DELETED` | 孤儿清理（签发后长期未核实） | ✅ |
| `FAILED` | `DELETED` | 同上 | ✅ |
| `READY` | `DELETED` | 显式删除 / `expiresAt` 到期 | ✅ |
| `FAILED` | `PENDING` | —— | ❌ **重新预分配会得到一个<u>新 key</u>**，不是复用旧 key |
| `READY` | `PENDING` | —— | ❌ **对象不可变**（见下） |
| `DELETED` | 任何 | —— | ❌ 终态 |

### 3.1 ⚠️ **对象不可变**：`READY` 后不覆盖

**改文件 = 新 key**，不是覆盖旧 key。

**理由**：覆盖会让「**已登记的附件内容变了**」而不报错 ——
消费方存的是 `storage_key`，字节换了但 key 没换，
于是**同一个附件在不同时间下载到不同内容**，而**没有任何地方记录这件事**。

> ⚠️ 这与 M09 的「用例步骤重新编号」是同一族问题：
> **一旦某个标识被引用，它指向的内容就不能变。**

### 3.2 ⚠️ `FAILED → PENDING` 为什么不允许

若允许「用同一个 key 重新传」，则「上一次失败」与「这一次成功」**共用一行记录** ——
而**中间可能有另一个请求也在用这个 key**（`PENDING` 的语义是「已签发、未核实」，
不是「正在传」）。**换新 key 是最省的隔离方式。**

---

## 四、值对象

| # | 值对象 | 规则 | 为什么 |
|---|---|---|---|
| 1 | **`ObjectKey`** | **固定形状**：`t{tenantId}/{yyyy}/{MM}/{26 位 ULID}` | 见 4.1 |
| 2 | `ContentType` | 可空；≤ 255；**不做白名单** | 见 4.2 |
| 3 | `ObjectSize` | `> 0`；≤ **5 GiB**（S3 单对象上限） | 与 provider 的上限一致 |
| 4 | `ObjectEtag` | 非空时：`^[A-Za-z0-9"\-]{1,64}$` | S3 的 etag 含引号，**长度不定**（分片是 `-N` 后缀） |
| 5 | `StorageStatus` | 枚举 4 值 | 见 §三 |
| 6 | `StorageBucket` | 非空；`^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$` | **配置值对象**（不是表）：S3 桶名规则 |

### 4.1 ⚠️ `ObjectKey` 的形状（**本模块的安全地基**）

```
t{tenantId}/{yyyy}/{MM}/{26 位 ULID}
例：t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A
```

| 设计点 | 为什么 |
|---|---|
| **前缀带 `t{tenantId}`** | 桶是共享的（D2），前缀是**唯一**能把租户对象分开的东西 |
| **带 `{yyyy}/{MM}`** | ① 便于按前缀列举；② **按前缀做生命周期**（删某月之前的）；③ 避免单前缀下对象过多 |
| **用 ULID 而不是 UUID** | **字典序 = 时间序** —— 同月内天然有序，列举时**不用额外排序**；UUIDv4 是随机的 |
| ⚠️ **不带原文件名** | 文件名会带来三类问题：① 非法字符（中文/空格/`..`）；② 长度不可控；③ **信息泄露**（`工资表-2026.xlsx` 出现在 key 里） |

> ⚠️ **原文件名单独存在消费方的 `file_name` 列里**，
> 下载时用 `Content-Disposition` 给回去（`01-module-design` D7）。
> **key 是存储的事，文件名是展示的事** —— 两者混在一起就会两头都不对。

### 4.2 ⚠️ `ContentType` **不做白名单**

**决策**：只校验长度，**不校验取值**。

**理由**：
- 白名单会**误拒合法类型**（与 M10 的 `NginxServerName` 用白名单误拒 `*.example.com` **同形**）；
- 真正要紧的不是「允许哪些类型」，而是「**下载时不让浏览器执行它**」——
  那是 `Content-Disposition: attachment` 的职责（`01` D7），**已经解决**。

> **判据：当「拒绝」与「隔离」都能防住同一件事时，选隔离** ——
> 拒绝会误伤，隔离不会。

---

## 五、领域服务（**只有 1 个**）

| 服务 | 职责 | 为什么是服务而不是值对象 |
|---|---|---|
| **`ObjectKeyPolicy`** | ① **签发** key（`issue(tenantId, now)`）；② **校验** key 与租户一致（`requireMatches(key, tenantId)`） | 它是**跨字段**的规则（key 里嵌了 tenantId），且签发需要「当前时间」这个外部输入 |

⚠️ **签发与校验必须在同一处**（`MEMORY.md` 4.10）：
把「生成权」和「认可权」分到两个类里，就会出现**两边规则不一致而没人发现**。

---

## 六、事件（3 个）

| 事件 | 何时发 | 载荷要点 |
|---|---|---|
| `StorageObjectVerifiedEvent` | `PENDING → READY` | `tenantId` / `key` / `size` / `etag` |
| `StorageObjectFailedEvent` | `PENDING → FAILED` | `tenantId` / `key` / 原因 |
| `StorageObjectDeletedEvent` | `→ DELETED` | `tenantId` / `key` / 是否到期 |

⚠️ **不发「已签发」事件**：签发是**高频**的（每次上传一次），
而它对**没有任何订阅方**有意义 —— 订阅方关心的是「字节到了」。
（与 M10 的「心跳不发事件」同一取舍：**每次心跳发会产生 144,000 个事件/天**。）

⚠️ **事件里不带预签名 URL**（`01` D8）—— 事件会被持久化，URL 是凭据。

---

## 七、不变式汇总（**测试的落点**，详见 `09-test-plan.md`）

| # | 不变式 | 测法 |
|---|---|---|
| 1 | key 的租户前缀 == `tenantId` | 构造期：拿 `t{别的租户}/...` 建对象 → 抛 |
| 2 | `READY ⟺ size>0 ∧ etag 非空 ∧ verifiedAt 非空` | **真插一行**（库层 CHECK，`MEMORY.md` 3.4） |
| 3 | `DELETED ⟹ deletedAt 非空` | 同上 |
| 4 | **没有 `setStatus`** | 编译期（不需要测，但**要写进守卫测试的注释**） |
| 5 | `declaredSize ≤ 8 MiB ⟹ uploadId 为空` | 库层 CHECK |
| 6 | `READY` 后不可变 | 调「改 key / 改 size」→ **方法不存在** |
| 7 | 跨租户访问 → **404**（不是 403） | API 集成测试 |

---

## 八、与既有代码的对齐（**⚠️ 本稿发现的一处冲突**）

### 8.1 ⚠️ M07 的 `StorageKey` 与本模块的 `ObjectKey` **规则不同**

| | 规则 | 性质 |
|---|---|---|
| **M07 `StorageKey`** | `^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$` | **宽松** —— 任何路径样字符串 |
| **M19 `ObjectKey`** | 固定形状 `t{tenantId}/{yyyy}/{MM}/{ULID}` | **严格** |

⚠️ **M07 的注释写着「约束要跟着语义走，不能照抄」—— 这句话是对的**，
而问题在于**语义变了**：从「**客户端挑一个路径样字符串**」变成
「**服务端签发一个固定形状的键**」。

**M07 那条正则正是允许跨租户 key 的原因**（`01` D2/D3）。
`00-scope` §八 第 1 条已经把「key 的签发与校验协议」列为
**动 M07/M08/M09 之前必须定死的事** —— 本稿给出协议，**改动仍登记在 `01` §四**。

### 8.2 ⚠️ M07 的 `StorageKey` 与本模块的 `ObjectKey` 要不要合并成一个类型？

**本稿建议：不合并。** 理由：
- 两者在**不同的模块**里，跨模块共享值对象需要上提到 Core；
- 而它们的**用途不同**：M07 存的是「一个已经签发过的键」（它只需要**校验格式**），
  本模块存的是「我要签发一个键」（它需要**生成**规则）。
- ⚠️ **但 M07 的 `StorageKey` 应当收紧到「只接受本模块签发的形状」** —— 那是 §四 的改动项。

### 8.3 与 M09 的对照

M09 的 `TestCaseStep` 也是「整组替换 + 重新编号」。
本模块的 `StorageObject` **不是**这个形态 —— 它是**不可变**的（§3.1），
因为它的标识（key）**已经被别的模块引用了**。

---

## 九、下一步

1. **本稿待你确认** —— 特别是：
   - **§三 状态机**（尤其「对象不可变」与「`FAILED` 换新 key」）；
   - **§4.1** key 形状（ULID / 年月前缀 / 不含原文件名）；
   - **§4.2** `ContentType` 不做白名单；
   - **§8.1/8.2** 与 M07 `StorageKey` 的关系（收紧 but 不合并）。
2. 确认后写 `03-database-design.md` —— ⚠️ **状态机必须先定**，
   因为不变式 2/3/5 都是**库层 CHECK**（形状不变式）。

> ⚠️ **本稿只定领域模型，不含迁移与代码**。范围见 `00-scope.md`，实现结构见 `01-module-design.md`。
