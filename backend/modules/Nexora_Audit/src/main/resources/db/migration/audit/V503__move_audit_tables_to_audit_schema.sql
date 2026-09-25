-- O-14：把 M05 的表从 core schema 迁到 audit schema
--
-- 背景（docs/OPEN-DECISIONS.md O-14）：
--   V1__init_schemas.sql 明确写了两个 schema 且用途互斥：
--     core  = '租户、组织人员、IAM、系统、审计（M01-M05）'
--     audit = '审计日志归档与检索（M05）'
--   同一件事被写了两遍，且两句话对本模块的归属给出相反答案。
--   项目方决策：**M05 的表归 audit schema**。
--
-- **为什么不能改 V500/V501**：它们已在既有环境应用，改脚本会让 Flyway
--   校验和不匹配，导致所有已迁移的环境启动直接失败。只能新增迁移。
--
-- ---------------------------------------------------------------------------
-- **本脚本最容易写错的一点（已实测，非推断）**：
--
--   PostgreSQL 的 `ALTER TABLE <父表> SET SCHEMA` **不会带走它的分区**。
--
--   实测（PostgreSQL 18.6，本地实跑）：
--     迁移前  core.audit_log(p) / core.audit_log_2026_09(r) / core.audit_log_default(r)
--     执行    ALTER TABLE core.audit_log SET SCHEMA audit;
--     迁移后  audit.audit_log(p) / core.audit_log_2026_09(r) / core.audit_log_default(r)
--             ^ 父表走了             ^ 分区仍在 core，且**不报错**
--
--   「父表在 audit、分区在 core」是合法状态，插入也能成功（PostgreSQL 按分区键路由，
--   不关心分区在哪个 schema）。因此这个错误**不会在启动或运行时暴露**，
--   只会表现为：`\d+ audit.audit_log` 看不到分区、按分区名归档时找不到表。
--   这是一个典型的静默故障，所以必须显式迁移每一个分区。
--
--   父表的**索引、主键索引、序列会跟着父表走**（实测确认），无需单独处理；
--   分区的索引与 pkey 会跟着各自的分区走，也无需单独处理。
-- ---------------------------------------------------------------------------
--
-- **分区是运行期动态创建的**（AuditPartitionMaintainer 预建未来 2 个月），
--   迁移脚本写作时无法枚举出全部既有分区（实测环境里已有 2026_09/10/11/12
--   四个分区 + DEFAULT）。因此这里用 DO 块遍历 pg_inherits 动态迁移，
--   保证「无论环境里已预建了哪些月份分区」都能一次迁干净。

-- 先把两个 schema 都确保存在（V1 已建，这里幂等兜底）
CREATE SCHEMA IF NOT EXISTS core;
CREATE SCHEMA IF NOT EXISTS audit;

-- ===========================================================================
-- 步骤 0：修正两个 schema 的注释（这是 O-14 的**根因**，必须一并修掉）
--
--   V1__init_schemas.sql 里同一件事写了两遍，且答案相反：
--     core  = '租户、组织人员、IAM、系统、审计（M01-M05）'
--     audit = '审计日志归档与检索（M05）'
--   光把表迁走而不修注释，下一个人照 core 的注释写新实体时会**静默漂回去**。
--
--   **为什么不直接改 V1**：V1 已在既有环境应用，改它会让 Flyway 校验和不匹配，
--   导致所有已迁移的环境启动直接失败（M07 的 V701 已实测踩到这个坑）。
--   COMMENT ON SCHEMA 是幂等 DDL，可以安全地在新迁移里重发。
-- ===========================================================================
COMMENT ON SCHEMA core IS '租户、组织人员、IAM、系统（M01-M04）。'
    '注意：M05（审计）不在 core，它归 audit schema（O-14 决议，2026-09-25）';
COMMENT ON SCHEMA audit IS '审计日志归档与检索（M05）。'
    'O-14 决议（2026-09-25）：审计表自 core 迁入本 schema，这是审计的唯一归属';

-- ===========================================================================
-- 步骤 1：迁移分区父表 audit_log（索引/pkey/序列随之迁移）
-- ===========================================================================
ALTER TABLE core.audit_log SET SCHEMA audit;

-- ===========================================================================
-- 步骤 2：迁移 audit_log 的**所有分区**（含 DEFAULT 分区）
--   动态遍历 pg_inherits，不硬编码分区名
-- ===========================================================================
DO $$
DECLARE
    child_name   text;
    moved_count  int := 0;
BEGIN
    FOR child_name IN
        SELECT quote_ident(cn.nspname) || '.' || quote_ident(cl.relname)
        FROM pg_inherits i
        JOIN pg_class     parent ON parent.oid = i.inhparent
        JOIN pg_class     cl     ON cl.oid     = i.inhrelid
        JOIN pg_namespace pn     ON pn.oid     = parent.relnamespace
        JOIN pg_namespace cn     ON cn.oid     = cl.relnamespace
        -- 只处理父表已经落在 audit、而分区还留在别处的
        WHERE pn.nspname = 'audit'
          AND parent.relname = 'audit_log'
          AND cn.nspname <> 'audit'
    LOOP
        EXECUTE 'ALTER TABLE ' || child_name || ' SET SCHEMA audit';
        moved_count := moved_count + 1;
    END LOOP;

    RAISE NOTICE 'O-14: audit_log 分区迁移完成，共迁移 % 个分区', moved_count;
END $$;

-- ===========================================================================
-- 步骤 3：迁移 audit_archive_batch（普通表，其序列/pkey/索引随之迁移）
-- ===========================================================================
ALTER TABLE core.audit_archive_batch SET SCHEMA audit;

-- ===========================================================================
-- 步骤 4：断言迁移完整——父表与它的每一个分区必须在同一 schema
--
--   不变量断言而不是「迁完就算」：若将来有人新增分区时漏了 schema，
--   或某次重构把某张表挪回去，这里会直接让迁移失败，而不是留下静默错位。
-- ===========================================================================
DO $$
DECLARE
    stray text;
BEGIN
    SELECT string_agg(cl.relname || ' 在 ' || cn.nspname, '；')
    INTO stray
    FROM pg_inherits i
    JOIN pg_class     parent ON parent.oid = i.inhparent
    JOIN pg_class     cl     ON cl.oid     = i.inhrelid
    JOIN pg_namespace pn     ON pn.oid     = parent.relnamespace
    JOIN pg_namespace cn     ON cn.oid     = cl.relnamespace
    WHERE pn.nspname = 'audit'
      AND parent.relname = 'audit_log'
      AND cn.nspname <> 'audit';

    IF stray IS NOT NULL THEN
        RAISE EXCEPTION 'O-14 迁移不完整：audit.audit_log 仍有分区滞留在其它 schema：%', stray;
    END IF;

    -- 反向：core 里不该再有任何 audit 命名的关系
    SELECT string_agg(cl.relname, '；')
    INTO stray
    FROM pg_class cl
    JOIN pg_namespace n ON n.oid = cl.relnamespace
    WHERE n.nspname = 'core'
      AND cl.relname LIKE 'audit\_%';

    IF stray IS NOT NULL THEN
        RAISE EXCEPTION 'O-14 迁移不完整：core schema 下仍残留审计对象：%', stray;
    END IF;
END $$;

COMMENT ON TABLE audit.audit_log IS
    '审计记录（实施文档 §15）。只增不改：无 updated_at、无 DELETE 接口、仓储无写以外方法。'
    '按月 RANGE 分区，归档通过 DETACH PARTITION 而非行删除。'
    'schema 归属 audit（O-14 决议，2026-09-25 自 core 迁入）';

COMMENT ON TABLE audit.audit_archive_batch IS
    '审计归档批次（实施文档 §36）。**归档动作本身必须留痕**：'
    '一个能删审计的动作如果不被审计，整个不可变性就白做了。'
    'schema 归属 audit（O-14 决议，2026-09-25 自 core 迁入）';
