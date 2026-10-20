package com.nexora.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.database.api.DatabaseQueryFacade;
import com.nexora.database.api.QueryResultSnapshot;
import com.nexora.report.domain.model.AggregateType;
import com.nexora.report.domain.model.Chart;
import com.nexora.report.domain.model.ChartOptions;
import com.nexora.report.domain.model.ChartType;
import com.nexora.report.domain.model.ColumnMeta;
import com.nexora.report.domain.model.Dashboard;
import com.nexora.report.domain.model.DashboardItem;
import com.nexora.report.domain.model.Dataset;
import com.nexora.report.domain.model.MetricSpec;
import com.nexora.report.domain.repository.ChartStore;
import com.nexora.report.domain.repository.DashboardStore;
import com.nexora.report.domain.repository.DatasetStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * M18 的 Web 层集成测试（{@code 09} 用例 1875–1885）。
 *
 * <h2>⚠️ 与「真实 HTTP 冒烟」的分工</h2>
 * <p>冒烟（{@code m18_smoke.py}）验的是<b>真库 + 真 M17</b>；本类验的是
 * <b>Web 层的契约细节</b>：状态码、{@code Content-Type}、CSV 的 BOM 与公式注入前缀、
 * 以及**权限不足时的 403** —— 这几件事在冒烟里要么难构造（换身份），要么断言很脆（读原始字节）。
 *
 * <p>⚠️ {@code DatabaseQueryFacade} 用 {@code @MockitoBean} 替身：本类<b>不测 M17</b>
 * （那是 M17 的 09 的事），只测「拿到快照之后本模块怎么处理」。
 */
@DisplayName("M18 Web 层：428 / 400 / 403 / CSV / 看板单图失败")
class ReportApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT = 9_180_101L;

    private static final Instant NOW = Instant.parse("2026-10-20T04:00:00Z");

    @MockitoBean
    private DatabaseQueryFacade queryFacade;

    @Autowired
    private DatasetStore datasetStore;

    @Autowired
    private ChartStore chartStore;

    @Autowired
    private DashboardStore dashboardStore;

    private Dataset dataset;

    private Chart chart;

    @BeforeEach
    void setUp() throws Exception {
        // ⚠️ 先建立**真实登录会话**（TENANT_OWNER 有 report:* 全部 4 点）——
        //    基类走真实登录接口取令牌，不伪造会话。
        建立已登录会话(TENANT, "TENANT_OWNER");
        // ⚠️ 夹具直接落库（不走接口）：本类要测的是**接口的契约**，不是建对象的流程
        dataset = datasetStore.insert(Dataset.create(
                TENANT, "ds-api-" + System.nanoTime(), null, 7L, "select region, amount from t",
                List.of(), NOW));
        chart = chartStore.insert(Chart.create(
                TENANT, "chart-api-" + System.nanoTime(), null, dataset.id(), ChartType.BAR,
                List.of("region"),
                List.of(new MetricSpec("amount", AggregateType.SUM, "合计")),
                ChartOptions.of(20, null), NOW));
        // M17 门面：返回 2 列 3 行（含一个非数字，验 skippedRows）
        when(queryFacade.execute(anyLong(), anyLong(), anyString(), anyInt()))
                .thenReturn(Optional.of(new QueryResultSnapshot(
                        List.of(
                                new QueryResultSnapshot.Column("region", "text", "TEXT"),
                                new QueryResultSnapshot.Column("amount", "numeric", "NUMBER")),
                        List.of(
                                List.of("华东", "10"),
                                List.of("华东", "5"),
                                List.of("华南", "N/A")),
                        3,
                        false,
                        12L,
                        4242L)));
        // 校验（写列快照）—— 渲染的前置
        Dataset validated = dataset.applyValidation(
                List.of(new ColumnMeta("region", "text", "TEXT"),
                        new ColumnMeta("amount", "numeric", "NUMBER")),
                NOW.plusSeconds(5));
        datasetStore.updateWithVersion(validated);
    }

    @Test
    @DisplayName("1875 建数据集缺 confirmed → 428")
    void 缺确认428() throws Exception {
        perform(post("/api/v1/report/datasets")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"x\",\"connectionId\":1,\"sqlText\":\"select 1\"}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("1877 未校验就渲染 → 400 DATASET_NOT_VALIDATED")
    void 未校验渲染400() throws Exception {
        Dataset fresh = datasetStore.insert(Dataset.create(
                TENANT, "ds-unvalidated-" + System.nanoTime(), null, 7L, "select 1", List.of(), NOW));
        Chart freshChart = chartStore.insert(Chart.create(
                TENANT, "chart-unvalidated-" + System.nanoTime(), null, fresh.id(), ChartType.KPI,
                List.of(), List.of(new MetricSpec("amount", AggregateType.SUM, null)),
                ChartOptions.of(10, null), NOW));

        perform(post("/api/v1/report/charts/" + freshChart.id() + "/data")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_DATASET_NOT_VALIDATED"));
    }

    @Test
    @DisplayName("1879 渲染 → 服务端聚合（2 组 + skippedRows=1）")
    void 渲染聚合() throws Exception {
        perform(post("/api/v1/report/charts/" + chart.id() + "/data")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalRows").value(2))
                .andExpect(jsonPath("$.data.sourceRows").value(3))
                .andExpect(jsonPath("$.data.skippedRows").value(1))
                .andExpect(jsonPath("$.data.rows[0][0]").value("华东"))
                .andExpect(jsonPath("$.data.rows[0][1]").value("15"));
    }

    @Test
    @DisplayName("⚠️ 1882 导出 CSV：Content-Type + BOM + 公式注入前缀")
    void 导出Csv() throws Exception {
        // 让门面返回一个以 `=` 开头的值（Excel 公式注入面）
        when(queryFacade.execute(anyLong(), anyLong(), anyString(), anyInt()))
                .thenReturn(Optional.of(new QueryResultSnapshot(
                        List.of(
                                new QueryResultSnapshot.Column("region", "text", "TEXT"),
                                new QueryResultSnapshot.Column("amount", "numeric", "NUMBER")),
                        List.of(List.of("=cmd|calc", "7")),
                        1,
                        false,
                        5L,
                        4243L)));

        byte[] body = perform(post("/api/v1/report/charts/" + chart.id() + "/export.csv")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType("text/csv")))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        String csv = new String(body, java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv).as("⚠️ Excel 靠 BOM 识别 UTF-8").startsWith("\uFEFF");
        assertThat(csv).as("表头 = 维度 + 度量标签").contains("region,合计");
        assertThat(csv).as("⚠️ 公式注入面必须前置单引号").contains("'=cmd|calc");
    }

    @Test
    @DisplayName("⚠️ 1883 看板：单图失败 → ok=false，不拖垮整块")
    void 看板单图失败() throws Exception {
        Dashboard dashboard = dashboardStore.insert(Dashboard.create(
                TENANT, "db-api-" + System.nanoTime(), null,
                List.of(new DashboardItem(chart.id(), 0, 0, 6, 4),
                        new DashboardItem(99_999_999L, 6, 0, 6, 4)),
                NOW));

        perform(post("/api/v1/report/dashboards/" + dashboard.id() + "/data")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.charts.length()").value(2))
                .andExpect(jsonPath("$.data.charts[0].ok").value(true))
                .andExpect(jsonPath("$.data.charts[1].ok").value(false))
                .andExpect(jsonPath("$.data.charts[1].errorCode").value("REPORT_CHART_NOT_FOUND"));
    }

    @Test
    @DisplayName("⚠️ 1884 无 report:run 的成员调 /data → 403（view 不能取数）")
    void 无run权限403() throws Exception {
        // TENANT_MEMBER 只有 report:view（05 §五）—— 因此「能看定义」不等于「能取数」
        String memberToken = 建立额外会话(TENANT, "TENANT_MEMBER");

        mockMvc.perform(post("/api/v1/report/charts/" + chart.id() + "/data")
                        .header("nexora-token", memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        // 但「看定义」是允许的（对照）
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/report/charts/" + chart.id())
                        .header("nexora-token", memberToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("1885 删被引用的数据集 → 409 DATASET_IN_USE")
    void 删被引用数据集409() throws Exception {
        perform(delete("/api/v1/report/datasets/" + dataset.id() + "?confirmed=true"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_DATASET_IN_USE"));
    }
}
