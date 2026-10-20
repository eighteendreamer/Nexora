package com.nexora.report.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.AggregateType;
import com.nexora.report.domain.model.ColumnMeta;
import com.nexora.report.domain.model.MetricSpec;
import com.nexora.report.domain.model.SortOrder;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分组 + 聚合（{@code 02} §六 —— <b>本模块的核心纯函数</b>）。
 *
 * <h2>⚠️⚠️ 为什么在服务端（而不是前端）</h2>
 * <ol>
 *   <li>源数据可能是 1 万行 × N 列的全字符串二维数组（2 MB 级）—— 传输代价；</li>
 *   <li>聚合口径会**有两份**（前端一份、将来的后端导出再一份），两份必然漂移；</li>
 *   <li>前端 {@code Number()} 是 double —— 大整数金额会**悄悄失真**。</li>
 * </ol>
 *
 * <h2>⚠️ {@code COUNT} 与 {@code SUM} 对「解析失败」的处置<b>不同</b></h2>
 * <p>{@code COUNT} 数的是「有多少条<b>有值</b>」—— {@code "N/A"} 是值，**计入**；
 * {@code SUM} 问「加起来多少」—— {@code "N/A"} 加不进去，**跳过**。
 * 这一条最容易写反（{@code 09} 用例 1840 / 1842 钉住）。
 */
public final class ChartAggregator {

    private ChartAggregator() {
    }

    /**
     * 聚合结果。
     *
     * @param columns      输出列（维度列 + 度量标签）
     * @param rows         输出行（与 {@code columns} 对齐）
     * @param totalRows    输出的行数（截断后）
     * @param skippedRows  因非数字被跳过的**行**数（同一行多个度量失败只计一次）
     * @param truncated    分组数是否超过上限被截断
     */
    public record Result(
            List<ColumnMeta> columns,
            List<List<String>> rows,
            int totalRows,
            int skippedRows,
            boolean truncated) {
    }

    /**
     * 聚合。
     *
     * @param columns   源列元数据（来自 M17 的快照）
     * @param rows      源行（字符串化）
     * @param groupBy   维度列名（空 = 单个分组）
     * @param metrics   度量（空 = 不聚合，调用方应走 {@code TABLE} 路径）
     * @param maxGroups 分组数上限
     * @param sortBy    排序方向（按**第一个度量**；{@code NONE} = 首次出现顺序）
     * @return 结果
     * @throws NexoraException 列不存在（400）
     */
    @SuppressWarnings("ParameterNumber")
    public static Result aggregate(
            List<ColumnMeta> columns,
            List<List<String>> rows,
            List<String> groupBy,
            List<MetricSpec> metrics,
            int maxGroups,
            SortOrder sortBy) {
        int[] dimensionIndexes = resolve(columns, groupBy);
        int[] metricIndexes = new int[metrics.size()];
        for (int index = 0; index < metrics.size(); index++) {
            metricIndexes[index] = indexOf(columns, metrics.get(index).field());
        }

        Map<List<String>, Accumulator[]> groups = new LinkedHashMap<>();
        int skippedRows = 0;
        for (List<String> row : rows) {
            List<String> key = new ArrayList<>(dimensionIndexes.length);
            for (int dimensionIndex : dimensionIndexes) {
                key.add(valueAt(row, dimensionIndex));
            }
            // ⚠️ 不能用 List.copyOf：它**拒绝 null 元素**，而分组键里的 null 是合法值
            //    （「这个维度没填」与「填了空串」是两组 —— 见 09 用例 1843）。
            Accumulator[] accumulators = groups.computeIfAbsent(
                    java.util.Collections.unmodifiableList(key), ignored -> newAccumulators(metrics));
            boolean rowSkipped = false;
            for (int index = 0; index < metrics.size(); index++) {
                String raw = valueAt(row, metricIndexes[index]);
                Accumulator accumulator = accumulators[index];
                if (raw == null) {
                    continue;
                }
                if (metrics.get(index).aggregate() == AggregateType.COUNT) {
                    // ⚠️ COUNT 只数「有值」，不解析数字 —— 因此它永不失败、也不贡献 skippedRows
                    accumulator.count += 1;
                    continue;
                }
                BigDecimal parsed = parseOrNull(raw);
                if (parsed == null) {
                    rowSkipped = true;
                    continue;
                }
                accumulator.sum = accumulator.sum.add(parsed);
                accumulator.count += 1;
                accumulator.min = accumulator.min == null || parsed.compareTo(accumulator.min) < 0
                        ? parsed : accumulator.min;
                accumulator.max = accumulator.max == null || parsed.compareTo(accumulator.max) > 0
                        ? parsed : accumulator.max;
            }
            if (rowSkipped) {
                skippedRows++;
            }
        }

        List<List<String>> aggregated = new ArrayList<>(groups.size());
        for (Map.Entry<List<String>, Accumulator[]> entry : groups.entrySet()) {
            List<String> out = new ArrayList<>(entry.getKey());
            for (int index = 0; index < metrics.size(); index++) {
                out.add(render(metrics.get(index).aggregate(), entry.getValue()[index]));
            }
            // ⚠️ 同上：聚合结果里可能有 null（全部值被跳过 → 该格为 null，不是 0）
            aggregated.add(java.util.Collections.unmodifiableList(out));
        }

        List<List<String>> sorted = sort(aggregated, groupBy.size(), sortBy);
        boolean truncated = sorted.size() > maxGroups;
        List<List<String>> limited = truncated ? sorted.subList(0, maxGroups) : sorted;

        List<ColumnMeta> outColumns = new ArrayList<>(groupBy.size() + metrics.size());
        for (String dimension : groupBy) {
            outColumns.add(new ColumnMeta(dimension, null, kindOf(columns, dimension)));
        }
        for (MetricSpec metric : metrics) {
            outColumns.add(new ColumnMeta(metric.label(), null, ColumnMeta.KIND_NUMBER));
        }
        return new Result(
                List.copyOf(outColumns),
                java.util.Collections.unmodifiableList(new ArrayList<>(limited)),
                limited.size(),
                skippedRows,
                truncated);
    }

    /**
     * 按第一个度量排序（⚠️ 按**数值**排，不是字典序：{@code 9 < 10}）。
     *
     * @param rows       聚合后的行
     * @param dims       维度列数（第一个度量在第 {@code dims} 列）
     * @param sortBy     方向
     * @return 排序后的行
     */
    private static List<List<String>> sort(List<List<String>> rows, int dims, SortOrder sortBy) {
        if (sortBy == SortOrder.NONE || rows.isEmpty()) {
            return rows;
        }
        Comparator<List<String>> comparator = (left, right) -> {
            BigDecimal a = parseOrNull(left.get(dims));
            BigDecimal b = parseOrNull(right.get(dims));
            if (a == null && b == null) {
                return 0;
            }
            if (a == null) {
                return 1;
            }
            if (b == null) {
                return -1;
            }
            return a.compareTo(b);
        };
        List<List<String>> copy = new ArrayList<>(rows);
        copy.sort(sortBy == SortOrder.ASC ? comparator : comparator.reversed());
        return copy;
    }

    private static int[] resolve(List<ColumnMeta> columns, List<String> groupBy) {
        int[] indexes = new int[groupBy.size()];
        for (int index = 0; index < groupBy.size(); index++) {
            indexes[index] = indexOf(columns, groupBy.get(index));
        }
        return indexes;
    }

    private static int indexOf(List<ColumnMeta> columns, String name) {
        for (int index = 0; index < columns.size(); index++) {
            if (columns.get(index).name().equals(name)) {
                return index;
            }
        }
        throw new NexoraException(
                ReportErrorCode.REPORT_COLUMN_NOT_FOUND,
                "列「" + name + "」不在数据集的列快照里（数据集可能改过 SQL）");
    }

    private static String kindOf(List<ColumnMeta> columns, String name) {
        return columns.get(indexOf(columns, name)).kind();
    }

    private static String valueAt(List<String> row, int index) {
        return index < row.size() ? row.get(index) : null;
    }

    private static Accumulator[] newAccumulators(List<MetricSpec> metrics) {
        Accumulator[] accumulators = new Accumulator[metrics.size()];
        for (int index = 0; index < metrics.size(); index++) {
            accumulators[index] = new Accumulator();
        }
        return accumulators;
    }

    private static String render(AggregateType aggregate, Accumulator accumulator) {
        return switch (aggregate) {
            case SUM -> accumulator.count == 0 ? null : plain(accumulator.sum);
            case COUNT -> String.valueOf(accumulator.count);
            case MIN -> accumulator.min == null ? null : plain(accumulator.min);
            case MAX -> accumulator.max == null ? null : plain(accumulator.max);
            case AVG -> accumulator.count == 0
                    ? null
                    : plain(accumulator.sum.divide(
                            BigDecimal.valueOf(accumulator.count), MathContext.DECIMAL64));
        };
    }

    /** 去掉多余的尾零与科学计数法（`1.50` → `1.5`，`1E+3` → `1000`）。 */
    private static String plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0).toPlainString() : stripped.toPlainString();
    }

    private static BigDecimal parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** 单个分组的度量累加器。 */
    private static final class Accumulator {

        /** 求和（SUM / AVG 用）。 */
        private BigDecimal sum = BigDecimal.ZERO;

        /** 计入的行数（SUM/AVG 数**解析成功**的；COUNT 数**非 null** 的）。 */
        private long count;

        /** 最小。 */
        private BigDecimal min;

        /** 最大。 */
        private BigDecimal max;
    }
}
