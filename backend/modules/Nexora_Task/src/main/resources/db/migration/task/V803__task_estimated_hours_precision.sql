-- Nexora_Task 修正：estimated_hours 的列宽不够（V803）
-- 依据：docs/modules/Nexora_Task/03-database-design.md §4.6、02-domain-model.md §2.2.6
--
-- ⚠️ 这是一个**缺陷修复**，不是结构演进。原 V800 写的是 numeric(6,2)，
-- 但同一张表上的 ck_task_estimated_hours 允许 estimated_hours <= 10000，
-- 领域值对象 EstimatedHours 的上限也是 10000（闭区间）。
--
-- numeric(6,2) = 精度 6、标度 2 → 整数部分只有 4 位 → 最大 9999.99。
-- 于是「10000」这个**被契约允许**的值一旦写入就会：
--   ERROR: numeric field overflow
--   DETAIL: A field with precision 6, scale 2 must round to an absolute value less than 10^4.
-- 而它在领域层已经通过校验 → 用户看到的是 500，不是 400。
--
-- 为什么是「加宽列」而不是「把上限改成 9999.99」：
--   1. 三份文档一致写 10000（01 §4.6 / 02 §2.2.6 / 03 的 CHECK），没有任何一处写 9999.99；
--   2. 9999.99 不是业务上有意义的边界，它是 numeric(6,2) 的**溢出点**——
--      把实现限制当成业务规则，等于让存储精度定义产品语义；
--   3. 加宽 numeric 是**安全操作**（不丢数据、不改已有值），
--      而收紧上限会让已存在的 10000 数据变成非法（本库尚无，但规则上不该这么定）。
--
-- numeric(7,2) → 最大 99999.99，实际边界仍由 ck_task_estimated_hours 的
-- <= 10000 决定（**约束才是业务规则，列宽只是容量**）。
--
-- ⚠️ 不改 ck_task_estimated_hours：它本来就是对的。
-- ⚠️ 不改 numeric(5,2) 的 task_work_log.hours：它的 CHECK 是 <= 24，3 位整数绰绰有余。

ALTER TABLE project.task
    ALTER COLUMN estimated_hours TYPE numeric(7, 2);

COMMENT ON COLUMN project.task.estimated_hours IS
    '任务预估工时（[0, 10000]，2 位小数）。上限由 ck_task_estimated_hours 约束；'
    '列宽 numeric(7,2) 只为容纳 10000（numeric(6,2) 最大 9999.99，会溢出）。';
