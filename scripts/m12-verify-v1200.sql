-- M12 迁移 V1200 的「真插一条」验证（对应 09-test-plan 用例 376–399）
-- 用法：docker exec -i bigdata-major psql -U postgres -d nexora -f - < 本文件
--
-- ⚠️ 期望值写在每条的名字里：EXPECT_PASS / EXPECT_FAIL。
--    脚本最后统计「期望与实际不符」的条数，**不为 0 就是失败**。
\set ON_ERROR_STOP off

DROP SCHEMA IF EXISTS m12_verify CASCADE;
CREATE SCHEMA m12_verify;

DO $$
DECLARE
    failures int := 0;
    total    int := 0;
BEGIN
    ---------------------------------------------------------------
    -- metric_rollup
    ---------------------------------------------------------------
    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             value_avg, value_min, value_max, sample_count, created_at, updated_at)
        VALUES (1, 7, 'CPU_USAGE', 'M5', '', to_timestamp(1760000000 - 1760000000 % 300),
                20, 10, 30, 3, now(), now());
        RAISE NOTICE '376 合法 M5 桶 [EXPECT_PASS] -> PASS';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE '376 合法 M5 桶 [EXPECT_PASS] -> FAIL: %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             value_avg, sample_count, created_at, updated_at)
        VALUES (1, 8, 'CPU_USAGE', 'M5', '', to_timestamp(1760000000 - 1760000000 % 300 + 7),
                20, 3, now(), now());
        failures := failures + 1;
        RAISE NOTICE '377 未对齐的 M5 桶 [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '377 未对齐的 M5 桶 [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             value_avg, value_min, value_max, sample_count, created_at, updated_at)
        VALUES (1, 7, 'CPU_USAGE', 'M5', '', to_timestamp(1760000000 - 1760000000 % 300),
                20, 10, 30, 3, now(), now());
        failures := failures + 1;
        RAISE NOTICE '378 重复插同一个桶 [EXPECT_FAIL] -> PASS(去重失效!)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '378 重复插同一个桶 [EXPECT_FAIL] -> FAIL(正确拒绝, dimension='''' 去重生效): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             sample_count, created_at, updated_at)
        VALUES (1, 9, 'CPU_USAGE', 'M5', '', to_timestamp(1760000000 - 1760000000 % 300),
                0, now(), now());
        RAISE NOTICE '380 count=0 且值全 null [EXPECT_PASS] -> PASS';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE '380 count=0 且值全 null [EXPECT_PASS] -> FAIL: %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             value_avg, sample_count, created_at, updated_at)
        VALUES (1, 10, 'CPU_USAGE', 'M5', '', to_timestamp(1760000000 - 1760000000 % 300),
                5, 0, now(), now());
        failures := failures + 1;
        RAISE NOTICE '381 count=0 却带值 [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '381 count=0 却带值 [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    -- ⚠️⚠️ 本行是本次更正的关键：原设计写成双向等值会把它拒掉。
    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             sample_count, created_at, updated_at)
        VALUES (1, 11, 'CPU_USAGE', 'M5', '', to_timestamp(1760000000 - 1760000000 % 300),
                3, now(), now());
        RAISE NOTICE '382 count=3 但值全 null（采不到）[EXPECT_PASS] -> PASS（单向约束成立）';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE '382 count=3 但值全 null（采不到）[EXPECT_PASS] -> FAIL(约束过严!): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             value_avg, value_min, value_max, sample_count, created_at, updated_at)
        VALUES (1, 12, 'CPU_USAGE', 'M5', '', to_timestamp(1760000000 - 1760000000 % 300),
                5, 9, 1, 3, now(), now());
        failures := failures + 1;
        RAISE NOTICE '383 min > max [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '383 min > max [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             value_avg, sample_count, created_at, updated_at)
        VALUES (0, 13, 'CPU_USAGE', 'M5', '', to_timestamp(1760000000 - 1760000000 % 300),
                5, 1, now(), now());
        failures := failures + 1;
        RAISE NOTICE '384 tenant_id = 0 [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '384 tenant_id = 0 [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.metric_rollup
            (tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,
             value_avg, sample_count, created_at, updated_at)
        VALUES (1, 14, 'CPU_USAGE', 'RAW', '', to_timestamp(1760000000 - 1760000000 % 300),
                5, 1, now(), now());
        failures := failures + 1;
        RAISE NOTICE '385 granularity = RAW [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '385 granularity = RAW [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    ---------------------------------------------------------------
    -- probe
    ---------------------------------------------------------------
    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.probe
            (tenant_id, server_id, kind, target, interval_seconds, timeout_millis,
             failure_threshold, created_at, updated_at)
        VALUES (1, NULL, 'HTTP', 'https://example.com/health', 60, 5000, 3, now(), now());
        RAISE NOTICE '386 合法 HTTP 探测（server_id 为 null）[EXPECT_PASS] -> PASS';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE '386 合法 HTTP 探测 [EXPECT_PASS] -> FAIL: %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.probe
            (tenant_id, server_id, kind, target, interval_seconds, timeout_millis,
             failure_threshold, created_at, updated_at)
        VALUES (1, NULL, 'HTTP', 'https://example.com/health', 60, 5000, 3, now(), now());
        failures := failures + 1;
        RAISE NOTICE '387 重复 HTTP 目标（都是 null server_id）[EXPECT_FAIL] -> PASS(去重失效!)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '387 重复 HTTP 目标 [EXPECT_FAIL] -> FAIL(正确拒绝, COALESCE 去重生效): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.probe
            (tenant_id, server_id, kind, target, interval_seconds, timeout_millis,
             failure_threshold, created_at, updated_at)
        VALUES (1, NULL, 'TCP', 'db.internal:5432', 60, 5000, 3, now(), now());
        failures := failures + 1;
        RAISE NOTICE '388 TCP 缺 server_id [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '388 TCP 缺 server_id [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.probe
            (tenant_id, server_id, kind, target, interval_seconds, timeout_millis,
             failure_threshold, created_at, updated_at)
        VALUES (1, 5, 'TCP', 'db.internal:5432', 60, 60000, 3, now(), now());
        failures := failures + 1;
        RAISE NOTICE '389 timeout >= interval [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '389 timeout >= interval [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    ---------------------------------------------------------------
    -- probe_result
    ---------------------------------------------------------------
    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.probe_result
            (tenant_id, probe_id, probed_at, success, latency_ms, failure_reason)
        VALUES (1, 34, now(), true, 120, 'TIMEOUT');
        failures := failures + 1;
        RAISE NOTICE '390 success=true 却带 failure_reason [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '390 success=true 却带 failure_reason [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.probe_result
            (tenant_id, probe_id, probed_at, success, latency_ms)
        VALUES (1, 34, now(), false, 5000);
        failures := failures + 1;
        RAISE NOTICE '391 success=false 却无 failure_reason [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '391 success=false 却无 failure_reason [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.probe_result
            (tenant_id, probe_id, probed_at, success, latency_ms, status_code)
        VALUES (1, 34, now(), true, 120, 200);
        RAISE NOTICE '成功 + 无 reason [EXPECT_PASS] -> PASS';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE '成功 + 无 reason [EXPECT_PASS] -> FAIL: %', SQLERRM;
    END;

    ---------------------------------------------------------------
    -- alert_rule
    ---------------------------------------------------------------
    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert_rule
            (tenant_id, name, source, metric_kind, comparator, threshold,
             consecutive_breaches, severity, channels, created_at, updated_at)
        VALUES (1, 'CPU 过高', 'METRIC', 'CPU_USAGE', 'GT', 90,
                3, 'CRITICAL', ARRAY['EMAIL'], now(), now());
        RAISE NOTICE '合法 METRIC 规则 [EXPECT_PASS] -> PASS';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE '合法 METRIC 规则 [EXPECT_PASS] -> FAIL: %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert_rule
            (tenant_id, name, source, metric_kind, comparator, threshold, probe_id,
             consecutive_breaches, severity, channels, created_at, updated_at)
        VALUES (1, '错配', 'METRIC', 'CPU_USAGE', 'GT', 90, 34,
                3, 'CRITICAL', ARRAY['EMAIL'], now(), now());
        failures := failures + 1;
        RAISE NOTICE '392 METRIC 却带 probe_id [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '392 METRIC 却带 probe_id [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert_rule
            (tenant_id, name, source, metric_kind, threshold,
             consecutive_breaches, severity, channels, created_at, updated_at)
        VALUES (1, '缺比较符', 'METRIC', 'CPU_USAGE', 90,
                3, 'CRITICAL', ARRAY['EMAIL'], now(), now());
        failures := failures + 1;
        RAISE NOTICE '393 METRIC 缺 comparator [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '393 METRIC 缺 comparator [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert_rule
            (tenant_id, name, source, probe_id,
             consecutive_breaches, severity, channels, created_at, updated_at)
        VALUES (1, '空渠道', 'PROBE', 34, 3, 'WARNING', ARRAY[]::varchar[], now(), now());
        failures := failures + 1;
        RAISE NOTICE '394 空渠道数组 [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '394 空渠道数组 [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    -- ⚠️ 如实登记：库层**拦不住**数组内重复（PG 不允许 CHECK 里写子查询）。
    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert_rule
            (tenant_id, name, source, probe_id,
             consecutive_breaches, severity, channels, created_at, updated_at)
        VALUES (1, '重复渠道', 'PROBE', 34, 3, 'WARNING', ARRAY['EMAIL','EMAIL'], now(), now());
        RAISE NOTICE '395 重复渠道 {EMAIL,EMAIL} [EXPECT_PASS=库层拦不住] -> PASS（与预期一致，改由领域层守）';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE '395 重复渠道 [EXPECT_PASS=库层拦不住] -> FAIL（竟然拦住了？请核对）: %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert_rule
            (tenant_id, name, source, probe_id,
             consecutive_breaches, severity, channels, created_at, updated_at)
        VALUES (1, '级别错', 'PROBE', 34, 3, 'FATAL', ARRAY['EMAIL'], now(), now());
        failures := failures + 1;
        RAISE NOTICE 'severity = FATAL [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE 'severity = FATAL [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    ---------------------------------------------------------------
    -- alert
    ---------------------------------------------------------------
    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert
            (tenant_id, rule_id, subject_key, state, consecutive_breaches,
             first_breach_at, started_at, created_at, updated_at)
        VALUES (1, 1, 'server:7', 'FIRING', 3, now() - interval '5 min', now() - interval '2 min',
                now(), now());
        RAISE NOTICE '合法 FIRING 告警 [EXPECT_PASS] -> PASS';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE '合法 FIRING 告警 [EXPECT_PASS] -> FAIL: %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert
            (tenant_id, rule_id, subject_key, state, consecutive_breaches,
             first_breach_at, created_at, updated_at)
        VALUES (1, 2, 'server:8', 'FIRING', 3, now(), now(), now());
        failures := failures + 1;
        RAISE NOTICE '396 FIRING 却无 started_at [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '396 FIRING 却无 started_at [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert
            (tenant_id, rule_id, subject_key, state, consecutive_breaches,
             first_breach_at, created_at, updated_at)
        VALUES (1, 3, 'server:9', 'OK', 0, now(), now(), now());
        failures := failures + 1;
        RAISE NOTICE '397 OK 却带 first_breach_at [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '397 OK 却带 first_breach_at [EXPECT_FAIL] -> FAIL(正确拒绝, 双向生效): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert
            (tenant_id, rule_id, subject_key, state, consecutive_breaches,
             started_at, resolved_at, created_at, updated_at)
        VALUES (1, 4, 'server:10', 'RESOLVED', 0, now(), now() - interval '1 hour', now(), now());
        failures := failures + 1;
        RAISE NOTICE '398 resolved_at < started_at [EXPECT_FAIL] -> PASS(不该通过)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '398 resolved_at < started_at [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    total := total + 1;
    BEGIN
        INSERT INTO m12_verify.alert
            (tenant_id, rule_id, subject_key, state, consecutive_breaches,
             first_breach_at, started_at, acknowledged_at, acknowledged_by,
             created_at, updated_at)
        VALUES (1, 5, 'server:11', 'FIRING', 3, now(), now(), now(), 'ops',
                now(), now());
        RAISE NOTICE 'acknowledged_at/by 列存在且可写 [EXPECT_PASS] -> PASS';
    EXCEPTION WHEN others THEN
        failures := failures + 1;
        RAISE NOTICE 'acknowledged_at/by 列 [EXPECT_PASS] -> FAIL: %', SQLERRM;
    END;

    ---------------------------------------------------------------
    -- 399：PG 不允许 CHECK 里写子查询（断言这条限制，防后人再试）
    ---------------------------------------------------------------
    total := total + 1;
    BEGIN
        CREATE TABLE m12_verify.subquery_check_probe (
            channels varchar(16)[] NOT NULL,
            CONSTRAINT ck_probe_no_dup CHECK (
                cardinality(channels) = cardinality(ARRAY(SELECT DISTINCT unnest(channels))))
        );
        failures := failures + 1;
        RAISE NOTICE '399 带子查询的 CHECK [EXPECT_FAIL] -> PASS(竟然建成了？)';
    EXCEPTION WHEN others THEN
        RAISE NOTICE '399 带子查询的 CHECK [EXPECT_FAIL] -> FAIL(正确拒绝): %', SQLERRM;
    END;

    RAISE NOTICE '============================================';
    RAISE NOTICE '共 % 项，期望不符 % 项', total, failures;
    RAISE NOTICE '============================================';
    IF failures > 0 THEN
        RAISE EXCEPTION 'M12 迁移验证失败：% 项与期望不符', failures;
    END IF;
END $$;

-- 清理（保留 schema 供人工核对；取消下面一行注释即可清理）
-- DROP SCHEMA IF EXISTS m12_verify CASCADE;
