-- Nexora_Storage　M19　修正 ck_storage_object_ready_shape
--
-- ⚠️ 本迁移修的是 V1900 里的一条**真实缺陷**（集成测试抓到，2026-10-08）。
--
-- ── 缺陷是什么 ──────────────────────────────────────────────────────
-- V1900 把这条不变式写成了**双向等值**：
--     CHECK ((status = 'READY')
--            = (size IS NOT NULL AND size > 0 AND etag IS NOT NULL AND verified_at IS NOT NULL))
-- 它的语义是「**两个布尔值必须相等**」。而一个 READY 的对象被标记 DELETED 后：
--     status = 'DELETED'          → 左边 = false
--     size / etag / verifiedAt 仍然非空 → 右边 = true
--     false = true                → **违反约束**
-- 结果是：**任何已核实的对象都删不掉**（DELETE 与 markDeleted 都会被库层拒绝）。
--
-- ── 为什么 V1900 的「真插一条」没发现 ────────────────────────────────
-- 当时验的是**每个状态各自的形状**（合法 PENDING / READY 缺 etag / 合法 READY …），
-- 而**没有验状态之间的转换**。「READY → DELETED」正是那条没被覆盖的转换。
--
-- ── 改成什么 ────────────────────────────────────────────────────────
-- 三分支的**形状**（而不是两个布尔的相等），外加一个**正交保护**分支：
--   ⓪ 状态取值非法 ⟹ **本条不表态**（交给 ck_storage_object_status）；
--   ① READY  ⟹ 三个证据齐备；
--   ② PENDING / FAILED ⟹ 三个证据**都不存在**（比原稿**更严**：原稿允许「PENDING 带 etag」）；
--   ③ DELETED ⟹ **不校验**（它保留删除前的证据，那是历史事实）。
--
-- ⚠️ ⓪ 是集成测试逼出来的：没有它，`status = 'UNKNOWN'` 会让
--    ck_..._ready_shape 与 ck_..._status **同时命中**，而 PostgreSQL 报告哪一条**不确定** ——
--    报出 ready_shape 会让人去查「形状」，而真正的问题是「状态取值」。
--    **一条约束只管一个维度**（判据）。
--
-- ⚠️ 与 02-domain-model §三 的状态机一致：DELETED 是终态，但**终态的行仍携带它生前的证据**。
--
-- ⚠️ 按 MEMORY.md 3.1：**不修改已应用的 V1900**，用新迁移重发。

ALTER TABLE platform.storage_object
    DROP CONSTRAINT IF EXISTS ck_storage_object_ready_shape;

ALTER TABLE platform.storage_object
    ADD CONSTRAINT ck_storage_object_ready_shape CHECK (
        -- ⓪ ⚠️ **正交**：状态取值本身不合法时，本条**不表态**，交给 ck_storage_object_status。
        --    没有这一分支，`status = 'UNKNOWN'` 会让两条约束**同时命中**，
        --    而 PostgreSQL 报告哪一条是**不确定的** ——
        --    报出 ready_shape 会让人去查「形状」，而真正的问题是「状态取值」。
        --    ⚠️ 判据：**一条约束只管一个维度**，重叠的约束会产出误导性的报错。
        status NOT IN ('READY', 'PENDING', 'FAILED', 'DELETED')
        -- ① 已核实：三个证据齐备
        OR (status = 'READY'
            AND size IS NOT NULL AND size > 0
            AND etag IS NOT NULL
            AND verified_at IS NOT NULL)
        -- ② 未核实：三个证据都不存在（**比 V1900 更严**）
        OR (status IN ('PENDING', 'FAILED')
            AND size IS NULL
            AND etag IS NULL
            AND verified_at IS NULL)
        -- ③ 已删除：不校验（保留生前证据）
        OR status = 'DELETED'
    );

COMMENT ON CONSTRAINT ck_storage_object_ready_shape ON platform.storage_object IS
    '三分支形状：READY⟹三证据齐备；PENDING/FAILED⟹三证据皆无；DELETED⟹不校验；状态取值非法时本条不表态（正交）。⚠️ 不能用双向等值 —— 它会让「已核实的对象删不掉」（V1901 修正）';
