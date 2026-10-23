package com.nexora.audit.adapter.output.persistence;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.AuditSettings;
import com.nexora.audit.domain.model.ArchiveChecksum;
import com.nexora.audit.domain.model.ArchivePartitionName;
import com.nexora.audit.domain.repository.AuditArchiveStore;
import com.nexora.audit.domain.service.ArchiveTargetPolicy;
import com.nexora.core.common.exception.NexoraException;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HexFormat;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Repository;

/**
 * 归档存储的 PostgreSQL + 本地文件实现。
 *
 * <p>做三件事：把分区数据流式导出成 CSV、重算文件的行数与 SHA-256、执行分区 DDL。
 *
 * <p><strong>为什么用 {@link JdbcTemplate} 而不是 Mapper</strong>：
 * <ol>
 *   <li>导出要<strong>流式</strong>写文件（分区可能有百万行），
 *       {@code BaseMapper.selectListByQuery} 会把整段结果读进内存；</li>
 *   <li>{@code DETACH PARTITION} / {@code DROP TABLE} 是 DDL，
 *       分区名是<strong>动态标识符</strong>，本来就不可能参数化——
 *       用 Mapper 只会把它伪装成「一次普通查询」。</li>
 * </ol>
 *
 * <p><strong>动态标识符的注入防线只有一道：{@link ArchivePartitionName} 的构造期正则</strong>
 * （{@code ^audit_log_\d{4}_\d{2}$}）。本类里所有拼接分区名的地方都直接取
 * {@code partitionName.value()}，<strong>不做任何转义</strong>——
 * 这不是疏忽，而是刻意的：如果这里再做一层转义，评审时就会以为「有两道防线」，
 * 从而放松对值对象的检查。真正的防线必须在值对象里，且只有那一道。
 *
 * <p><strong>归档文件格式</strong>（{@code v1}）：
 * <pre>
 * 第 1 行：注释行，自描述格式与转义规则
 * 第 2 行：列名
 * 第 3 行起：数据，一记录一行，RFC4180 引号转义
 * </pre>
 * <strong>值里的 CR / LF 被写成两个字符的 {@code \n} / {@code \r} 序列</strong>。
 * 这是一处<strong>有意的保真度取舍</strong>：文件的首要消费者是完整性校验
 * （行数 + SHA-256），而「一条记录跨多行」会让行数失去意义；
 * 换来的代价是含换行的 {@code detail} / {@code user_agent} 在归档文件里
 * 与原值不完全一致。转义规则写进了文件第一行，离线还原时可以逆向。
 * 将来若引入对象存储与专用校验工具，这一取舍应重新评估。
 */
@Repository
public class PostgresAuditArchiveStore implements AuditArchiveStore {

    /** 文件头行数（1 行注释 + 1 行列名）；行数 = 总行数 − 该值。 */
    private static final int HEADER_LINES = 2;

    /** 数据列顺序。导出与校验都用它，保证两侧永远一致。 */
    private static final String[] COLUMNS = {
        "id", "occurred_at", "created_at", "tenant_id", "actor_type", "operator_id",
        "action", "resource_type", "resource_id", "result", "high_risk", "detail",
        "truncated", "redacted", "client_ip", "user_agent", "trace_id"
    };

    private static final String COMMENT_LINE =
            "# nexora-audit-archive v1; RFC4180 quoting;"
                    + " CR/LF inside a value are written as the two-character escapes \\n and \\r";

    private static final String COLUMN_LINE = String.join(",", COLUMNS);

    private final JdbcTemplate jdbcTemplate;

    private final ArchiveTargetPolicy targetPolicy;

    /**
     * 构造归档存储。
     *
     * @param jdbcTemplate  JDBC 模板
     * @param auditSettings 本模块配置（提供归档根目录）
     */
    public PostgresAuditArchiveStore(JdbcTemplate jdbcTemplate, AuditSettings auditSettings) {
        this.jdbcTemplate = jdbcTemplate;
        this.targetPolicy = new ArchiveTargetPolicy(auditSettings.archiveRoot());
    }

    @Override
    public boolean partitionExists(ArchivePartitionName partitionName) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_class c"
                        + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = 'audit' AND c.relname = ? AND c.relkind = 'r'",
                Long.class,
                partitionName.value());
        return count != null && count > 0L;
    }

    @Override
    public ArchiveFile exportPartition(ArchivePartitionName partitionName, String targetUri) {
        Path file = targetPolicy.resolveFile(partitionName, targetUri);
        MessageDigest digest = newSha256();
        long rows;
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(
                            file,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING,
                            StandardOpenOption.WRITE);
                    DigestOutputStream digestOut = new DigestOutputStream(out, digest);
                    BufferedWriter writer = new BufferedWriter(
                            new OutputStreamWriter(digestOut, StandardCharsets.UTF_8))) {
                writer.write(COMMENT_LINE);
                writer.newLine();
                writer.write(COLUMN_LINE);
                writer.newLine();
                rows = writeRows(partitionName, writer);
            }
        } catch (IOException e) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_EXPORT_FAILED,
                    "写出归档文件失败：" + file,
                    e);
        }
        return new ArchiveFile(file.toString(), rows, new ArchiveChecksum(hex(digest.digest())));
    }

    @Override
    public ArchiveFile verifyFile(ArchivePartitionName partitionName, String targetUri) {
        Path file = targetPolicy.resolveFile(partitionName, targetUri);
        if (!Files.isRegularFile(file)) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_EXPORT_FAILED, "归档文件不存在：" + file);
        }
        MessageDigest digest = newSha256();
        long lines = 0L;
        try (InputStream in = Files.newInputStream(file);
                DigestInputStream digestIn = new DigestInputStream(in, digest);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(digestIn, StandardCharsets.UTF_8))) {
            while (reader.readLine() != null) {
                lines++;
            }
        } catch (IOException e) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_EXPORT_FAILED,
                    "读取归档文件失败：" + file,
                    e);
        }
        if (lines < HEADER_LINES) {
            // 文件存在但连文件头都不完整 = 上次导出写到一半就中断了。
            // 这种情况必须显式失败而不是「行数为 0，校验通过」——
            // 后者会让一个空文件成为 detach 的依据
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_EXPORT_FAILED,
                    "归档文件不完整（缺少文件头），疑似导出被中断：" + file);
        }
        return new ArchiveFile(
                file.toString(), lines - HEADER_LINES, new ArchiveChecksum(hex(digest.digest())));
    }

    @Override
    public void detach(ArchivePartitionName partitionName) {
        // DETACH 不删数据：分区变成一张独立的普通表，仍可 ATTACH 回来（可回滚窗口）。
        //
        // ⚠️⚠️ **必须先判断「它还是个分区吗」**（2026-10-23 实测修复）：
        //    `ALTER TABLE ... DETACH PARTITION` 对一个**已经不是分区**的表
        //    （例如上一轮已解挂过）会抛 `BadSqlGrammarException`
        //    （PostgreSQL 报「xxx is not a partition」）→ 它是 `DataAccessException`，
        //    落进全局兜底 → **500**。而这是一个**可预期的状态**，不是服务端故障。
        //    ⚠️ 对照同文件的 {@link #drop}：它用了 `DROP TABLE IF EXISTS`，
        //    注释还专门写了「重复 purge 不该失败」—— detach 此前漏了同一处理，
        //    同一族问题两种做法。
        if (!isAttachedPartition(partitionName)) {
            // 已经不挂在父表下（已解挂 / 从来不是分区）—— 目标状态已达成，直接成功
            return;
        }
        jdbcTemplate.execute(
                "ALTER TABLE audit.audit_log DETACH PARTITION audit." + partitionName.value());
    }

    /**
     * 该表当前是否作为分区挂在 {@code audit.audit_log} 下。
     *
     * <p>用 {@code pg_inherits} 判「是不是某个表的分区」，而不是靠 `to_regclass` 判存在 ——
     * 解挂后表**仍然存在**，只是不再是分区。
     *
     * @param partitionName 分区名（已由值对象的严格正则卡死，无注入面）
     * @return {@code true} = 仍是 audit_log 的分区
     */
    private boolean isAttachedPartition(ArchivePartitionName partitionName) {
        Boolean attached = jdbcTemplate.queryForObject(
                "SELECT EXISTS ("
                        + "  SELECT 1 FROM pg_inherits i"
                        + "  JOIN pg_class c ON c.oid = i.inhrelid"
                        + "  JOIN pg_class p ON p.oid = i.inhparent"
                        + "  JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = 'audit' AND c.relname = ?"
                        + "   AND p.relname = 'audit_log')",
                Boolean.class,
                partitionName.value());
        return Boolean.TRUE.equals(attached);
    }

    @Override
    public void drop(ArchivePartitionName partitionName) {
        // IF EXISTS：重复 purge 不该因为「表已经没了」而失败。
        // 状态机已经保证只有 DETACHED 才能走到这里，所以这里丢的必定是已分离的表
        jdbcTemplate.execute("DROP TABLE IF EXISTS audit." + partitionName.value());
    }

    private long writeRows(ArchivePartitionName partitionName, BufferedWriter writer) {
        // ORDER BY id 而不是 occurred_at：id 是 bigserial，主键索引 (id, occurred_at)
        // 的<strong>前导列</strong>就是它，因此这个排序可以直接走索引扫描，
        // 不需要额外排序；而按 occurred_at 排会退化成「全分区扫描 + 大排序」。
        // 有序输出是为了让同一份数据每次导出的校验和一致（可复现、可比对）
        String sql = "SELECT " + COLUMN_LINE + " FROM audit." + partitionName.value() + " ORDER BY id";
        try {
            Long rows = jdbcTemplate.query(sql, (ResultSetExtractor<Long>) rs -> {
                long count = 0L;
                try {
                    while (rs.next()) {
                        writer.write(toCsvLine(rs));
                        writer.newLine();
                        count++;
                    }
                } catch (IOException e) {
                    // 用 UncheckedIOException 而不是 SQLException 包一层：
                    // 包成 SQLException 会被 JdbcTemplate 的异常翻译器当成数据库错误，
                    // 真正的「磁盘满 / 文件被占用」原因会被掩盖成 DataAccessException
                    throw new UncheckedIOException("写出归档行失败", e);
                }
                return count;
            });
            return rows == null ? 0L : rows;
        } catch (DataAccessException | UncheckedIOException e) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_EXPORT_FAILED,
                    "导出分区 " + partitionName.value() + " 失败",
                    e);
        }
    }

    private static String toCsvLine(ResultSet rs) throws SQLException {
        StringBuilder line = new StringBuilder(256);
        for (int i = 1; i <= COLUMNS.length; i++) {
            if (i > 1) {
                line.append(',');
            }
            line.append(csv(valueOf(rs, i, COLUMNS[i - 1])));
        }
        return line.toString();
    }

    private static String valueOf(ResultSet rs, int index, String column) throws SQLException {
        if ("id".equals(column)) {
            return Long.toString(rs.getLong(index));
        }
        if ("high_risk".equals(column) || "truncated".equals(column) || "redacted".equals(column)) {
            return Boolean.toString(rs.getBoolean(index));
        }
        if ("occurred_at".equals(column) || "created_at".equals(column)) {
            Timestamp timestamp = rs.getTimestamp(index);
            return timestamp == null ? "" : timestamp.toInstant().toString();
        }
        return rs.getString(index);
    }

    /**
     * CSV 字段转义。
     *
     * <p>含分隔符、引号或换行的值用引号包裹并把内部引号翻倍（RFC4180）；
     * 换行同时被替换成 {@code \n} / {@code \r} 两个字符，理由见类注释。
     *
     * @param value 原值，可空
     * @return 可安全写入 CSV 一行的文本
     */
    private static String csv(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String flattened = value.replace("\r", "\\r").replace("\n", "\\n");
        if (flattened.indexOf('"') < 0 && flattened.indexOf(',') < 0) {
            return flattened;
        }
        return '"' + flattened.replace("\"", "\"\"") + '"';
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JDK 必须实现的算法，走到这里说明运行环境被裁剪过——
            // 这种情况无法降级（没有校验和的归档不能作为删除数据的依据）
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_EXPORT_FAILED, "运行环境不支持 SHA-256", e);
        }
    }

    private static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }
}
