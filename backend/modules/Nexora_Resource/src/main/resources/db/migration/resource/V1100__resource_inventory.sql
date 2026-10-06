-- Nexora_Resource 资源清单：应用 + 6 类资源
-- 依据：docs/modules/Nexora_Resource/03-database-design.md §三
--
-- Schema 归属：infra。依据 V1__init_schemas.sql 第 18 行的注释逐字覆盖
-- 「服务器、资源发现、数据库连接（M10、M11、M17）」——**本模块不新建 schema**。
--
-- ⚠️ 同 schema 不构成跨模块读表的许可：
--    本模块的 SQL 不得 JOIN infra.server（M10）或 infra.database（M17）。
--    跨模块数据一律走对方的 api 包（Facade）。
--    ⚠️ 本模块**尤其**要注意这一条 —— 它读的是「某台服务器上的资源」，
--    而服务器在 M10 的表里。**服务器标识是外键，但服务器的其它字段一律走 Facade。**
--
-- ⚠️ 号段 V1100：依据既有 10 个模块「每模块 ×100」的规律
--    （V100 / V200 / … / V1000）。**这是推断，但已由 M10 的 V1000 兑现。**
--
-- 隔离层次（全部表）：
--   tenant_id  租户隔离（强制，**无 DEFAULT 0**）
--   **复合外键** (tenant_id, server_id) → infra.server (tenant_id, id)：
--     单列外键**无法阻止跨租户引用** —— 租户 A 的资源可以指向租户 B 的服务器，
--     而那种坏数据能存进去、查询时按 tenant_id 过滤**看不到它**
--     （表现为「一批永远查不出来的行」）。
--     ⚠️ 它要求被引用表上有 UNIQUE (tenant_id, id) —— M10 的每张表都有
--     （`uk_server_tenant_id` 等），本模块沿用同一约定。
--
-- ⚠️ CHECK 约束一律用**正则** `~ '^…'`，**不用 `LIKE`**：
--    M10 的 V1000 用 `LIKE 'v%:'` 写错过 —— PostgreSQL 的 `LIKE` 是**整串匹配**，
--    `'v%:'` 的语义是「以 v 开头**且以冒号结尾**」，导致**任何凭据都插不进去**。
--    修复见 M10 的 V1003。本模块从一开始就用正则。


-- ────────────────────────────────────────────────────────────
-- 1. 应用（**本模块唯一的真聚合**）
-- ────────────────────────────────────────────────────────────
-- ⚠️⚠️ 这里**没有** link_source / link_reason（02-domain-model §3.1）：
--    「平台的建议」**不落库**（它是读时现算的纯函数结果）——
--    因此「用户的决定 vs 平台的推断」是**结构性的**区分：
--    **存下来的 = 用户的决定；算出来的 = 平台的推断。**
--    ⚠️ 这比一个标志位更强：标志位可能被写错（忘记设、设反），而「存 vs 算」不可能写错。
--
-- ⚠️ 「发现流程绝不碰 project_id」是**结构性保障**，不是纪律 ——
--    因为建议不落库，发现**根本不知道要写什么**。
CREATE TABLE infra.resource_application (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    server_id    bigint       NOT NULL,

    -- 应用的身份：compose:<项目名> 或 container:<容器名>（02-domain-model §3.2）
    -- ⚠️ 用**名字**而不是容器 id 集合 —— 容器重建会换 id，而应用还是那个应用
    app_key      varchar(320) NOT NULL,
    display_name varchar(320) NOT NULL,

    -- ⚠️ **用户的决定** —— 非空 ⟺ 用户确认过关联
    project_id   bigint,
    confirmed_by varchar(64),
    confirmed_at timestamptz,

    version      bigint       NOT NULL DEFAULT 0,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    updated_by   varchar(64),

    CONSTRAINT fk_resource_app_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_app_key UNIQUE (server_id, app_key),
    -- 复合外键的目标（供 resource_container 引用）
    CONSTRAINT uk_resource_app_tenant_id UNIQUE (tenant_id, id),

    -- ⚠️⚠️ 不变式 3（02-domain-model §八）：
    --     「确认了但没选项目」与「选了项目但没确认」都是自相矛盾的。
    --     ⚠️ 本约束**取代**了初稿基于 link_source 的那一条。
    CONSTRAINT ck_resource_app_link_shape
        CHECK ((project_id IS NULL) = (confirmed_at IS NULL))
);

CREATE INDEX idx_resource_app_tenant_server
    ON infra.resource_application (tenant_id, server_id);
CREATE INDEX idx_resource_app_project
    ON infra.resource_application (tenant_id, project_id) WHERE project_id IS NOT NULL;

COMMENT ON TABLE infra.resource_application IS
    '应用（本模块唯一的真聚合）。⚠️ 只有「用户的决定」在这里 —— 平台的建议是读时现算的';
COMMENT ON COLUMN infra.resource_application.project_id IS
    '用户确认的项目。**非空 ⟺ confirmed_at 非空**（ck_resource_app_link_shape）';
COMMENT ON COLUMN infra.resource_application.app_key IS
    '应用身份：compose:<项目名> / container:<容器名>。⚠️ 用名字而非容器 id 集合 —— 重建会换 id';


-- ────────────────────────────────────────────────────────────
-- 2. 容器
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.resource_container (
    id                  bigserial    PRIMARY KEY,
    tenant_id           bigint       NOT NULL,
    server_id           bigint       NOT NULL,
    application_id      bigint,

    -- ⚠️ 自然键：**容器 id 而非名字**（00-scope D4）——
    --    重建（docker compose up --force-recreate）会换 id，
    --    而用户最关心的恰恰是「它被重建了」
    container_id        varchar(64)  NOT NULL,
    name                varchar(255) NOT NULL,
    image_ref           varchar(512) NOT NULL,
    state               varchar(16)  NOT NULL,
    -- ⚠️ 人读措辞（「Up 2 days」）—— **只展示，绝不进差异判定**
    --    （它每天都在变，会让每次发现产出满屏的假 CHANGED）
    status_text         varchar(255),

    compose_project     varchar(255),
    compose_service     varchar(255),
    compose_working_dir varchar(1024),

    -- ⚠️ {{.Ports}} 的解析结果：[{hostIp,hostPort,containerPort,protocol}]
    --    用 jsonb 而不是子表：它**不参与任何查询条件**，只随容器一起展示
    published_ports     jsonb,

    discovered_at       timestamptz  NOT NULL,

    CONSTRAINT fk_resource_container_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    -- ⚠️ ON DELETE SET NULL 是刻意的：应用被删时容器**不该跟着消失**
    --    （容器在机器上**还跑着**），它只是失去归属
    CONSTRAINT fk_resource_container_app FOREIGN KEY (tenant_id, application_id)
        REFERENCES infra.resource_application (tenant_id, id) ON DELETE SET NULL,

    CONSTRAINT uk_resource_container UNIQUE (server_id, container_id),
    CONSTRAINT uk_resource_container_tenant_id UNIQUE (tenant_id, id),

    -- ⚠️ 强制 64 位：docker 不加 --no-trunc 时给 12 位，而 12 位**不保证唯一**
    --    截断的 id 会让「去重」与「差异」静默出错
    CONSTRAINT ck_resource_container_id_format
        CHECK (container_id ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_resource_container_state
        CHECK (state IN ('running','exited','created','paused','restarting','dead','removing','unknown'))
);

CREATE INDEX idx_resource_container_server ON infra.resource_container (tenant_id, server_id);
CREATE INDEX idx_resource_container_app ON infra.resource_container (tenant_id, application_id);
CREATE INDEX idx_resource_container_state ON infra.resource_container (tenant_id, server_id, state);

COMMENT ON COLUMN infra.resource_container.container_id IS
    '64 位十六进制。⚠️ 自然键是它而非名字 —— 重建会换 id，而用户关心「它被重建了」';
COMMENT ON COLUMN infra.resource_container.status_text IS
    '人读措辞（Up 2 days）。**只展示，绝不进差异判定** —— 它每天都在变';


-- ────────────────────────────────────────────────────────────
-- 3. 镜像
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.resource_image (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,

    -- ⚠️ 实测：docker images 的 ID 是 **sha256: + 64 位**（带前缀）
    image_id      varchar(80)  NOT NULL,
    repository    varchar(512) NOT NULL,
    tag           varchar(128) NOT NULL,

    -- ⚠️ 原样存**不解析**：Docker 有 Size / SharedSize / UniqueSize 三列，
    --    语义本身有歧义（「虚拟大小」还是「实际大小」）—— 不解析就不会错
    size_text     varchar(64),
    -- ⚠️ 人读相对时间（「2 weeks ago」）—— **不进差异判定**
    created_text  varchar(64),

    discovered_at timestamptz  NOT NULL,

    CONSTRAINT fk_resource_image_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    -- ⚠️ 自然键是 (image_id, tag) 而非 image_id：
    --    同一个镜像可以有多个 tag，只用 image_id 会把它们**合并成一条**
    CONSTRAINT uk_resource_image UNIQUE (server_id, image_id, tag),
    CONSTRAINT uk_resource_image_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_resource_image_id_format CHECK (image_id ~ '^sha256:[0-9a-f]{64}$')
);

CREATE INDEX idx_resource_image_server ON infra.resource_image (tenant_id, server_id);
CREATE INDEX idx_resource_image_repo ON infra.resource_image (tenant_id, repository);


-- ────────────────────────────────────────────────────────────
-- 4. 卷
-- ────────────────────────────────────────────────────────────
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


-- ────────────────────────────────────────────────────────────
-- 5. 网络
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.resource_network (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,

    -- ⚠️ 展示用，**不做键** —— 实测 docker network ls 的 ID 不加 --no-trunc 时是 12 位
    network_id    varchar(64),
    name          varchar(255) NOT NULL,
    driver        varchar(64),
    scope         varchar(32),
    internal      boolean      NOT NULL DEFAULT false,
    discovered_at timestamptz  NOT NULL,

    CONSTRAINT fk_resource_network_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    -- ⚠️ 自然键用 name（Docker 保证唯一，且**人可读** —— 审计里看得懂）
    CONSTRAINT uk_resource_network UNIQUE (server_id, name),
    CONSTRAINT uk_resource_network_tenant_id UNIQUE (tenant_id, id)
);


-- ────────────────────────────────────────────────────────────
-- 6. Compose 项目
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.resource_compose_project (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,

    name          varchar(255) NOT NULL,
    -- ⚠️ 是**带退出码的串**（exited(14) / running），不是枚举值
    status        varchar(32)  NOT NULL,
    -- ⚠️ 实测：多个 compose 文件时是**逗号拼接的串**，而**路径可以含逗号**
    --    → 存 jsonb 数组，把「已经解析好的结构」交出去
    config_files  jsonb,

    discovered_at timestamptz  NOT NULL,

    CONSTRAINT fk_resource_compose_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_compose UNIQUE (server_id, name),
    CONSTRAINT uk_resource_compose_tenant_id UNIQUE (tenant_id, id)
);

COMMENT ON COLUMN infra.resource_compose_project.config_files IS
    'jsonb 数组。⚠️ 原始形态是逗号拼接的串，而路径可以含逗号 —— 存数组避免「按逗号切」切坏';


-- ────────────────────────────────────────────────────────────
-- 7. Nginx 站点
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.resource_nginx_site (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,

    -- ⚠️⚠️ 自然键是「server_name 组合 + listen 组合」，是**变长列表的组合**：
    --    ① 不能直接做唯一约束 —— jsonb 数组**顺序不同就不相等**，
    --       而 nginx -T 里 server_name 的顺序**无意义**；
    --    ② 拼成文本可能**超过 btree 的 ~2704 字节上限**
    --       （一个 server 块可以有几十个 server_name）。
    --    → 存一个**确定性计算的** site_key（sha256(排序后的两个列表)），固定 64 字符。
    --    ⚠️ 代价：键不可读；缓解是 server_names / listen_ports 都存着，
    --       查询与展示都走它们，site_key 只做唯一约束。
    site_key      varchar(64)  NOT NULL,

    server_names  jsonb        NOT NULL,
    listen_ports  jsonb        NOT NULL,
    config_file   varchar(1024),
    root_path     varchar(1024),
    proxy_passes  jsonb,

    discovered_at timestamptz  NOT NULL,

    CONSTRAINT fk_resource_nginx_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_resource_nginx_site UNIQUE (server_id, site_key),
    CONSTRAINT uk_resource_nginx_site_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_resource_nginx_site_key CHECK (site_key ~ '^[0-9a-f]{64}$')
);

COMMENT ON COLUMN infra.resource_nginx_site.site_key IS
    'sha256(排序后的 server_names + listen_ports)。⚠️ 用哈希是因为自然键是变长列表的组合：'
    'jsonb 数组顺序无关（不能直接比），拼成文本会超 btree 上限';
