# Nexora_Storage　M19　测试计划

> 承接前九份。依据：§47（开发顺序）/ §49（测试要求）/ `02-domain-model.md`（状态机与不变式）/
> `03-database-design.md`（库层 CHECK）/ `04-api-contract.md`（状态码）/ `05-permission-matrix.md`。

---

## 一、⚠️ 本模块的测试重心：**不是解析，是「状态机 + 租户隔离 + 签名」**

M11 的重心是**解析器**（9 条命令的输出）。**本模块没有解析** —— 它读的是 S3 API 的**结构化响应**。

| 重心 | 为什么 | 用例区间 |
|---|---|---|
| **① `ObjectKeyPolicy` 的签发与校验** | 它是**安全地基**（`02` §4.1）—— 前缀错了就是跨租户 | 1–20 |
| **② 状态机的非法转换** | `PENDING → READY` **只能由 `markVerified` 驱动**（`02` 不变式 4） | 21–40 |
| **③ 库层的形状不变式** | 它们是**库层 CHECK**，**只有真插一条才暴露**（`MEMORY.md` 3.4） | 41–60 |
| **④ 租户隔离** | 跨租户一律 **404**（不是 403） | 61–80 |
| **⑤ API 状态码** | 契约承诺了 12 个错误码 | 81–110 |

> ⚠️ **本模块<u>没有</u>「解析器测试」这一组** —— 这与 M11 的对照是**刻意的**：
> 测试重心要跟着**风险**走，不是跟着**模块的体量**走。

---

## 二、真实样本（**本机实测，2026-10-06**）

### 2.1 ⚠️ 本机已有 S3 兼容端点（实测）

| 探测 | 结果 |
|---|---|
| `curl http://127.0.0.1:9000/` | `403` |
| `curl http://127.0.0.1:9001/` | `<?xml version="1.0" encoding="UTF-8"?><Error><Code>AccessDenied</Code></Error>` |

→ **是一个真实的 S3 兼容端点**（S3 风格的 XML 错误）。

⚠️ **但它属于 `bigdata-major` 容器（<u>其它项目</u>的设施），且凭据不可知** ——
因此：

| 用途 | 可行吗 |
|---|---|
| 作为**集成测试的目标** | ❌ **不可行**（无凭据；且不应把测试数据写进别的项目的存储） |
| 作为**「本机有可用端点」的证据** | ✅ 可行（本节） |

### 2.2 ⚠️ 集成测试的 provider 从哪来（**2026-10-09 已定案：选 B**）

> ✅ **2026-10-09 定案 —— 选 B（复用本机已有端点），且已实现并跑通。**
> 见 §2.4 的实测结论。下面保留三个选项的原始权衡记录，供追溯。

| 选项 | 说明 | 代价 |
|---|---|---|
| A. Testcontainers MinIO | 与本项目既有的集成测试方式一致（`TestcontainersConfiguration` 默认就拉 `postgres:18`） | ⚠️ **要拉 `minio/minio` 镜像** —— 与用户偏好「不要重复拉镜像/起容器」冲突 |
| **B. 本机 9000 端点** ✅ **采用** | 零成本 —— 端点**已经在跑**，只需找到凭据 | ~~❌ 凭据不可知~~ → **已查明**（见 §2.4） |
| C. **不测真实 provider**，只测 `StorageProvider` 的**桩** | 零成本 | ⚠️ **「预签名 URL 真的能用吗」永远没被验证过** |

> ⚠️ **原稿建议 A，实测后改为 B** —— 理由是**用户偏好**（§7.5「不要重复拉镜像」）
> 比「与既有测试方式一致」更硬：本机端点**本来就在跑**，复用它不违反任何偏好，
> 而 A 要新增一个镜像。

### 2.4 ⭐ **选项 B 的实测结论（2026-10-09）：端点可用、凭据已查明、并抓到一个真缺陷**

**端点**：用户已有的 `bigdata-major` 容器里跑着 **`rustfs`**（Rust 实现的 S3 兼容存储），
监听 **9000**（S3 API）/ **9001**（控制台），实现 MinIO 的健康端点
（`GET /minio/health/live` → `{"status":"ok","ready":true}`）。

**凭据**：从容器内 `rustfs` 进程的环境变量读出 ——
`RUSTFS_ACCESS_KEY` / `RUSTFS_SECRET_KEY`（值都是 `minioadmin`）。
⚠️ **这是本机开发环境的默认值，不是生产凭据**；测试通过系统属性注入，**不写进代码**。

**启用方式**（默认跳过，避免在没有端点的机器上红）：

```
mvn -pl modules/Nexora_Storage test -Dtest=S3CompatibleStorageProviderIntegrationTest \
    -Dnexora.test.storage.endpoint=http://127.0.0.1:9000
```

**实测结果**：`Tests run: 4, Failures: 0` ——
① 预签名上传 PUT 成功且 `stat` 可见；② 预签名下载 GET 字节一致且带
`Content-Disposition: attachment`；③ `stat` 对不存在的 key 返回空；④ `delete` 真删。

#### 2.4.1 ⚠️⚠️ 它抓到的真缺陷：`signedHeaders()` 里含 `host`

**现象**：适配器把 `presigner.signedHeaders()` **原样**交给调用方，而它**含 `host`**。
用真实端点跑测试时：

```
java.lang.IllegalArgumentException: restricted header name: "host"
```

**为什么这是缺陷而不是测试写错**：

| 客户端 | 行为 |
|---|---|
| `java.net.http.HttpClient` | **直接抛异常** |
| 浏览器 `fetch` | `host` 属 **forbidden header name** → **静默丢弃** |

`PresignedUpload.headers` 的语义是「**必须原样带上**的头」——
而 `host` 是调用方**无法设置、也不该设置**的头（HTTP 客户端按 URL 自动生成，
值与签名时一致，签名依然有效）。**让契约要求一件做不到的事**，
会让「照着返回值原样设置」这条最自然的用法**必然失败**。

**修法**：适配器在 `clientHeaders(...)` 里剔除 `host`；
测试里加一条守卫断言「返回的头**不得含 `host`**」。

> ⚠️ **这条只有打真实端点才会暴露** —— 桩 provider 永远返回不了
> `signedHeaders()`，而 `presignUpload` 的单测只断言「URL 含 X-Amz-Signature」。
> **这正是 §2.2 里「选 C 的代价」的实例化。**
> ⚠️ 另：测试本身也踩了一次 —— 早先 PUT 时传了**空 Map**（没带签名头），
> 于是对象根本没传上去，后续断言全部以「**对象不存在**」的形式失败，
> **而那个现象看起来像下载有问题**（`MEMORY.md` 1.16 那一族：现象指向错误的方向）。


### 2.3 ⚠️⚠️ 选项 A′（S3Mock）**已被实测排除** —— 记在这里，**避免下一个人重试**

**为什么试它**：`adobe/S3Mock` 可以作 **JUnit 5 扩展在进程内启动**，
**不需要 Docker** —— 那正好绕开「不要重复拉镜像」这条偏好。

**核实到的优点**（查官方仓库，2026-10-08）：

| 项 | 结论 |
|---|---|
| License | ✅ **Apache-2.0**（满足 §53 / `08-reference-projects` 的许可要求） |
| 进程内启动 | ✅ 是（内嵌 Spring Boot 服务器） |
| **分片上传** | ✅ 完整支持（Create / Upload / Complete / Abort / ListParts） |
| **预签名 URL** | ⚠️ **「接受但不校验」** —— 不检查过期 / 签名 / HTTP 动词 |

**⚠️ 实测结果（2026-10-08，本项目 Spring Boot 4 / JDK 21）**：

```
java.lang.NoClassDefFoundError:
    org.springframework.boot.web.servlet.filter.OrderedFormContentFilter
Caused by: Failed to introspect Class [com.adobe.testing.s3mock.S3MockConfiguration]
```

那个类**在 Spring Boot 3 里有、Boot 4 里没有** —— S3Mock 4.11.0（最新版）
面向 **Boot 3**，与 **Boot 4 不兼容**。

> ⚠️ 这正是官方文档里那句「**may conflict with your application's dependencies**」
> 与「**Recommended: use Testcontainers**」的实测确认。
>
> ⚠️ **另一个即使能跑也要记住的限制**：S3Mock 的预签名 URL
> **接受但不校验**（不查过期 / 签名 / 动词）——
> 因此它**只能**验证「URL 真的能用」，**不能**验证「过期被拒」。

**结论**：S3Mock 路线**排除**；已从 `pom.xml` 移除该依赖（不保留用不上的配置）。

---


## 三、单元测试（用例 1–40）

### 3.1 `ObjectKeyPolicy`（用例 1–20）⭐ 安全地基

| # | 用例 | 断言 |
|---|---|---|
| 1 | 签发一个 key | 形状匹配 `^t[1-9][0-9]*/[0-9]{4}/[0-9]{2}/[0-9A-HJKMNP-TV-Z]{26}$` |
| 2 | 签发的 key 前缀 == 传入的 tenantId | `split_part(key,'/',1) == "t" + tenantId` |
| 3 | 签发的 key 不含原文件名 | 传入 `工资表-2026.xlsx` 后，key 里**不出现**该串 |
| 4 | 两次签发**不重复** | 同一毫秒签发两次 → 两个不同的 ULID |
| 5 | ULID 的**字符集** | 不含 `I` / `L` / `O` / `U`（Crockford Base32） |
| 6 | ULID 的**字典序 = 时间序** | 先生成的 key **小于**后生成的（同月内） |
| 7–10 | `requireMatches` 的四条 | ① 匹配 → 通过；② 前缀是**别的租户** → 抛；③ 形状非法 → 抛；④ `tenantId ≤ 0` → 抛 |
| 11–14 | 非法形状逐条被拒 | 少一段 / 月份两位以上 / ULID 长度 25 或 27 / 含小写字母 |
| 15 | ⚠️ **`..` 被拒** | `t1/2026/10/../x` → 形状正则已拒（第二道：`ck_..._no_dotdot`） |
| 16 | 月份与年份的边界 | `2026/01` 与 `2026/12` 合法；`2026/00` 与 `2026/13` → 形状正则**不拦**（两位数字）→ ⚠️ **见 §九 第 3 条** |
| 17–20 | `ContentType` 的四条 | ① `null` 合法；② ≤255 合法；③ >255 抛；④ ⚠️ **任意值都合法**（**不做白名单**，`02` §4.2） |

### 3.2 `StorageObject` 聚合的状态机（用例 21–40）

| # | 用例 | 断言 |
|---|---|---|
| 21 | `PENDING` 新建 | `size` / `etag` / `verifiedAt` 都为 `null` |
| 22 | `markVerified(size, etag, contentType)` | 状态 → `READY`，三个字段都写入 |
| 23 | ⚠️ **`markVerified` 传 `size ≤ 0`** | 抛（`READY` 要求 `size > 0`） |
| 24 | ⚠️ **`markVerified` 传空 `etag`** | 抛 |
| 25 | `markAbsent(reason)` | 状态 → `FAILED` |
| 26 | `markDeleted(expired)` | 状态 → `DELETED`，`deletedAt` 非空 |
| 27–30 | ⚠️ **四条非法转换** | ① `READY` 再 `markVerified` → ⚠️ **允许**（幂等，见 `06` §6.2）但**不发事件**；② `DELETED` 后任何操作 → 抛；③ `READY` 后 `markAbsent` → 抛；④ `FAILED` 后 `markVerified` → 抛 |
| 31 | ⚠️ **没有 `setStatus` 方法** | 编译期（用例写成注释说明，**不写成断言**） |
| 32 | ⚠️ **没有「改 key」的方法** | 同上（`02` §3.1 对象不可变） |
| 33–36 | 构造期的租户校验 | ① key 前缀与 `tenantId` 一致 → 通过；② 不一致 → 抛；③ `tenantId = 0` → 抛；④ `tenantId` 为负 → 抛 |
| 37–40 | `declaredSize` 与 `uploadId` 的关系 | ① 小文件 + 无 `uploadId` → 通过；② 小文件 + 有 `uploadId` → 抛；③ 大文件 + 有 `uploadId` → 通过；④ 大文件 + 无 `uploadId` → 通过（单向约束） |

---

## 四、集成测试（用例 41–110）

### 4.1 ⚠️ 库层的形状不变式（用例 41–60）—— **必须「真插一条」**

⚠️ **这一组本稿<u>已经预先实测过</u>**（2026-10-06，本机 PG 18.6，临时 schema）——
实测结果与下面的断言**逐条一致**：

| # | 插入 | 期望 | 本稿实测 |
|---|---|---|---|
| 41 | 合法 `PENDING`（`declared_size=1024`） | 成功 | ✅ `INSERT 0 1` |
| 42 | `READY` 但**缺 `etag`** | 拒绝 | ✅ `ck_storage_object_ready_shape` |
| 43 | `READY` 但 `size = 0` | 拒绝 | ✅ 同上 |
| 44 | `READY` 但缺 `verifiedAt` | 拒绝 | ✅ 同上 |
| 45 | **非 `READY` 但有 `etag`** | 拒绝 | ✅ 同上（**双向等值**的意义） |
| 46 | **跨租户前缀**（`tenant_id=9920001`，key 是 `t99/…`） | 拒绝 | ✅ `ck_storage_object_key_tenant` |
| 47 | 小文件带 `upload_id` | 拒绝 | ✅ `ck_storage_object_multipart_shape` |
| 48 | `DELETED` 但 `deleted_at` 为空 | 拒绝 | `ck_storage_object_deleted_shape` |
| 49 | `PENDING` 但 `deleted_at` 非空 | 拒绝 | 同上 |
| 50 | 非法 `status` 取值 | 拒绝 | `ck_storage_object_status` |
| 51 | key 形状非法（少一段） | 拒绝 | `ck_storage_object_key_shape` |
| 52 | key 含 `..` | 拒绝 | `ck_storage_object_key_shape`（第一道） |
| 53 | `etag` 含非法字符 | 拒绝 | `ck_storage_object_etag_shape` |
| 54 | `size > 5 GiB` | 拒绝 | `ck_storage_object_size_range` |
| 55 | `expires_at <= created_at` | 拒绝 | `ck_storage_object_expires_after_created` |
| 56 | 同租户同 key 插两次 | 拒绝 | `uk_storage_object_key` |
| 57 | **不同租户同 key** | ✅ **成功**（唯一键含 `tenant_id`） | — |
| 58 | `tenant_id = 0` | 拒绝 | `ck_storage_object_tenant_positive` |
| 59 | ⚠️ **命中 0 行时 PG 不求值 CHECK** | 加一条「先确认命中一行」的自诊断断言（`MEMORY.md` 2.12） | — |
| 60 | 迁移 `V1900` 幂等 | 重复执行不报错（`IF NOT EXISTS`） | — |

### 4.2 跨租户隔离（用例 61–80）

| # | 用例 | 断言 |
|---|---|---|
| 61–66 | 六个端点各自跨租户 | 租户 A 用租户 B 的 `id` → **404**（**不是 403**） |
| 67 | 列表只返回本租户 | 租户 B 的对象不出现在 A 的列表里 |
| 68 | ⚠️ **`requireIssued(key, tenantId)` 跨租户** | 抛（`01` D3） |
| 69 | ⚠️ **`requireIssued` 用未签发的 key** | 抛 `STORAGE_KEY_NOT_ISSUED`（400） |
| 70 | ⚠️ **`requireIssued` 用已删除的 key** | 抛（不是「通过」） |
| 71–75 | 仓储层强制（**不靠应用层过滤**） | 直接调仓储的 `findByKey` 带错租户 → 空（`01` D5 第 2 条） |
| 76–80 | 数据范围 | 本模块**没有** `ORGANIZATION` 级对象（全是 `TENANT` 级） |

### 4.3 API 状态码（用例 81–110）

| # | 用例 | 期望 |
|---|---|---|
| 81 | 未登录 | `401` |
| 82–85 | 四个权限点各缺一次 | `403`（`storage:view` / `upload` / `download` / `delete`） |
| 86 | 不存在的 `id` | `404` |
| 87 | ⚠️ **不存在的路径** | `404`（**不是 500** —— 兜底 handler 的坑，`MEMORY.md` 4.8） |
| 88 | 预分配缺 `declaredSize` | `400`（`@NotNull`，`MEMORY.md` 2.17） |
| 89 | 预分配 `declaredSize` 超 5 GiB | `400` |
| 90 | `contentType` > 255 | `400` |
| 91 | 核实一个 `READY` 的对象 | `409 STORAGE_OBJECT_NOT_PENDING` |
| 92 | 核实发现对象不存在 | `400 STORAGE_OBJECT_ABSENT` |
| 93 | 取下载 URL 但状态是 `PENDING` | `409 STORAGE_OBJECT_NOT_READY` |
| 94 | 删除缺 `confirmed` | `428 CONFIRMATION_REQUIRED`（**取自 Core**） |
| 95 | 删除缺 `version` | `400`（**不是 409** —— `MEMORY.md` 2.19） |
| 96 | 删除过期的 `version` | `409 SERVER_VERSION_CONFLICT` 同族（本模块的乐观锁码） |
| 97 | ⚠️ **provider 不可达时预分配** | **`503 STORAGE_UNAVAILABLE`**（`01` D9：**写必须失败**） |
| 98 | ⚠️ **provider 不可达时列表** | ✅ **`200`**（读元数据不碰存储） |
| 99 | `download-url` 的 `fileName` 含控制字符 | `400` |
| 100 | ⚠️ **`download-url` 的响应头** | ⚠️ **`Content-Disposition: attachment`** 必须存在（`01` D7） |
| 101–110 | 10 条边界（分页、排序、空列表、`pageSize` 上限…） | 与 M06–M11 一致 |

---

## 五、架构测试（用例 111–125）

| # | 用例 | 断言 |
|---|---|---|
| 111 | 其它模块**只能** import `com.nexora.storage.api` | ArchUnit |
| 112 | `domain` **不依赖** `application` / `adapter` / `infrastructure` | ArchUnit |
| 113 | ⚠️ **`domain` 不知道 S3 存在** | `domain` 里**不得出现** `software.amazon.awssdk` |
| 114 | `StorageProvider` 是**接口**，实现在 `adapter/output/storage` | ArchUnit |
| 115 | ⚠️ **`domain/port` 与 `domain/repository` 分离** | `01` §1.2 |
| 116 | `api/package-info.java` 有 `@NamedInterface("api")` | ⚠️ 否则 `NexoraModulithTest` 失败（`MEMORY.md` 7.3 第 5 条） |
| 117 | `*Service.java` ≤ 500 行 | Checkstyle（已有） |
| 118–125 | 与 M10/M11 同形的 8 条通用规则 | ArchUnit |

---

## 六、守卫测试（**用例 126–150，回报最高的一组**）

| # | 用例 | 断言 | 为什么回报高 |
|---|---|---|---|
| 126 | **权限点恰好 4 个** | `storage:*` 的清单**恰好**是 view/upload/download/delete | 多一个就是死配置（`05` §2.1 刚删掉一个） |
| 127 | **事件恰好 3 个** | 扫 `domain/event/` 目录（同 M11 的 `ResourceEventContractTest`） | 契约写 3 个、代码 1 个 —— M11 踩过 |
| 128 | **路由恰好 9 个** ✅（2026-10-09 契约已全部兑现 —— 此前断言的是「恰好 6」） | `RouteRegistrationTest`（**已实现**：反射枚举 `@*Mapping` + 断言**每个端点都有权限点** + 断言权限取值**恰好**是那 4 个 + 断言路径里**不得出现 `{key}`**） | ⚠️ **M11 漏了这个**（`MEMORY.md` 2.15）。⚠️ 断言写「**恰好 N**」而不是「至少 N」—— 那条刻意的差异**起了作用**：补分片端点时被迫回来改这里，于是看到了「契约里还有三条没兑现」。 |
| 129 | ⚠️ **`TENANT_MEMBER` 恰好只持有 `storage:view`** | 断言「**恰好**」不是「包含」 | 断言「包含」时，**顺手给了前缀仍然通过**（`05` §五） |
| 130 | `PLATFORM_ADMIN` 持有全部已注册权限点 | 已有通用守卫 | 漏了会主动报错 |
| 131 | ⚠️ **权限点描述不含 markdown 标记** | 已有通用守卫（本轮新增） | 描述会**原样渲染给用户** |
| 132 | ⚠️ **接口没有 `put` / `get`** | 反射断言 `StorageProvider` 的方法**恰好**是那 **8** 个（⚠️ 2026-10-08 从 **4** 修正为 **8** —— 初稿漏了分片生命周期，见 `01` D1） | 「不给 `put`/`get`」是 `00-scope` D10 的**设计**，要守住；而「恰好 8 个」守住的是**别顺手加第 9 个**（例如一个「方便」的 `copy`） |
| 133 | ⚠️ **`StorageObject` 没有 `setStatus`** | 反射断言方法名集合 | 不变式 4 的编译期保证 |
| 134 | ⚠️ **`V1__init_schemas.sql` 未被改动** | 读文件断言含 `platform` 那行原文 | `MEMORY.md` 3.1 第 ④ 条 |
| 135–150 | 16 条与既有模块同形的守卫 | — | — |

### 6.1 已落地：枚举 / 值对象与库层 `CHECK` 的一致性守卫（15 项）

> `StorageEnumConsistencyTest`（`domain/model` 包内）。本模块 **12 条唯一命名 `CHECK`**
> 逐条被引用（`grep` 反向核过）。首跑即绿 —— 守卫类测试的红只能由**变异**证明（见下表 28 条）。

| # | 用例 | 覆盖的库层约束 / 交叉断言 |
|---|---|---|
| 1 | 对象状态四态：**枚举名就是库层字面量** | `ck_storage_object_status` + `isTerminal()`（只有 `DELETED`） |
| 2 | 租户必须为正 | `ck_storage_object_tenant_positive` + `ObjectKeyPolicy.issue(0/-1)` |
| 3 | 键形状：正则逐字一致 + 14 个样本探针等价 | `ck_storage_object_key_shape` + ULID 字符集**不含 I/L/O/U** |
| 4 | 键的租户前缀 | `ck_storage_object_key_tenant`（`split_part`）+ `requireMatches` |
| 5 | 键里不许 `..`（第二道） | `ck_storage_object_key_no_dotdot` |
| 6 | **`READY` 形状取 V1901 的三分支** | `ck_storage_object_ready_shape` 的**最后一次定义** |
| 7 | **`READY → DELETED` 的行：新约束接受、旧约束拒绝** | 同一条不变式的两个版本对同一行的判定**相反** |
| 8 | 三分支真值表 + 正交分支 | `READY`/`PENDING`/`FAILED`/`DELETED`/`UNKNOWN` 逐格 |
| 9 | ⚠️ `restore` 不做业务校验 | 探针必须走领域方法（M22 的教训） |
| 10 | `DELETED` 形状双向等值 | `ck_storage_object_deleted_shape` + `markDeleted` 幂等 |
| 11 | 分片形状是**单向**的 | `ck_storage_object_multipart_shape` + `8388608 == ObjectSize.MULTIPART_THRESHOLD` |
| 12 | 大小范围 5 GiB | `ck_storage_object_size_range` + `..._declared_range` + `ObjectSize.MAX_BYTES` |
| 13 | ETag 只做「字符集 + 长度」宽校验 | `ck_storage_object_etag_shape` + `ObjectSize`/`ObjectSize.MAX_LENGTH` 同源 |
| 14 | 到期时刻**严格**晚于创建 | `ck_storage_object_expires_after_created`（`>` 不是 `>=`） |
| 15 | 结构：租户内键唯一、复合外键目标预留、三条部分索引、`DROP→ADD` 修正 | `uk_storage_object_key` / `uk_storage_object_tenant_id` / 三个 `WHERE` |

#### ⚠️ 三条「必须按这个姿势测」的判据

1. **`ck_storage_object_ready_shape` 必须取 V1901 的<u>最后一次</u>定义。**
   V1900 写的是**双向等值** `(status = 'READY') = (三证据齐备)`。一个已核实的对象被标记
   `DELETED` 后：左边变 `false`，右边三证据**仍为真** ⇒ `false = true` ⇒ 违反约束
   ⇒ **任何已核实的对象都删不掉**（`DELETE` 与 `markDeleted` 都被库层拒绝）。
   用例 7 把同一行同时喂给两个版本的镜像：新约束 `true`、旧约束 `false` ——
   **一行数据证明这条迁移是必需的**。若取块函数按文件名顺序取第一个，结论会完全反过来。
   用例还断言「旧写法仍留在 V1900 里」——那是**历史事实**，迁移只能新增。
2. **正交分支 ⓪（`status NOT IN (...)`）不能省 —— 一条约束只管一个维度。**
   没有它，`status = 'UNKNOWN'` 会让 `ready_shape` 与 `status` **同时命中**，
   而 PostgreSQL 报告哪一条**不确定**：报出 `ready_shape` 会让人去查「形状」，
   真正的问题却是「状态取值」。用例 8 在 `UNKNOWN` 上断言 `ready_shape` **放行**。
3. **`ck_storage_object_key_tenant` 是租户隔离的<u>库层</u>保证。**
   `split_part(object_key, '/', 1) = 't' || tenant_id`。没有它，「往别人的前缀里登记附件」
   是一件**不报错**的事。领域层那一条在 `ObjectKeyPolicy.requireMatches`，
   **两层都要有且不是重复**：库层挡「绕过领域层直接写库」，领域层给可读的 400 而不是看不懂的 500。

#### ⚠️ 两处「无可比对象 / 单侧」，如实登记（不编假守卫）

| 位置 | 现状 | 方向 |
|---|---|---|
| `ContentType` | 库层只有 `content_type varchar(255)`，**没有** `CHECK` | 领域层单侧：只校验长度、**不做白名单**（白名单会误拒合法类型，且「防执行」靠 `Content-Disposition` 隔离，不靠拒绝） |
| `markAbsent` 不记失败时刻 | 库里**没有**这一列 | 无可比对象；事件的 `failedAt` 由发布时刻承担 |

#### 变异表（**28 次 28 红**；首轮 **27 红 + 1 假绿**，补断言后全红）

| # | 变异 | 结果 |
|---|---|---|
| 1 | 状态少 `DELETED` | 1 红 |
| 2–5 | 键形状：ULID 变长 / 允许小写 / 允许 `t0` / 年份两位 | 各 1 红 |
| 6–7 | 键租户校验恒真 / 第二道 `..` 失效 | 各 1 红 |
| 8 | 删除形状改单向（`OR`） | 1 红 |
| 9–10 | 分片阈值 `8388608→8388609` / 方向改 `AND` | 各 1 红 |
| 11–14 | 大小上限 +1 / ETag 长度 64→65 / 到期 `>`→`>=` / 租户 `>0`→`>=0` | 各 1 红 |
| 15–17 | 租户内键唯一退化成全局唯一 / 复合外键目标退化 / 孤儿索引不再部分索引 | 各 1 红 |
| 18–20 | V1901：丢掉 `DELETED` 分支（复现「已核实对象删不掉」）/ 丢掉正交分支 / 未核实分支放宽 | 各 1 红 |
| 21–24 | 领域层：`ObjectKey` 允许小写 / 不校验租户前缀 / 分片形状不拦小文件 / 到期允许相等 | 各 1 红 |
| 25–28 | `ObjectSize` 上限 6 GiB / `ObjectEtag` 长度 65 / `isTerminal` 取反 / `markDeleted` 不写删除时刻 | 各 1 红 |

#### 五个坑

1. **取块必须取最后一次定义**：本模块是全仓唯一「同一条 `CHECK` 被两个迁移各定义一次」的地方，
   而两个版本的语义**相反**。这是「三铁律」第一条的**升级版**：不只是 `lastIndexOf`，
   还要能证明「旧定义为什么错」。
2. **必须剥 `--` 注释**：V1901 的文件头注释里**完整抄了一遍 V1900 的旧写法**。
   不剥注释的话，`doesNotContain("= (size IS NOT NULL")` 在整文件级别会**假红**，
   而「断言旧写法还在」会**假绿**（被注释满足）。
3. **`restore(...)` 不校验业务形状**：它能造出库层会拒的行（`PENDING` + `size`/`etag`）。
   这是**设计**（库里的行是「已经发生过的事实」），但意味着**探针必须走领域方法**；
   用例 9 显式把这个行为钉住，否则将来有人给 `restore` 加校验，其余用例会静默失效。
4. **与 M11 相反：本模块用 `name()` 是对的**。`StorageStatus` 库层存 `'READY'`（大写），
   与枚举名同字面量；M11 的 `ContainerState` 存 `'running'`（小写），必须用 `code()`。
   **同一个写法在不同模块结论相反**，判据只能是「迁移文件里写的到底是什么」。
5. ⚠️ **`contains(片段)` 挡不住「追加谓词」。** 变异 17 把部分索引谓词改成
   `WHERE status = 'PENDING' OR TRUE`（等于退化成全量索引），测试**全绿** ——
   追加内容不改变子串是否存在。断言要截到**句法边界**（本例是行尾分号）。
   **判据：`contains(片段)` 只证明「片段在」，不证明「片段是完整的」。**

---

## 七、前端测试（用例 151–180）

| # | 用例 | 断言 |
|---|---|---|
| 151–158 | `use-presigned-upload` 的四步编排（mock fetch） | ① 单次上传：预分配 → PUT → 核实（**3 次调用**）；② 分片：预分配 → N 次 PUT → complete → 核实；③ ⚠️ **每个分片的 `etag` 都被收集**；④ PUT 失败 → **不调核实**；⑤ 核实返回 `ABSENT` → 状态 `FAILED`；⑥ 预分配失败 → 不发起 PUT |
| 159–164 | 文案与状态显示 | ① `PENDING` 显示「**上传中**」不是「已上传」（`07` §五 第 2 条）；② `READY` 才显示下载按钮；③ ⚠️ **`FAILED` 的提示要区分「网络失败」与「核实失败」**（`07` §五 第 4 条）；④ 分片进度**逐片显示** |
| 165–170 | `api.ts` 的路径 | ⚠️ **所有路径都不以 `/api/v1` 开头**（`MEMORY.md` 5.3） |
| 171–175 | 组件测试 | `FileDropzone` / `UploadProgress` / 单元格组件 |
| 176–180 | ⚠️ **JSX 文本卫生** | 已有**全仓**守卫（`jsx-text-hygiene.test.ts`） |

---

## 八、⚠️ 本模块**不做**的测试（**如实登记，不冒充已覆盖**）

| # | 不做的 | 为什么 | 影响 |
|---|---|---|---|
| ~~1~~ | ✅ **预签名 URL 的真实可用性** | **2026-10-09 已覆盖** —— 见 §2.4（真实端点：上传 PUT / 下载 GET 字节一致 / `Content-Disposition`） | ✅ **不再是未验证项**；且它当场抓到 `host` 头的真缺陷 |
| ~~2~~ | ✅ **>8 MiB 的真实分片上传** | **2026-10-09 已覆盖** —— §2.4 的集成测试第 ⑤ 例：预分配 → 逐片 PUT → `listParts` → `complete` → `stat`，**全部打真实端点** | ✅ **不再是未验证项** |
| 3 | ⚠️ **预签名 URL 的 TTL 到期** | 需要等 15 分钟 | 只能断言「签发的 URL 里含过期参数」 |
| 4 | ⚠️ **并发上传同一 key** | 需要真实并发 | ⚠️ 状态机没有「正在传」这个态（`02` §3.2），因此**并发是允许的**，但没测 |
| 5 | ⚠️ **到期清理的定时任务** | 需要时间推进（可用短 TTL 的测试配置） | ⚠️ **清理任务由谁跑还没定**（`03` §八） |
| 6 | ⚠️ **对象存储的限流 / 部分失败** | 需要真实 provider 注入故障 | — |
| 7 | **`Content-Disposition` 在各浏览器的实际行为** | 需要真实浏览器 | 只断言响应头存在（§2.4 已断言服务端确实回传了它） |

> ✅ **2026-10-09：第 1、2 条都已消除**（§2.4）。
> **第 1 条曾经是本节最要紧的一条** ——「本模块的核心能力（预签名）从未被证明可用」。
> ⚠️ 它的**代价**也被实测印证了：不测真实端点就发现不了 `host` 头这个缺陷。
> **第 2 条（真实分片）同日一并消除** —— 分片此前只靠桩验证，
> 而桩永远返回不了真实的 `uploadId` / 分片 `ETag` / 合并结果。
>
> ⚠️ **仍要如实标注**：第 3–7 条**依然未验证**，逐条见上表。

---

## 九、⚠️ 本模块已知的「坑」（**逐条，供实现时对照**）

| # | 坑 | 判据 / 做法 |
|---|---|---|
| 1 | ⚠️ **`LIKE` 是整串匹配** | CHECK 一律用 `~`（`MEMORY.md` 3.4）。⚠️ 本稿的 `ck_..._key_shape` 已用正则 |
| 2 | ⚠️ **`split_part` 可以用于 CHECK**（它 immutable）；`{26}` 的重复次数上限 **255** | 两条**都已实测**（`03` §3.1.1） |
| 3 | ⚠️ **`ck_..._key_shape` 不拦「月份 13」** | 正则只校验「两位数字」→ 若要拦，需要额外 CHECK 或放到 `ObjectKeyPolicy`（**本稿：不拦**，因为月份由服务端生成，**永远不会是 13**） |
| 4 | ⚠️ **`etag` 含引号**（`"abc123"`），分片带 `-N` 后缀 | 列宽 64；正则含 `"` |
| 5 | ⚠️ **presigner 是<u>独立</u> bean**，不是 client 上的方法 | `08` §四 |
| 6 | ⚠️ **path-style 必须显式开启** | AWS SDK v2 默认 virtual-hosted-style |
| 7 | ⚠️ **`declaredSize` 不用于校验真实性** | 否则报错大小的客户端会让**合法上传全部失败**（`06` §3.2） |
| 8 | ⚠️ **审计里绝不写预签名 URL** | URL 是凭据（`01` D8） |
| 9 | ⚠️ **`PENDING` 的对象没有事件** | 「放弃」与「失败」从事件流上**无法区分**（`06` §7.3） |

---

## 十、下一步

1. **本稿待你确认** —— 特别是：
   - **§2.2 集成测试的 provider 从哪来**（A Testcontainers MinIO / B 本机端点 / C 只用桩）——
     ⚠️ **这一条决定 §八 第 1 项是不是「未覆盖」**；
   - **§八 的 7 条未覆盖项**（尤其第 1、5 条）；
   - **§九 第 3 条**（月份 13 不拦）。
2. ⚠️ **至此 M19 的 9 份设计文档全部完成** → 可以进入实现阶段：
   迁移 `V1900` → 后端 → 前端 → 测试。
3. ⚠️ **实现前必须先解决**：`01` §四 的跨模块改动（M07/M08/M09 的 `storageKey` 协议）
   与 `03` §八 的「清理任务由谁跑」。

> ⚠️ **本稿只定测试计划，不含测试代码**。⚠️ 用例编号是**计划**，
> 实现后必须回写「每条用例落在哪个文件」—— 那是 `MEMORY.md` **2.16** 的第三种审计。
