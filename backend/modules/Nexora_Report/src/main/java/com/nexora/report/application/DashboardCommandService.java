package com.nexora.report.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.report.application.command.ReportRequests;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.Chart;
import com.nexora.report.domain.model.Dashboard;
import com.nexora.report.domain.model.DashboardItem;
import com.nexora.report.domain.repository.ChartStore;
import com.nexora.report.domain.repository.DashboardStore;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 看板写操作（{@code 04} §2.3 端点 15 / 17 / 18）。
 *
 * <p>⚠️ 写入前**逐项校验图表归属**：引用一个不存在 / 别的租户 / 已删的图表 →
 * 400 {@code DASHBOARD_ITEM_INVALID}（而不是存进去、渲染时才 `ok=false`）。
 */
@Component("reportDashboardCommandService")
public class DashboardCommandService {

    private final DashboardStore dashboardStore;

    private final ChartStore chartStore;

    private final ReportWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param dashboardStore 看板仓储
     * @param chartStore     图表仓储（归属校验）
     * @param writeSupport   写支持
     */
    public DashboardCommandService(
            DashboardStore dashboardStore,
            ChartStore chartStore,
            ReportWriteSupport writeSupport) {
        this.dashboardStore = dashboardStore;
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
    public ReportViews.DashboardView create(
            long tenantId, ReportRequests.SaveDashboard request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "新建看板");
        TenantContext.requireBusinessId(tenantId);
        requireChartsExist(tenantId, request.items());
        Dashboard created = dashboardStore.insert(Dashboard.create(
                tenantId, request.name(), request.description(), request.items(), now));
        writeSupport.audit(
                created.id(),
                ReportWriteSupport.ACTION_DASHBOARD_SAVE,
                true,
                "新建看板「" + created.name().value() + "」（" + created.items().size() + " 个图表）");
        return ReportViews.DashboardView.of(created);
    }

    /**
     * 修改（⚠️ 布局**整体替换**）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param request  请求
     * @param now      时间
     * @return 视图
     */
    @Transactional
    public ReportViews.DashboardView update(
            long tenantId, long id, ReportRequests.UpdateDashboard request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "修改看板");
        if (request.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改看板必须携带 version（乐观锁）");
        }
        Dashboard current = dashboardStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_DASHBOARD_NOT_FOUND, "看板不存在"));
        ReportWriteSupport.requireVersionMatches(request.version(), current.version());
        if (request.items() != null) {
            requireChartsExist(tenantId, request.items());
        }

        Dashboard updated = current;
        if (request.name() != null) {
            updated = updated.rename(request.name(), now);
        }
        if (request.description() != null) {
            updated = updated.changeDescription(request.description(), now);
        }
        if (request.items() != null) {
            updated = updated.relayout(request.items(), now);
        }
        Dashboard persisted = dashboardStore.updateWithVersion(updated)
                .orElseThrow(ReportWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                ReportWriteSupport.ACTION_DASHBOARD_SAVE,
                true,
                "修改看板「" + persisted.name().value() + "」（" + persisted.items().size()
                        + " 个图表，布局整体替换）");
        return ReportViews.DashboardView.of(persisted);
    }

    /**
     * 软删。
     *
     * @param tenantId  租户
     * @param id        标识
     * @param confirmed 二次确认
     * @param now       时间
     */
    @Transactional
    public void delete(long tenantId, long id, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "删除看板");
        Dashboard current = dashboardStore.findById(tenantId, id).orElseThrow(() -> new NexoraException(
                ReportErrorCode.REPORT_DASHBOARD_NOT_FOUND, "看板不存在"));
        if (!dashboardStore.markDeleted(tenantId, id, now)) {
            throw new NexoraException(ReportErrorCode.REPORT_ALREADY_DELETED, "该看板已被删除");
        }
        writeSupport.audit(
                id,
                ReportWriteSupport.ACTION_DASHBOARD_SAVE,
                true,
                "删除看板「" + current.name().value() + "」");
    }

    /** ⚠️ 逐项校验图表归属（不存在 / 已删 / 跨租户 → 400）。 */
    private void requireChartsExist(long tenantId, List<DashboardItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        Set<Long> ids = new HashSet<>();
        for (DashboardItem item : items) {
            ids.add(item.chartId());
        }
        Set<Long> found = new HashSet<>();
        for (Chart chart : chartStore.findByIds(tenantId, ids)) {
            found.add(chart.id());
        }
        for (Long id : ids) {
            if (!found.contains(id)) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_DASHBOARD_ITEM_INVALID,
                        "看板引用了不存在或已删除的图表：" + id);
            }
        }
    }
}
