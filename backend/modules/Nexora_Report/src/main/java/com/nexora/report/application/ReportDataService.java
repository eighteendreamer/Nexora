package com.nexora.report.application;

import com.nexora.database.api.QueryResultSnapshot;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.Chart;
import com.nexora.report.domain.model.ColumnMeta;
import com.nexora.report.domain.model.Dashboard;
import com.nexora.report.domain.model.DashboardItem;
import com.nexora.report.domain.model.Dataset;
import com.nexora.report.domain.model.MetricSpec;
import com.nexora.report.domain.repository.ChartStore;
import com.nexora.report.domain.repository.DashboardStore;
import com.nexora.report.domain.repository.DatasetStore;
import com.nexora.report.domain.service.ChartAggregator;
import com.nexora.report.domain.service.SqlParameters;
import com.nexora.report.infrastructure.ReportSettings;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 取数编排（校验 / 渲染 / 看板 / 导出）—— {@code 04} §2 的 {@code report:run} 与
 * {@code report:export} 端点。
 *
 * <h2>⚠️ 唯一的取数路径</h2>
 * <p>{@code SqlParameters}（替换）→ {@code DatabaseGateway}（M17 执行）→
 * {@code ChartAggregator}（聚合）。**没有第二条**。
 *
 * <h2>⚠️ 校验用「包一层 LIMIT 1」</h2>
 * <p>{@code SELECT * FROM (<用户 SQL>) nx_probe LIMIT 1} —— 目的只是**拿列元数据**，
 * 不取全量数据。⚠️ 这是本模块**唯一**拼接的 SQL 结构（参数替换是另一处）。
 */
@Component("reportDataService")
public class ReportDataService {

    private final DatasetStore datasetStore;

    private final ChartStore chartStore;

    private final DashboardStore dashboardStore;

    private final DatabaseGateway gateway;

    private final ReportSettings settings;

    private final ReportWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param datasetStore 数据集仓储
     * @param chartStore   图表仓储
     * @param dashboardStore 看板仓储
     * @param gateway      M17 网关
     * @param settings     配置
     * @param writeSupport 写支持（导出审计）
     */
    public ReportDataService(
            DatasetStore datasetStore,
            ChartStore chartStore,
            DashboardStore dashboardStore,
            DatabaseGateway gateway,
            ReportSettings settings,
            ReportWriteSupport writeSupport) {
        this.datasetStore = datasetStore;
        this.chartStore = chartStore;
        this.dashboardStore = dashboardStore;
        this.gateway = gateway;
        this.settings = settings;
        this.writeSupport = writeSupport;
    }

    /**
     * 校验数据集（试跑 1 行 + 记列快照）。
     *
     * @param tenantId  租户
     * @param datasetId 数据集
     * @param params    参数取值（可空 —— 缺的用默认值）
     * @param now       时间
     * @return 校验结果
     * @throws NexoraException 不存在（404）/ 缺参数（400）/ M17 的错误（原样）
     */
    public ReportViews.DatasetValidationView validate(
            long tenantId, long datasetId, Map<String, String> params, Instant now) {
        Dataset dataset = requireDataset(tenantId, datasetId);
        String sql = SqlParameters.substitute(dataset.sql().value(), dataset.parameters(), params);
        String trimmedSql = sql.replaceAll("[;\\s]+$", "");
        String probe = "SELECT * FROM (" + trimmedSql + ") nx_probe LIMIT 1";
        QueryResultSnapshot snapshot = gateway.execute(tenantId, dataset.connectionId(), probe, 1);
        List<ColumnMeta> columns = DatabaseGateway.columnsOf(snapshot);
        Dataset validated = dataset.applyValidation(columns, now);
        Dataset persisted = datasetStore.updateWithVersion(validated)
                .orElseThrow(ReportWriteSupport::concurrent);
        return new ReportViews.DatasetValidationView(
                persisted.id(),
                columns,
                persisted.validatedAt(),
                persisted.undeclaredParameters().stream()
                        .map(name -> "SQL 里引用了未声明的参数 :" + name)
                        .toList());
    }

    /**
     * 渲染一张图表。
     *
     * @param tenantId 租户
     * @param chartId  图表
     * @param params   参数取值（可空）
     * @return 数据
     * @throws NexoraException 不存在（404）/ 未校验（400）/ 列不存在（400）/ M17 的错误（原样）
     */
    public ReportViews.ChartDataView render(
            long tenantId, long chartId, Map<String, String> params) {
        Chart chart = chartStore.findById(tenantId, chartId).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_CHART_NOT_FOUND, "图表不存在"));
        return render(tenantId, chart, params);
    }

    /**
     * 导出 CSV（⚠️ 写审计）。
     *
     * @param tenantId 租户
     * @param chartId  图表
     * @param params   参数取值（可空）
     * @return CSV 文本（含 BOM）
     */
    public String exportCsv(long tenantId, long chartId, Map<String, String> params) {
        ReportViews.ChartDataView data = render(tenantId, chartId, params);
        Chart chart = chartStore.findById(tenantId, chartId).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_CHART_NOT_FOUND, "图表不存在"));
        writeSupport.audit(
                chartId,
                ReportWriteSupport.ACTION_DATA_EXPORT,
                true,
                "导出图表「" + chart.name().value() + "」的 CSV（" + data.totalRows() + " 行"
                        + (data.sourceTruncated() ? "，⚠️ 源数据被截断" : "") + "）");
        return CsvWriter.write(data.columns(), data.rows());
    }

    /**
     * 导出的建议文件名。
     *
     * @param chartId 图表
     * @return 文件名
     */
    public String exportFileName(long chartId) {
        return CsvWriter.fileName(chartId);
    }

    /**
     * 渲染一个看板（⚠️ 单图失败不拖垮整块）。
     *
     * @param tenantId    租户
     * @param dashboardId 看板
     * @param params      参数取值（可空）
     * @return 各图结果
     * @throws NexoraException 看板不存在（404）
     */
    public ReportViews.DashboardDataView renderDashboard(
            long tenantId, long dashboardId, Map<String, String> params) {
        Dashboard loaded = requireDashboard(tenantId, dashboardId);
        List<ReportViews.ChartBlock> blocks = new ArrayList<>(loaded.items().size());
        for (DashboardItem item : loaded.items()) {
            try {
                Chart chart = chartStore.findById(tenantId, item.chartId()).orElse(null);
                if (chart == null) {
                    blocks.add(ReportViews.ChartBlock.failed(
                            item.chartId(), null, ReportErrorCode.REPORT_CHART_NOT_FOUND.code(),
                            "图表已被删除"));
                    continue;
                }
                blocks.add(ReportViews.ChartBlock.ok(render(tenantId, chart, params)));
            } catch (NexoraException error) {
                blocks.add(ReportViews.ChartBlock.failed(
                        item.chartId(),
                        null,
                        String.valueOf(error.getErrorCode().code()),
                        error.getMessage()));
            }
        }
        return new ReportViews.DashboardDataView(loaded.id(), blocks);
    }

    private ReportViews.ChartDataView render(
            long tenantId, Chart chart, Map<String, String> params) {
        Dataset dataset = requireDataset(tenantId, chart.datasetId());
        dataset.requireValidated();
        String sql = SqlParameters.substitute(dataset.sql().value(), dataset.parameters(), params);
        int maxRows = settings.maxRows(tenantId);
        QueryResultSnapshot snapshot = gateway.execute(tenantId, dataset.connectionId(), sql, maxRows);
        List<ColumnMeta> sourceColumns = DatabaseGateway.columnsOf(snapshot);

        if (!chart.type().aggregates()) {
            List<List<String>> limited = snapshot.rows().size() > chart.options().limit()
                    ? snapshot.rows().subList(0, chart.options().limit())
                    : snapshot.rows();
            return new ReportViews.ChartDataView(
                    chart.id(),
                    chart.type().name(),
                    sourceColumns,
                    List.copyOf(limited),
                    limited.size(),
                    snapshot.rowCount(),
                    snapshot.rows().size() > chart.options().limit(),
                    snapshot.truncated(),
                    0,
                    snapshot.elapsedMillis(),
                    snapshot.historyId());
        }

        List<MetricSpec> metrics = chart.metrics();
        for (MetricSpec metric : metrics) {
            ColumnMeta column = sourceColumns.stream()
                    .filter(meta -> meta.name().equals(metric.field()))
                    .findFirst()
                    .orElseThrow(() -> new NexoraException(
                            ReportErrorCode.REPORT_COLUMN_NOT_FOUND,
                            "度量字段「" + metric.field() + "」不在查询结果里"));
            if (!column.numeric() && metric.aggregate()
                    != com.nexora.report.domain.model.AggregateType.COUNT) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_METRIC_NOT_NUMERIC,
                        "度量字段「" + metric.field() + "」不是数字列（目标库给的类型：" + column.kind() + "）");
            }
        }
        ChartAggregator.Result aggregated = ChartAggregator.aggregate(
                sourceColumns,
                snapshot.rows(),
                chart.groupBy(),
                metrics,
                settings.maxGroups(tenantId),
                chart.options().sortBy());
        return new ReportViews.ChartDataView(
                chart.id(),
                chart.type().name(),
                aggregated.columns(),
                aggregated.rows(),
                aggregated.totalRows(),
                snapshot.rowCount(),
                aggregated.truncated(),
                snapshot.truncated(),
                aggregated.skippedRows(),
                snapshot.elapsedMillis(),
                snapshot.historyId());
    }

    private Dataset requireDataset(long tenantId, long datasetId) {
        return datasetStore.findById(tenantId, datasetId).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_DATASET_NOT_FOUND, "数据集不存在"));
    }

    private Dashboard requireDashboard(long tenantId, long dashboardId) {
        return dashboardStore.findById(tenantId, dashboardId)
                .orElseThrow(() -> new NexoraException(
                        ReportErrorCode.REPORT_DASHBOARD_NOT_FOUND, "看板不存在"));
    }
}
