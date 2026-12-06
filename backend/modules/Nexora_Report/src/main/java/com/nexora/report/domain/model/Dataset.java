package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.service.SqlParameters;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 数据集聚合（{@code 02} §二）。
 *
 * <h2>⚠️⚠️ 改 SQL 或换连接 → <b>清空列快照</b></h2>
 * <p>旧列快照对新 SQL 是**假的**（{@code 01} D1808）。不清空会让图表拿着旧列名去渲染，
 * 而 M17 会报「列不存在」—— 那是一个**数据库错误**，用户看不懂。
 *
 * <h2>⚠️ 未校验不能渲染</h2>
 * <p>{@code validatedAt == null} 时应用层拒绝渲染（{@link #requireValidated()}）。
 */
public final class Dataset {

    /** 描述上限（与库层 `varchar(200)` 同宽）。 */
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private final Long id;
    private final long tenantId;
    private final ReportName name;
    private final String description;
    private final long connectionId;
    private final Long projectId;
    private final SqlText sql;
    private final List<DatasetParameter> parameters;
    private final List<ColumnMeta> columns;
    private final Instant validatedAt;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;
    private final Instant deletedAt;

    @SuppressWarnings("ParameterNumber")
    private Dataset(
            Long id,
            long tenantId,
            ReportName name,
            String description,
            long connectionId,
            Long projectId,
            SqlText sql,
            List<DatasetParameter> parameters,
            List<ColumnMeta> columns,
            Instant validatedAt,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.name = name;
        this.description = description;
        this.connectionId = connectionId;
        this.projectId = projectId;
        this.sql = sql;
        this.parameters = parameters;
        this.columns = columns;
        this.validatedAt = validatedAt;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.deletedAt = deletedAt;
    }

    /** 新建数据集（兼容旧签名）。 */
    public static Dataset create(
            long tenantId,
            String name,
            String description,
            Long connectionId,
            String sqlText,
            List<DatasetParameter> parameters,
            Instant now) {
        return create(tenantId, name, description, connectionId, null, sqlText, parameters, now);
    }

    /** 新建数据集（含可选所属项目）。 */
    @SuppressWarnings("ParameterNumber")
    public static Dataset create(
            long tenantId,
            String name,
            String description,
            Long connectionId,
            Long projectId,
            String sqlText,
            List<DatasetParameter> parameters,
            Instant now) {
        if (connectionId == null) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_CONNECTION_NOT_FOUND, "必须指定数据库连接（connectionId）");
        }
        return new Dataset(
                null,
                tenantId,
                ReportName.of(name),
                normalizeDescription(description),
                connectionId,
                normalizeProjectId(projectId),
                new SqlText(sqlText),
                DatasetParameter.parseList(parameters),
                null,
                null,
                0L,
                now,
                now,
                null);
    }

    /** 从持久化恢复（兼容旧签名）。 */
    @SuppressWarnings("ParameterNumber")
    public static Dataset restore(
            Long id,
            long tenantId,
            String name,
            String description,
            long connectionId,
            String sqlText,
            List<DatasetParameter> parameters,
            List<ColumnMeta> columns,
            Instant validatedAt,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        return restore(
                id, tenantId, name, description, connectionId, null, sqlText, parameters,
                columns, validatedAt, version, createdAt, updatedAt, deletedAt);
    }

    /** 从持久化恢复（含所属项目）。 */
    @SuppressWarnings("ParameterNumber")
    public static Dataset restore(
            Long id,
            long tenantId,
            String name,
            String description,
            long connectionId,
            Long projectId,
            String sqlText,
            List<DatasetParameter> parameters,
            List<ColumnMeta> columns,
            Instant validatedAt,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        return new Dataset(
                id, tenantId, new ReportName(name), description, connectionId, projectId,
                new SqlText(sqlText),
                parameters == null ? List.of() : List.copyOf(parameters),
                columns == null ? null : List.copyOf(columns),
                validatedAt, version, createdAt, updatedAt, deletedAt);
    }

    /**
     * 改名。
     *
     * @param newName 新名字
     * @param now     时间
     * @return 新实例
     */
    public Dataset rename(String newName, Instant now) {
        return copy(ReportName.of(newName), description, connectionId, sql, parameters, columns,
                validatedAt, now);
    }

    /**
     * 改描述（空 → 清空）。
     *
     * @param text 新描述
     * @param now  时间
     * @return 新实例
     */
    public Dataset changeDescription(String text, Instant now) {
        return copy(name, normalizeDescription(text), connectionId, sql, parameters, columns,
                validatedAt, now);
    }

    /**
     * 改 SQL 或参数（⚠️ **清空列快照与校验时刻**）。
     *
     * @param sqlText    新 SQL（可空 = 不改）
     * @param newParams  新参数（可空 = 不改）
     * @param now        时间
     * @return 新实例
     */
    public Dataset changeSql(String sqlText, List<DatasetParameter> newParams, Instant now) {
        SqlText nextSql = sqlText == null ? sql : new SqlText(sqlText);
        List<DatasetParameter> nextParams =
                newParams == null ? parameters : DatasetParameter.parseList(newParams);
        boolean changed = !nextSql.value().equals(sql.value()) || !nextParams.equals(parameters);
        if (!changed) {
            return this;
        }
        return copy(name, description, connectionId, nextSql, nextParams, null, null, now);
    }

    /**
     * 换连接（⚠️ **同样清空列快照** —— 换数据源等于换数据）。
     *
     * @param newConnectionId 新连接
     * @param now             时间
     * @return 新实例
     */
    public Dataset changeConnection(Long newConnectionId, Instant now) {
        if (newConnectionId == null || newConnectionId == connectionId) {
            return this;
        }
        return copy(name, description, newConnectionId, projectId, sql, parameters, null, null, now);
    }

    /** 改所属项目（null = 解绑；不影响 SQL 列快照）。 */
    public Dataset changeProject(Long newProjectId, Instant now) {
        Long normalized = normalizeProjectId(newProjectId);
        if (java.util.Objects.equals(projectId, normalized)) {
            return this;
        }
        return copy(name, description, connectionId, normalized, sql, parameters, columns, validatedAt, now);
    }

    /**
     * 记录校验结果。
     *
     * @param snapshot 列快照
     * @param now      时间
     * @return 新实例
     */
    public Dataset applyValidation(List<ColumnMeta> snapshot, Instant now) {
        if (snapshot == null || snapshot.isEmpty()) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_SQL_INVALID, "校验结果没有列 —— 这条 SQL 没有返回任何列");
        }
        return copy(name, description, connectionId, sql, parameters,
                List.copyOf(snapshot), now, now);
    }

    /**
     * 软删。
     *
     * @param now 时间
     * @return 新实例
     */
    public Dataset softDelete(Instant now) {
        if (deletedAt != null) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_ALREADY_DELETED, "该数据集已被删除");
        }
        return new Dataset(
                id, tenantId, name, description, connectionId, projectId, sql, parameters, columns,
                validatedAt, version, createdAt, now, now);
    }

    /**
     * 要求已校验（渲染前置）。
     *
     * @throws NexoraException 未校验（400）
     */
    public void requireValidated() {
        if (validatedAt == null || columns == null) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_DATASET_NOT_VALIDATED,
                    "数据集「" + name.value() + "」尚未校验 —— 请先点「校验」");
        }
    }

    /**
     * SQL 里引用了、但**没有声明**的参数名（⚠️ 只告警，不拒绝 —— {@code 02} §2.2）。
     *
     * <p>为什么只告警：文本扫描会把字符串字面量里的 {@code :x} 误当参数（罕见）。
     * 真实校验发生在替换时（替换不到 → 400 {@code PARAMETER_MISSING}）。
     *
     * @return 未声明的参数名（按出现顺序，去重）
     */
    public List<String> undeclaredParameters() {
        List<String> declared = parameters.stream().map(DatasetParameter::name).toList();
        List<String> missing = new ArrayList<>();
        for (String found : SqlParameters.referencedNames(sql.value())) {
            if (!declared.contains(found) && !missing.contains(found)) {
                missing.add(found);
            }
        }
        return missing;
    }

    /** 描述归一（空白 → null；超长 → 400）。 */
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
    private Dataset copy(
            ReportName nextName,
            String nextDescription,
            long nextConnectionId,
            SqlText nextSql,
            List<DatasetParameter> nextParameters,
            List<ColumnMeta> nextColumns,
            Instant nextValidatedAt,
            Instant now) {
        return copy(
                nextName, nextDescription, nextConnectionId, projectId, nextSql, nextParameters,
                nextColumns, nextValidatedAt, now);
    }

    @SuppressWarnings("ParameterNumber")
    private Dataset copy(
            ReportName nextName,
            String nextDescription,
            long nextConnectionId,
            Long nextProjectId,
            SqlText nextSql,
            List<DatasetParameter> nextParameters,
            List<ColumnMeta> nextColumns,
            Instant nextValidatedAt,
            Instant now) {
        return new Dataset(
                id, tenantId, nextName, nextDescription, nextConnectionId, nextProjectId, nextSql,
                nextParameters, nextColumns, nextValidatedAt, version, createdAt, now, deletedAt);
    }

    private static Long normalizeProjectId(Long projectId) {
        if (projectId != null && projectId <= 0) {
            throw new NexoraException(ReportErrorCode.REPORT_NAME_INVALID, "所属项目标识非法");
        }
        return projectId;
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

    /** @return 连接 */
    public long connectionId() {
        return connectionId;
    }

    /** @return 所属项目（可空） */
    public Long projectId() {
        return projectId;
    }

    /** @return SQL */
    public SqlText sql() {
        return sql;
    }

    /** @return 参数 */
    public List<DatasetParameter> parameters() {
        return parameters;
    }

    /** @return 列快照（未校验为 null） */
    public List<ColumnMeta> columns() {
        return columns;
    }

    /** @return 校验时刻（未校验为 null） */
    public Instant validatedAt() {
        return validatedAt;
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
