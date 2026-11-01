\set ON_ERROR_STOP off
DROP SCHEMA IF EXISTS m15probe CASCADE;
CREATE SCHEMA m15probe;
SET search_path = m15probe, public;

-- Nexora_Deployment（M15）核心表
-- 依据：docs/modules/Nexora_Deployment/02-domain-model.md（3 聚合 + 1 append-only）
-- 版本段：1500–1599（M14 占 1400–1499；M16 将占 1600–1699）
-- Schema：devops（V1__init_schemas.sql：'CI/CD、部署、制品（M14-M16）'）

-- ─────────────────────────────────────────────────────────────
-- 1. 环境（分组 + 审批策略）
-- ⚠️ 不可删、不可停用（02 §2.3）：有历史发布引用，且「停用环境」会让
--    「这条发布为什么不能再发」变得含糊。要停用请停用它下面的目标。
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m15probe.deployment_environment (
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
    ON m15probe.deployment_environment (tenant_id, name);

COMMENT ON TABLE m15probe.deployment_environment IS
    '部署环境：分组 + 审批策略（PROTECTED = 发布必须经他人审批）';
COMMENT ON COLUMN m15probe.deployment_environment.protection_level IS
    'NORMAL / PROTECTED；PROTECTED 的发布落 PENDING_APPROVAL 且禁止自批';

-- ─────────────────────────────────────────────────────────────
-- 2. 部署目标（M10 服务器 + 部署目录 + 四段命令 + 健康检查参数）
-- ⚠️ server_id 只存 id，不建跨模块外键（AGENTS.md：模块自持数据库对象）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m15probe.deployment_target (
    id                            BIGSERIAL    PRIMARY KEY,
    tenant_id                     BIGINT       NOT NULL,
    environment_id                BIGINT       NOT NULL
        REFERENCES m15probe.deployment_environment (id),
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
    ON m15probe.deployment_target (tenant_id, environment_id, name)
    WHERE deleted_at IS NULL;

-- 环境页的目标列表
CREATE INDEX idx_deploy_target_env
    ON m15probe.deployment_target (tenant_id, environment_id)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE m15probe.deployment_target IS
    '部署目标：一台 M10 服务器 + 一个部署目录 + 五段命令（precheck/backup/deploy/healthcheck/rollback）';
COMMENT ON COLUMN m15probe.deployment_target.server_id IS
    'M10 的服务器 id —— 只存 id，不建跨模块外键';

-- ─────────────────────────────────────────────────────────────
-- 3. 发布（一次受控变更；含审批字段与八态状态机）
-- ⚠️ 没有 version 列：状态迁移用条件更新（WHERE status = 期望值），
--    影响 0 行 = 被别人抢先（02 §4.1）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m15probe.deployment_release (
    id                        BIGSERIAL    PRIMARY KEY,
    tenant_id                 BIGINT       NOT NULL,
    target_id                 BIGINT       NOT NULL
        REFERENCES m15probe.deployment_target (id),
    target_name_snapshot      VARCHAR(64)  NOT NULL,
    environment_id            BIGINT       NOT NULL
        REFERENCES m15probe.deployment_environment (id),
    environment_name_snapshot VARCHAR(64)  NOT NULL,
    protection_snapshot       VARCHAR(16)  NOT NULL,
    version_label             VARCHAR(64)  NOT NULL,
    artifact_ref              VARCHAR(512),
    kind                      VARCHAR(16)  NOT NULL DEFAULT 'DEPLOY',
    rollback_of_release_id    BIGINT
        REFERENCES m15probe.deployment_release (id),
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
    ON m15probe.deployment_release (tenant_id, target_id)
    WHERE status IN ('PENDING_APPROVAL', 'APPROVED', 'RUNNING');

-- 发布列表（租户 + 时间倒序）
CREATE INDEX idx_deploy_release_list
    ON m15probe.deployment_release (tenant_id, created_at DESC);

-- 目标下的发布历史
CREATE INDEX idx_deploy_release_target
    ON m15probe.deployment_release (tenant_id, target_id, created_at DESC);

COMMENT ON TABLE m15probe.deployment_release IS
    '发布单：一次受控变更（八态状态机 + 审批字段 + 快照字段）';
COMMENT ON COLUMN m15probe.deployment_release.protection_snapshot IS
    '发起时的环境保护级别快照 —— 之后环境改级别不影响这条发布';
COMMENT ON INDEX m15probe.uk_deployment_release_active IS
    '并发闸门：同一目标同时至多一条活跃发布（PENDING_APPROVAL/APPROVED/RUNNING）';

-- ─────────────────────────────────────────────────────────────
-- 4. 部署历史（append-only，每阶段一条）
-- ⚠️ (release_id, stage) **不唯一**：健康检查重试会产生多条 HEALTH_CHECK
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m15probe.deployment_step (
    id          BIGSERIAL   PRIMARY KEY,
    tenant_id   BIGINT      NOT NULL,
    release_id  BIGINT      NOT NULL
        REFERENCES m15probe.deployment_release (id),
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
    ON m15probe.deployment_step (release_id, id);

COMMENT ON TABLE m15probe.deployment_step IS
    '部署历史：每阶段一条（append-only —— 仓储无 update/delete）';


-- M15 V1500 的「真插一条」预实测（在临时 schema m15probe 里跑，不碰 devops）
-- 每一项都是「合法插入必须成功 / 非法插入必须被拒」的二元判定。
--
-- ⚠️ 每个发布用例**各自建一个目标**：否则它们会互相撞 `uk_deployment_release_active`
--    （并发闸门）—— 那样测到的是闸门，不是本用例要测的 CHECK。

-- 夹具：环境 + 一个目标 + 一条发布（供 step 用例引用）
INSERT INTO m15probe.deployment_environment (id, tenant_id, name, protection_level)
VALUES (1, 1, 'prod', 'PROTECTED'), (2, 1, 'dev', 'NORMAL');
SELECT setval('m15probe.deployment_environment_id_seq', 10);

INSERT INTO m15probe.deployment_target
    (id, tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
VALUES (1, 1, 1, 1, 'web', '/opt/app', 'systemctl restart app');
SELECT setval('m15probe.deployment_target_id_seq', 10);

INSERT INTO m15probe.deployment_release
    (id, tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
     protection_snapshot, version_label, kind, status, requested_by, requested_at)
VALUES (1, 1, 1, 'web', 1, 'prod', 'PROTECTED', '1.0.0', 'DEPLOY',
        'PENDING_APPROVAL', 'u1', now());
SELECT setval('m15probe.deployment_release_id_seq', 100);

CREATE TABLE m15probe.probe_log (
    seq       SERIAL PRIMARY KEY,
    name      TEXT,
    expect_ok BOOLEAN,
    got_ok    BOOLEAN
);

DO $$
DECLARE
    ok BOOLEAN;
    tid BIGINT;
BEGIN
    -- ═══════════ 环境 ═══════════
    BEGIN INSERT INTO m15probe.deployment_environment (tenant_id, name) VALUES (1, 'staging');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('E1 合法：新环境 staging', true, ok);

    BEGIN INSERT INTO m15probe.deployment_environment (tenant_id, name) VALUES (1, '');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('E2 拒：空名', false, ok);

    BEGIN INSERT INTO m15probe.deployment_environment (tenant_id, name) VALUES (1, ' spaced');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('E3 拒：首尾空白（非规范形态）', false, ok);

    BEGIN INSERT INTO m15probe.deployment_environment (tenant_id, name) VALUES (1, 'bad' || chr(10) || 'name');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('E4 拒：名含换行', false, ok);

    BEGIN INSERT INTO m15probe.deployment_environment (tenant_id, name, protection_level) VALUES (1, 'p2', 'PROTECTEDD');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('E5 拒：protection_level 不在枚举内', false, ok);

    BEGIN INSERT INTO m15probe.deployment_environment (tenant_id, name) VALUES (1, 'prod');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('E6 拒：租户内重名', false, ok);

    BEGIN INSERT INTO m15probe.deployment_environment (tenant_id, name) VALUES (2, 'prod');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('E7 合法：另一个租户可同名', true, ok);

    -- ═══════════ 部署目标 ═══════════
    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command,
         pre_check_command, backup_command, health_check_command, rollback_command)
        VALUES (1, 2, 1, 'api', '/opt/api', 'sh /opt/api/deploy.sh',
                'test -f /opt/api/app.jar', 'cp -a /opt/api /opt/api.bak',
                'curl -fsS localhost:8080/health', 'sh /opt/api/rollback.sh');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T1 合法：五段命令齐全', true, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rel', 'opt/rel', 'echo x');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T2 拒：部署目录非绝对路径', false, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'dotdot', '/opt/app/../etc', 'echo x');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T3 拒：部署目录含 ..', false, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'blank', '/opt/blank', '   ');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T4 拒：deploy_command 全空白', false, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command, health_check_retries)
        VALUES (1, 2, 1, 'r0', '/opt/r0', 'echo x', 0);
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T5 拒：health_check_retries = 0', false, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command, health_check_retries)
        VALUES (1, 2, 1, 'r11', '/opt/r11', 'echo x', 11);
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T6 拒：health_check_retries = 11', false, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command, health_check_interval_seconds)
        VALUES (1, 2, 1, 'i61', '/opt/i61', 'echo x', 61);
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T7 拒：interval = 61', false, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'minimal', '/opt/minimal', 'echo x');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T8 合法：四段可空命令全为 NULL', true, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command, backup_command)
        VALUES (1, 2, 1, 'blankbak', '/opt/blankbak', 'echo x', '  ');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T9 拒：可选命令是空白串（不是 NULL）', false, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'api', '/opt/api2', 'echo x');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T10 拒：同环境内重名', false, ok);

    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 999, 1, 'nofk', '/opt/nofk', 'echo x');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T11 拒：环境不存在（FK）', false, ok);

    -- 软删后同名可再建（部分唯一索引）
    UPDATE m15probe.deployment_target SET deleted_at = now() WHERE tenant_id = 1 AND name = 'api';
    BEGIN INSERT INTO m15probe.deployment_target
        (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'api', '/opt/api3', 'echo x');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('T12 合法：软删后同名可重建', true, ok);

    -- ═══════════ 发布（⚠️ 每个用例一个独立目标 —— 见文件头）═══════════

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-1', '/opt/rt-1', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-1', 1, 'prod', 'PROTECTED', '1.0.1', 'PENDING_APPROVAL', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R1 合法：PENDING_APPROVAL（无审批字段）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-2', '/opt/rt-2', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at, approved_by, approved_at)
        VALUES (1, tid, 'rt-2', 1, 'prod', 'NORMAL', '1.0.2', 'APPROVED', 'u1', now(), 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R2 合法：APPROVED（有审批字段）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-3', '/opt/rt-3', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-3', 1, 'prod', 'NORMAL', '1.0.3', 'APPROVED', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R3 拒：APPROVED 缺 approved_by', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-4', '/opt/rt-4', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at,
             approved_by, approved_at, started_at)
        VALUES (1, tid, 'rt-4', 1, 'prod', 'NORMAL', '1.0.4', 'RUNNING', 'u1', now(), 'u2', now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R4 合法：RUNNING（有 started_at）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-5', '/opt/rt-5', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at,
             approved_by, approved_at, started_at, finished_at)
        VALUES (1, tid, 'rt-5', 1, 'prod', 'NORMAL', '1.0.5', 'SUCCEEDED', 'u1', now(), 'u2', now(), now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R5 合法：SUCCEEDED（无 failed_stage）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-6', '/opt/rt-6', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at,
             approved_by, approved_at, started_at, finished_at, failed_stage)
        VALUES (1, tid, 'rt-6', 1, 'prod', 'NORMAL', '1.0.6', 'SUCCEEDED', 'u1', now(), 'u2', now(), now(), now(), 'DEPLOY');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R6 拒：SUCCEEDED 带 failed_stage', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-7', '/opt/rt-7', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at,
             approved_by, approved_at, started_at, finished_at, failed_stage)
        VALUES (1, tid, 'rt-7', 1, 'prod', 'NORMAL', '1.0.7', 'FAILED', 'u1', now(), 'u2', now(), now(), now(), 'HEALTH_CHECK');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R7 合法：FAILED（有 failed_stage）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-8', '/opt/rt-8', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at,
             approved_by, approved_at, started_at, finished_at)
        VALUES (1, tid, 'rt-8', 1, 'prod', 'NORMAL', '1.0.8', 'FAILED', 'u1', now(), 'u2', now(), now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R8 拒：FAILED 缺 failed_stage', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-9', '/opt/rt-9', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at, reject_reason)
        VALUES (1, tid, 'rt-9', 1, 'prod', 'PROTECTED', '1.0.9', 'REJECTED', 'u1', now(), '不符合变更窗口');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R9 合法：REJECTED（有理由、无审批）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-10', '/opt/rt-10', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-10', 1, 'prod', 'PROTECTED', '1.0.10', 'REJECTED', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R10 拒：REJECTED 缺理由', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-11', '/opt/rt-11', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at,
             approved_by, approved_at, reject_reason)
        VALUES (1, tid, 'rt-11', 1, 'prod', 'PROTECTED', '1.0.11', 'REJECTED', 'u1', now(), 'u2', now(), '理由');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R11 拒：REJECTED 同时带审批字段', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-12', '/opt/rt-12', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-12', 1, 'prod', 'PROTECTED', '1.0.12', 'CANCELLED', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R12 合法：CANCELLED（未审批，来自 PENDING）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-13', '/opt/rt-13', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at, approved_by, approved_at)
        VALUES (1, tid, 'rt-13', 1, 'prod', 'NORMAL', '1.0.13', 'CANCELLED', 'u1', now(), 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R13 合法：CANCELLED（已审批，来自 APPROVED）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-14', '/opt/rt-14', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at,
             approved_by, approved_at, started_at)
        VALUES (1, tid, 'rt-14', 1, 'prod', 'NORMAL', '1.0.14', 'CANCELLED', 'u1', now(), 'u1', now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R14 拒：CANCELLED 带 started_at（执行中不可取消）', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-15', '/opt/rt-15', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-15', 1, 'prod', 'NORMAL', '1.0.15', 'DONE', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R15 拒：status 不在八态内', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-16', '/opt/rt-16', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-16', 1, 'prod', 'NORMAL', 'v 1', 'PENDING_APPROVAL', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R16 拒：版本号含空格', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-17', '/opt/rt-17', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-17', 1, 'prod', 'NORMAL', '1.2.3-rc.1+build5', 'PENDING_APPROVAL', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R17 合法：语义化版本 1.2.3-rc.1+build5', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-18', '/opt/rt-18', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, artifact_ref, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-18', 1, 'prod', 'NORMAL', '1.0.16', 'harbor x:1.0', 'PENDING_APPROVAL', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R18 拒：artifact_ref 含空格', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-19', '/opt/rt-19', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, artifact_ref, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-19', 1, 'prod', 'NORMAL', '1.0.17', 'harbor.example.com/app:1.0.17', 'PENDING_APPROVAL', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R19 合法：artifact_ref 任意形态（不校验格式）', true, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-20', '/opt/rt-20', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, kind, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-20', 1, 'prod', 'NORMAL', '1.0.18', 'ROLLBACK', 'PENDING_APPROVAL', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R20 拒：ROLLBACK 缺 rollback_of_release_id', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-21', '/opt/rt-21', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, kind, rollback_of_release_id, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-21', 1, 'prod', 'NORMAL', '1.0.19', 'DEPLOY', 1, 'PENDING_APPROVAL', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R21 拒：DEPLOY 带 rollback_of_release_id', false, ok);

    BEGIN
        INSERT INTO m15probe.deployment_target
            (tenant_id, environment_id, server_id, name, deploy_path, deploy_command)
        VALUES (1, 2, 1, 'rt-22', '/opt/rt-22', 'echo x') RETURNING id INTO tid;
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, kind, rollback_of_release_id, status, requested_by, requested_at)
        VALUES (1, tid, 'rt-22', 1, 'prod', 'NORMAL', '1.0.20', 'ROLLBACK', 1, 'PENDING_APPROVAL', 'u1', now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('R22 合法：ROLLBACK 指向原发布', true, ok);

    -- ═══════════ 部署历史（step）═══════════
    BEGIN INSERT INTO m15probe.deployment_step
        (tenant_id, release_id, stage, status, exit_code, output, started_at, finished_at)
        VALUES (1, 1, 'DEPLOY', 'SUCCEEDED', 0, 'ok', now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S1 合法：SUCCEEDED + exit_code 0', true, ok);

    BEGIN INSERT INTO m15probe.deployment_step
        (tenant_id, release_id, stage, status, started_at, finished_at)
        VALUES (1, 1, 'BACKUP', 'SKIPPED', now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S2 合法：SKIPPED（无退出码无输出）', true, ok);

    BEGIN INSERT INTO m15probe.deployment_step
        (tenant_id, release_id, stage, status, exit_code, started_at, finished_at)
        VALUES (1, 1, 'PRE_CHECK', 'SKIPPED', 0, now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S3 拒：SKIPPED 带 exit_code', false, ok);

    BEGIN INSERT INTO m15probe.deployment_step
        (tenant_id, release_id, stage, status, output, started_at, finished_at)
        VALUES (1, 1, 'ROLLBACK', 'SKIPPED', 'x', now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S4 拒：SKIPPED 带输出', false, ok);

    BEGIN INSERT INTO m15probe.deployment_step
        (tenant_id, release_id, stage, status, started_at, finished_at)
        VALUES (1, 1, 'HEALTH_CHECK', 'FAILED', now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S5 拒：非 SKIPPED 缺 exit_code', false, ok);

    BEGIN INSERT INTO m15probe.deployment_step
        (tenant_id, release_id, stage, status, exit_code, started_at, finished_at)
        VALUES (1, 1, 'BUILD', 'SUCCEEDED', 0, now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S6 拒：stage 不在五段内', false, ok);

    BEGIN INSERT INTO m15probe.deployment_step
        (tenant_id, release_id, stage, status, exit_code, started_at, finished_at)
        VALUES (1, 1, 'DEPLOY', 'FAILED', 1, now(), now() - interval '1 minute');
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S7 拒：finished_at < started_at', false, ok);

    -- 健康检查重试：同 release 同 stage 多条（⚠️ 不能建唯一索引）
    BEGIN
        INSERT INTO m15probe.deployment_step
            (tenant_id, release_id, stage, status, exit_code, started_at, finished_at)
        VALUES (1, 1, 'HEALTH_CHECK', 'FAILED', 1, now(), now()),
               (1, 1, 'HEALTH_CHECK', 'SUCCEEDED', 0, now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S8 合法：同 release 同 stage 两条（重试）', true, ok);

    BEGIN INSERT INTO m15probe.deployment_step
        (tenant_id, release_id, stage, status, exit_code, started_at, finished_at)
        VALUES (1, 9999, 'DEPLOY', 'SUCCEEDED', 0, now(), now());
        ok := true; EXCEPTION WHEN others THEN ok := false; END;
    INSERT INTO m15probe.probe_log (name, expect_ok, got_ok) VALUES ('S9 拒：release 不存在（FK）', false, ok);
END
$$;

-- ═══════════ 并发闸门（必须单独验：唯一索引冲突会中止事务）═══════════
DELETE FROM m15probe.deployment_step;
DELETE FROM m15probe.deployment_release WHERE id <> 1;
INSERT INTO m15probe.deployment_release
    (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
     protection_snapshot, version_label, status, requested_by, requested_at)
VALUES (1, 1, 'web', 1, 'prod', 'PROTECTED', '2.0.0', 'PENDING_APPROVAL', 'u1', now());

CREATE TEMP TABLE gate_result AS SELECT false AS blocked;
DO $$
BEGIN
    BEGIN
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, 1, 'web', 1, 'prod', 'PROTECTED', '2.0.1', 'PENDING_APPROVAL', 'u1', now());
        UPDATE gate_result SET blocked = false;
    EXCEPTION WHEN unique_violation THEN
        UPDATE gate_result SET blocked = true;
    END;
END
$$;
INSERT INTO m15probe.probe_log (name, expect_ok, got_ok)
SELECT 'R23 拒：同一目标第二条活跃发布（并发闸门）', true, blocked FROM gate_result;

-- 收尾后同目标可再发起
UPDATE m15probe.deployment_release SET status = 'CANCELLED' WHERE status = 'PENDING_APPROVAL';
CREATE TEMP TABLE gate2_result AS SELECT false AS allowed;
DO $$
BEGIN
    BEGIN
        INSERT INTO m15probe.deployment_release
            (tenant_id, target_id, target_name_snapshot, environment_id, environment_name_snapshot,
             protection_snapshot, version_label, status, requested_by, requested_at)
        VALUES (1, 1, 'web', 1, 'prod', 'PROTECTED', '2.0.2', 'PENDING_APPROVAL', 'u1', now());
        UPDATE gate2_result SET allowed = true;
    EXCEPTION WHEN others THEN
        UPDATE gate2_result SET allowed = false;
    END;
END
$$;
INSERT INTO m15probe.probe_log (name, expect_ok, got_ok)
SELECT 'R24 合法：活跃发布收尾后同目标可再发起', true, allowed FROM gate2_result;

-- ═══════════ 汇总 ═══════════
\echo '--- 逐项结果（MISMATCH = 与预期不符）---'
SELECT seq, name, expect_ok, got_ok,
       CASE WHEN expect_ok = got_ok THEN 'OK' ELSE 'MISMATCH' END AS verdict
FROM m15probe.probe_log ORDER BY seq;

\echo '--- 统计 ---'
SELECT count(*) AS total,
       count(*) FILTER (WHERE expect_ok = got_ok) AS matched,
       count(*) FILTER (WHERE expect_ok <> got_ok) AS mismatched
FROM m15probe.probe_log;
