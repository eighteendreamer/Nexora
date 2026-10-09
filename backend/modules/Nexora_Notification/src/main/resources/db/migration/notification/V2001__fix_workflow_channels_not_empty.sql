-- ═══════════════════════════════════════════════════════════════════════════
-- Nexora_Notification　M20　修「空渠道数组静默放过」（V2001）
--
-- ⚠️ 本文件**只做一件事**：替换 V2000 的
--    `ck_notification_workflow_channels_not_empty`。
--
-- ⚠️⚠️ 为什么必须新增而不是改 V2000：**V2000 已经应用过**
--    （集成测试在本地库跑通了 Flyway）——
--    改已应用的迁移会破坏 Flyway 校验和，**应用直接起不来**（MEMORY.md 3.1）。
-- ═══════════════════════════════════════════════════════════════════════════

-- ── 缺陷是什么 ──────────────────────────────────────────────────────────────
-- V2000 写的是：
--     CHECK (array_length(channels, 1) >= 1)
--
-- ⚠️ 而 PostgreSQL 的 `array_length` 对**空数组**返回的是 **NULL**（不是 0）：
--     array_length(ARRAY[]::varchar[], 1)  →  NULL
--     NULL >= 1                            →  NULL
-- ⚠️ 而 **CHECK 约束只在表达式为 FALSE 时才算违反** —— NULL 是「未知」，
--    **视为通过**。因此那条约束对空数组**完全不生效**（实测确认：空数组插得进去）。
--
-- ⚠️ 同类陷阱：任何「用聚合函数的结果做 CHECK」的写法都要先问
--    「它对<u>空输入</u>返回什么」—— 聚合函数对空输入返回 NULL 是常态。
--
-- ── 修法 ────────────────────────────────────────────────────────────────────
-- 改用 `cardinality(...)`：它对**空数组返回 0**、对非空返回元素个数（实测确认）：
--     cardinality(ARRAY[]::varchar[])             →  0
--     cardinality(ARRAY['EMAIL','SMS']::varchar[]) →  2
--
-- ⚠️ `cardinality` 与 `array_length` 的区别只在空数组上 —— 但那正是本约束要管的输入。
--
-- ⚠️ 顺带说明为什么不能只靠另一条 `channels <@ ARRAY[...]`：
--    **空集是任何集合的子集** → `ARRAY[] <@ ARRAY['EMAIL',...]` 为 TRUE，
--    因此那条也拦不住空数组。

ALTER TABLE platform.notification_workflow
    DROP CONSTRAINT ck_notification_workflow_channels_not_empty;

ALTER TABLE platform.notification_workflow
    ADD CONSTRAINT ck_notification_workflow_channels_not_empty
        CHECK (cardinality(channels) >= 1);

COMMENT ON CONSTRAINT ck_notification_workflow_channels_not_empty
    ON platform.notification_workflow IS
    '至少一个渠道。⚠️ 必须用 cardinality 而不是 array_length —— 后者对空数组返回 NULL，而 CHECK 把 NULL 当成「通过」（V2001 修正）';
