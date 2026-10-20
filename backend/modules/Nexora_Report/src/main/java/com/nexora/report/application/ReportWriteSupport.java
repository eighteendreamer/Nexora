package com.nexora.report.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import org.springframework.stereotype.Component;

/**
 * M18 写操作的公共动作载体（照 M14–M16 同款）。
 *
 * <h2>⚠️ 审计动作<b>恰好 5 个</b>（{@code 01} D1811）</h2>
 * <p>架构守卫数这里的常量（单一来源）。⚠️ <b>渲染不写审计</b>（频率高、数据没离开平台），
 * 而<b>导出必须写</b>（数据外带）。
 */
@Component("reportWriteSupport")
public class ReportWriteSupport {

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "report";

    /** 建 / 改数据集（⚠️ 含改 SQL —— 它改变了取什么数）。 */
    public static final String ACTION_DATASET_SAVE = "report.dataset.save";

    /** 软删数据集。 */
    public static final String ACTION_DATASET_DELETE = "report.dataset.delete";

    /** 建 / 改图表（含改聚合口径）。 */
    public static final String ACTION_CHART_SAVE = "report.chart.save";

    /** 建 / 改看板（含布局）。 */
    public static final String ACTION_DASHBOARD_SAVE = "report.dashboard.save";

    /** <b>导出 CSV</b>（数据外带，<b>永远高危</b>）。 */
    public static final String ACTION_DATA_EXPORT = "report.data.export";

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布器（Core 端口）
     */
    public ReportWriteSupport(AuditEventPublisher auditPublisher) {
        this.auditPublisher = auditPublisher;
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识
     * @param action     动作名（本类常量）
     * @param highRisk   是否高危
     * @param detail     明细（⚠️ <b>不得含查询结果</b> —— 只写名字、行数、是否截断）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁冲突（409）。
     *
     * @return 异常
     */
    public static NexoraException concurrent() {
        return new NexoraException(
                ReportErrorCode.REPORT_VERSION_CONFLICT, "数据已被他人修改（刷新后重试）");
    }

    /**
     * 校验期望版本与当前版本一致。
     *
     * @param clientVersion  请求里的版本（可空）
     * @param currentVersion 当前版本
     */
    public static void requireVersionMatches(Long clientVersion, long currentVersion) {
        if (clientVersion == null || clientVersion != currentVersion) {
            throw concurrent();
        }
    }
}
