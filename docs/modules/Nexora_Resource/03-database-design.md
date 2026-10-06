# Nexora_Resource　M11　数据库设计

> 承接前三份。本稿定**表结构、约束、索引、迁移脚本**。
> 依据：§36（数据库总体分区）/ §37 / §4 / `00-scope.md`（schema = `infra`）/ `02-domain-model.md`。

---

## 一、迁移脚本与版本号

| 文件 | 内容 |
|---|---|
| `V1100__resource_inventory.sql` | `resource_application` + 6 类资源的**当前状态**表 |
| `V1101__discovery_run.sql` | `discovery_run` + `discovery_run_command` + `discovery_change` |

**版本号 `V11xx` 的依据**：全仓的编号约定是**每模块一段 100**
（实测：M01 `V1xx` / M02 `V2xx` / … / M09 `V9xx` / **M10 `V10xx`**）→ **M11 用 `V11xx`**。

### 1.1 ⚠️ **不修改任何已应用的迁移**

| 文件 | 动不动 |
|---|---|
| `V1__init_schemas.sql` | ❌ **绝不修改**。它的第 18 行**本就写明** `infra` 覆盖 M10/M11/M17 —— 无需改它 |
| M10 的 `V1000`–`V1003` | ❌ 不动 |
| 其它模块的迁移 | ❌ 不动 |

> ⚠️ 修改已应用的迁移会**破坏 Flyway 校验和**，导致应用启动直接失败。
> **迁移目录下只有「新增」这一个动作**（M07 的 V701、M09、M10 的 V1003 都踩过这条）。

### 1.2 ⚠️ `flyway.locations` **不需要改**

实测 `application.yml` 的配置是 `classpath:db/migration`（**根路径**），
各模块把自己的迁移放在 `db/migration/<模块名>/` 子目录里，**被自动扫描到**。
因此 M11 **不改 `application.yml`**。

---

## 二、⚠️ 先复用 M10 已建立的四条约定

**这些不是我的发明，是 M10 的迁移里已经在用的**（实测 `V1000`–`V1002`）：

| # | 约定 | M10 的实例 | 为什么 M11 必须沿用 |
|---|---|---|---|
| 1 | **每张表都有 `CONSTRAINT uk_<表>_tenant_id UNIQUE (tenant_id, id)`** | `uk_server_tenant_id` | ⚠️ **它是复合外键的目标**。没有它，子表**无法**用 `FOREIGN KEY (tenant_id, parent_id)` 强制**租户一致** |
| 2 | **子表用复合外键**：`FOREIGN KEY (tenant_id, server_id) REFERENCES infra.server (tenant_id, id)` | `fk_server_port_server` | 单列外键 `FOREIGN KEY (server_id)` **拦不住跨租户**：租户 A 的资源可以指向租户 B 的服务器，**且不报错** |
| 3 | **软删除用部分索引**：`CREATE INDEX … WHERE deleted_at IS NULL` | `idx_server_tenant` | 全表索引会把已删除的行也放进去，浪费空间且让「查活的」用不上索引 |
| 4 | **CHECK 用正则 `~ '^…'` 而不是 `LIKE`** | V1003 修正后的 `~ '^v[0-9]+:'` | ⚠️ **M10 的 V1000 用 `LIKE 'v%:'` 写错过** —— `LIKE` 是**整串匹配**，`'v%:'` 要求「以冒号结尾」，导致**任何凭据都插不进去**。**本模块一律用 `~`** |

> ⚠️ **第 2 条是本模块最要紧的一条**：
> M11 的资源**全部挂在某台服务器下**，而服务器属于某个租户。
> 若只用单列外键，「租户 A 的容器指向租户 B 的服务器」是**可以插入**的 ——
> 而它会在**跨租户查询**时表现为「看到了别人的数据」，**且不报错**。

---

## 三、表结构

### 3.1 `resource_application`（应用 —— **本模块唯一的真聚合**）

```sql
CREATE TABLE infra.resource_application (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    server_id    bigint       NOT NULL,

    -- 应用的身份（02-domain-model §3.2）：compose:<项目名> 或 container:<容器名>
    app_key      varchar(320) NOT NULL,
    display_name varchar(320) NOT NULL,

    -- ⚠️⚠️ **只有「用户的决定」落库**（02-domain-model §3.1）
    --     project_id 非空 ⟺ 用户确认过关联。
    --     「平台的建议」**不落库**（读接口用 M06 的 visibleProjects 现算）——
    --     因此**不需要** link_source 标志位，也不需要「建议」的字段。
    project_id   bigint,                    -- 可为 NULL（未关联）
    confirmed_by varchar(64),               -- 谁确认的（审计用）
    confirmed_at timestamptz,               -- 什么时候确认的

    version      bigint       NOT NULL DEFAULT 0,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    updated_by   varchar(64),

    CONSTRAINT fk_resource_app_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_app_key UNIQUE (server_id, app_key),
    CONSTRAINT uk_resource_app_tenant_id UNIQUE (tenant_id, id),

    -- ⚠️⚠️ 不变式 3（02-domain-model §八）：
    --     「确认了但没选项目」与「选了项目但没确认」都是自相矛盾的。
    --     ⚠️ 本约束**取代**了初稿的 ck_resource_app_link_shape
    --     （那条约束基于已推翻的 link_source 设计）。
    CONSTRAINT ck_resource_app_link_shape
        CHECK ((project_id IS NULL) = (confirmed_at IS NULL))
);

CREATE INDEX idx_resource_app_tenant_server
    ON infra.resource_application (tenant_id, server_id);
CREATE INDEX idx_resource_app_project
    ON infra.resource_application (tenant_id, project_id) WHERE project_id IS NOT NULL;
```

#### ⚠️ 三个必须写清的点

| # | 点 | 说明 |
|---|---|---|
| 0 | **`project_id` 非空 ⟺ `confirmed_at` 非空** | 见 `02-domain-model` §3.1 —— 「建议」不落库，因此这里**只有用户的决定** |
| 1 | **`project_id` 刻意<u>不建外键** | ⚠️ **依据是 M09 的先例，而且它比本模块更强**：M09 的 `project.test_project.project_id` **与 M06 的表在同一个 `project` schema 里**，**仍然没有建外键**（实测 `V900__test_container_tables.sql`：全文只有两条 `FOREIGN KEY`，都不是指向 M06 的 `project` 表）。<br>**因此「不建外键」的理由不是「跨 schema 麻烦」，而是「模块边界」** —— 建了 FK 会让「M06 改表结构 / 数据迁移」变成 **M11 的启动失败**，而 M11 只是**读一个 id** 而已。<br>M11 这一处还多一层：它是**跨 schema**（`infra` → `project`），跨 schema 外键会让两个模块的迁移**互相依赖** |
| 2 | **`ON DELETE CASCADE`** | 服务器被**物理删除**时，它的资源记录应一并消失。⚠️ 但 M10 的删除是**软删除** —— 因此这条 CASCADE **实际很少触发**；它防的是「有人手工 `DELETE` 服务器」 |
| 3 | **`app_key` 长度 320** | `compose:` (8) + 项目名（Docker 限制 ≤ 63）+ `container:` (10) + 容器名（≤ 255）→ 265 是上界，取 320 留余量 |

### 3.2 `resource_container`

```sql
CREATE TABLE infra.resource_container (
    id                 bigserial    PRIMARY KEY,
    tenant_id          bigint       NOT NULL,
    server_id          bigint       NOT NULL,
    application_id     bigint,                    -- 可空（还没归到任何应用）

    container_id       varchar(64)  NOT NULL,     -- ⚠️ 64 位十六进制（自然键）
    name               varchar(255) NOT NULL,
    image_ref          varchar(512) NOT NULL,
    state              varchar(16)  NOT NULL,     -- running/exited/created/paused/restarting/dead
    status_text        varchar(255),              -- 人读（「Up 2 days」）—— **只展示，不进差异判定**

    compose_project    varchar(255),
    compose_service    varchar(255),
    compose_working_dir varchar(1024),

    -- ⚠️ {{.Ports}} 的解析结果（02-domain-model §5.5）
    --    存 JSON 数组：[{hostIp,hostPort,containerPort,protocol}]
    --    为什么用 jsonb 而不是子表：它**不参与任何查询条件**，只随容器一起展示
    published_ports    jsonb,

    discovered_at      timestamptz  NOT NULL,

    CONSTRAINT fk_resource_container_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_resource_container_app FOREIGN KEY (tenant_id, application_id)
        REFERENCES infra.resource_application (tenant_id, id) ON DELETE SET NULL,

    -- ⚠️ 自然键（00-scope D4）：容器 id 而非名字 —— 重建会换 id，而那是「新容器」
    CONSTRAINT uk_resource_container UNIQUE (server_id, container_id),
    CONSTRAINT uk_resource_container_tenant_id UNIQUE (tenant_id, id),

    -- ⚠️ 用**正则**（M10 V1003 的教训），且**强制 64 位** ——
    --     不加 --no-trunc 时 docker 给 12 位，而 12 位**不保证唯一**
    CONSTRAINT ck_resource_container_id_format
        CHECK (container_id ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_resource_container_state
        CHECK (state IN ('running','exited','created','paused','restarting','dead','removing'))
);

CREATE INDEX idx_resource_container_server ON infra.resource_container (tenant_id, server_id);
CREATE INDEX idx_resource_container_app ON infra.resource_container (tenant_id, application_id);
CREATE INDEX idx_resource_container_state ON infra.resource_container (tenant_id, server_id, state);
```

> ⚠️ **`fk_resource_container_app` 的 `ON DELETE SET NULL` 是刻意的**：
> 应用被删时，容器**不该跟着消失**（容器在机器上**还跑着**）——
> 它只是**失去归属**，下一次发现会重新建应用。
> **对比**：服务器删了容器要 CASCADE（机器都没了，资源记录无意义）。

### 3.3 `resource_image`

```sql
CREATE TABLE infra.resource_image (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    server_id    bigint       NOT NULL,

    image_id     varchar(80)  NOT NULL,     -- ⚠️ 'sha256:' + 64 位（实测带前缀）
    repository   varchar(512) NOT NULL,
    tag          varchar(128) NOT NULL,     -- 无 tag 时用 '<none>'

    -- ⚠️ 原样存**不解析**（02-domain-model §5.2）：
    --     Docker 有 Size / SharedSize / UniqueSize 三列，语义本身有歧义
    size_text    varchar(64),
    created_text varchar(64),               -- ⚠️ 人读相对时间（「2 weeks ago」）—— **不进差异判定**

    discovered_at timestamptz NOT NULL,

    CONSTRAINT fk_resource_image_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_image UNIQUE (server_id, image_id, tag),
    CONSTRAINT uk_resource_image_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_resource_image_id_format CHECK (image_id ~ '^sha256:[0-9a-f]{64}$')
);

CREATE INDEX idx_resource_image_server ON infra.resource_image (tenant_id, server_id);
CREATE INDEX idx_resource_image_repo ON infra.resource_image (tenant_id, repository);
```

> ⚠️ **自然键是 `(image_id, tag)` 而不是 `image_id`**：
> 同一个镜像可以有多个 tag（`grafana/grafana:latest` 与 `grafana/grafana:11.0` 可能指向同一个 `sha256:`）。
> 只用 `image_id` 做键会把两个 tag **合并成一条**，而用户在界面上看到的是两个。

### 3.4 `resource_volume` / `resource_network`

```sql
CREATE TABLE infra.resource_volume (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,
    name          varchar(255) NOT NULL,
    driver        varchar(64),
    scope         varchar(32),
    mountpoint    varchar(1024),
    discovered_at timestamptz  NOT NULL,

    CONSTRAINT fk_resource_volume_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_volume UNIQUE (server_id, name),
    CONSTRAINT uk_resource_volume_tenant_id UNIQUE (tenant_id, id)
);

CREATE TABLE infra.resource_network (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,
    network_id    varchar(64),              -- ⚠️ 命令里要加 --no-trunc 才有完整值
    name          varchar(255) NOT NULL,
    driver        varchar(64),
    scope         varchar(32),
    internal      boolean      NOT NULL DEFAULT false,
    discovered_at timestamptz  NOT NULL,

    CONSTRAINT fk_resource_network_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_network UNIQUE (server_id, name),
    CONSTRAINT uk_resource_network_tenant_id UNIQUE (tenant_id, id)
);
```

> ⚠️ **网络的自然键是 `name` 而不是 `network_id`**：
> 实测 `docker network ls` 的 `ID` 在不加 `--no-trunc` 时是 **12 位**，
> 而 `name` 在 Docker 里**保证唯一**（且人可读，审计里看得懂）。
> **`network_id` 仍然存**（展示用），但**不做键**。

### 3.5 `resource_compose_project`

```sql
CREATE TABLE infra.resource_compose_project (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,

    name          varchar(255) NOT NULL,
    status        varchar(32)  NOT NULL,     -- ⚠️ 'running' / 'exited(1)' —— 是**带退出码的串**
    -- ⚠️ 实测：多个 compose 文件时是**逗号拼接的串**（02-domain-model §5）
    --     存成 jsonb 数组，避免「按逗号切」把含逗号的路径切坏
    config_files  jsonb,

    discovered_at timestamptz  NOT NULL,

    CONSTRAINT fk_resource_compose_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_compose UNIQUE (server_id, name),
    CONSTRAINT uk_resource_compose_tenant_id UNIQUE (tenant_id, id)
);
```

> ⚠️ **`config_files` 用 jsonb 数组而不是 varchar**：
> 实测它的原始形态是**逗号拼接的串**（`docker compose ls --format json` 的 `ConfigFiles`）。
> 若原样存字符串，前端要「按逗号切」才能显示多个文件 ——
> **而路径可以含逗号**。存成数组是**把「已经解析好的结构」交出去**。

### 3.6 `resource_nginx_site`

```sql
CREATE TABLE infra.resource_nginx_site (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    server_id      bigint       NOT NULL,

    -- ⚠️ 自然键是「server_name 组合 + listen 组合」，是**变长列表的组合**：
    --     不能直接做唯一约束（btree 有 ~2704 字节上限，
    --     而一个 server 块可以有很多 server_name）。
    --     因此存一个**确定性计算的** site_key（见下）。
    site_key       varchar(64)  NOT NULL,

    server_names   jsonb        NOT NULL,   -- 数组；可为 ['_']（catch-all）
    listen_ports   jsonb        NOT NULL,   -- 数组：[{port,ssl,defaultServer}]
    config_file    varchar(1024),
    root_path      varchar(1024),
    proxy_passes   jsonb,                   -- 数组：上游地址

    discovered_at  timestamptz  NOT NULL,

    CONSTRAINT fk_resource_nginx_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_nginx_site UNIQUE (server_id, site_key),
    CONSTRAINT uk_resource_nginx_site_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_resource_nginx_site_key CHECK (site_key ~ '^[0-9a-f]{64}$')
);
```

#### ⚠️ `site_key` 是什么，以及为什么用哈希

**`site_key = sha256(排序后的 server_names 用 \n 连接 + "||" + 排序后的 listen 端口用 \n 连接)`**
（十六进制小写，64 字符）。

**为什么不用「拼接后的文本」做键**：

| 方案 | 问题 |
|---|---|
| `UNIQUE (server_id, server_names, listen_ports)` | `jsonb` 可以做唯一约束，但**比较的是 jsonb 的相等** —— 数组顺序不同就**不相等**（`["a","b"] ≠ ["b","a"]`）。而 `nginx -T` 里 `server_name` 的顺序**是无意义的**（Docker/Nginx 不保证） |
| 存拼接后的文本 | 一个 `server` 块可以有**几十个** `server_name`，拼起来可能**超过 btree 索引的 ~2704 字节上限** → 插入失败 |
| **存确定性哈希**（采用） | 固定 64 字符，与列表长度无关；且**排序后**再哈希，让顺序不影响相等性 |

> ⚠️ **哈希的代价如实写明**：键**不可读** —— 排查时无法从 `site_key` 看出是哪个站点。
> **缓解**：`server_names` / `listen_ports` 都存着，**查询与展示都走它们**，`site_key` 只做唯一约束。
> 这是「唯一性」与「可读性」的取舍 —— 这里选唯一性，因为可读性由另外两列提供了。

### 3.7 `discovery_run`（发现轮次）

```sql
CREATE TABLE infra.discovery_run (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    server_id      bigint       NOT NULL,

    status         varchar(16)  NOT NULL,    -- RUNNING / SUCCEEDED / PARTIAL / FAILED
    started_at     timestamptz  NOT NULL DEFAULT now(),
    finished_at    timestamptz,
    trigger_source varchar(16)  NOT NULL,    -- MANUAL / SCHEDULED

    -- 各资源的数量（审计载荷用 —— 01-module-design D9：审计只记数量，不记清单）
    container_count     int NOT NULL DEFAULT 0,
    image_count         int NOT NULL DEFAULT 0,
    volume_count        int NOT NULL DEFAULT 0,
    network_count       int NOT NULL DEFAULT 0,
    compose_count       int NOT NULL DEFAULT 0,
    nginx_site_count    int NOT NULL DEFAULT 0,

    triggered_by   varchar(64)  NOT NULL,

    CONSTRAINT fk_discovery_run_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_discovery_run_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_discovery_run_status
        CHECK (status IN ('RUNNING','SUCCEEDED','PARTIAL','FAILED')),
    CONSTRAINT ck_discovery_run_trigger
        CHECK (trigger_source IN ('MANUAL','SCHEDULED')),
    -- 终态必须有结束时间；RUNNING 必须没有
    CONSTRAINT ck_discovery_run_finished_shape
        CHECK ((status = 'RUNNING' AND finished_at IS NULL)
            OR (status <> 'RUNNING' AND finished_at IS NOT NULL))
);

-- ⚠️⚠️ 01-module-design D8 的**数据库层**：同一台服务器同时只能有一个 RUNNING 轮次
CREATE UNIQUE INDEX uk_discovery_run_running
    ON infra.discovery_run (tenant_id, server_id) WHERE status = 'RUNNING';

CREATE INDEX idx_discovery_run_server_time
    ON infra.discovery_run (tenant_id, server_id, started_at DESC);
```

> ⚠️ **`uk_discovery_run_running` 是本模块唯一一个「部分唯一索引用于业务约束」的地方**：
> 它守的是「并发发现」。**只有应用层检查 = 偶发重复发现；
> 只有这个索引 = 用户看到 500 而不是 409** —— 因此两层都要（`01-module-design` D8）。

### 3.8 `discovery_run_command`（每条命令的结果）

```sql
CREATE TABLE infra.discovery_run_command (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    run_id        bigint       NOT NULL,

    command_key   varchar(32)  NOT NULL,   -- CONTAINERS/IMAGES/VOLUMES/NETWORKS/COMPOSE/NGINX/SERVICES/PORTS/PROCESSES
    status        varchar(16)  NOT NULL,   -- OK / FAILED / UNPARSEABLE / SKIPPED
    exit_code     int,                     -- 未执行时为 NULL
    failure_kind  varchar(32),             -- NOT_INSTALLED / PERMISSION_DENIED / DAEMON_NOT_RUNNING / TIMEOUT / OTHER
    item_count    int          NOT NULL DEFAULT 0,
    duration_ms   int,
    -- ⚠️ stderr 的**截断摘要**（前 500 字符）—— 用于排查「为什么这条失败了」。
    --     它可能含路径，但**不含用户凭据**（这些命令都不带凭据）
    stderr_excerpt varchar(500),

    CONSTRAINT fk_run_command_run FOREIGN KEY (tenant_id, run_id)
        REFERENCES infra.discovery_run (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_run_command UNIQUE (run_id, command_key),
    CONSTRAINT uk_run_command_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_run_command_status
        CHECK (status IN ('OK','FAILED','UNPARSEABLE','SKIPPED')),
    -- ⚠️ SKIPPED 必须没有退出码（它**没被执行过** —— 02-domain-model §4.3）
    CONSTRAINT ck_run_command_skipped_shape
        CHECK (NOT (status = 'SKIPPED' AND exit_code IS NOT NULL)),
    -- ⚠️ OK 必须有退出码 0（解析成功的前提是命令成功）
    CONSTRAINT ck_run_command_ok_shape
        CHECK (NOT (status = 'OK' AND (exit_code IS NULL OR exit_code <> 0)))
);
```

> ⚠️ **两条形状约束都是「不报错的那类缺陷」的防线**：
> `SKIPPED` 带退出码意味着「没执行却记了退出码」——
> 而这会让界面显示「失败（退出码 1）」，**看起来像执行过**。
> `OK` 但退出码非 0 意味着「命令失败但被当成成功」——
> 而它会产出**空资源列表**，用户以为「机器上什么都没有」。

### 3.9 `discovery_change`（差异）

```sql
CREATE TABLE infra.discovery_change (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    run_id        bigint       NOT NULL,
    server_id     bigint       NOT NULL,

    resource_type varchar(32)  NOT NULL,   -- CONTAINER/IMAGE/VOLUME/NETWORK/COMPOSE/NGINX_SITE
    change_type   varchar(16)  NOT NULL,   -- ADDED / REMOVED / CHANGED
    natural_key   varchar(512) NOT NULL,   -- 该资源的自然键（拼成一个串）
    display_name  varchar(512) NOT NULL,   -- 给人看的名字
    changed_fields jsonb,                  -- CHANGED 时：{字段: {from, to}}

    created_at    timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT fk_change_run FOREIGN KEY (tenant_id, run_id)
        REFERENCES infra.discovery_run (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_change_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_change_run_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_change_type CHECK (change_type IN ('ADDED','REMOVED','CHANGED')),
    CONSTRAINT ck_change_resource_type
        CHECK (resource_type IN ('CONTAINER','IMAGE','VOLUME','NETWORK','COMPOSE','NGINX_SITE')),
    -- ⚠️ CHANGED 必须有 changed_fields；ADDED / REMOVED 必须没有
    CONSTRAINT ck_change_fields_shape CHECK (
        (change_type = 'CHANGED' AND changed_fields IS NOT NULL)
     OR (change_type <> 'CHANGED' AND changed_fields IS NULL)
    )
);

CREATE INDEX idx_change_run ON infra.discovery_change (tenant_id, run_id);
```

> ⚠️ **`uk_change_*` 里没有「同一轮次内同一个自然键只能有一条差异」的约束** ——
> 因为**它本来就该只有一条**（自然键在轮次内唯一）。
> 加一条 `UNIQUE (run_id, resource_type, natural_key)` 是**廉价的保险**：

```sql
ALTER TABLE infra.discovery_change
    ADD CONSTRAINT uk_change_run_resource UNIQUE (run_id, resource_type, natural_key);
```

> **为什么值得加**：若差异计算有 bug（同一个资源产出两条 `ADDED`），
> 用户会在界面上看到**同一个容器出现两次** —— 而那看起来像「有两个同名容器」。

---

## 四、⚠️ 本模块**不建**的表

| 表 | 为什么不建 | 那它在哪 |
|---|---|---|
| `resource_port` | `00-scope` D6 / `02-domain-model` §九：会与 M10 的 `server_port` 变成**两份真相** | **M10 的 `infra.server_port`** —— ⚠️ **两者各自展示，不做 SQL 关联**（关联会违反「不跨模块读表」的硬约束，见 `02-domain-model` §九的更正） |
| `resource_process` | `00-scope` D6：pid 会复用 + 输出巨大 + 不参与 Resolver | **只在界面按需拉取**，不落库 |
| `resource_database` | `00-scope` D7：`Database` 只**发现**不**连接** | 它是**容器的推断结果**（按 image 名判），不是独立表 —— 见 §4.1 |
| `resource_domain` | `00-scope` §二：`Domain` 是 Nginx 站点的 `server_name`，**不是独立实体** | 存在 `resource_nginx_site.server_names` 里 |

### 4.1 ⚠️ 「哪些是数据库容器」怎么表达

**不建表**，而是**查询时推断**（`02-domain-model` §5.1 的 `imageRef`）：

| 判据 | 例子 |
|---|---|
| 镜像仓库名匹配已知数据库 | `postgres` / `mysql` / `mariadb` / `redis` / `mongo` / `clickhouse` / `elasticsearch` |

**采用**：**一个纯函数** `DatabaseImagePolicy.classify(imageRef) → Optional<DatabaseKind>`，
**不落库**（推断结果会随镜像名变化，落库就要维护同步）。

> ⚠️ **为什么落库是错的**：`imageRef` 变了（用户升级镜像）时，
> 落库的「类型」字段**不会自动更新** —— 而它会与 `imageRef` **不一致**，
> 表现为「界面上写着 MySQL，但镜像是 postgres」。

---

## 五、索引与查询模式（**逐条对应一个真实查询**）

| 查询 | 用到的索引 |
|---|---|
| 「某服务器上的所有资源」（发现后刷新界面） | `idx_resource_*_server` |
| 「某项目下的所有应用」（M15 部署页） | `idx_resource_app_project` |
| ⚠️ **没有任何查询会 JOIN M10 的表** | 见 `02-domain-model` §九 —— 跨模块只走 Facade |
| 「这台机器上在跑的容器」（按 state 筛） | `idx_resource_container_state` |
| 「这台机器最近一次发现」 | `idx_discovery_run_server_time`（`ORDER BY started_at DESC LIMIT 1`） |
| 「这一轮发现了什么变化」 | `idx_change_run` |
| 「并发发现的拦截」 | `uk_discovery_run_running` |

> ⚠️ **没有「按容器名模糊搜」的索引**：资源数量是**单机级**的（几百条），
> 全表扫足够。加一个 `varchar_pattern_ops` 索引会让**写入变慢**，
> 而收益在「几百行」的规模上**测不出来**。
> **判据：索引要对应一个真实查询，且那个查询的规模值得索引。**

---

## 六、迁移脚本的**顺序与幂等**

| 顺序 | 文件 | 依赖 |
|---|---|---|
| 1 | `V1100__resource_inventory.sql` | 依赖 M10 的 `infra.server`（**已应用**） |
| 2 | `V1101__discovery_run.sql` | 依赖 M10 的 `infra.server` |

**两个文件之间没有依赖**（`resource_*` 不引用 `discovery_run`）——
因此即使 `V1101` 先跑也不会失败（Flyway 按版本号顺序执行，不会乱）。

### 6.1 ⚠️ 迁移脚本**不写 `IF NOT EXISTS`**

| 对象 | 写法 | 理由 |
|---|---|---|
| `CREATE TABLE` | **不加** `IF NOT EXISTS` | ⚠️ 加了会让「表已存在但结构不对」**静默通过** —— 而正确的行为是**失败并让人看见** |
| `CREATE INDEX` | 同上 | 同上 |
| `CREATE SCHEMA` | **不需要**（M11 不建 schema） | `infra` 已由 `V1` 建好 |

> ⚠️ 这与 M10 的 `V1003` 不同：那里是 `ALTER TABLE ... DROP CONSTRAINT`（**必须**执行），
> 而这里是**全新的表**。**全新的东西不该用 `IF NOT EXISTS` 掩盖冲突。**

---

## 七、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1 | `00-scope.md` | ✅ |
| 2 | `01-module-design.md` | ✅ |
| 3 | `02-domain-model.md` | ✅ |
| 4 | `03-database-design.md` | ✅ **本稿** |
| 5 | `04-api-contract.md` | ⬜ |
| 6 | `05-permission-matrix.md` | ⬜ |
| 7 | `06-event-contract.md` | ⬜ |
| 8 | `07-ui-pages.md` | ⬜ |
| 9 | `08-reference-projects.md` | ⬜ |
| 10 | `09-test-plan.md` | ⬜ |

### 7.1 本稿新增的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **沿用 M10 的四条约定**（`(tenant_id,id)` 唯一、复合外键、部分索引、正则 CHECK） | 采用 |
| 2 | **`resource_nginx_site` 用哈希 `site_key`**（§3.6） | 采用（代价：键不可读，由另两列补偿） |
| 3 | **`published_ports` / `config_files` 用 jsonb 数组**而不是分隔串 | 采用 |
| 4 | **镜像 `size_text` / `created_text` 原样存**（不解析） | 采用 |
| 5 | **不建 `resource_port` / `resource_process` / `resource_database`** | 采用 |
| 6 | **迁移脚本不写 `IF NOT EXISTS`** | 采用 |
| 7 | **`project_id` 不建外键** | 采用（与 M06 的 `test_project.project_id` 同源） |
