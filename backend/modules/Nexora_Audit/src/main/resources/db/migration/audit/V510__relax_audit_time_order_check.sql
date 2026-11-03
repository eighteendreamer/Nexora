-- V510：把 ck_audit_log_time_order 的窗口从 5 分钟放宽到 24 小时
-- 依据：docs/O-11-DECISION.md §四（Q9 拍板，2026-11-03）
--
-- ⚠️ 为什么放宽（这是本次拍板唯一改了库层的项）：
--    该 CHECK 失败的直接后果是 **INSERT 失败 → 走降级路径 → 丢一条审计**，
--    而 M05 的第一标准是「不丢」。时钟偏差是**可观测的运维问题**，
--    不是数据正确性问题 —— 用「丢一条审计」去惩罚它，代价与收益不成比例。
--
-- ⚠️ 5 分钟的判据**没有消失，它搬到了应用层**
--    （02-domain-model.md §6.2：occurredAt 比当前时间晚 > 5 分钟 → 改写为 now() + WARN）。
--    两者的关系必须是「应用层窗口 ≪ 库层窗口」：从「归一完成」到「真正 INSERT」
--    之间还有连接池排队与慢 SQL，若两个窗口相等，已归一的数据仍可能被库层拒绝。
--
-- ⚠️ 只放宽、不收紧 ⇒ 对既有数据零风险（原本通过的仍然通过）。
--    反向操作（收紧）会在 ADD CONSTRAINT 时因存量数据不满足而直接失败 ——
--    这一点决定了「放宽」可以随时做，「收紧」必须先清数据。
--
-- ⚠️ 对分区表执行 ADD CONSTRAINT 会**验证所有分区**。当前 e2e 库是百级行，
--    秒级完成；生产上若分区表已达亿级，应在低峰期执行或改用 NOT VALID + VALIDATE CONSTRAINT。

ALTER TABLE audit.audit_log
    DROP CONSTRAINT IF EXISTS ck_audit_log_time_order;

ALTER TABLE audit.audit_log
    ADD CONSTRAINT ck_audit_log_time_order
    CHECK (occurred_at <= created_at + interval '24 hours');

COMMENT ON CONSTRAINT ck_audit_log_time_order ON audit.audit_log IS
    'occurred_at 来自应用节点时钟、created_at 来自数据库 now()，是跨机比较。'
    '窗口取 24 小时只拦明显错乱（1970 / 2999 年）；5 分钟级偏差由应用层改写并告警，不在此拒绝。';
