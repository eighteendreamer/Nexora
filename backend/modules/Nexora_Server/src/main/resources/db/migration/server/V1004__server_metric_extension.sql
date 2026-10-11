-- V1004：补齐 §22「服务器监控」中 M10 未采的四项（IO / Packet / TCP / Process）
--
-- 依据：实施文档 §22（M12 Monitor 的权威来源）与
--      `docs/modules/Nexora_Server/03-database-design.md` §3.6（本次同步更新）。
--
-- ## 为什么是「新增迁移」而不是改 V1001
--
-- ⚠️ **修改已应用的迁移会破坏 Flyway 校验和**，应用启动直接失败
-- （M07 的 V701、M09、M10 的 V1003 都踩过同一个坑）。
-- 迁移目录下**只有「新增」这一个动作**（`ROADMAP.md` §5.2.1 第 2 条纪律）。
--
-- ## 这四列是怎么来的（**逐条，不是概括**）
--
-- §22 的「服务器监控」列了 **12 项**，而 V1001 建的表只覆盖了其中 **8 项**：
--
-- | §22 项 | 本次处置 |
-- |---|---|
-- | CPU / Load / Memory / Swap / Disk / Network / Traffic In / Traffic Out | ✅ V1001 已有 |
-- | **IO** | ✅ 本次：`disk_io_json`（`/proc/diskstats`，**每设备**一条累计计数） |
-- | **Packet** | ✅ 本次：落在**既有的** `net_json` 里（`/proc/net/dev` 同一行就有包数，**不需要新列**） |
-- | **TCP**（连接数） | ✅ 本次：`tcp_established`（`ss -H -tn \| grep -c ESTAB`） |
-- | **Process** | ✅ 本次：`proc_running` / `proc_total`（`/proc/loadavg` **第 4 字段** `running/total`） |
--
-- ⚠️ **Packet 与 Process 是「白捡的」**：
--    `df` / `/proc/net/dev` / `/proc/loadavg` **本来就在采**，只是解析器没取那两列。
--    因此脚本只多了 **2 行**（`diskstats` 与 `tcp`）。
--
-- ⚠️ **边界（`Nexora_Server/00-scope.md` §1.3）**：采集在 M10、解释在 M12 ——
--    本次是 M10 的**采集范围**补齐，**没有**加入任何「这个数意味着什么」的判断。
--
-- ## ⚠️⚠️ 为什么全部可空
--
-- 与 V1001 同一条判据：**采集不到就是 NULL，不是 0**。
-- 若采集失败写 0，那么「0 个连接」与「没采到」在库里**不可区分** ——
-- 而 M12 画出来的曲线会把「没采到」画成「没有连接」/「没有进程」。

ALTER TABLE infra.server_metric_sample
    ADD COLUMN IF NOT EXISTS disk_io_json    jsonb,
    ADD COLUMN IF NOT EXISTS tcp_established integer,
    ADD COLUMN IF NOT EXISTS proc_running    integer,
    ADD COLUMN IF NOT EXISTS proc_total      integer;

COMMENT ON COLUMN infra.server_metric_sample.disk_io_json IS
    '磁盘 IO 累计计数，每设备一条：[{device,readBytes,writeBytes}]。'
    '⚠️ 与 disk_json（挂载点**用量**）不是一回事 —— 两者无法一一对应，因此各存一份。'
    '⚠️ 是累计值，速率由 M12 差分算。';

COMMENT ON COLUMN infra.server_metric_sample.tcp_established IS
    '已建立（ESTAB）的 TCP 连接数。⚠️ 与 server_port（**LISTEN** 的端口清单）互补：'
    '那个答「它开着」，这个答「有多少人在连」。⚠️ 采不到是 NULL，不是 0。';

COMMENT ON COLUMN infra.server_metric_sample.proc_running IS
    '运行中的进程数（/proc/loadavg 第 4 字段 running/total 的分子）。⚠️ 采不到是 NULL，不是 0。';

COMMENT ON COLUMN infra.server_metric_sample.proc_total IS
    '进程总数（同字段的分母）。⚠️ 采不到是 NULL，不是 0。';

-- ────────────────────────────────────────────────────────────
-- 约束：非负 + 一个**跨列**不变式
-- ────────────────────────────────────────────────────────────
-- ⚠️ 全部写成「NULL 时放行」—— 因为 NULL 表示「采不到」，
--    而「采不到」不该被约束拦下（那会让整个样本插不进去）。
ALTER TABLE infra.server_metric_sample
    ADD CONSTRAINT ck_metric_tcp_non_negative
        CHECK (tcp_established IS NULL OR tcp_established >= 0),
    ADD CONSTRAINT ck_metric_proc_non_negative
        CHECK ((proc_running IS NULL OR proc_running >= 0)
           AND (proc_total IS NULL OR proc_total >= 0)),
    -- ⚠️ 运行中不可能超过总数 —— 这是**同一行两个字段之间**的关系，库层能表达
    ADD CONSTRAINT ck_metric_proc_running_le_total
        CHECK (proc_running IS NULL OR proc_total IS NULL OR proc_running <= proc_total);

COMMENT ON CONSTRAINT ck_metric_proc_running_le_total ON infra.server_metric_sample IS
    '运行中的进程数不能超过进程总数（同一行两列之间的关系）。'
    '⚠️ 它防的是「解析器把两个字段取反了」——那种错误不报错，只会画出一条倒置的曲线。';

-- ────────────────────────────────────────────────────────────
-- ⚠️ 补上三个 jsonb 列的**形状守卫**（本次顺带修的既有缺口）
-- ────────────────────────────────────────────────────────────
-- ⚠️⚠️ 这三列是**跨模块契约**：M12 要 `jsonb_array_elements` 展开它们
--      （`Nexora_Monitor/00-scope.md` §八 第 6 条登记的缺口）。
--      而在此之前，**它们从交付起就没有任何形状断言** ——
--      Java 侧一旦把 `writeValueAsString(List)` 改成写对象，
--      库里会静默存下一个对象，而 M12 的解析会**返回空数组、两边都不报错**。
--
-- ⚠️ `jsonb_typeof` 是 **immutable** 的，因此可用于 CHECK。
ALTER TABLE infra.server_metric_sample
    ADD CONSTRAINT ck_metric_disk_is_array
        CHECK (disk_json IS NULL OR jsonb_typeof(disk_json) = 'array'),
    ADD CONSTRAINT ck_metric_io_is_array
        CHECK (disk_io_json IS NULL OR jsonb_typeof(disk_io_json) = 'array'),
    ADD CONSTRAINT ck_metric_net_is_array
        CHECK (net_json IS NULL OR jsonb_typeof(net_json) = 'array');

COMMENT ON CONSTRAINT ck_metric_disk_is_array ON infra.server_metric_sample IS
    'disk_json 必须是 JSON 数组（[{mount,totalKb,usedKb}]）或 NULL。'
    '⚠️ 它是跨模块契约（M12 要 jsonb_array_elements 展开它），'
    '而「写成对象」不会报错、只会让 M12 静默返回空数组。';
