-- V1401：Nexora_CICD（M14）补索引 —— 流水线的「最近一次运行」点查
--
-- 依据：`docs/modules/Nexora_CICD/04-api-contract.md` §2.2 端点 6 的 `lastRun` 子对象
--       （流水线列表页要显示「最近运行」——由 `07-ui-pages.md` §3.2 的 UI 需求暴露）。
--
-- ## 为什么需要（V1400 的两个索引都不够）
--
--   · `uk_ci_run_active`：**部分索引**（只覆盖 PENDING/RUNNING）——查不到终态的最新 run；
--   · `idx_ci_run_recent (tenant_id, created_at DESC)`：按租户时间倒序——
--     但「某条 pipeline 的最新 run」需要先按 pipeline_id 过滤，走不上它。
--
-- 本索引同时服务两处：
--   1. 列表页 lastRun 点查（`WHERE tenant_id=? AND pipeline_id=? ORDER BY created_at DESC LIMIT 1`
--      ——索引倒序扫描取第一条）；
--   2. 运行列表按 `pipelineId` 筛选（`04` 端点 12 的既有筛选参数）。
--
-- ⚠️ V1400 **已应用**（纪律：已应用的迁移一律不改——`MEMORY.md` 3.1①），因此本索引**新增**在这。

CREATE INDEX idx_ci_run_pipeline_recent
    ON devops.ci_run (pipeline_id, created_at DESC);
