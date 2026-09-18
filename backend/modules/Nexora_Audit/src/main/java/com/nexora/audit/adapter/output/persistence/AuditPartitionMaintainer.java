package com.nexora.audit.adapter.output.persistence;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.model.ArchivePartitionName;
import com.nexora.core.common.exception.NexoraException;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 审计表分区维护：启动时幂等预建未来若干个月的分区。
 *
 * <p><strong>为什么必须有它</strong>：{@code core.audit_log} 是按月 RANGE 分区表，
 * 迁移脚本只能建「执行时点附近」的几个月（写死的月份一定会过期）。
 * 没有预建，某个月的记录会全部落进 {@code audit_log_default}——
 * 而 DEFAULT 分区<strong>无法归档</strong>（{@link ArchivePartitionName} 刻意不接受它），
 * 会无限增长并需要运维手工搬数据。这属于「迁移脚本表达不了的运行期职责」。
 *
 * <p><strong>幂等</strong>：用 {@code CREATE TABLE IF NOT EXISTS ... PARTITION OF}，
 * 重复执行无副作用；已存在的分区不会被改动。
 *
 * <p><strong>失败即中断启动（刻意的取舍）</strong>：预建失败意味着「本月的审计会全部
 * 落进 DEFAULT 分区」，也就是<strong>这批数据在可预见的未来无法归档</strong>。
 * 这不是可以降级继续的状态——它只会在几个月后以「某个时间段查不到数据、也没法归档」
 * 的形式暴露，那时已经很难定位到是启动时的权限问题。
 * 之所以敢中断启动：建表所需的 DDL 权限是 Flyway 在同一进程里已经用过的，
 * 正常环境必然具备；不具备的环境属于配置错误，越早暴露越好。
 * 代价是「数据库 DDL 权限临时异常会导致平台起不来」——这个代价是有意接受的。
 *
 * <p><strong>DEFAULT 分区非空只告警、不中断</strong>：那说明历史上漏建过分区，
 * 数据已经在那里了，此时把平台拦在启动之外只会让补救更困难
 * （运维需要平台提供的归档/查询能力来处置）。按迁移脚本的注释，这条是「非空即告警」。
 */
@Component
public class AuditPartitionMaintainer {

    private static final Logger log = LoggerFactory.getLogger(AuditPartitionMaintainer.class);

    /**
     * 向前预建的月数。
     *
     * <p>3 个月是「两次发版间隔」的余量：本维护器在每次启动时补齐，
     * 只要 3 个月内有任意一次重启或发版，分区就不会断档。
     * 取更大值只会让「未来分区」列表变长，不增加安全性——
     * 因为一旦停止发版超过 3 个月，DEFAULT 分区依然会兜住数据（不丢，只是难归档）。
     */
    private static final int MONTHS_AHEAD = 3;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造维护器。
     *
     * @param jdbcTemplate JDBC 模板
     */
    public AuditPartitionMaintainer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 应用就绪后补齐分区。 */
    @EventListener(ApplicationReadyEvent.class)
    public void ensurePartitions() {
        YearMonth current = YearMonth.from(ZonedDateTime.now(ZoneOffset.UTC));
        List<String> created = new ArrayList<>();
        List<String> failures = new ArrayList<>();

        for (int offset = 0; offset <= MONTHS_AHEAD; offset++) {
            YearMonth month = current.plusMonths(offset);
            String partition = ArchivePartitionName.of(month).value();
            boolean existed = partitionExists(partition);
            try {
                createPartition(month, partition);
            } catch (DataAccessException e) {
                failures.add(partition + "（" + e.getMostSpecificCause().getMessage() + "）");
                continue;
            }
            if (!existed) {
                created.add(partition);
            }
        }

        if (!failures.isEmpty()) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_EXPORT_FAILED,
                    "审计分区预建失败，本月的审计记录将落进 audit_log_default 且无法归档："
                            + String.join("；", failures));
        }
        log.info("审计分区已就绪：当前 {}，预建至 {}，本次新建 {}",
                current, current.plusMonths(MONTHS_AHEAD), created.isEmpty() ? "无" : created);

        warnIfDefaultPartitionNotEmpty();
    }

    private void createPartition(YearMonth month, String partition) {
        ArchivePartitionName name = ArchivePartitionName.of(month);
        // 分区名来自值对象（正则卡死），时间边界由同一个值对象推导——
        // 这里没有任何来自外部的字符串
        jdbcTemplate.execute(
                "CREATE TABLE IF NOT EXISTS core." + partition
                        + " PARTITION OF core.audit_log FOR VALUES FROM ('"
                        + name.rangeStart() + "') TO ('" + name.rangeEnd() + "')");
    }

    private boolean partitionExists(String partition) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_class c"
                        + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = 'core' AND c.relname = ? AND c.relkind = 'r'",
                Long.class,
                partition);
        return count != null && count > 0L;
    }

    private void warnIfDefaultPartitionNotEmpty() {
        Long rows = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM core.audit_log_default", Long.class);
        if (rows != null && rows > 0L) {
            log.warn(
                    "core.audit_log_default 分区非空（{} 行）：说明曾漏建分区，"
                            + "该分区的数据无法通过归档流程处置，需人工搬运到正确的月份分区。"
                            + "搬运前请勿删除 DEFAULT 分区",
                    rows);
        }
    }
}
