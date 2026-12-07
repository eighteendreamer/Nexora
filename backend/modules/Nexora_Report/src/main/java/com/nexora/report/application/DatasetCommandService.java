package com.nexora.report.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.report.application.command.ReportRequests;
import com.nexora.report.domain.model.Dataset;
import com.nexora.report.domain.repository.ChartStore;
import com.nexora.report.domain.repository.DatasetStore;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 数据集写操作（{@code 04} §2.1 端点 2 / 4 / 5）。
 *
 * <p>⚠️ 三个端点都是高危（428）：建 / 改数据集 = 定义「取什么数」，
 * 删数据集 = 让引用它的图表全部失效。
 */
@Component("reportDatasetCommandService")
public class DatasetCommandService {

    private final DatasetStore datasetStore;

    private final ChartStore chartStore;

    private final ReportWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param datasetStore 数据集仓储
     * @param chartStore   图表仓储（引用检查）
     * @param writeSupport 写支持
     */
    public DatasetCommandService(
            DatasetStore datasetStore, ChartStore chartStore, ReportWriteSupport writeSupport) {
        this.datasetStore = datasetStore;
        this.chartStore = chartStore;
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
    public ReportViews.DatasetView create(
            long tenantId, ReportRequests.SaveDataset request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "新建数据集");
        TenantContext.requireBusinessId(tenantId);
        Dataset created = datasetStore.insert(Dataset.create(
                tenantId,
                request.name(),
                request.description(),
                request.connectionId(),
                request.projectId(),
                request.sqlText(),
                request.parameters(),
                now));
        writeSupport.audit(
                created.id(),
                ReportWriteSupport.ACTION_DATASET_SAVE,
                true,
                "新建数据集「" + created.name().value() + "」（连接 " + created.connectionId()
                        + "，参数 " + created.parameters().size() + " 个）");
        return ReportViews.DatasetView.of(created, 0L);
    }

    /**
     * 修改。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param request  请求
     * @param now      时间
     * @return 视图
     */
    @Transactional
    public ReportViews.DatasetView update(
            long tenantId, long id, ReportRequests.UpdateDataset request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "修改数据集");
        if (request.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改数据集必须携带 version（乐观锁）");
        }
        Dataset current = datasetStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                com.nexora.report.domain.ReportErrorCode.REPORT_DATASET_NOT_FOUND, "数据集不存在"));
        ReportWriteSupport.requireVersionMatches(request.version(), current.version());

        boolean sqlChanged = request.sqlText() != null
                && !request.sqlText().trim().equals(current.sql().value());
        Dataset updated = current;
        if (request.name() != null) {
            updated = updated.rename(request.name(), now);
        }
        if (request.description() != null) {
            updated = updated.changeDescription(request.description(), now);
        }
        if (request.connectionId() != null) {
            updated = updated.changeConnection(request.connectionId(), now);
        }
        if (Boolean.TRUE.equals(request.clearProject())) {
            updated = updated.changeProject(null, now);
        } else if (request.projectId() != null) {
            updated = updated.changeProject(request.projectId(), now);
        }
        if (request.sqlText() != null || request.parameters() != null) {
            updated = updated.changeSql(request.sqlText(), request.parameters(), now);
        }
        Dataset persisted = datasetStore.updateWithVersion(updated)
                .orElseThrow(ReportWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                ReportWriteSupport.ACTION_DATASET_SAVE,
                true,
                "修改数据集「" + persisted.name().value() + "」"
                        + (sqlChanged ? "（⚠️ SQL 已改，列快照已清空，引用它的 "
                                + chartStore.countByDataset(tenantId, persisted.id())
                                + " 个图表需重新校验）" : ""));
        return ReportViews.DatasetView.of(
                persisted, chartStore.countByDataset(tenantId, persisted.id()));
    }

    /**
     * 软删（⚠️ 有图表引用 → 409）。
     *
     * @param tenantId  租户
     * @param id        标识
     * @param confirmed 二次确认
     * @param now       时间
     */
    @Transactional
    public void delete(long tenantId, long id, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "删除数据集");
        Dataset current = datasetStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                com.nexora.report.domain.ReportErrorCode.REPORT_DATASET_NOT_FOUND, "数据集不存在"));
        long referencing = chartStore.countByDataset(tenantId, id);
        if (referencing > 0) {
            throw new NexoraException(
                    com.nexora.report.domain.ReportErrorCode.REPORT_DATASET_IN_USE,
                    "该数据集仍被 " + referencing + " 个图表引用 —— 请先删除或改指向那些图表");
        }
        if (!datasetStore.markDeleted(tenantId, id, now)) {
            throw new NexoraException(
                    com.nexora.report.domain.ReportErrorCode.REPORT_ALREADY_DELETED,
                    "该数据集已被删除");
        }
        writeSupport.audit(
                id,
                ReportWriteSupport.ACTION_DATASET_DELETE,
                true,
                "删除数据集「" + current.name().value() + "」");
    }
}
