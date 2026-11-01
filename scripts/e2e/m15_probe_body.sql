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
