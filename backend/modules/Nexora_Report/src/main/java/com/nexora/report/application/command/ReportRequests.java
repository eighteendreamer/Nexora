package com.nexora.report.application.command;

import com.nexora.report.domain.model.ChartOptions;
import com.nexora.report.domain.model.DashboardItem;
import com.nexora.report.domain.model.DatasetParameter;
import com.nexora.report.domain.model.MetricSpec;
import java.util.List;
import java.util.Map;

/**
 * 本模块的请求体（{@code 04} §3.4 / §3.5 / §3.6 的落点）。
 *
 * <p>⚠️ 与 {@code ReportViews} 同一取舍：集中在一个类里，因为它们都是**纯输入载体**。
 * ⚠️ {@code confirmed} 一律是 {@code Boolean}（缺字段 = {@code null} = 未确认 → 428，
 * 而不是拆箱 NPE → 500，见 {@code CommandSupport.requireConfirmed} 的注释）。
 */
public final class ReportRequests {

    private ReportRequests() {
    }

    /**
     * 建数据集。
     *
     * @param name         名字
     * @param description  描述（可空）
     * @param connectionId M17 的连接
     * @param sqlText      SQL
     * @param parameters   参数（可空）
     * @param confirmed    二次确认
     */
    public record SaveDataset(
            String name,
            String description,
            Long connectionId,
            Long projectId,
            String sqlText,
            List<DatasetParameter> parameters,
            Boolean confirmed) {

        /** 兼容旧签名的六参构造。 */
        public SaveDataset(
                String name,
                String description,
                Long connectionId,
                String sqlText,
                List<DatasetParameter> parameters,
                Boolean confirmed) {
            this(name, description, connectionId, null, sqlText, parameters, confirmed);
        }
    }

    /**
     * 改数据集（⚠️ {@code null} = 不改；{@code clearProject = true} = 解绑项目）。
     */
    @SuppressWarnings("ParameterNumber")
    public record UpdateDataset(
            String name,
            String description,
            Long connectionId,
            Long projectId,
            Boolean clearProject,
            String sqlText,
            List<DatasetParameter> parameters,
            Long version,
            Boolean confirmed) {

        /** 兼容旧签名的七参构造。 */
        public UpdateDataset(
                String name,
                String description,
                Long connectionId,
                String sqlText,
                List<DatasetParameter> parameters,
                Long version,
                Boolean confirmed) {
            this(name, description, connectionId, null, null, sqlText, parameters, version, confirmed);
        }
    }

    /**
     * 建图表。
     *
     * @param name        名字
     * @param description 描述（可空）
     * @param datasetId   数据集
     * @param chartType   类型
     * @param groupBy     维度（可空）
     * @param metrics     度量（可空 —— 只有 TABLE 允许空）
     * @param options     选项（可空）
     * @param confirmed   二次确认
     */
    public record SaveChart(
            String name,
            String description,
            Long datasetId,
            String chartType,
            List<String> groupBy,
            List<MetricSpec> metrics,
            ChartOptions options,
            Boolean confirmed) {
    }

    /**
     * 改图表（⚠️ {@code null} = 不改）。
     *
     * @param name        新名字（可空）
     * @param description 新描述（可空）
     * @param chartType   新类型（可空）
     * @param groupBy     新维度（可空）
     * @param metrics     新度量（可空）
     * @param options     新选项（可空）
     * @param version     期望版本
     * @param confirmed   二次确认
     */
    public record UpdateChart(
            String name,
            String description,
            String chartType,
            List<String> groupBy,
            List<MetricSpec> metrics,
            ChartOptions options,
            Long version,
            Boolean confirmed) {
    }

    /**
     * 建看板。
     *
     * @param name        名字
     * @param description 描述（可空）
     * @param items       布局（可空）
     * @param confirmed   二次确认
     */
    public record SaveDashboard(
            String name, String description, List<DashboardItem> items, Boolean confirmed) {
    }

    /**
     * 改看板（⚠️ {@code items} 是**整体替换**）。
     *
     * @param name        新名字（可空）
     * @param description 新描述（可空）
     * @param items       新布局（可空 = 不改；空列表 = 清空）
     * @param version     期望版本
     * @param confirmed   二次确认
     */
    public record UpdateDashboard(
            String name,
            String description,
            List<DashboardItem> items,
            Long version,
            Boolean confirmed) {
    }

    /**
     * 运行时参数（渲染 / 校验 / 导出共用）。
     *
     * @param params 参数名 → 值（可空）
     */
    public record RunParameters(Map<String, String> params) {
    }
}
