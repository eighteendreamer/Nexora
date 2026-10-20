package com.nexora.report.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.Chart;
import com.nexora.report.domain.model.Dashboard;
import com.nexora.report.domain.model.Dataset;
import com.nexora.report.domain.repository.ChartStore;
import com.nexora.report.domain.repository.DashboardStore;
import com.nexora.report.domain.repository.DatasetStore;
import com.nexora.report.infrastructure.ReportSettings;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 定义查询（数据集 / 图表 / 看板 / 限额）—— {@code 04} 的读端点。
 *
 * <p>⚠️ 「取数」不在这里（在 {@link ReportDataService}）：定义读与数据读的权限点不同
 * （{@code view} vs {@code run}），放在一起会让「忘记加 run 校验」变得容易。
 */
@Component("reportQueryService")
public class ReportQueryService {

    private final DatasetStore datasetStore;

    private final ChartStore chartStore;

    private final DashboardStore dashboardStore;

    private final ReportSettings settings;

    /**
     * 构造。
     *
     * @param datasetStore   数据集仓储
     * @param chartStore     图表仓储
     * @param dashboardStore 看板仓储
     * @param settings       配置
     */
    public ReportQueryService(
            DatasetStore datasetStore,
            ChartStore chartStore,
            DashboardStore dashboardStore,
            ReportSettings settings) {
        this.datasetStore = datasetStore;
        this.chartStore = chartStore;
        this.dashboardStore = dashboardStore;
        this.settings = settings;
    }

    /**
     * 数据集分页。
     *
     * @param tenantId 租户
     * @param keyword  名字模糊（可空）
     * @param page     页码
     * @param pageSize 每页条数（超上限 → 夹取）
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<ReportViews.DatasetView> pageDatasets(
            long tenantId, String keyword, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), settings.pageMaxSize(tenantId));
        PageSlice<Dataset> slice =
                datasetStore.search(tenantId, keyword, (safePage - 1) * safeSize, safeSize);
        List<ReportViews.DatasetView> records = slice.items().stream()
                .map(dataset -> ReportViews.DatasetView.of(
                        dataset, chartStore.countByDataset(tenantId, dataset.id())))
                .toList();
        return PageResult.of(records, safePage, safeSize, slice.total());
    }

    /**
     * 数据集详情。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 视图
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public ReportViews.DatasetView dataset(long tenantId, long id) {
        Dataset dataset = requireDataset(tenantId, id);
        return ReportViews.DatasetView.of(dataset, chartStore.countByDataset(tenantId, id));
    }

    /**
     * 图表分页。
     *
     * @param tenantId  租户
     * @param datasetId 数据集（可空）
     * @param page      页码
     * @param pageSize  每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<ReportViews.ChartView> pageCharts(
            long tenantId, Long datasetId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), settings.pageMaxSize(tenantId));
        PageSlice<Chart> slice =
                chartStore.search(tenantId, datasetId, (safePage - 1) * safeSize, safeSize);
        List<ReportViews.ChartView> records = slice.items().stream()
                .map(chart -> ReportViews.ChartView.of(chart, nameOf(tenantId, chart.datasetId())))
                .toList();
        return PageResult.of(records, safePage, safeSize, slice.total());
    }

    /**
     * 图表详情。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 视图
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public ReportViews.ChartView chart(long tenantId, long id) {
        Chart chart = requireChart(tenantId, id);
        return ReportViews.ChartView.of(chart, nameOf(tenantId, chart.datasetId()));
    }

    /**
     * 看板分页。
     *
     * @param tenantId 租户
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<ReportViews.DashboardView> pageDashboards(
            long tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), settings.pageMaxSize(tenantId));
        PageSlice<Dashboard> slice =
                dashboardStore.search(tenantId, (safePage - 1) * safeSize, safeSize);
        return PageResult.of(
                slice.items().stream().map(ReportViews.DashboardView::of).toList(),
                safePage,
                safeSize,
                slice.total());
    }

    /**
     * 看板详情。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 视图
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public ReportViews.DashboardView dashboard(long tenantId, long id) {
        return ReportViews.DashboardView.of(requireDashboard(tenantId, id));
    }

    /**
     * 限额。
     *
     * @param tenantId 租户
     * @return 视图
     */
    public ReportViews.LimitsView limits(long tenantId) {
        return new ReportViews.LimitsView(
                settings.maxRows(tenantId), settings.maxGroups(tenantId),
                settings.pageMaxSize(tenantId));
    }

    /**
     * 取数据集或 404。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在 / 已删 / 跨租户（404 —— **刻意不区分**）
     */
    @Transactional(readOnly = true)
    public Dataset requireDataset(long tenantId, long id) {
        return datasetStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_DATASET_NOT_FOUND, "数据集不存在"));
    }

    /**
     * 取图表或 404。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public Chart requireChart(long tenantId, long id) {
        return chartStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_CHART_NOT_FOUND, "图表不存在"));
    }

    /**
     * 取看板或 404。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public Dashboard requireDashboard(long tenantId, long id) {
        return dashboardStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_DASHBOARD_NOT_FOUND, "看板不存在"));
    }

    private String nameOf(long tenantId, long datasetId) {
        return datasetStore.findById(tenantId, datasetId)
                .map(dataset -> dataset.name().value())
                .orElse(null);
    }
}
