-- Nexora_Server 命令执行日志
-- 依据：docs/modules/Nexora_Server/03-database-design.md §3.7
--
-- ⚠️ 本表**只追加**，滚动保留 90 天。
--    它与 server_metric_sample（7 天）的保留期不同，因此单独一个脚本。
--
-- ⚠️ §57 的硬约束：**命令里可能含密码**（`mysql -pXXX`）。
--    因此本表**不存命令全文**，只存：
--      - command_sha256  整条命令的哈希（**可比对**：同一命令两次执行哈希相同）
--      - command_digest  前 32 字符 + 疑似凭据替换为 *** 的摘要（**可读**）
--    为什么要两个而不是二选一：
--      只给摘要 → 无法精确比对「两次执行的是不是同一条」；
--      只给哈希 → 审计员看不懂那是什么命令。


-- ────────────────────────────────────────────────────────────
-- 命令执行日志
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.server_command_log (
    id             bigserial     PRIMARY KEY,
    tenant_id      bigint        NOT NULL,
    server_id      bigint        NOT NULL,

    -- ⚠️ 定长 char(64)：SHA-256 的十六进制表示**恒为 64 字符**。
    --    用 varchar(64) 会让「长度 63」成为可能，而它只能是数据损坏。
    command_sha256 char(64)      NOT NULL,
    command_digest varchar(128)  NOT NULL,

    exit_code      int,
    duration_ms    int,
    output_bytes   int,
    truncated      boolean       NOT NULL DEFAULT false,

    -- 危险命令拦截（§58）
    denied         boolean       NOT NULL DEFAULT false,
    denied_rule    varchar(64),

    executed_by    varchar(64)   NOT NULL,
    executed_at    timestamptz   NOT NULL,

    CONSTRAINT fk_command_log_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,

    CONSTRAINT ck_command_log_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_command_log_sha256_format
        CHECK (command_sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_command_log_digest_not_blank CHECK (btrim(command_digest) <> ''),
    CONSTRAINT ck_command_log_duration_non_negative
        CHECK (duration_ms IS NULL OR duration_ms >= 0),
    CONSTRAINT ck_command_log_output_bytes_non_negative
        CHECK (output_bytes IS NULL OR output_bytes >= 0),

    -- ⚠️ 「被拒绝」与「执行了但有退出码」是**互斥的两种记录**。
    --    不约束的话，一条「被拒绝且退出码为 0」的记录会存在 ——
    --    而它在审计里**无法解释**（既然拒绝了，哪来的退出码？）。
    CONSTRAINT ck_command_log_denied_shape CHECK (
        (denied = false AND exit_code IS NOT NULL)
        OR (denied = true AND exit_code IS NULL AND denied_rule IS NOT NULL))
);

COMMENT ON TABLE infra.server_command_log IS
    '命令执行日志（只追加，滚动保留 90 天）。'
    '⚠️ **不存命令全文**（可能含密码 —— §57）';
COMMENT ON COLUMN infra.server_command_log.command_sha256 IS
    '整条命令的 SHA-256（小写十六进制）。**可比对**：同一命令两次执行哈希相同';
COMMENT ON COLUMN infra.server_command_log.command_digest IS
    '脱敏摘要：前 32 字符 + 疑似凭据替换为 ***。**可读**，供审计员理解';
COMMENT ON COLUMN infra.server_command_log.denied_rule IS
    '命中的 CommandPolicy 规则 id（如 RM_RECURSIVE_ROOT）。'
    'denied = true 时必填';

CREATE INDEX idx_command_log_server_time
    ON infra.server_command_log (tenant_id, server_id, executed_at DESC);
