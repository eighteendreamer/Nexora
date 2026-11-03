-- V511：把「漏掉的那一个分区」的 ck_audit_log_time_order 也放宽到 24 小时
--
-- ⚠️⚠️ 为什么会有这条：V510 只对父表 `audit.audit_log` 做了 DROP + ADD CONSTRAINT，
--    并**假设** PostgreSQL 会把约束变更自动应用到所有分区。实测**不成立**：
--
--       audit.audit_log            → 24:00:00   ✅
--       audit.audit_log_2026_09    → 00:05:00   ❌ 仍是旧的
--       audit.audit_log_2026_10..  → 24:00:00   ✅
--
--    也就是说 `audit_log_2026_09` 上的约束**不是从父表继承来的**（若是继承的，
--    它会随父表一起变，且不允许单独 DROP）。最可能是该分区曾被 DETACH / ATTACH
--    （归档流程），ATTACH 时把当时的约束定义留成了本地副本。
--
--    ⇒ 这是「父表上的 DDL 会自动作用到分区」这一假设的反例。
--      与 O-11/Q8 记的「父表 GRANT/REVOKE 不会自动作用到分区」是**同一类问题**：
--      **分区表上，凡是「对父表做一次就以为全覆盖」的操作，都要逐分区核一遍。**
--
-- ⚠️ 这条迁移**遍历所有分区**而不是硬编码分区名：将来新增的分区不会出现在
--    历史迁移里，硬编码只能修当下这一批。
--
-- ⚠️ 只对「定义还不是 24 小时」的分区动手，已是 24 小时的原样不动 ——
--    重复执行安全，且不会在已有正确约束上做无谓的 DROP/ADD（那会重建索引扫描）。

DO $$
DECLARE
    r     record;
    def   text;
    fixed int := 0;
BEGIN
    FOR r IN
        SELECT c.oid, c.relname
          FROM pg_class c
          JOIN pg_inherits i ON i.inhrelid = c.oid
          JOIN pg_class p ON p.oid = i.inhparent
         WHERE p.oid = 'audit.audit_log'::regclass
    LOOP
        SELECT pg_get_constraintdef(oid) INTO def
          FROM pg_constraint
         WHERE conrelid = r.oid
           AND conname = 'ck_audit_log_time_order';

        IF def IS NOT NULL AND def NOT LIKE '%24:00:00%' THEN
            EXECUTE format(
                'ALTER TABLE audit.%I DROP CONSTRAINT ck_audit_log_time_order', r.relname);
            EXECUTE format(
                'ALTER TABLE audit.%I ADD CONSTRAINT ck_audit_log_time_order '
                'CHECK (occurred_at <= created_at + interval ''24 hours'')', r.relname);
            RAISE NOTICE '已放宽分区 %', r.relname;
            fixed := fixed + 1;
        END IF;
    END LOOP;

    RAISE NOTICE 'V511 完成：修正 % 个分区', fixed;
END $$;
