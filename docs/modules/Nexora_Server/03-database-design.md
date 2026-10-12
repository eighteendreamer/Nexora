# Nexora_Server　M10　数据库设计

> 承接 `00-scope.md` / `01-module-design.md` / `02-domain-model.md`。
> 依据：§36（数据库总体分区）/ §56（数据隔离）/ §57（Secrets）/ §20（业务）。
> **Schema：`infra`**（**既有，不新建** —— 见 `00-scope` D2 的修正）。

---

## 一、迁移脚本

| 脚本 | 内容 |
|---|---|
| `V1000__server_identity.sql` | `server_group` / `server_tag` / `server_credential` / `server` / `server_tag_link` |
| `V1001__server_observation.sql` | `server_port` / `server_metric_sample` |
| `V1002__server_command_log.sql` | `server_command_log` |

> ✅ **2026-10-02 实现后回写**：本表原稿的 `V1000` 行**漏列了 `server_tag_link`**，
> 且三个脚本的名字与实现不一致（原写 `server_core` / 观察顺序不同）。
> **已按实际交付的文件名与表清单更正。**
> ⚠️ 这是「文档的**脚本清单**与**表清单**不一致」—— §二 的表清单是对的（8 张），
> §一 的脚本清单少了 1 张。**两张表在同一份文档里，仍然会脱节**。

目录：`backend/modules/Nexora_Server/src/main/resources/db/migration/infra/`

> ⚠️ **号段 V1000–V100x 是推断的**（`00-scope` D3）——
> 依据是既有 9 个模块无一例外遵守「每模块 ×100」（V100 / V200 / … / V900）。
> **实施文档与 AGENTS.md 都没有写这条规则。**
> 若号段冲突，Flyway **会直接报错**（不是静默），因此这个推断的风险是**可控的**。

**为什么拆成三个脚本而不是一个**：
`V1000` 是**领域核心**（4 张表，有状态机与不变式）；
`V1001` 是**观测数据**（只追加、可清理）；
`V1002` 是**审计性日志**（只追加、保留期不同）。
**三者的生命周期与保留策略都不同**，拆开让「回滚/重建其中一类」成为可能。

---

## 二、表清单（**8 张**）

| # | 表 | 类别 | 保留策略 |
|---|---|---|---|
| 1 | `infra.server_group` | 核心 | 永久 |
| 2 | `infra.server_tag` | 核心 | 永久 |
| 3 | `infra.server_tag_link` | 关联 | 随服务器 |
| 4 | `infra.server_credential` | 核心（**含密文**） | 永久 |
| 5 | `infra.server` | 核心 | 永久（软删除） |
| 6 | `infra.server_port` | 观测 | 整组替换 |
| 7 | `infra.server_metric_sample` | 观测 | **滚动 7 天** |
| 8 | `infra.server_command_log` | 日志 | **滚动 90 天** |
| — | ~~`infra.server_seq`~~ | ❌ **不建** —— 见 §3.8 | — |

> ⚠️ **`server_seq` 在清单里保留并划掉**（而不是删掉）：
> 下一位读者会看到「它被考虑过，结论是不需要」，而不是怀疑「是不是漏了」。
> **§20 的 22 项业务里没有任何一项提到「编码」** —— 服务器的标识就是它的名字。

---

## 三、DDL

### 3.1 `server_group`（平铺，**无层级**）

```sql
CREATE TABLE infra.server_group (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    name        varchar(64)  NOT NULL,
    description varchar(500),
    sort_order  int          NOT NULL DEFAULT 0,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT uk_server_group_name UNIQUE (tenant_id, name),
    -- ⚠️ 复合外键 (tenant_id, group_id) 的目标 —— 见 §五
    CONSTRAINT uk_server_group_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_server_group_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_group_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_server_group_name_length CHECK (char_length(name) <= 64),
    CONSTRAINT ck_server_group_version_non_negative CHECK (version >= 0)
);

COMMENT ON TABLE infra.server_group IS
    '服务器分组（平铺，无层级 —— 00-scope D5：层级会引入「移动子树」等一整类问题）';
```

> ⚠️ **没有 `parent_id`**（`00-scope` D5）。若将来确需层级，加列 + 路径是**加法**，不是重构。

### 3.2 `server_tag`

```sql
CREATE TABLE infra.server_tag (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    name        varchar(64)  NOT NULL,
    color       varchar(16),
    sort_order  int          NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),

    CONSTRAINT uk_server_tag_name UNIQUE (tenant_id, name),
    -- ⚠️ 复合外键 (tenant_id, tag_id) 的目标 —— 见 §五
    CONSTRAINT uk_server_tag_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_server_tag_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_tag_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_server_tag_name_length CHECK (char_length(name) <= 64),
    -- 颜色是 #RRGGBB 或 #RGB（与 M06 的 project_label 同形）
    CONSTRAINT ck_server_tag_color_format
        CHECK (color IS NULL OR color ~ '^#[0-9a-fA-F]{3}([0-9a-fA-F]{3})?$')
);

COMMENT ON TABLE infra.server_tag IS
    '服务器标签（独立于 M06 的 project_label —— 00-scope D6：服务器不属于任何项目）';
```

**服务器与标签的关联**：

```sql
CREATE TABLE infra.server_tag_link (
    tenant_id  bigint NOT NULL,
    server_id  bigint NOT NULL,
    tag_id     bigint NOT NULL,

    PRIMARY KEY (server_id, tag_id),
    CONSTRAINT fk_tag_link_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_tag_link_tag FOREIGN KEY (tenant_id, tag_id)
        REFERENCES infra.server_tag (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_tag_link_tenant_positive CHECK (tenant_id > 0)
);

CREATE INDEX idx_tag_link_tag ON infra.server_tag_link (tenant_id, tag_id);
```

> ⚠️ **复合外键 `(tenant_id, server_id)` 是必须的**：
> 单列外键 `(server_id)` 无法阻止「A 租户的关联行指向 B 租户的服务器」——
> 而那种坏数据**能存进去**，且查询时按 `tenant_id` 过滤**看不到它**，
> 表现为「关联表里有一批永远查不出来的行」（**静默的垃圾数据**）。
>
> 这与 M09 的 `test_case_tag` 是**同一形态**，但 M09 当时用的是单列外键 ——
> **M10 采用更严的写法**，理由见 §五。
>
> ⚠️ **`ON DELETE CASCADE` 在这里是对的**（与 `server_port` 同理）：
> 服务器被硬删（清理任务）时，关联行没有意义。
> **软删除不走 CASCADE**（`deleted_at` 是应用层的概念）——
> 因此「服务器被软删除后，它的标签关联仍在」，这是**刻意的**：
> 恢复服务器时标签应当还在。

### 3.3 ⚠️ `server_credential`（**含密文列**）

```sql
CREATE TABLE infra.server_credential (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    name             varchar(64)  NOT NULL,
    type             varchar(16)  NOT NULL,
    -- ⚠️ 密文：单一自包含串，格式见 §4
    encrypted_secret text         NOT NULL,
    -- 主密钥版本（由 SecretCipher 在加密时一并产出，**只有一个写入点**）
    key_version      varchar(16)  NOT NULL,
    -- 公钥指纹（仅 SSH_KEY；用于界面显示与去重）
    fingerprint      varchar(128),
    rotation_no      int          NOT NULL DEFAULT 0,
    status           varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       varchar(64),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       varchar(64),

    CONSTRAINT uk_server_credential_name UNIQUE (tenant_id, name),
    -- ⚠️ 复合外键 (tenant_id, credential_id) 的目标 —— 见 §五
    CONSTRAINT uk_server_credential_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_server_credential_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_credential_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_server_credential_name_length CHECK (char_length(name) <= 64),

    -- 只有两种类型（02-domain-model D1）
    CONSTRAINT ck_server_credential_type CHECK (type IN ('SSH_KEY', 'PASSWORD')),

    -- 两态（02-domain-model 3.3）
    CONSTRAINT ck_server_credential_status CHECK (status IN ('ACTIVE', 'RETIRED')),

    -- ⚠️ 密文非空且**不以明文开头**（防「忘了加密」）
    CONSTRAINT ck_server_credential_secret_not_blank
        CHECK (btrim(encrypted_secret) <> ''),
    CONSTRAINT ck_server_credential_secret_prefix
        CHECK (encrypted_secret LIKE 'v%:'),

    -- 只有 SSH_KEY 有指纹
    CONSTRAINT ck_server_credential_fingerprint_by_type
        CHECK ((type = 'SSH_KEY' AND fingerprint IS NOT NULL)
            OR (type = 'PASSWORD' AND fingerprint IS NULL)),

    CONSTRAINT ck_server_credential_rotation_non_negative CHECK (rotation_no >= 0),
    CONSTRAINT ck_server_credential_version_non_negative CHECK (version >= 0)
);

COMMENT ON COLUMN infra.server_credential.encrypted_secret IS
    '单一自包含密文，格式 v<keyVersion>:base64(nonce||ciphertext||tag)。'
    'nonce 12 字节（NIST SP 800-38D），CSPRNG 生成。'
    '**绝不解密到响应**（00-scope §2.2：不存在 > 置空）';
COMMENT ON COLUMN infra.server_credential.key_version IS
    '主密钥版本。由 SecretCipher.encrypt() 的返回值写入 —— **只有一个写入点**，'
    '因此与密文头里的版本不会分叉';
```

> ⚠️ **`ck_server_credential_secret_prefix`（密文必须以 `v<数字>:` 开头）是本表最重要的一条约束**：
> 它拦住「**忘了加密、把明文存进去了**」这类事故。
> 明文（SSH 私钥以 `-----BEGIN` 开头，密码是任意串）**不会**以 `v1:` 这种形式开头 ——
> 因此这条 CHECK 是一个**便宜的、库层的最后防线**。
>
> **为什么这类事故值得专门防**：它**不报错**，且只有等到有人 dump 数据库时才发现。
> 这与 M04 的「jsonb 列用 varchar 写 → 静默拒绝」是**同一类**：
> **库层约束是唯一不依赖应用代码正确性的防线。**

### 3.4 `server`

```sql
CREATE TABLE infra.server (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    name             varchar(128) NOT NULL,
    host             varchar(253) NOT NULL,
    port             int          NOT NULL DEFAULT 22,
    ssh_user         varchar(64)  NOT NULL,
    credential_id    bigint,
    group_id         bigint,
    environment      varchar(16)  NOT NULL DEFAULT 'DEV',
    description      varchar(2000),

    -- 在线状态（由心跳推导，**用户不可直接设置**）
    online_status    varchar(16)  NOT NULL DEFAULT 'UNKNOWN',
    last_seen_at     timestamptz,

    -- 主机密钥指纹（02-domain-model D3）
    host_key_algorithm varchar(64),
    host_key_sha256    varchar(64),
    host_key_first_seen_at timestamptz,

    -- OS / Kernel / IP / Hostname（jsonb，**必须专门测它** —— 00-scope §5 第 1 条）
    os_info          jsonb,

    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       varchar(64),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       varchar(64),
    deleted_at       timestamptz,
    deleted_by       varchar(64),

    CONSTRAINT uk_server_name UNIQUE (tenant_id, name),
    -- ⚠️ 复合外键 (tenant_id, server_id) 的目标（server_tag_link 用）—— 见 §五
    CONSTRAINT uk_server_tenant_id UNIQUE (tenant_id, id),
    -- ⚠️ 复合外键：单列外键无法阻止跨租户引用（§五）
    CONSTRAINT fk_server_group FOREIGN KEY (tenant_id, group_id)
        REFERENCES infra.server_group (tenant_id, id),
    CONSTRAINT fk_server_credential FOREIGN KEY (tenant_id, credential_id)
        REFERENCES infra.server_credential (tenant_id, id),

    CONSTRAINT ck_server_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_server_name_length CHECK (char_length(name) <= 128),

    -- host：IPv4 / IPv6 / 域名（与 HostAddress 值对象同规则）
    CONSTRAINT ck_server_host_not_blank CHECK (btrim(host) <> ''),
    CONSTRAINT ck_server_host_length CHECK (char_length(host) <= 253),

    CONSTRAINT ck_server_port_range CHECK (port BETWEEN 1 AND 65535),

    -- ⚠️ 用户名不以 '-' 开头（防 SSH 参数注入，02-domain-model D4）
    CONSTRAINT ck_server_ssh_user_not_blank CHECK (btrim(ssh_user) <> ''),
    CONSTRAINT ck_server_ssh_user_length CHECK (char_length(ssh_user) <= 64),
    CONSTRAINT ck_server_ssh_user_no_dash_prefix CHECK (ssh_user !~ '^-'),

    CONSTRAINT ck_server_environment CHECK (environment IN ('DEV', 'STAGING', 'PROD')),
    CONSTRAINT ck_server_online_status
        CHECK (online_status IN ('ONLINE', 'OFFLINE', 'UNKNOWN')),

    -- 指纹三元组：要么全有，要么全无
    CONSTRAINT ck_server_host_key_all_or_none CHECK (
        (host_key_algorithm IS NULL AND host_key_sha256 IS NULL
            AND host_key_first_seen_at IS NULL)
        OR (host_key_algorithm IS NOT NULL AND host_key_sha256 IS NOT NULL
            AND host_key_first_seen_at IS NOT NULL)),

    CONSTRAINT ck_server_version_non_negative CHECK (version >= 0)
);

CREATE INDEX idx_server_tenant ON infra.server (tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_server_group  ON infra.server (tenant_id, group_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_server_status ON infra.server (tenant_id, online_status) WHERE deleted_at IS NULL;
CREATE INDEX idx_server_credential ON infra.server (credential_id) WHERE deleted_at IS NULL;
```

> ⚠️ **`ck_server_host_key_all_or_none` 的用处**：三个字段分开写时，
> 「算法写了但哈希没写」是一个**部分状态** —— 它会让指纹校验逻辑拿到半个指纹。
> **约束把「三个字段是一体的」这件事写进了库层。**

> ⚠️ **`idx_server_credential` 是必需的**（不是优化）：
> `ServerCredential.retire()` 的前置条件是「**没有 ACTIVE 的服务器引用它**」——
> 那个判定要按 `credential_id` 查（`02-domain-model` §3.3）。

### 3.5 `server_port`（观测，整组替换）

```sql
CREATE TABLE infra.server_port (
    id          bigserial   PRIMARY KEY,
    tenant_id   bigint      NOT NULL,
    server_id   bigint      NOT NULL,
    port        int         NOT NULL,
    protocol    varchar(8)  NOT NULL DEFAULT 'tcp',
    bind_address varchar(64),
    process_name varchar(128),
    observed_at timestamptz NOT NULL,

    CONSTRAINT fk_server_port_server FOREIGN KEY (server_id)
        REFERENCES infra.server (id) ON DELETE CASCADE,
    CONSTRAINT uk_server_port UNIQUE (server_id, port, protocol),
    CONSTRAINT ck_server_port_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_port_range CHECK (port BETWEEN 1 AND 65535),
    CONSTRAINT ck_server_port_protocol CHECK (protocol IN ('tcp', 'udp'))
);
```

**为什么用 `ON DELETE CASCADE`**：端口是**观测结果**，
服务器没了它们就没有意义（与 M09 的步骤/附件同形）。

**为什么有 `uk_server_port`**：整组替换时，同一 `(server, port, protocol)` 只应有一行。
没有唯一约束的话，「替换」逻辑写错（变成追加）会让同一端口出现多行，
而**界面上看起来只是「端口列表变长了」**。

### 3.6 `server_metric_sample`（滚动 7 天）

```sql
CREATE TABLE infra.server_metric_sample (
    id          bigserial   PRIMARY KEY,
    tenant_id   bigint      NOT NULL,
    server_id   bigint      NOT NULL,
    sampled_at  timestamptz NOT NULL,

    -- 全部用可空的 numeric：**采集不到就是 NULL，不是 0**
    cpu_usage_pct     numeric(5,2),
    load1             numeric(8,2),
    load5             numeric(8,2),
    load15            numeric(8,2),
    mem_total_kb      bigint,
    mem_available_kb  bigint,
    swap_total_kb     bigint,
    swap_free_kb      bigint,
    disk_json         jsonb,     -- 每个挂载点一条（**用量**）
    net_json          jsonb,     -- 每个网卡一条（累计计数 + 累计包数，M12 算速率）
    uptime_seconds    bigint,
    -- ⚠️ V1004 新增（§22 的 IO / TCP / Process 三项；Packet 落在上面的 net_json 里）
    disk_io_json      jsonb,     -- 每个**设备**一条（/proc/diskstats 的累计扇区 × 512）
    tcp_established   integer,   -- 已建立（ESTAB）的 TCP 连接数
    proc_running      integer,   -- /proc/loadavg 第 4 字段的分子
    proc_total        integer,   -- 同字段的分母

    CONSTRAINT fk_metric_server FOREIGN KEY (server_id)
        REFERENCES infra.server (id) ON DELETE CASCADE,
    CONSTRAINT ck_metric_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_metric_cpu_range
        CHECK (cpu_usage_pct IS NULL OR cpu_usage_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_metric_mem_non_negative
        CHECK ((mem_total_kb IS NULL OR mem_total_kb >= 0)
           AND (mem_available_kb IS NULL OR mem_available_kb >= 0))
);

-- ⚠️ 唯一约束防「同一时刻采了两次」（心跳重试时会发生）
CREATE UNIQUE INDEX uk_metric_server_time
    ON infra.server_metric_sample (server_id, sampled_at);
CREATE INDEX idx_metric_tenant_time
    ON infra.server_metric_sample (tenant_id, sampled_at);
```

> ⚠️ **「采集不到就是 `NULL`，不是 `0`」是本表最重要的一条设计**：
> 若采集失败写 `0`，那么「CPU 0%」与「没采到」在库里**不可区分** ——
> 而 M12 画出来的曲线会把「没采到」画成「CPU 空闲」。
> **这正是 `02-domain-model` 里「未知 ≠ 否」的同一判据，落到库层。**

> ### ⚠️ V1004（2026-10-11）：补齐 §22 要求而本模块**未采**的四项
>
> §22 的「服务器监控」列了 **12 项**，而 §3.6 原本只覆盖 **8 项**。缺的四项与它们的来源：
>
> | §22 项 | 来源 | 代价 |
> |---|---|---|
> | **IO** | `disk_io_json`（`/proc/diskstats`，**每设备**一条累计扇区 × 512） | 脚本 +1 行 |
> | **Packet** | **落在既有的 `net_json` 里**（`/proc/net/dev` 同一行就有包数） | **0 行** —— 白捡的 |
> | **TCP**（连接数） | `tcp_established`（`ss -H -tn \| grep -c ESTAB`，无 `ss` 则退 `netstat`） | 脚本 +1 行 |
> | **Process** | `proc_running` / `proc_total`（`/proc/loadavg` **第 4 字段** `running/total`） | **0 行** —— 白捡的 |
>
> ⚠️ **四列的格式都是「实测」过的**（本机 Linux 容器）：`/proc/diskstats` 20 列、
> 设备名在 `[2]`、读扇区在 `[5]`、写扇区在 `[9]`；`/proc/loadavg` 第 4 字段是 `running/total`。
>
> ⚠️⚠️ **`disk_io_json` 与 `disk_json` 不是一回事**：前者是「设备的 IO 计数」，
> 后者是「挂载点的**用量**」。两者**无法一一对应**（挂载点 → 设备需要 `/proc/mounts`，
> 而它的格式随发行版变 —— 本模块刻意避开它），因此**各存一份**。
>
> #### 本次新增的四条约束（**都有反例用例**）
>
> | 约束 | 防什么 |
> |---|---|
> | `ck_metric_tcp_non_negative` / `ck_metric_proc_non_negative` | 负值（解析出错） |
> | ⚠️ `ck_metric_proc_running_le_total` | **「运行中 > 总数」** —— 它防的是「解析器把分子分母取反了」，而那种错误**不报错**，只会让 M12 画出一条**倒置**的曲线 |
> | ⚠️⚠️ `ck_metric_{disk,io,net}_is_array` | **三个 jsonb 列的<u>形状</u>** —— 它们是**跨模块契约**（M12 要 `jsonb_array_elements` 展开），而在此之前**一个断言都没有**（`Nexora_Monitor/00-scope.md` §八 第 6 条登记的缺口）。写成对象不会报错，只会让 M12 **静默返回空数组** |
>
> ⚠️ **全部约束都写成「NULL 时放行」** —— 因为 NULL 表示「采不到」，
> 而「采不到」不该被约束拦下（那会让整个样本插不进去）。

> ⚠️ **`uk_metric_server_time` 防的是心跳重试**：
> 采集任务重试时，同一 `sampled_at` 会插两次。
> 没有唯一约束的话，M12 的曲线会在那个时刻**多一个点**，
> 而「多了个点」在图上**几乎看不出来**（只是那一处略密）。

**清理策略**（应用层，每天一次）：

```sql
DELETE FROM infra.server_metric_sample
 WHERE sampled_at < now() - interval '7 days';
```

**为什么不用分区表**：§36 说「是否最终物理拆 Schema，由实际迁移成本决定」——
同一精神适用于分区。**7 天 × 每服务器每分钟 1 条**：
100 台服务器 = 100 × 60 × 24 × 7 ≈ **100 万行**。
这个量级**不需要分区**（PG 在千万行级仍可轻松按索引扫）。
**登记为「量级上来后再分区」**，而不是提前做。

### 3.7 `server_command_log`（滚动 90 天）

```sql
CREATE TABLE infra.server_command_log (
    id            bigserial   PRIMARY KEY,
    tenant_id     bigint      NOT NULL,
    server_id     bigint      NOT NULL,
    -- ⚠️ 命令的 SHA-256（可比对：同一命令两次执行哈希相同）
    command_sha256 char(64)   NOT NULL,
    -- ⚠️ 脱敏摘要（前 32 字符 + 疑似凭据替换为 ***）
    command_digest varchar(128) NOT NULL,
    exit_code     int,
    duration_ms   int,
    output_bytes  int,
    truncated     boolean     NOT NULL DEFAULT false,
    denied        boolean     NOT NULL DEFAULT false,
    denied_rule   varchar(64),
    executed_by   varchar(64) NOT NULL,
    executed_at   timestamptz NOT NULL,

    CONSTRAINT fk_command_log_server FOREIGN KEY (server_id)
        REFERENCES infra.server (id) ON DELETE CASCADE,
    CONSTRAINT ck_command_log_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_command_log_duration_non_negative
        CHECK (duration_ms IS NULL OR duration_ms >= 0),
    -- 被拒绝的命令没有退出码与耗时
    CONSTRAINT ck_command_log_denied_shape CHECK (
        (denied = false AND exit_code IS NOT NULL)
        OR (denied = true AND exit_code IS NULL AND denied_rule IS NOT NULL))
);

CREATE INDEX idx_command_log_server_time
    ON infra.server_command_log (tenant_id, server_id, executed_at DESC);
```

> ⚠️ **`command_sha256` 存 `char(64)` 而不是 `varchar`**：
> SHA-256 的十六进制表示**恒为 64 字符**，用定长类型表达「长度是固定的」这件事。
> （用 `varchar(64)` 会让「长度 63」成为可能，而它只能是数据损坏。）

> ⚠️ **`ck_command_log_denied_shape`**：
> 「被拒绝」与「执行了但有退出码」是**互斥的两种记录**。
> 不约束的话，一条「被拒绝且退出码为 0」的记录会存在 ——
> 而它在审计里**无法解释**（既然拒绝了，哪来的退出码？）。

### 3.8 `server_seq`

**M10 是否需要编码序列？** §20 **没有**列「服务器编码」（不像 M07 的 `REQ000042` /
M08 的 `TASK000001` / M09 的 `TC000001`）。

**结论：不需要 `server_seq` 表。**

> ⚠️ **本表在 §二 的表清单里列了，但这里明确说明「不建」** ——
> 保留在清单里并划掉，比悄悄删掉好：**下一位读者会看到「它被考虑过，结论是不需要」**，
> 而不是怀疑「是不是漏了」。
>
> **依据**：§20 的 22 项业务里**没有任何一项提到「编码」**。
> 服务器的标识就是它的名字（租户内唯一）——
> **名字对运维人员比编码更有用**（`prod-web-01` vs `SRV000042`）。

---

## 四、密文列的格式（**本表最需要说清的一处**）

### 4.1 格式

```
v<keyVersion>:<base64(nonce || ciphertext || tag)>
```

| 部分 | 长度 | 说明 |
|---|---|---|
| `v<keyVersion>:` | 2–6 字符 | 自描述前缀，如 `v1:` |
| `nonce` | **12 字节** | **NIST SP 800-38D 的推荐值**；`SecureRandom` 生成 |
| `ciphertext` | 与明文等长 | AES-256-GCM |
| `tag` | **16 字节** | GCM 认证标签 |

**例**：`v1:3q2+7wAAAAAAAAAAAAAAAAA...`（Base64）

### 4.2 ⚠️ 为什么是**单一自包含串**而不是三列（nonce / ct / tag）

| 方案 | 判断 |
|---|---|
| **单一串**（采用） | ✅ 三者**不可能被分开写** —— 「忘了存 nonce」在结构上不可能 |
| 三列 | ❌ 需要保证三列**始终一起读写**；而「nonce 列写了、tag 列忘了」是一个**能存进去的坏状态** |

> **依据（OWASP Cryptographic Storage Cheat Sheet）**：
> 「nonce 和 tag **不是机密**，可安全地与密文一起存储；
> 封装成单块能**减少「忘记存某一部分」的错误**，也便于整体版本化。」
> 且 OWASP 明确指出 IV 的生成「**应由库自动处理**」，不应手写拼接逻辑。

### 4.3 ⚠️ nonce **绝不可重用**（这是 GCM 的致命陷阱）

GCM = CTR 模式 + GMAC 认证。**同一密钥下重用 nonce 会导致**：
1. **认证密钥 H 暴露** → 攻击者可**伪造任意消息的 tag**；
2. 两条明文**异或泄露**。

**因此**：
- nonce **必须**用 `java.security.SecureRandom` 生成
  （OWASP 明确点名：Java 中**禁用** `Math.random()` / `java.util.Random` / `ThreadLocalRandom`）；
- **12 字节随机 nonce** 在「同一密钥下加密 2^32 次」时碰撞概率仍可忽略
  （凭据表**远不到**这个量级）；
- **不做 nonce 计数器**（计数器需要持久化状态，而随机 12 字节已足够）。

### 4.4 主密钥与密文**分离存储**（OWASP 的硬要求）

> OWASP 原文：「**Where possible, encryption keys should be stored in a separate
> location from encrypted data**… if the data is stored in a database,
> the keys should be stored in the filesystem.」

**本设计的落点**：
- 密文在 `infra.server_credential.encrypted_secret`（**数据库**）；
- 主密钥在**环境变量** `NEXORA_SECRET_MASTER_KEY`（**不在数据库**）。

> ⚠️ **这一条在 `00-scope` §2.5 已经定过，此处是它的库层依据** ——
> **两条独立的来源得出同一结论**，这不是重复，是**交叉验证**。

### 4.5 密钥轮换的库层支持

OWASP 明确：「**为每条目标记加密它所用的密钥 ID**，并保留多个密钥以便解密旧数据」。

**本设计的落点**：
- 密文头 `v1:` 自带版本；
- `key_version` 列**冗余存一份**（便于运维查「哪些行还用旧密钥」）；
- **只有一个写入点**：`SecretCipher.encrypt()` 返回 `{blob, keyVersion}`，
  仓储**同时写这两处**。

> ⚠️ **为什么允许这处冗余**（与「同一事实两份来源」的禁令看似冲突）：
> 禁令针对的是**两个各自演进的实现**。
> 这里是**同一个返回值写两处** —— 它们**不可能分叉**，
> 因为分叉需要有人绕过 `encrypt()` 去写 `key_version`，而那需要**手工拼 SQL**。
> **判据：冗余是否安全，取决于「有没有第二个写入点」。**

---

## 五、数据隔离（§56）

**所有表都有 `tenant_id NOT NULL` + `CHECK (tenant_id > 0)`** ——
**没有默认值 0**（与 M01–M09 一致）。

**所有查询都必须带 `tenant_id`**：由 `ServerQuery`（值对象）承载，
**不做成实例字段**（MEMORY §2.8：单例 bean 持有每次请求都不同的字段 → 跨租户读到别人的数据）。

**跨租户外键**：`server.group_id → server_group.id` 与
`server.credential_id → server_credential.id` **都是同租户内的引用**，
但**库层的外键不校验租户**（PostgreSQL 的外键不支持带条件的引用）。
**因此租户一致性由应用层保证** —— 这是一处**必须写进测试的约束**（`09-test-plan.md`）。

> ⚠️ **为什么不加 `(tenant_id, group_id)` 复合外键**：
> 那需要 `server_group` 上有 `(tenant_id, id)` 的唯一约束 ——
> 可以加，但会让外键数量翻倍且 `id` 已是主键（唯一）。
> **取舍**：本模块**采用复合外键**（更安全），因为「跨租户引用」是一个**静默**的缺陷
> （数据能存进去，只有查询时才隔离，而查询是按 tenant 过滤的 → **引用悬空且不报错**）。

**最终采用**：复合外键 `(tenant_id, group_id)` / `(tenant_id, credential_id)` /
`(tenant_id, server_id)` / `(tenant_id, tag_id)`，并在被引用表上补
`UNIQUE (tenant_id, id)`（**已并入 §三的 DDL**）。

> ⚠️ **`UNIQUE (tenant_id, id)` 看似冗余**（`id` 已是主键，本就唯一）——
> 但 PostgreSQL 的复合外键**要求目标列上有唯一约束**，
> 且它**必须显式存在**（不能只靠主键）。因此这 4 条约束是**复合外键的必要条件**。
---

## 六、索引清单与理由

| 索引 | 服务什么查询 | 不建会怎样 |
|---|---|---|
| `uk_server_name` | 名称唯一 + 按名查 | 重名能存进去 |
| `idx_server_tenant` | 列表 | 全表扫 |
| `idx_server_group` | 按组筛 | 全表扫 |
| `idx_server_status` | 按在线状态筛 | 全表扫 |
| **`idx_server_credential`** | **凭据退役的前置检查** | **退役检查退化为全表扫**，且**逻辑仍正确** —— 因此漏建它**不会报错**，只是慢 |
| `uk_metric_server_time` | 防重复采样 | 曲线多出重复点 |
| `idx_metric_tenant_time` | M12 的时间范围查询 | 全表扫 |
| `idx_command_log_server_time` | 命令历史 | 全表扫 |

> ⚠️ **`idx_server_credential` 是「漏了不会报错」的那一类** ——
> 它的缺失只表现为慢，而慢在小数据量下**完全看不出来**。
> 因此 `09-test-plan.md` 的守卫测试**应当断言这个索引存在**（查 `pg_indexes`）。

---

## 七、需同步修改的其它模块（**本稿更新**）

| # | 文件 | 改什么 |
|---|---|---|
| ~~1~~ | ~~`V1__init_schemas.sql`~~ | ❌ **不需要** —— `infra` 已存在（`00-scope` D2 的修正） |
| 2 | `Nexora_Core` | 新增 `com.nexora.core.security.secret` 包 |
| 3 | `Nexora_App/application.yml` | `NEXORA_SECRET_MASTER_KEY` 必需性 |
| 4 | `IamPermissionCatalog` | `server:*` 权限点（四处） |
| 5 | `docs/PROGRESS.md` | M10 章节 |

---

## 八、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–3 | `00` / `01` / `02` | ✅ |
| 4 | `03-database-design.md` | ✅ **本稿** |
| 5 | `04-api-contract.md` | ⬜（端点清单 + `ServerTransport` 的 DTO + 终端的 WS 协议） |
| 6–10 | `05`–`09` | ⬜ |

### 8.1 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **不建 `server_seq`**（§20 无「编码」要求） | 采用 |
| 2 | **复合外键 `(tenant_id, group_id)`**（比单列外键更严） | 采用 |
| 3 | **指标样本表不分区**（100 万行量级） | 采用，量级上来后再分区 |
| 4 | **命令日志保留 90 天**（指标 7 天、命令 90 天） | ✅ **已落地（2026-10-12，M13 前置）**：`ServerHousekeepingTask`（`application` 包）把两个 `deleteOlderThan` **接上调度**（`fixedDelay` 每天一次，首延迟 150s）；保留期走 Spring 属性可调（`nexora.server.housekeeping.*`），**危险值 ≤ 0 夹回默认 + WARN**；两个清理**独立容错**、不写审计。⚠️ 背景：两个 `deleteOlderThan` 交付时**从未被调用**（M12 发现）——不清理 = 无界增长，M13 的采集让它成为**运行前提** |
