-- V1201：保留期清理改为「按租户」后的索引修正（00-scope D9 落地，2026-10-12）
--
-- 依据：`docs/modules/Nexora_Monitor/03-database-design.md` §五（清理策略）与 §六（索引）。
--
-- ## 为什么需要这个迁移
--
-- V1200 的 `idx_rollup_retention` 是 `(granularity, bucket_start)` ——
-- 它服务的是「**一个 DELETE 清掉所有租户**」的旧形态
-- （`03` §五 的旧 SQL：`WHERE granularity = ? AND bucket_start < ?`）。
--
-- D9 落地后，清理变成**逐租户**（每个租户的保留期可以不同 —— 来自 M04 的租户配置，
-- 因此不存在一个能同时表达所有租户的 `cutoff`）：
--
--     DELETE FROM observability.metric_rollup
--      WHERE tenant_id = ? AND granularity = ? AND bucket_start < ?;
--
-- ⚠️ 在旧索引下，每个租户的那次 DELETE 都会扫过**所有租户**的过期行
-- （N 个租户 = N 倍重复扫描；先删的租户删掉自己的行后，后面的租户仍要重新扫）。
-- 新索引把 `tenant_id` 放到**等值前缀**：每租户每次清理只触达自己的行。
--
-- ## ⚠️ 为什么不改 V1200
--
-- V1200 **已被应用**（dev / 测试库均在 2026-10-12 应用）——
-- 修改它会破坏 Flyway 校验和，应用启动直接失败（`MEMORY.md` 3.1 / `ROADMAP` §5.2.1）。
-- 因此索引的替换只能以**新迁移**的形式发生。
--

DROP INDEX observability.idx_rollup_retention;

CREATE INDEX idx_rollup_retention ON observability.metric_rollup
    (tenant_id, granularity, bucket_start);

COMMENT ON INDEX observability.idx_rollup_retention IS
    '保留期清理路径：按 (租户, 档位, 桶起点) 删旧数据 —— 各租户保留期可不同（00-scope D9）。';
