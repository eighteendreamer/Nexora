-- 修复 O-30：requirement_attachment.storage_key 的正则用了 {0,510}，
-- 超过 PostgreSQL 正则引擎的重复次数上限 255（源码 RE_DUP_MAX）。
--
-- 症状：**任何一次** requirement_attachment 插入都报
--   ERROR: invalid regular expression: invalid repetition count(s)
-- 即：M07 的附件功能从交付起就不可写。之所以一直没被发现，是因为只测过
-- 「读」（空表 → 200），而**空表读取不触发 CHECK**——写路径从未被走到。
--
-- 为什么不直接改 V701：它已应用到各环境，改它会破坏 Flyway 校验和
-- （所有已迁移环境启动即失败）。因此用本前向迁移先 DROP 再 ADD
-- （与 V404 放宽 sys_config.config_key 的做法一致）。
--
-- 新写法把「字符集」与「长度」拆成两条 CHECK：
--   1) 字符集：用 * 表达「任意多个」，不再受重复次数上限约束
--   2) 长度：length(storage_key) <= 511，等价于原正则
--      ^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$ 的闭区间上界（首字符 1 + 后续最多 510）。
--      **不能只靠列类型 varchar(512)**：那会放宽到 512，与原意不符。
-- 原意保持不变：首字符是字母数字、只允许安全字符集、总长上限 511。

ALTER TABLE project.requirement_attachment
    DROP CONSTRAINT ck_requirement_attachment_key_format;

ALTER TABLE project.requirement_attachment
    ADD CONSTRAINT ck_requirement_attachment_key_format
    CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]*$');

ALTER TABLE project.requirement_attachment
    ADD CONSTRAINT ck_requirement_attachment_key_length
    CHECK (length(storage_key) <= 511);
