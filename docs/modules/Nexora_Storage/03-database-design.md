# Nexora_Storage　M19　数据库设计

> 承接前三份。本稿定**表结构、约束、索引、迁移脚本**。
> 依据：§36（数据库总体分区）/ `V1__init_schemas.sql`（**本模块的 schema = `platform`**）/
> `02-domain-model.md`（状态机与不变式）。

---

## 一、迁移脚本与版本号

| 文件 | 内容 |
|---|---|
| `V1900__storage_object.sql` | `platform.storage_object`（**本模块唯一的表**） |

**版本号 `V19xx` 的依据**：全仓约定是**每模块一段 100**（实测：M01 `V1xx` … M10 `V10xx`、M11 `V11xx`）
→ **M19 用 `V19xx`**。

**schema 的依据**（实测 `V1__init_schemas.sql` 原文）：

> `COMMENT ON SCHEMA platform IS '通知、对象存储、计费、AI、插件（**M19-M23**）';`

→ 本模块**用 `platform`**，不是 `infra`（`infra` 是 M10/M11/M17）。

### 1.1 ⚠️ **不修改任何已应用的迁移**

| 文件 | 动不动 |
|---|---|
| `V1__init_schemas.sql` | ❌ **绝不修改** —— 它的注释**本就写明** `platform` 覆盖 M19 —— 无需改它 |
| 其它模块的全部迁移 | ❌ 不动 |

> ⚠️ 修改已应用的迁移会**破坏 Flyway 校验和** → 应用启动直接失败。
> **迁移目录下只有「新增」这一个动作**（M07 的 V701、M09、M10 的 V1003 都踩过）。

### 1.2 ⚠️ `flyway.locations` 不需要改

实测 `application.yml` 的配置是 `classpath:db/migration`（**根路径**），
各模块把自己的迁移放在 `db/migration/<模块名>/` 子目录里，**被自动扫描到**。
→ 本模块**不改 `application.yml` 的 flyway 段**。

---

## 二、⚠️ 先复用既有的四条约定

**这些不是我的发明，是 M10 建立、M11 沿用的**（实测 `V1000`–`V1003`、`V1100`）：

| # | 约定 | 为什么本模块必须沿用 |
|---|---|---|
| 1 | **每张表都有 `CONSTRAINT uk_<表>_tenant_id UNIQUE (tenant_id, id)`** | ⚠️ **它是复合外键的目标**。没有它，子表无法用 `FOREIGN KEY (tenant_id, parent_id)` 强制租户一致 |
| 2 | **子表用复合外键** | 单列外键拦不住跨租户 —— 租户 A 的行可以指向租户 B 的行，**且不报错** |
| 3 | **软删除用部分索引**：`WHERE deleted_at IS NULL` | 全表索引会把已删除的行也放进去，让「查活的」用不上索引 |
| 4 | **CHECK 用正则 `~ '^…'` 而不是 `LIKE`** | ⚠️ **M10 的 V1000 用 `LIKE 'v%:'` 写错过** —— `LIKE` 是**整串匹配**，`'v%:'` 要求「以冒号结尾」，导致**任何凭据都插不进去**。**本模块一律用 `~`** |

### 2.1 ⚠️ 本模块**没有子表** —— 约定 1、2 在本模块的落点不同

`StorageObject` 是**唯一**的表，**没有子表** → 没有复合外键的目标。
**但约定 1 仍然要写**（`uk_storage_object_tenant_id`），理由：
- 它是**将来加子表的唯一途径**（若没有它，加子表时要改已应用的迁移 —— 那是禁止的）；
- 与其它模块**形状一致**，读迁移的人不用重新判断。

⚠️ **本模块也**不引用任何别的模块的表 —— 「对象属于哪个需求」不在本模块（`00-scope` D3），
**因此本模块<u>没有</u>跨模块外键**。

---

## 三、表结构

### 3.1 `platform.storage_object`

```sql
CREATE TABLE IF NOT EXISTS platform.storage_object (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,

    -- 对象的键。⚠️ 形状固定，见 02-domain-model §4.1：
    --   t{tenantId}/{yyyy}/{MM}/{26 位 ULID}
    object_key      varchar(512) NOT NULL,

    -- PENDING / READY / FAILED / DELETED（02-domain-model §三）
    status          varchar(16)  NOT NULL,

    -- 预分配时客户端申报的大小（决定走单次还是分片）
    declared_size   bigint,
    -- 核实后从 provider 拿到的真实大小（PENDING 时为 NULL）
    size            bigint,
    content_type    varchar(255),
    -- provider 返回的 ETag。⚠️ 含引号，分片上传带 -N 后缀
    etag            varchar(64),
    -- 仅分片上传时有值（provider 的会话 id）
    upload_id       varchar(256),

    created_by      varchar(64)  NOT NULL,
    created_at      timestamptz  NOT NULL,
    verified_at     timestamptz,
    deleted_at      timestamptz,
    -- 到期删除（00-scope D9）。NULL = 不过期
    expires_at      timestamptz,

    version         bigint       NOT NULL DEFAULT 0,

    -- ── 约定 1：复合外键的目标（本模块暂无子表，但必须留着）────────
    CONSTRAINT uk_storage_object_tenant_id UNIQUE (tenant_id, id),

    -- 租户内键唯一（同一租户不会签发出两个相同的键）
    CONSTRAINT uk_storage_object_key UNIQUE (tenant_id, object_key),

    CONSTRAINT ck_storage_object_tenant_positive CHECK (tenant_id > 0),

    -- ⚠️ 形状：t{tenantId}/{yyyy}/{MM}/{ULID}
    --    ULID 用 Crockford Base32（**不含 I / L / O / U**）
    CONSTRAINT ck_storage_object_key_shape
        CHECK (object_key ~ '^t[1-9][0-9]*/[0-9]{4}/[0-9]{2}/[0-9A-HJKMNP-TV-Z]{26}$'),

    -- ⚠️⚠️ 前缀里的租户**必须等于** tenant_id —— 这是租户隔离的**库层**保证
    --     （应用层那一条是 01-module-design D5 的第 2 条；两条都要有）
    CONSTRAINT ck_storage_object_key_tenant
        CHECK (split_part(object_key, '/', 1) = 't' || tenant_id),

    CONSTRAINT ck_storage_object_status
        CHECK (status IN ('PENDING', 'READY', 'FAILED', 'DELETED')),

    -- ⚠️⚠️ 形状不变式（02-domain-model 不变式 2）。
    --    ⚠️ **V1901 修正**：初稿写成**双向等值**（`(status='READY') = (三个都有)`），
    --    而它会让「**已核实的对象删不掉**」—— DELETED 行的 size/etag/verifiedAt 仍然非空，
    --    于是 `false = true` → 违反约束。**集成测试抓到的**（09-test-plan §4.1）。
    --    现改为**四分支形状**（三分支 + 一个正交保护）：
    CONSTRAINT ck_storage_object_ready_shape CHECK (
        -- ⓪ 状态取值非法时本条**不表态**，交给 ck_storage_object_status
        --    ⚠️ 没有它，`status='UNKNOWN'` 会让两条约束同时命中，而 PG 报哪一条**不确定**
        status NOT IN ('READY', 'PENDING', 'FAILED', 'DELETED')
        -- ① 已核实：三个证据齐备
        OR (status = 'READY' AND size IS NOT NULL AND size > 0
            AND etag IS NOT NULL AND verified_at IS NOT NULL)
        -- ② 未核实：三个证据**都不存在**（比初稿更严）
        OR (status IN ('PENDING', 'FAILED')
            AND size IS NULL AND etag IS NULL AND verified_at IS NULL)
        -- ③ 已删除：不校验（保留生前证据）
        OR status = 'DELETED'
    ),

    -- 形状不变式 3：DELETED ⟺ 有删除时刻
    CONSTRAINT ck_storage_object_deleted_shape
        CHECK ((status = 'DELETED') = (deleted_at IS NOT NULL)),

    -- 形状不变式 5：小文件**不得**有 upload_id（大文件可以有也可以没有）
    -- ⚠️ 方向是单向的：declared_size 小 ⟹ 不能是分片
    CONSTRAINT ck_storage_object_multipart_shape
        CHECK (declared_size IS NULL OR declared_size > 8388608 OR upload_id IS NULL),

    -- 大小上限与 provider 一致（S3 单对象 5 GiB）
    CONSTRAINT ck_storage_object_size_range
        CHECK (size IS NULL OR (size > 0 AND size <= 5368709120)),
    CONSTRAINT ck_storage_object_declared_range
        CHECK (declared_size IS NULL OR (declared_size > 0 AND declared_size <= 5368709120)),

    CONSTRAINT ck_storage_object_etag_shape
        CHECK (etag IS NULL OR etag ~ '^[A-Za-z0-9"-]{1,64}$'),

    -- 到期时刻必须在创建之后
    CONSTRAINT ck_storage_object_expires_after_created
        CHECK (expires_at IS NULL OR expires_at > created_at),

    -- 键里不允许 `..`（形状正则已排除，这里是**第二道**，防正则被改坏）
    CONSTRAINT ck_storage_object_key_no_dotdot
        CHECK (object_key !~ '\.\.')
);

COMMENT ON TABLE  platform.storage_object IS
    '对象存储的元数据（M19）。⚠️ 不记「属于哪个需求/任务/用例」—— 归属归各模块的 *_attachment 表（00-scope D3）';
COMMENT ON COLUMN platform.storage_object.object_key IS
    '对象键，形状固定 t{tenantId}/{yyyy}/{MM}/{ULID}（02-domain-model §4.1）。⚠️ 不含原文件名 —— 原名在消费方的 file_name 列';
COMMENT ON COLUMN platform.storage_object.declared_size IS
    '预分配时客户端申报的大小，仅用于决定单次/分片；**不用于校验真实性**（那是 stat() 的事）';
COMMENT ON COLUMN platform.storage_object.etag IS
    'provider 返回的 ETag，是「字节真的在」的证据之一（02-domain-model 不变式 2）';
COMMENT ON COLUMN platform.storage_object.upload_id IS
    '分片上传的会话 id；仅 declared_size > 8 MiB 时可能有值';
```

### 3.1.1 ✅ **本 DDL 已实测**（2026-10-06，本机 PG 18.6）

⚠️ **不是「看着对」，是「真插了一条」**（`MEMORY.md` 3.4：约束类缺陷只有真插才暴露）。
在临时 schema 里建了同结构的表，逐条验证：

| # | 插入 | 期望 | 实测 |
|---|---|---|---|
| ① | 合法 `PENDING`（`declared_size = 1024`） | 成功 | ✅ `INSERT 0 1` |
| ② | `READY` 但**缺 `etag`** | 拒绝 | ✅ `ck_storage_object_ready_shape` |
| ③ | **跨租户前缀**（`tenant_id=9920001` 而 key 是 `t99/…`） | 拒绝 | ✅ `ck_storage_object_key_tenant` |
| ④ | 合法 `READY`（`size` + `etag` + `verified_at` 齐） | 成功 | ✅ `INSERT 0 1` |
| ⑤ | **小文件带 `upload_id`**（`declared_size = 100`） | 拒绝 | ✅ `ck_storage_object_multipart_shape` |

**最终行数 = 2**（正好是两条合法插入）→ 三条形状不变式**都真的在拦**。

**另外单独验过 9 条表达式**（含复现 M10 的 `LIKE` 陷阱）：

| 表达式 | 期望 | 实测 |
|---|---|---|
| 合法 key 通过形状正则 | `t` | ✅ `true` |
| ULID 含 `I` 被拒（Crockford 不含 I/L/O/U） | `f` | ✅ `false` |
| `split_part` 前缀 == `'t' \|\| tenant_id` | `t` | ✅ `true` |
| 跨租户前缀 | `f` | ✅ `false` |
| `('READY'='READY') = (…)` 双向等值 | `t` | ✅ `true` |
| `'v1:AAAA' LIKE 'v%:'`（**M10 的坑**） | `f` | ✅ `false` |

> ⚠️ **实测的价值**：`{26}` 的重复次数、`split_part` 能否用在 CHECK 里
> （它必须是 immutable）、布尔等值 `(A) = (B)` 的写法 ——
> **这三条都是「不确定」的，实测一次就全确定了**，比查文档快。

### 3.1.2 ⚠️⚠️ 但上面的实测**漏了一整类**：**状态之间的转换**

> **2026-10-08 回写**：`V1900` 的 `ck_storage_object_ready_shape` 是**双向等值**，
> 而它**让「已核实的对象删不掉」** —— `DELETED` 行的 `size`/`etag`/`verifiedAt` 仍然非空，
> 于是 `(status='READY') = true` 变成 `false = true` → **违反约束**。
> 结果：**任何 `READY` 对象都不能被标记删除**（`markDeleted` 与物理 `DELETE` 都被库层拒绝）。

⚠️ **§3.1.1 的 5 条插入为什么没发现**：它验的是**每个状态各自的形状**
（合法 PENDING / READY 缺 etag / 跨租户前缀 / 合法 READY / 小文件带 upload_id）——
**没有一条覆盖「从一个状态走到另一个状态」**。

> ⚠️ **判据（本次学到的）：测「形状」时要同时测「转换」。**
> 一个只在「构造态」成立的约束，会在**第一次状态迁移**时才暴露 ——
> 而那时它表现为「某个功能用不了」，而不是「约束写错了」。
>
> ⚠️ **真正抓到它的是集成测试**（`Nexora_App` 的
> `StoragePersistenceIntegrationTest`），而不是 §3.1.1 的手工实测 ——
> 因为集成测试**跑了 `READY → DELETED` 这条路径**（`DELETED往返` 与 `列表过滤` 两个用例）。

**修法**：新增 **`V1901__fix_storage_object_ready_shape.sql`**（**不修改已应用的 `V1900`**），
把约束改成**四分支形状**（见 §3.1 的 DDL）。

### 3.2 ⚠️ 三条 CHECK 的写法要点（都是踩过的坑）

| # | 约束 | 要点 |
|---|---|---|
| 1 | `ck_storage_object_key_shape` | 用 `~`（正则）**不是** `LIKE` —— `LIKE 't%/%'` 会要求「以 `/` 结尾」（M10 V1000 的教训）。⚠️ 且 `{26}` 的重复次数 **26 < 255**（PG 的 `RE_DUP_MAX`），安全 |
| 2 | `ck_storage_object_key_tenant` | 用 `split_part(object_key,'/',1) = 't' || tenant_id` —— **让数据库自己比**，而不是靠应用层拼串。`split_part` 是 immutable，**可以**用在 CHECK 里 |
| 3 | `ck_storage_object_ready_shape` | 用 `(A) = (B)` 的**双向等值**（与 M09「非空 ⟺ 已确认」同形），而不是 `A → B` 的单向蕴含 |

> ⚠️ **第 2 条是本模块最重要的一条**：它把「key 的租户前缀必须等于 tenant_id」
> 从**应用层约定**变成了**库层事实**。
> 即使有人绕过 `ObjectKeyPolicy` 直接写 SQL，**也插不进去**。

---

## 四、⚠️ 本模块**不建**的表

| 表 | 为什么不建 | 依据 |
|---|---|---|
| `storage_bucket` | **桶是配置项**，不是租户可见的资源（桶名全局唯一，租户建桶会互相阻塞） | `00-scope` D2 |
| `storage_folder` | **目录是前缀**，不是实体 —— 对象存储没有目录 | `00-scope` D4 |
| `storage_multipart_upload` | 分片状态由 **provider** 维护；本模块只在 `storage_object.upload_id` 记一个 id | `01-module-design` D1 |
| `storage_acl` / `storage_object_permission` | 权限走平台的权限点，**不做 per-object ACL** | `00-scope` D8 |
| `storage_object_business_ref` | **归属不在本模块** —— 记在这里就是「两处真相」 | `00-scope` D3 |

---

## 五、索引与查询模式（**逐条对应一个真实查询**）

```sql
-- ① 列表：某租户的未删除对象，按时间倒序
--    ⚠️ 部分索引（约定 3）：已删除的不进索引
CREATE INDEX IF NOT EXISTS idx_storage_object_tenant_created
    ON platform.storage_object (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

-- ② 到期清理：扫描已到期的未删除对象
--    ⚠️ 只索引有 expires_at 的行（绝大多数行是 NULL，不该进索引）
CREATE INDEX IF NOT EXISTS idx_storage_object_expiry
    ON platform.storage_object (expires_at)
    WHERE expires_at IS NOT NULL AND deleted_at IS NULL;

-- ③ 孤儿清理：签发后长期未核实的对象
--    ⚠️ 只索引 PENDING —— 它是一个**很小**的子集（正常情况下几分钟内就转 READY）
CREATE INDEX IF NOT EXISTS idx_storage_object_orphan
    ON platform.storage_object (created_at)
    WHERE status = 'PENDING';
```

| # | 查询 | 用哪个索引 |
|---|---|---|
| 1 | 列表（`WHERE tenant_id=? AND deleted_at IS NULL ORDER BY created_at DESC`） | ① |
| 2 | 按 key 查（核实 / 下载 / 删除 / **`requireIssued`**） | `uk_storage_object_key`（唯一索引，**不需要额外建**） |
| 3 | 到期清理（`WHERE expires_at <= now() AND deleted_at IS NULL`） | ② |
| 4 | 孤儿清理（`WHERE status='PENDING' AND created_at < now() - interval '1 day'`） | ③ |

> ⚠️ **没有「按 `created_by` 查」的索引** —— 本模块**没有这个查询**
> （「谁上传的」由消费方的附件表回答）。
> **索引必须对应一个真实查询**，否则它只是写放大。

---

## 六、迁移脚本的顺序与幂等

```sql
-- V1900__storage_object.sql
-- ⚠️ 全部 IF NOT EXISTS：本脚本可能被重复执行（本地重建库）
-- ⚠️ 不 DROP 任何东西 —— 迁移只做加法
```

| 纪律 | 说明 |
|---|---|
| **只新增，不修改** | 已应用的迁移一律不动（§1.1） |
| **`IF NOT EXISTS`** | 本地重建库时会重跑 |
| **不引用其它模块的表** | 本模块没有跨模块外键（§2.1） |
| **schema 已存在** | `V1__init_schemas.sql` 已建 `platform` —— **本脚本不建 schema** |

---

## 七、数据量与清理

### 7.1 量级估算

| 项 | 估算 |
|---|---|
| 行数 | 每个附件一行 → 与 `*_attachment` 三张表**同量级** |
| 行宽 | 小（无大字段）；`object_key` 是主索引键 |
| 增长 | 与「上传次数」线性 —— ⚠️ **含<u>失败</u>与<u>放弃</u>的上传**（它们也落一行 `PENDING`） |

### 7.2 ⚠️ 两类垃圾，都需要清理（**§八 需你定谁来跑**）

| 类型 | 怎么产生 | 清理方式 |
|---|---|---|
| **孤儿行** | 签发后客户端从未上传 / 从未核实 | `status='PENDING' AND created_at < now() - interval` → 置 `DELETED` |
| **孤儿字节** | 上传了但**从未登记**（消费方那边没登记成功） | ⚠️ **本模块<u>不知道</u>谁该引用它** —— 需要 provider 侧的列举 + 与 `storage_object` 对账（`00-scope` §八 第 3 条已登记） |
| **到期对象** | `expires_at` 到期 | 置 `DELETED` + 调 provider `delete()` |

> ⚠️ **「置 `DELETED`」与「真的删字节」是两步**：
> 先标记（可审计、可回滚），再由一个独立动作真删。
> 合并成一步会让「误删」**无法恢复**。

### 7.3 分区？

**不分区**。理由：与 `*_attachment` 同量级，**远未到需要分区的规模**；
而 M05 的 `audit_log` 分区是因为它是**只追加且量级最大**的表。
⚠️ 若将来要分区，`object_key` 的 `{yyyy}/{MM}` 前缀**已经**为按时间归档留好了形状。

---

## 八、下一步

1. **本稿待你确认** —— 特别是：
   - **§3.1 的 `ck_storage_object_key_tenant`**（用 `split_part` 把租户隔离下沉到库层）；
   - **§五 的三个部分索引**是否够（多一个索引 = 多一处写放大）；
   - **§7.2 的清理任务由谁跑**（定时任务 / 手动 / 运维脚本）—— ⚠️ **这是本稿唯一没定的**。
2. 确认后写 `04-api-contract.md`（端点、请求/响应、错误码）。
3. ⚠️ **迁移文件在 `04` 之后才写**（契约定了才知道有没有漏字段）。

> ⚠️ **本稿只定表结构与约束，不含实体/Mapper 代码**。
> 领域模型见 `02-domain-model.md`，实现结构见 `01-module-design.md`。
