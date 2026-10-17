-- Nexora_Deployment（M15）核心表
-- 依据：docs/modules/Nexora_Deployment/02-domain-model.md（3 聚合 + 1 append-only）
-- 版本段：1500–1599（M14 占 1400–1499；M16 将占 1600–1699）
-- Schema：devops（V1__init_schemas.sql：'CI/CD、部署、制品（M14-M16）'）

-- ─────────────────────────────────────────────────────────────
-- 1. 环境（分组 + 审批策略）
-- ⚠️ 不可删、不可停用（02 §2.3）：有历史发布引用，且「停用环境」会让
--    「这条发布为什么不能再发」变得含糊。要停用请停用它下面的目标。
-- ─────────────────────────────────────────────────────────────
CREATE TABLE devops.deployment_environment (
    id                BIGSERIAL    PRIMARY KEY,
    tenant_id         BIGINT       NOT NULL,
    name              VARCHAR(64)  NOT NULL,
    protection_level  VARCHAR(16)  NOT NULL DEFAULT 'NORMAL',
    description       VARCHAR(200),
    version           BIGINT       NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- 名称形状：非空（trim 后）、无控制字符（含换行 / 制表）
    CONSTRAINT ck_deploy_env_name_shape CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'
    ),
    -- ⚠️ 单值域 CHECK（不是「将来可能有别的值」的占位）
    CONSTRAINT ck_deploy_env_protection CHECK (
        protection_level IN ('NORMAL', 'PROTECTED')
    )
);

-- 租户内唯一（环境不可删 → 不需要部分索引）
CREATE UNIQUE INDEX uk_deploy_env_name
    ON devops.deployment_environment (tenant_id, name);

COMMENT ON TABLE devops.deployment_environment IS
    '部署环境：分组 + 审批策略（PROTECTED = 发布必须经他人审批）';
COMMENT ON COLUMN devops.deployment_environment.protection_level IS
    'NORMAL / PROTECTED；PROTECTED 的发布落 PENDING_APPROVAL 且禁止自批';

-- ─────────────────────────────────────────────────────────────
-- 2. 部署目标（M10 服务器 + 部署目录 + 四段命令 + 健康检查参数）
-- ⚠️ server_id 只存 id，不建跨模块外键（AGENTS.md：模块自持数据库对象）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE devops.deployment_target (
    id                            BIGSERIAL    PRIMARY KEY,
    tenant_id                     BIGINT       NOT NULL,
    environment_id                BIGINT       NOT NULL
        REFERENCES devops.deployment_environment (id),
    server_id                     BIGINT       NOT NULL,
    name                          VARCHAR(64)  NOT NULL,
    deploy_path                   VARCHAR(512) NOT NULL,
    pre_check_command             TEXT,
    backup_command                TEXT,
    deploy_command                TEXT         NOT NULL,
    health_check_command          TEXT,
    rollback_command              TEXT,
    health_check_retries          INT          NOT NULL DEFAULT 3,
    health_check_interval_seconds INT          NOT NULL DEFAULT 5,
    enabled                       BOOLEAN      NOT NULL DEFAULT TRUE,
    version                       BIGINT       NOT NULL DEFAULT 0,
    created_at                    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at                    TIMESTAMPTZ,

    CONSTRAINT ck_deploy_target_name_shape CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'
    ),
    -- 部署目录：绝对路径、无 .. 段、无换行
    CONSTRAINT ck_deploy_target_path_shape CHECK (
        deploy_path ~ '^/'
        AND deploy_path !~ '\.\.'
        AND position(chr(10) in deploy_path) = 0
        AND position(chr(13) in deploy_path) = 0
        AND length(deploy_path) <= 512
    ),
    -- deploy_command 必填且非空白（长度上限由值对象夹取，库层只兜底 4096）
    CONSTRAINT ck_deploy_target_deploy_command CHECK (
        btrim(deploy_command) <> '' AND length(deploy_command) <= 4096
    ),
    -- 四个可选命令：非空则必须非空白且 ≤ 4096
    CONSTRAINT ck_deploy_target_optional_commands CHECK (
        (pre_check_command    IS NULL OR (btrim(pre_check_command)    <> '' AND length(pre_check_command)    <= 4096))
        AND (backup_command     IS NULL OR (btrim(backup_command)     <> '' AND length(backup_command)     <= 4096))
        AND (health_check_command IS NULL OR (btrim(health_check_command) <> '' AND length(health_check_command) <= 4096))
        AND (rollback_command   IS NULL OR (btrim(rollback_command)   <> '' AND length(rollback_command)   <= 4096))
    ),
    -- ⚠️ 健康检查参数：即使 health_check_command 为空也必须有合法值（02 §3.2 不变式 6）
    CONSTRAINT ck_deploy_target_health_params CHECK (
        health_check_retries BETWEEN 1 AND 10
        AND health_check_interval_seconds BETWEEN 1 AND 60
    )
);

-- 同环境内唯一（软删后释放 → 部分唯一索引）
CREATE UNIQUE INDEX uk_deploy_target_name
    ON devops.deployment_target (tenant_id, environment_id, name)
    WHERE deleted_at IS NULL;

-- 环境页的目标列表
CREATE INDEX idx_deploy_target_env
    ON devops.deployment_target (tenant_id, environment_id)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE devops.deployment_target IS
    '部署目标：一台 M10 服务器 + 一个部署目录 + 五段命令（precheck/backup/deploy/healthcheck/rollback）';
COMMENT ON COLUMN devops.deployment_target.server_id IS
    'M10 的服务器 id —— 只存 id，不建跨模块外键';

-- ─────────────────────────────────────────────────────────────
-- 3. 发布（一次受控变更；含审批字段与八态状态机）
-- ⚠️ 没有 version 列：状态迁移用条件更新（WHERE status = 期望值），
--    影响 0 行 = 被别人抢先（02 §4.1）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE devops.deployment_release (
    id                        BIGSERIAL    PRIMARY KEY,
    tenant_id                 BIGINT       NOT NULL,
    target_id                 BIGINT       NOT NULL
        REFERENCES devops.deployment_target (id),
    target_name_snapshot      VARCHAR(64)  NOT NULL,
    environment_id            BIGINT       NOT NULL
        REFERENCES devops.deployment_environment (id),
    environment_name_snapshot VARCHAR(64)  NOT NULL,
    protection_snapshot       VARCHAR(16)  NOT NULL,
    version_label             VARCHAR(64)  NOT NULL,
    artifact_ref              VARCHAR(512),
    kind                      VARCHAR(16)  NOT NULL DEFAULT 'DEPLOY',
    rollback_of_release_id    BIGINT
        REFERENCES devops.deployment_release (id),
    status                    VARCHAR(24)  NOT NULL,
    requested_by              VARCHAR(128) NOT NULL,
    requested_at              TIMESTAMPTZ  NOT NULL,
    approved_by               VARCHAR(128),
    approved_at               TIMESTAMPTZ,
    reject_reason             VARCHAR(200),
    started_at                TIMESTAMPTZ,
    finished_at               TIMESTAMPTZ,
    failed_stage              VARCHAR(24),
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_deploy_release_status CHECK (
        status IN ('PENDING_APPROVAL', 'APPROVED', 'RUNNING',
                   'SUCCEEDED', 'FAILED', 'ROLLED_BACK', 'REJECTED', 'CANCELLED')
    ),
    CONSTRAINT ck_deploy_release_kind CHECK (kind IN ('DEPLOY', 'ROLLBACK')),
    CONSTRAINT ck_deploy_release_protection CHECK (
        protection_snapshot IN ('NORMAL', 'PROTECTED')
    ),
    CONSTRAINT ck_deploy_release_version_label CHECK (
        version_label ~ '^[A-Za-z0-9._+-]{1,64}$'
    ),
    -- 制品引用：可空；非空则非空白、≤512、无任何空白字符
    -- ⚠️ 不校验形态（M16 未交付，形态未定 —— 02 §六）
    CONSTRAINT ck_deploy_release_artifact_ref CHECK (
        artifact_ref IS NULL
        OR (btrim(artifact_ref) <> '' AND length(artifact_ref) <= 512 AND artifact_ref !~ '\s')
    ),
    -- 双向：回滚类发布必须指向被回滚的那条
    CONSTRAINT ck_deploy_release_rollback_shape CHECK (
        (kind = 'ROLLBACK' AND rollback_of_release_id IS NOT NULL)
        OR (kind = 'DEPLOY' AND rollback_of_release_id IS NULL)
    ),
    -- 双向：审批字段。
    -- ⚠️ CANCELLED 刻意**不约束**：它可能来自 PENDING_APPROVAL（没批过）
    --    也可能来自 APPROVED（NORMAL 环境免审批后取消）—— 两种都合法。
    CONSTRAINT ck_deploy_release_approval_shape CHECK (
        (status IN ('APPROVED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'ROLLED_BACK')
            AND approved_by IS NOT NULL AND approved_at IS NOT NULL)
        OR (status IN ('PENDING_APPROVAL', 'REJECTED')
            AND approved_by IS NULL AND approved_at IS NULL)
        OR (status = 'CANCELLED')
    ),
    -- 双向：拒绝理由
    CONSTRAINT ck_deploy_release_reject_shape CHECK (
        (status = 'REJECTED' AND reject_reason IS NOT NULL AND btrim(reject_reason) <> '')
        OR (status <> 'REJECTED' AND reject_reason IS NULL)
    ),
    -- 双向：开始时间（取消只能发生在 RUNNING 之前）
    CONSTRAINT ck_deploy_release_start_shape CHECK (
        (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'ROLLED_BACK')
            AND started_at IS NOT NULL)
        OR (status IN ('PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'CANCELLED')
            AND started_at IS NULL)
    ),
    -- 双向：结束时间
    CONSTRAINT ck_deploy_release_finish_shape CHECK (
        (status IN ('SUCCEEDED', 'FAILED', 'ROLLED_BACK') AND finished_at IS NOT NULL)
        OR (status IN ('PENDING_APPROVAL', 'APPROVED', 'RUNNING', 'REJECTED', 'CANCELLED')
            AND finished_at IS NULL)
    ),
    -- 双向：失败阶段（SUCCEEDED 必须为空）
    -- ⚠️⚠️ `failed_stage IS NOT NULL` 这一句**不能省**：CHECK 只对 FALSE 失败，对 NULL **放行** ——
    --     `failed_stage IN (...)` 在 failed_stage 为 NULL 时求值为 NULL（不是 FALSE），
    --     于是 `NULL OR false` = NULL → 整条约束**通过**。
    --     这是「真插一条」预实测抓到的（`09` §九 第 1 条）：
    --     不加这一句时，「FAILED 但没写失败阶段」会被库层接受。
    CONSTRAINT ck_deploy_release_failed_stage CHECK (
        (status IN ('FAILED', 'ROLLED_BACK')
            AND failed_stage IS NOT NULL
            AND failed_stage IN ('PRE_CHECK', 'BACKUP', 'DEPLOY', 'HEALTH_CHECK', 'ROLLBACK'))
        OR (status NOT IN ('FAILED', 'ROLLED_BACK') AND failed_stage IS NULL)
    )
);

-- ⚠️ 并发闸门：同一目标同时至多一条活跃发布（01 D207）
-- 活跃 = 还没结束、也还没被拒/取消
CREATE UNIQUE INDEX uk_deployment_release_active
    ON devops.deployment_release (tenant_id, target_id)
    WHERE status IN ('PENDING_APPROVAL', 'APPROVED', 'RUNNING');

-- 发布列表（租户 + 时间倒序）
CREATE INDEX idx_deploy_release_list
    ON devops.deployment_release (tenant_id, created_at DESC);

-- 目标下的发布历史
CREATE INDEX idx_deploy_release_target
    ON devops.deployment_release (tenant_id, target_id, created_at DESC);

COMMENT ON TABLE devops.deployment_release IS
    '发布单：一次受控变更（八态状态机 + 审批字段 + 快照字段）';
COMMENT ON COLUMN devops.deployment_release.protection_snapshot IS
    '发起时的环境保护级别快照 —— 之后环境改级别不影响这条发布';
COMMENT ON INDEX devops.uk_deployment_release_active IS
    '并发闸门：同一目标同时至多一条活跃发布（PENDING_APPROVAL/APPROVED/RUNNING）';

-- ─────────────────────────────────────────────────────────────
-- 4. 部署历史（append-only，每阶段一条）
-- ⚠️ (release_id, stage) **不唯一**：健康检查重试会产生多条 HEALTH_CHECK
-- ─────────────────────────────────────────────────────────────
CREATE TABLE devops.deployment_step (
    id          BIGSERIAL   PRIMARY KEY,
    tenant_id   BIGINT      NOT NULL,
    release_id  BIGINT      NOT NULL
        REFERENCES devops.deployment_release (id),
    stage       VARCHAR(24) NOT NULL,
    status      VARCHAR(16) NOT NULL,
    exit_code   INT,
    output      TEXT,
    truncated   BOOLEAN     NOT NULL DEFAULT FALSE,
    started_at  TIMESTAMPTZ NOT NULL,
    finished_at TIMESTAMPTZ NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT ck_deploy_step_stage CHECK (
        stage IN ('PRE_CHECK', 'BACKUP', 'DEPLOY', 'HEALTH_CHECK', 'ROLLBACK')
    ),
    CONSTRAINT ck_deploy_step_status CHECK (
        status IN ('SUCCEEDED', 'FAILED', 'SKIPPED')
    ),
    -- 双向：SKIPPED 没有退出码与输出；非 SKIPPED 必须有退出码
    CONSTRAINT ck_deploy_step_skip_shape CHECK (
        (status = 'SKIPPED' AND exit_code IS NULL AND output IS NULL AND truncated = FALSE)
        OR (status <> 'SKIPPED' AND exit_code IS NOT NULL)
    ),
    CONSTRAINT ck_deploy_step_time CHECK (finished_at >= started_at)
);

-- 按 release 读时间线（⚠️ 用 id 排序，不用 stage —— 健康检查有多条）
CREATE INDEX idx_deploy_step_release
    ON devops.deployment_step (release_id, id);

COMMENT ON TABLE devops.deployment_step IS
    '部署历史：每阶段一条（append-only —— 仓储无 update/delete）';
