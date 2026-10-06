-- Nexora_Resource 发现轮次：轮次 + 每条命令的结果 + 差异
-- 依据：docs/modules/Nexora_Resource/03-database-design.md §3.7–§3.9
--
-- Schema 归属：infra（同上一个迁移）。
--
-- ⚠️ 与 V1100 的关系：两者**互不依赖** —— resource_* 不引用 discovery_run。
--    因此即使版本号顺序反了也不会失败（Flyway 按版本号执行，不会乱）。


-- ────────────────────────────────────────────────────────────
-- 1. 发现轮次
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.discovery_run (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    server_id      bigint       NOT NULL,

    status         varchar(16)  NOT NULL,
    started_at     timestamptz  NOT NULL DEFAULT now(),
    finished_at    timestamptz,
    -- ⚠️ 它要落库：「定时任务触发的」与「用户点出来的」在排查时是两件不同的事
    trigger_source varchar(16)  NOT NULL,

    -- ⚠️ 各资源的数量进**审计与事件载荷**（01-module-design D9 / 06-event-contract §3.1）：
    --    审计只记**数量**不记清单；事件的暴露面是**广播 + 审计**，因此**不能带清单**
    container_count      int NOT NULL DEFAULT 0,
    image_count          int NOT NULL DEFAULT 0,
    volume_count         int NOT NULL DEFAULT 0,
    network_count        int NOT NULL DEFAULT 0,
    compose_count        int NOT NULL DEFAULT 0,
    nginx_site_count     int NOT NULL DEFAULT 0,

    triggered_by   varchar(64)  NOT NULL,

    CONSTRAINT fk_discovery_run_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_discovery_run_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_discovery_run_status
        CHECK (status IN ('RUNNING','SUCCEEDED','PARTIAL','FAILED')),
    CONSTRAINT ck_discovery_run_trigger
        CHECK (trigger_source IN ('MANUAL','SCHEDULED')),
    -- ⚠️ 终态必须有结束时间；RUNNING 必须没有 ——
    --    「RUNNING 但有结束时间」会让界面显示一个矛盾的状态
    CONSTRAINT ck_discovery_run_finished_shape
        CHECK ((status = 'RUNNING' AND finished_at IS NULL)
            OR (status <> 'RUNNING' AND finished_at IS NOT NULL))
);

-- ⚠️⚠️ 01-module-design D8 的**数据库层**：同一台服务器同时只能有一个 RUNNING 轮次。
--    只有应用层检查 = 偶发重复发现；
--    只有这个索引 = 用户看到 500 而不是 409 —— **因此两层都要**。
CREATE UNIQUE INDEX uk_discovery_run_running
    ON infra.discovery_run (tenant_id, server_id) WHERE status = 'RUNNING';

CREATE INDEX idx_discovery_run_server_time
    ON infra.discovery_run (tenant_id, server_id, started_at DESC);

COMMENT ON TABLE infra.discovery_run IS
    '发现轮次。⚠️ PARTIAL 是常态（机器上没装 Docker/Nginx 是正常情况），不是异常';
COMMENT ON INDEX infra.uk_discovery_run_running IS
    '同一台服务器同时只能有一个 RUNNING 轮次（并发发现的数据库层防线）';


-- ────────────────────────────────────────────────────────────
-- 2. 每条命令的结果
-- ────────────────────────────────────────────────────────────
-- ⚠️ 为什么单独一张表：合成一条复合脚本后，**整条命令只有一个退出码**，
--    而 PARTIAL 语义需要**逐条**的成功/失败（02-domain-model §4.2）。
--    脚本里每节自己回显 `rc=$?`，解析后落在这里。
CREATE TABLE infra.discovery_run_command (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    run_id         bigint       NOT NULL,

    command_key    varchar(32)  NOT NULL,
    status         varchar(16)  NOT NULL,
    exit_code      int,
    failure_kind   varchar(32),
    item_count     int          NOT NULL DEFAULT 0,
    duration_ms    int,
    -- ⚠️ stderr 的**截断摘要**（前 500 字符）—— 用于排查「为什么这条失败了」。
    --    它可能含路径，但**不含用户凭据**（这些命令都不带凭据）
    stderr_excerpt varchar(500),

    CONSTRAINT fk_run_command_run FOREIGN KEY (tenant_id, run_id)
        REFERENCES infra.discovery_run (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_run_command UNIQUE (run_id, command_key),
    CONSTRAINT uk_run_command_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_run_command_status
        CHECK (status IN ('OK','FAILED','UNPARSEABLE','SKIPPED')),
    -- ⚠️ SKIPPED 必须没有退出码 —— 它**没被执行过**，
    --    「失败（退出码 1）」会让界面看起来像执行过（02-domain-model §4.3）
    CONSTRAINT ck_run_command_skipped_shape
        CHECK (NOT (status = 'SKIPPED' AND exit_code IS NOT NULL)),
    -- ⚠️ OK 必须有退出码 0 —— 否则「命令失败但被当成成功」→
    --    产出**空资源列表**，用户以为「机器上什么都没有」
    CONSTRAINT ck_run_command_ok_shape
        CHECK (NOT (status = 'OK' AND (exit_code IS NULL OR exit_code <> 0)))
);

COMMENT ON COLUMN infra.discovery_run_command.status IS
    'OK / FAILED / UNPARSEABLE / SKIPPED。⚠️ SKIPPED ≠ FAILED —— 它没被执行过';
COMMENT ON COLUMN infra.discovery_run_command.failure_kind IS
    'NOT_INSTALLED / PERMISSION_DENIED / DAEMON_NOT_RUNNING / TIMEOUT / OTHER —— **分类而不是原始报错**';


-- ────────────────────────────────────────────────────────────
-- 3. 差异
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.discovery_change (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    run_id         bigint       NOT NULL,
    server_id      bigint       NOT NULL,

    resource_type  varchar(32)  NOT NULL,
    change_type    varchar(16)  NOT NULL,
    natural_key    varchar(512) NOT NULL,
    display_name   varchar(512) NOT NULL,
    changed_fields jsonb,

    created_at     timestamptz  NOT NULL DEFAULT now(),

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
    ),
    -- ⚠️ 廉价的保险：同一轮次内同一个自然键只能有一条差异。
    --    若差异计算有 bug（同一资源产出两条 ADDED），
    --    用户会在界面上看到**同一个容器出现两次** —— 而那看起来像「有两个同名容器」。
    CONSTRAINT uk_change_run_resource UNIQUE (run_id, resource_type, natural_key)
);

CREATE INDEX idx_change_run ON infra.discovery_change (tenant_id, run_id);
