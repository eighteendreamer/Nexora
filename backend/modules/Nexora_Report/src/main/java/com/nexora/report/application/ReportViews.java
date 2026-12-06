package com.nexora.report.application;

import com.nexora.report.domain.model.Chart;
import com.nexora.report.domain.model.ChartOptions;
import com.nexora.report.domain.model.ColumnMeta;
import com.nexora.report.domain.model.Dashboard;
import com.nexora.report.domain.model.DashboardItem;
import com.nexora.report.domain.model.Dataset;
import com.nexora.report.domain.model.DatasetParameter;
import com.nexora.report.domain.model.MetricSpec;
import java.time.Instant;
import java.util.List;

/**
 * 本模块的对外视图（{@code 04} 的响应形状）。
 *
 * <h2>⚠️ 为什么集中在一个类里（而不是 8 个文件）</h2>
 * <p>它们都是**纯数据载体**，没有行为、也没有各自的装配逻辑分支；
 * 拆成 8 个文件会让「响应形状」散落在 8 处，而它们只在 {@link #of} 里被引用一次。
 * ⚠️ 与 M15/M16 的「一文件一视图」不同 —— 那两处的视图各有独立的装配依赖
 * （环境名 / 服务器名 / 保留期），这里的装配只是字段搬运。
 *
 * <h2>⚠️ 为什么控制器直接返回这些 record（不再套一层 DTO）</h2>
 * <p>它们**已经是 transport-shaped**（全裸类型 + ISO-8601），再套一层 DTO
 * 会多出 20 个只有 {@code from()} 的空壳类（{@code MEMORY.md} 1.8①：
 * 同一形状不要造第二个家）。
 */
public final class ReportViews {

    private ReportViews() {
    }

    /**
     * 数据集视图。
     *
     * @param id           标识
     * @param name         名字
     * @param description  描述（可空）
     * @param connectionId M17 的连接
     * @param sqlText      SQL 正文（⚠️ `report:view` 可见 —— `05` §一）
     * @param parameters   参数定义
     * @param columns      列快照（未校验为空）
     * @param validated    是否已校验
     * @param validatedAt  校验时刻（可空）
     * @param chartCount   引用它的图表数（删前的判断依据）
     * @param warnings     ⚠️ SQL 里引用了但没声明的参数（只告警）
     * @param version      版本
     * @param createdAt    创建时间
     * @param updatedAt    更新时间
     */
    @SuppressWarnings("ParameterNumber")
    public record DatasetView(
            long id,
            String name,
            String description,
            long connectionId,
            Long projectId,
            String sqlText,
            List<DatasetParameter> parameters,
            List<ColumnMeta> columns,
            boolean validated,
            Instant validatedAt,
            long chartCount,
            List<String> warnings,
            long version,
            Instant createdAt,
            Instant updatedAt) {

        /**
         * 装配。
         *
         * @param dataset    聚合
         * @param chartCount 引用数
         * @return 视图
         */
        public static DatasetView of(Dataset dataset, long chartCount) {
            List<String> warnings = dataset.undeclaredParameters().stream()
                    .map(name -> "SQL 里引用了未声明的参数 :" + name + "（渲染时会 400）")
                    .toList();
            return new DatasetView(
                    dataset.id(),
                    dataset.name().value(),
                    dataset.description(),
                    dataset.connectionId(),
                    dataset.projectId(),
                    dataset.sql().value(),
                    dataset.parameters(),
                    dataset.columns() == null ? List.of() : dataset.columns(),
                    dataset.validatedAt() != null,
                    dataset.validatedAt(),
                    chartCount,
                    warnings,
                    dataset.version(),
                    dataset.createdAt(),
                    dataset.updatedAt());
        }
    }

    /**
     * 图表视图。
     *
     * @param id          标识
     * @param name        名字
     * @param description 描述（可空）
     * @param datasetId   数据集
     * @param datasetName 数据集名（装配而来）
     * @param chartType   类型
     * @param groupBy     维度列
     * @param metrics     度量
     * @param options     选项
     * @param version     版本
     * @param createdAt   创建时间
     * @param updatedAt   更新时间
     */
    @SuppressWarnings("ParameterNumber")
    public record ChartView(
            long id,
            String name,
            String description,
            long datasetId,
            String datasetName,
            String chartType,
            List<String> groupBy,
            List<MetricSpec> metrics,
            ChartOptions options,
            long version,
            Instant createdAt,
            Instant updatedAt) {

        /**
         * 装配。
         *
         * @param chart       聚合
         * @param datasetName 数据集名（可空）
         * @return 视图
         */
        public static ChartView of(Chart chart, String datasetName) {
            return new ChartView(
                    chart.id(),
                    chart.name().value(),
                    chart.description(),
                    chart.datasetId(),
                    datasetName,
                    chart.type().name(),
                    chart.groupBy(),
                    chart.metrics(),
                    chart.options(),
                    chart.version(),
                    chart.createdAt(),
                    chart.updatedAt());
        }
    }

    /**
     * 看板视图。
     *
     * @param id          标识
     * @param name        名字
     * @param description 描述（可空）
     * @param items       布局
     * @param version     版本
     * @param createdAt   创建时间
     * @param updatedAt   更新时间
     */
    public record DashboardView(
            long id,
            String name,
            String description,
            List<DashboardItem> items,
            long version,
            Instant createdAt,
            Instant updatedAt) {

        /**
         * 装配。
         *
         * @param dashboard 聚合
         * @return 视图
         */
        public static DashboardView of(Dashboard dashboard) {
            return new DashboardView(
                    dashboard.id(),
                    dashboard.name().value(),
                    dashboard.description(),
                    dashboard.items(),
                    dashboard.version(),
                    dashboard.createdAt(),
                    dashboard.updatedAt());
        }
    }

    /**
     * 限额视图。
     *
     * @param maxRows      行数上限
     * @param maxGroups    分组上限
     * @param pageMaxSize  分页上限
     */
    public record LimitsView(int maxRows, int maxGroups, int pageMaxSize) {
    }

    /**
     * 渲染结果（{@code 04} §3.1）。
     *
     * @param chartId         图表
     * @param chartType       类型
     * @param columns         输出列
     * @param rows            输出行
     * @param totalRows       输出行数
     * @param sourceRows      M17 返回的原始行数（聚合前）
     * @param truncated       ⚠️ **本模块**的分组数被截断
     * @param sourceTruncated ⚠️ **M17** 的行数帽截断（必须单独透出）
     * @param skippedRows     因非数字被跳过的行数
     * @param elapsedMillis   耗时
     * @param historyId       M17 的查询历史 id
     */
    @SuppressWarnings("ParameterNumber")
    public record ChartDataView(
            long chartId,
            String chartType,
            List<ColumnMeta> columns,
            List<List<String>> rows,
            int totalRows,
            int sourceRows,
            boolean truncated,
            boolean sourceTruncated,
            int skippedRows,
            long elapsedMillis,
            long historyId) {
    }

    /**
     * 看板里的一块（{@code 04} §3.3 —— 单图失败不拖垮整块）。
     *
     * @param chartId   图表
     * @param name      图表名（可空 —— 图表已被删时为 null）
     * @param ok        是否成功
     * @param data      数据（成功时）
     * @param errorCode 错误码（失败时）
     * @param message   错误消息（失败时）
     */
    public record ChartBlock(
            long chartId, String name, boolean ok, ChartDataView data, String errorCode,
            String message) {

        /**
         * 成功块。
         *
         * @param data 数据
         * @return 块
         */
        public static ChartBlock ok(ChartDataView data) {
            return new ChartBlock(data.chartId(), null, true, data, null, null);
        }

        /**
         * 失败块。
         *
         * @param chartId   图表
         * @param name      名字
         * @param errorCode 错误码
         * @param message   消息
         * @return 块
         */
        public static ChartBlock failed(long chartId, String name, String errorCode, String message) {
            return new ChartBlock(chartId, name, false, null, errorCode, message);
        }
    }

    /**
     * 看板渲染结果。
     *
     * @param dashboardId 看板
     * @param charts      各图的结果
     */
    public record DashboardDataView(long dashboardId, List<ChartBlock> charts) {
    }

    /**
     * 校验结果。
     *
     * @param id          数据集
     * @param columns     列快照
     * @param validatedAt 校验时刻
     * @param warnings    告警
     */
    public record DatasetValidationView(
            long id, List<ColumnMeta> columns, Instant validatedAt, List<String> warnings) {
    }
}
