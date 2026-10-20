package com.nexora.report.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.AggregateType;
import com.nexora.report.domain.model.ColumnMeta;
import com.nexora.report.domain.model.MetricSpec;
import com.nexora.report.domain.model.SortOrder;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 聚合引擎（{@code 09} 的 1838–1849）。
 *
 * <p>⚠️ 重点在 {@code COUNT} 与 {@code SUM} 对「非数字」的<b>不同</b>处置，
 * 以及分组键里 {@code null} 与 {@code ""} <b>不能合并</b>。
 */
@DisplayName("ChartAggregator：5 种聚合 / 非数字 / null 分组 / 精度")
class ChartAggregatorTest {

    private static final List<ColumnMeta> COLUMNS = List.of(
            new ColumnMeta("region", "text", "TEXT"),
            new ColumnMeta("amount", "numeric", "NUMBER"));

    private static MetricSpec metric(AggregateType type) {
        return new MetricSpec("amount", type, null);
    }

    private static ChartAggregator.Result run(
            List<List<String>> rows, AggregateType type, List<String> groupBy) {
        return ChartAggregator.aggregate(
                COLUMNS, rows, groupBy, List.of(metric(type)), 500, SortOrder.NONE);
    }

    @Test
    @DisplayName("SUM 按维度分组，顺序 = 首次出现顺序")
    void sum分组() {
        ChartAggregator.Result result = run(
                List.of(
                        List.of("华东", "10"),
                        List.of("华南", "5"),
                        List.of("华东", "2")),
                AggregateType.SUM,
                List.of("region"));
        assertThat(result.rows()).containsExactly(
                List.of("华东", "12"), List.of("华南", "5"));
        assertThat(result.columns()).extracting(ColumnMeta::name)
                .containsExactly("region", "SUM(amount)");
        assertThat(result.skippedRows()).isZero();
    }

    @Test
    @DisplayName("AVG = sum/count 且去掉尾零")
    void avg去尾零() {
        ChartAggregator.Result result = run(
                List.of(List.of("华东", "10"), List.of("华东", "5")),
                AggregateType.AVG,
                List.of("region"));
        assertThat(result.rows()).containsExactly(List.of("华东", "7.5"));
    }

    @Test
    @DisplayName("⚠️ COUNT 把 \"N/A\" 也算作「有值」；SUM 则跳过它")
    void count与sum对非数字处置不同() {
        List<List<String>> rows = List.of(
                List.of("华东", "10"),
                List.of("华东", "N/A"));
        assertThat(run(rows, AggregateType.COUNT, List.of("region")).rows())
                .as("COUNT 数的是「有值」—— N/A 是值")
                .containsExactly(List.of("华东", "2"));
        ChartAggregator.Result sum = run(rows, AggregateType.SUM, List.of("region"));
        assertThat(sum.rows()).containsExactly(List.of("华东", "10"));
        assertThat(sum.skippedRows()).as("⚠️ 跳过要计数并说出来").isEqualTo(1);
    }

    @Test
    @DisplayName("MIN / MAX 按数值比较（不是字典序：9 < 10）")
    void minMax按数值() {
        List<List<String>> rows = List.of(
                List.of("华东", "9"), List.of("华东", "10"));
        assertThat(run(rows, AggregateType.MIN, List.of("region")).rows())
                .containsExactly(List.of("华东", "9"));
        assertThat(run(rows, AggregateType.MAX, List.of("region")).rows())
                .containsExactly(List.of("华东", "10"));
    }

    @Test
    @DisplayName("⚠️ 分组键的 null 与空串是两组（不能合并）")
    void null与空串不同组() {
        List<List<String>> rows = new java.util.ArrayList<>();
        rows.add(java.util.Arrays.asList(null, "1"));
        rows.add(List.of("", "2"));
        ChartAggregator.Result result = run(rows, AggregateType.SUM, List.of("region"));
        assertThat(result.rows()).hasSize(2);
    }

    @Test
    @DisplayName("无 groupBy → 单行（全部行聚合）")
    void 无维度单行() {
        ChartAggregator.Result result = run(
                List.of(List.of("华东", "10"), List.of("华南", "5")),
                AggregateType.SUM,
                List.of());
        assertThat(result.rows()).containsExactly(List.of("15"));
    }

    @Test
    @DisplayName("⚠️ 全部值被跳过 → 该格为 null（不是 0）")
    void 全跳过为null() {
        ChartAggregator.Result result = run(
                List.of(List.of("华东", "N/A")), AggregateType.SUM, List.of("region"));
        assertThat(result.rows()).containsExactly(java.util.Arrays.asList("华东", null));
    }

    @Test
    @DisplayName("分组数超上限 → 截断 + truncated=true（不报错）")
    void 分组截断() {
        List<List<String>> rows = new java.util.ArrayList<>();
        for (int index = 0; index < 5; index++) {
            rows.add(List.of("r" + index, "1"));
        }
        ChartAggregator.Result result = ChartAggregator.aggregate(
                COLUMNS, rows, List.of("region"), List.of(metric(AggregateType.SUM)),
                3, SortOrder.NONE);
        assertThat(result.rows()).hasSize(3);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    @DisplayName("⚠️ 大整数精度：用 BigDecimal 不失真（double 会变 9007199254740992）")
    void 大整数精度() {
        ChartAggregator.Result result = run(
                List.of(List.of("华东", "9007199254740993")),
                AggregateType.SUM,
                List.of("region"));
        assertThat(result.rows()).containsExactly(List.of("华东", "9007199254740993"));
    }

    @Test
    @DisplayName("按第一个度量排序（数值序，不是字典序）")
    void 排序() {
        List<List<String>> rows = List.of(
                List.of("a", "9"), List.of("b", "10"));
        ChartAggregator.Result result = ChartAggregator.aggregate(
                COLUMNS, rows, List.of("region"), List.of(metric(AggregateType.SUM)),
                500, SortOrder.DESC);
        assertThat(result.rows()).containsExactly(
                List.of("b", "10"), List.of("a", "9"));
    }

    @Test
    @DisplayName("维度列不存在 → 400 COLUMN_NOT_FOUND")
    void 列不存在() {
        assertThatThrownBy(() -> ChartAggregator.aggregate(
                        COLUMNS,
                        List.of(List.of("x", "1")),
                        List.of("nope"),
                        List.of(metric(AggregateType.SUM)),
                        500,
                        SortOrder.NONE))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ReportErrorCode.REPORT_COLUMN_NOT_FOUND));
    }

    @Test
    @DisplayName("多度量：输出列顺序与 metrics 一致")
    void 多度量() {
        ChartAggregator.Result result = ChartAggregator.aggregate(
                COLUMNS,
                List.of(List.of("华东", "10"), List.of("华东", "20")),
                List.of("region"),
                List.of(metric(AggregateType.SUM), metric(AggregateType.AVG)),
                500,
                SortOrder.NONE);
        assertThat(result.columns()).extracting(ColumnMeta::name)
                .containsExactly("region", "SUM(amount)", "AVG(amount)");
        assertThat(result.rows()).containsExactly(List.of("华东", "30", "15"));
    }
}
