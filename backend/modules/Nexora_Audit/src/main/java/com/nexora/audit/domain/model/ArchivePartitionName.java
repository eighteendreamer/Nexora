package com.nexora.audit.domain.model;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.regex.Pattern;

/**
 * 归档分区名（值对象）。
 *
 * <p>形如 {@code audit_log_2026_03}。分区名是<strong>动态 SQL 标识符</strong>
 * （{@code DETACH PARTITION} / {@code DROP TABLE} 不能参数化），
 * 因此它的形态必须被值对象<strong>构造即校验</strong>卡死——
 * 这是防注入的唯一一道有效防线，比在任何调用点做转义可靠得多。
 *
 * <p>{@code audit_log_default}（DEFAULT 分区）<strong>刻意不被接受</strong>：
 * 它是「忘记预建分区」的兜底容器，语义上不是一个时间段，
 * 归档它等于把一堆不属于同一时间段的数据打包——正确做法是运维搬运到正确分区。
 * 库层 {@code ck_audit_archive_batch_partition_format} 比这里宽松（放行 DEFAULT），
 * 是有意的：库层要允许运维记录的搬运过程，而应用层的归档流程不接受它。
 *
 * @param value 分区名
 */
public record ArchivePartitionName(String value) {

    private static final Pattern FORMAT = Pattern.compile("^audit_log_\\d{4}_\\d{2}$");

    /**
     * 构造分区名。
     *
     * @param value 分区名
     * @throws NexoraException 形态非法
     */
    public ArchivePartitionName {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_PARTITION_INVALID,
                    "分区名必须形如 audit_log_YYYY_MM，实际：" + value);
        }
    }

    /**
     * 解析分区名。
     *
     * @param raw 原始文本
     * @return 分区名
     * @throws NexoraException 形态非法
     */
    public static ArchivePartitionName of(String raw) {
        return new ArchivePartitionName(raw == null ? null : raw.trim());
    }

    /**
     * 由月份构造分区名。
     *
     * @param month 月份
     * @return 分区名
     */
    public static ArchivePartitionName of(YearMonth month) {
        return new ArchivePartitionName(String.format("audit_log_%04d_%02d",
                month.getYear(), month.getMonthValue()));
    }

    /**
     * 解析出所属月份。
     *
     * @return 月份
     */
    public YearMonth month() {
        return YearMonth.of(
                Integer.parseInt(value.substring(10, 14)),
                Integer.parseInt(value.substring(15, 17)));
    }

    /**
     * 该分区覆盖的时间范围起点（含），UTC 当月 1 日 00:00。
     *
     * @return 起点
     */
    public Instant rangeStart() {
        return month().atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /**
     * 该分区覆盖的时间范围终点（不含），UTC 下月 1 日 00:00。
     *
     * @return 终点
     */
    public Instant rangeEnd() {
        return month().plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }
}
