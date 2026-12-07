package com.nexora.report.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.report.application.command.ReportRequests;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.Chart;
import com.nexora.report.domain.model.ChartType;
import com.nexora.report.domain.repository.ChartStore;
import com.nexora.report.domain.repository.DatasetStore;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 图表写操作（{@code 04} §2.2 端点 8 / 10 / 11）。 */
@Component("reportChartCommandService")
public class ChartCommandService {

    private final ChartStore chartStore;

    private final DatasetStore datasetStore;

    private final ReportWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param chartStore   图表仓储
     * @param datasetStore 数据集仓储（存在性校验）
     * @param writeSupport 写支持
     */
    public ChartCommandService(
            ChartStore chartStore, DatasetStore datasetStore, ReportWriteSupport writeSupport) {
        this.chartStore = chartStore;
        this.datasetStore = datasetStore;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建（201）。
     *
     * @param tenantId 租户
     * @param request  请求
     * @param now      时间
     * @return 视图
     */
    @Transactional
    public ReportViews.ChartView create(
            long tenantId, ReportRequests.SaveChart request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "新建图表");
        TenantContext.requireBusinessId(tenantId);
        if (request.datasetId() == null) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_DATASET_NOT_FOUND, "必须指定数据集（datasetId）");
        }
        String datasetName = datasetStore.findById(tenantId, request.datasetId())
                .map(dataset -> dataset.name().value())
                .orElseThrow(() -> new NexoraException(
                        ReportErrorCode.REPORT_DATASET_NOT_FOUND, "数据集不存在"));
        Chart created = chartStore.insert(Chart.create(
                tenantId,
                request.name(),
                request.description(),
                request.datasetId(),
                ChartType.parse(request.chartType()),
                request.groupBy(),
                request.metrics(),
                request.options(),
                now));
        writeSupport.audit(
                created.id(),
                ReportWriteSupport.ACTION_CHART_SAVE,
                true,
                "新建图表「" + created.name().value() + "」（" + created.type() + "，数据集「"
                        + datasetName + "」，维度 " + created.groupBy().size()
                        + " / 度量 " + created.metrics().size() + "）");
        return ReportViews.ChartView.of(created, datasetName);
    }

    /**
     * 修改（含重配）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param request  请求
     * @param now      时间
     * @return 视图
     */
    @Transactional
    public ReportViews.ChartView update(
            long tenantId, long id, ReportRequests.UpdateChart request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "修改图表");
        if (request.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改图表必须携带 version（乐观锁）");
        }
        Chart current = chartStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_CHART_NOT_FOUND, "图表不存在"));
        ReportWriteSupport.requireVersionMatches(request.version(), current.version());

        Chart updated = current;
        if (request.name() != null) {
            updated = updated.rename(request.name(), now);
        }
        if (request.description() != null) {
            updated = updated.changeDescription(request.description(), now);
        }
        if (request.chartType() != null || request.groupBy() != null
                || request.metrics() != null || request.options() != null) {
            updated = updated.reconfigure(
                    request.chartType() == null ? null : ChartType.parse(request.chartType()),
                    request.groupBy(),
                    request.metrics(),
                    request.options(),
                    now);
        }
        Chart persisted = chartStore.updateWithVersion(updated)
                .orElseThrow(ReportWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                ReportWriteSupport.ACTION_CHART_SAVE,
                true,
                "修改图表「" + persisted.name().value() + "」（" + persisted.type() + "）");
        String datasetName = datasetStore.findById(tenantId, persisted.datasetId())
                .map(dataset -> dataset.name().value())
                .orElse(null);
        return ReportViews.ChartView.of(persisted, datasetName);
    }

    /**
     * 软删（⚠️ **不检查**看板引用 —— {@code 04} §五）。
     *
     * @param tenantId  租户
     * @param id        标识
     * @param confirmed 二次确认
     * @param now       时间
     */
    @Transactional
    public void delete(long tenantId, long id, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "删除图表");
        Chart current = chartStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_CHART_NOT_FOUND, "图表不存在"));
        if (!chartStore.markDeleted(tenantId, id, now)) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_ALREADY_DELETED, "该图表已被删除");
        }
        writeSupport.audit(
                id,
                ReportWriteSupport.ACTION_CHART_SAVE,
                true,
                "删除图表「" + current.name().value() + "」（看板里会显示为「图表已删除」）");
    }
}
