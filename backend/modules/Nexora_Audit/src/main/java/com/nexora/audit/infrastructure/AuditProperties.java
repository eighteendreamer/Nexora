package com.nexora.audit.infrastructure;

import com.nexora.audit.domain.AuditSettings;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 本模块配置，实现领域层的 {@link AuditSettings} 端口。
 *
 * <p>示例：
 * <pre>
 * nexora:
 *   audit:
 *     retention-online-days: 180
 *     retention-archive-days: 1095
 *     query-max-days: 90
 *     statistics-max-days: 31
 *     export-row-limit: 100000
 *     export-max-bytes: 209715200
 *     default-page-size: 20
 *     max-page-size: 100
 *     archive-root: /var/lib/nexora/audit-archive
 *     trusted-proxies:
 *       - 10.0.0.1
 * </pre>
 *
 * <p><strong>默认值刻意与 {@code 01-module-design.md} §4.6 的数字一致</strong>，
 * 但注意两层保留期的<strong>语义差别</strong>（该节已按
 * {@code 10-open-questions.md} §3.3 修正）：
 * <ul>
 *   <li>{@code retentionOnlineDays = 180} 是<strong>在线保留期</strong>——
 *       记录留在分区表里、接口可直接查到。它只是「何时<em>可以</em>归档」的判据，
 *       归档是<strong>人工触发</strong>的，所以实际在线时间只会更长，不会更短。</li>
 *   <li>{@code retentionArchiveDays = 1095} 是<strong>归档保留期</strong>——
 *       记录已 detach 成文件后仍必须留存的时间。它是<strong>建议值</strong>，
 *       不是法定依据（「等保三级 3 年」未能从一手来源核实）。</li>
 * </ul>
 * 把两者混成一个「保留 180 天」会让「归档文件什么时候可以删」失去判据。
 *
 * <p><strong>{@code archiveRoot} 必须显式配置</strong>：默认值取进程工作目录下的
 * {@code data/audit-archive}，只为了让本地开发与测试能直接跑起来。
 * 生产环境不配它等于把归档文件写进部署目录——一次发版就会被清掉，
 * 而那是<strong>唯一的数据副本</strong>。
 */
@ConfigurationProperties(prefix = "nexora.audit")
public class AuditProperties implements AuditSettings {

    /** 在线保留期（天）。 */
    private int retentionOnlineDays = 180;

    /** 归档保留期（天）。 */
    private int retentionArchiveDays = 1095;

    /** 列表与详情查询的时间窗口上限（天）。 */
    private int queryMaxDays = 90;

    /** 统计查询的时间窗口上限（天）。比列表更严：聚合比逐行读取更贵。 */
    private int statisticsMaxDays = 31;

    /** 单次导出的行数上限。 */
    private int exportRowLimit = 100_000;

    /** 单次导出的字节上限，默认 200MB。 */
    private long exportMaxBytes = 200L * 1024L * 1024L;

    /** 默认每页条数。 */
    private int defaultPageSize = 20;

    /** 每页条数上限。 */
    private int maxPageSize = 100;

    /** 归档根目录。 */
    private String archiveRoot = "data/audit-archive";

    /** 可信反向代理地址列表。 */
    private List<String> trustedProxies = new ArrayList<>();

    @Override
    public int retentionOnlineDays() {
        return retentionOnlineDays;
    }

    public void setRetentionOnlineDays(int retentionOnlineDays) {
        this.retentionOnlineDays = retentionOnlineDays;
    }

    @Override
    public int retentionArchiveDays() {
        return retentionArchiveDays;
    }

    public void setRetentionArchiveDays(int retentionArchiveDays) {
        this.retentionArchiveDays = retentionArchiveDays;
    }

    @Override
    public int queryMaxDays() {
        return queryMaxDays;
    }

    public void setQueryMaxDays(int queryMaxDays) {
        this.queryMaxDays = queryMaxDays;
    }

    @Override
    public int statisticsMaxDays() {
        return statisticsMaxDays;
    }

    public void setStatisticsMaxDays(int statisticsMaxDays) {
        this.statisticsMaxDays = statisticsMaxDays;
    }

    @Override
    public int exportRowLimit() {
        return exportRowLimit;
    }

    public void setExportRowLimit(int exportRowLimit) {
        this.exportRowLimit = exportRowLimit;
    }

    @Override
    public long exportMaxBytes() {
        return exportMaxBytes;
    }

    public void setExportMaxBytes(long exportMaxBytes) {
        this.exportMaxBytes = exportMaxBytes;
    }

    @Override
    public int defaultPageSize() {
        return defaultPageSize;
    }

    public void setDefaultPageSize(int defaultPageSize) {
        this.defaultPageSize = defaultPageSize;
    }

    @Override
    public int maxPageSize() {
        return maxPageSize;
    }

    public void setMaxPageSize(int maxPageSize) {
        this.maxPageSize = maxPageSize;
    }

    @Override
    public String archiveRoot() {
        return archiveRoot;
    }

    public void setArchiveRoot(String archiveRoot) {
        this.archiveRoot = archiveRoot;
    }

    @Override
    public List<String> trustedProxies() {
        return List.copyOf(trustedProxies);
    }

    public void setTrustedProxies(List<String> trustedProxies) {
        this.trustedProxies = trustedProxies == null ? new ArrayList<>() : trustedProxies;
    }
}
