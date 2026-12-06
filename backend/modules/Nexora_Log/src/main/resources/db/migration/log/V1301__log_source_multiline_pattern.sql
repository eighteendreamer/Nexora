-- V1301: 日志源增加可选多行合并正则（用于合并 Java/Python/Go 异常堆栈等续行）
ALTER TABLE observability.log_source
    ADD COLUMN IF NOT EXISTS multiline_pattern VARCHAR(256);

ALTER TABLE observability.log_source
    ADD CONSTRAINT ck_log_source_multiline_length
    CHECK (multiline_pattern IS NULL OR (btrim(multiline_pattern) <> '' AND char_length(multiline_pattern) <= 256));

COMMENT ON COLUMN observability.log_source.multiline_pattern IS
    '可选多行日志首行匹配正则（例如 ^\\d{4}-\\d{2}-\\d{2}）；不匹配的续行合并至前一条日志';
