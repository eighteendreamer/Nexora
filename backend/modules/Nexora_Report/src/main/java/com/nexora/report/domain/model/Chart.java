package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import java.time.Instant;
import java.util.List;

/**
 * 图表聚合（{@code 02} §三）。
 *
 * <h2>⚠️ 没有 {@code changeDataset}</h2>
 * <p>换数据集 = 换图表的全部语义（列都变了）。要换就**新建一个图表**
 * （{@code 09} 有反射守卫断言这个方法不存在）。
 *
 * <h2>⚠️ 类型 × 载荷的搭配在这里校验</h2>
 * <p>{@link ChartType#requirePayload} 是唯一应用层实现（库层是第二道）。
 */
public final class Chart {

    /** 描述上限。 */
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    /** 维度上限。 */
    public static final int MAX_DIMENSIONS = 3;

    /** 度量上限。 */
    public static final int MAX_METRICS = 5;

    private final Long id;
    private final long tenantId;
    private final ReportName name;
    private final String description;
    private final long datasetId;
    private final ChartType type;
    private final List<String> groupBy;
    private final List<MetricSpec> metrics;
    private final ChartOptions options;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;
    private final Instant deletedAt;

    private Chart(
            Long id,
            long tenantId,
            ReportName name,
            String description,
            long datasetId,
            ChartType type,
            List<String> groupBy,
            List<MetricSpec> metrics,
            ChartOptions options,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.name = name;
        this.description = description;
        this.datasetId = datasetId;
        this.type = type;
        this.groupBy = groupBy;
        this.metrics = metrics;
        this.options = options;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.deletedAt = deletedAt;
    }

    /**
     * 新建图表。
     *
     * @param tenantId    租户
     * @param name        名字
     * @param description 描述（可空）
     * @param datasetId   数据集
     * @param type        类型
     * @param groupBy     维度列（可空）
     * @param metrics     度量（可空 —— 只有 TABLE 允许空）
     * @param options     选项（可空 → 默认）
     * @param now         时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Chart create(
            long tenantId,
            String name,
            String description,
            Long datasetId,
            ChartType type,
            List<String> groupBy,
            List<MetricSpec> metrics,
            ChartOptions options,
            Instant now) {
        if (datasetId == null) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_DATASET_NOT_FOUND, "必须指定数据集（datasetId）");
        }
        if (type == null) {
            throw new NexoraException(ReportErrorCode.REPORT_CHART_TYPE_INVALID, "必须指定图表类型");
        }
        List<String> dimensions = normalizeDimensions(groupBy);
        List<MetricSpec> metricList = normalizeMetrics(metrics);
        type.requirePayload(dimensions.size(), metricList.size());
        return new Chart(
                null, tenantId, ReportName.of(name), normalizeDescription(description), datasetId,
                type, dimensions, metricList,
                options == null ? ChartOptions.defaults() : options,
                0L, now, now, null);
    }

    /**
     * 从持久化恢复。
     *
     * @param id          标识
     * @param tenantId    租户
     * @param name        名字
     * @param description 描述
     * @param datasetId   数据集
     * @param type        类型
     * @param groupBy     维度
     * @param metrics     度量
     * @param options     选项
     * @param version     版本
     * @param createdAt   创建
     * @param updatedAt   更新
     * @param deletedAt   删除
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Chart restore(
            Long id,
            long tenantId,
            String name,
            String description,
            long datasetId,
            ChartType type,
            List<String> groupBy,
            List<MetricSpec> metrics,
            ChartOptions options,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        return new Chart(
                id, tenantId, new ReportName(name), description, datasetId, type,
                groupBy == null ? List.of() : List.copyOf(groupBy),
                metrics == null ? List.of() : List.copyOf(metrics),
                options == null ? ChartOptions.defaults() : options,
                version, createdAt, updatedAt, deletedAt);
    }

    /**
     * 改名。
     *
     * @param newName 新名字
     * @param now     时间
     * @return 新实例
     */
    public Chart rename(String newName, Instant now) {
        return copy(ReportName.of(newName), description, type, groupBy, metrics, options, now);
    }

    /**
     * 改描述。
     *
     * @param text 新描述
     * @param now  时间
     * @return 新实例
     */
    public Chart changeDescription(String text, Instant now) {
        return copy(name, normalizeDescription(text), type, groupBy, metrics, options, now);
    }

    /**
     * 重配（类型 + 维度 + 度量 + 选项）。
     *
     * @param newType    新类型（可空 = 不改）
     * @param newGroupBy 新维度（可空 = 不改）
     * @param newMetrics 新度量（可空 = 不改）
     * @param newOptions 新选项（可空 = 不改）
     * @param now        时间
     * @return 新实例
     */
    public Chart reconfigure(
            ChartType newType,
            List<String> newGroupBy,
            List<MetricSpec> newMetrics,
            ChartOptions newOptions,
            Instant now) {
        ChartType nextType = newType == null ? type : newType;
        List<String> nextDimensions = newGroupBy == null ? groupBy : normalizeDimensions(newGroupBy);
        List<MetricSpec> nextMetrics = newMetrics == null ? metrics : normalizeMetrics(newMetrics);
        ChartOptions nextOptions = newOptions == null ? options : newOptions;
        nextType.requirePayload(nextDimensions.size(), nextMetrics.size());
        return copy(name, description, nextType, nextDimensions, nextMetrics, nextOptions, now);
    }

    /**
     * 软删。
     *
     * @param now 时间
     * @return 新实例
     */
    public Chart softDelete(Instant now) {
        if (deletedAt != null) {
            throw new NexoraException(ReportErrorCode.REPORT_ALREADY_DELETED, "该图表已被删除");
        }
        return new Chart(
                id, tenantId, name, description, datasetId, type, groupBy, metrics, options,
                version, createdAt, now, now);
    }

    /** 维度归一（去空白、去重、≤3）。 */
    private static List<String> normalizeDimensions(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.size() > MAX_DIMENSIONS) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_CHART_TYPE_INVALID,
                    "维度最多 " + MAX_DIMENSIONS + " 个，实际：" + raw.size());
        }
        List<String> out = new java.util.ArrayList<>();
        for (String column : raw) {
            if (column == null || column.isBlank()) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_COLUMN_NOT_FOUND, "维度列名不能为空");
            }
            String trimmed = column.trim();
            if (out.contains(trimmed)) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_CHART_TYPE_INVALID, "维度列重复：" + trimmed);
            }
            out.add(trimmed);
        }
        return List.copyOf(out);
    }

    /** 度量归一（≤5）。 */
    private static List<MetricSpec> normalizeMetrics(List<MetricSpec> raw) {
        if (raw == null) {
            return List.of();
        }
        if (raw.size() > MAX_METRICS) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_METRIC_INVALID,
                    "度量最多 " + MAX_METRICS + " 个，实际：" + raw.size());
        }
        return List.copyOf(raw);
    }

    private static String normalizeDescription(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_NAME_INVALID,
                    "描述不能超过 " + MAX_DESCRIPTION_LENGTH + " 个字符");
        }
        return trimmed;
    }

    @SuppressWarnings("ParameterNumber")
    private Chart copy(
            ReportName nextName,
            String nextDescription,
            ChartType nextType,
            List<String> nextGroupBy,
            List<MetricSpec> nextMetrics,
            ChartOptions nextOptions,
            Instant now) {
        return new Chart(
                id, tenantId, nextName, nextDescription, datasetId, nextType, nextGroupBy,
                nextMetrics, nextOptions, version, createdAt, now, deletedAt);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 名字 */
    public ReportName name() {
        return name;
    }

    /** @return 描述 */
    public String description() {
        return description;
    }

    /** @return 数据集 */
    public long datasetId() {
        return datasetId;
    }

    /** @return 类型 */
    public ChartType type() {
        return type;
    }

    /** @return 维度列 */
    public List<String> groupBy() {
        return groupBy;
    }

    /** @return 度量 */
    public List<MetricSpec> metrics() {
        return metrics;
    }

    /** @return 选项 */
    public ChartOptions options() {
        return options;
    }

    /** @return 版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return 删除时间 */
    public Instant deletedAt() {
        return deletedAt;
    }
}
