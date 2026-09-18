-- 修正 ck_audit_log_detail_no_secret：放行「已脱敏」的掩码值
--
-- 背景（M05 集成测试在真实数据库上发现）：
--   应用层脱敏（L1）把 `password=Abc123!` 替换为 `password=***REDACTED***`，
--   而 V500 的库层约束（L2）形态是 `关键词\s*[:=]\s*\S+`，它**同样命中** `***REDACTED***`
--   这个值。于是 L1 与 L2 互相矛盾：一条**已经正确脱敏**的记录会被库层拒绝，
--   插入失败 → 降级 → 记录被丢弃。表现为「脱敏越有效，审计丢得越多」，
--   且只在真实数据库上可见（内存桩与单元测试永远发现不了）。
--
-- 修正方式：在值的位置加负向先行断言，放行**恰好是掩码**的值；
--   锚定 `(?:\s|$)` 是为了让 `password=***REDACTED***abc`（掩码后面还挂着明文）
--   仍然被拦下——否则这条断言会变成新的漏网点。
--
-- 不改 V500 而是新增迁移：V500 已在既有环境应用，改它会导致 Flyway 校验和不匹配。
ALTER TABLE core.audit_log DROP CONSTRAINT ck_audit_log_detail_no_secret;

ALTER TABLE core.audit_log ADD CONSTRAINT ck_audit_log_detail_no_secret
    CHECK (detail IS NULL
           OR detail !~* '\m(password|passwd|pwd|secret|token|api[_-]?key|apikey|credential)'
                        '\s*[:=]\s*(?!\*\*\*REDACTED\*\*\*(?:\s|$))\S+');
