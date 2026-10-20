package com.nexora.report.application;

import com.nexora.report.domain.model.ColumnMeta;
import java.util.List;
import java.util.Locale;

/**
 * CSV 生成（{@code 04} §3.2 的三条纪律）。
 *
 * <h2>⚠️⚠️ 三条都不是「锦上添花」</h2>
 * <ol>
 *   <li><b>UTF-8 BOM 开头</b> —— 否则 Excel 打开是乱码（用户会以为导出坏了）；</li>
 *   <li>含 {@code ,} / {@code "} / 换行的字段 → <b>双引号包裹 + {@code ""} 转义</b>；</li>
 *   <li>⚠️ 以 {@code = + - @} 开头的值 → <b>前置单引号</b> —— 防 Excel 公式注入
 *       （{@code =cmd|...} 是真实的攻击面，不是理论问题）。</li>
 * </ol>
 */
final class CsvWriter {

    /** UTF-8 BOM（Excel 靠它识别编码）。 */
    static final String BOM = "\uFEFF";

    /** 行分隔（CRLF —— Excel 的默认）。 */
    private static final String CRLF = "\r\n";

    /** 会被 Excel 当公式的起始字符。 */
    private static final String FORMULA_PREFIXES = "=+-@";

    private CsvWriter() {
    }

    /**
     * 生成 CSV 全文（含 BOM）。
     *
     * @param columns 列
     * @param rows    行
     * @return CSV 文本
     */
    static String write(List<ColumnMeta> columns, List<List<String>> rows) {
        StringBuilder out = new StringBuilder(BOM);
        for (int index = 0; index < columns.size(); index++) {
            if (index > 0) {
                out.append(',');
            }
            out.append(escape(columns.get(index).name()));
        }
        out.append(CRLF);
        for (List<String> row : rows) {
            for (int index = 0; index < columns.size(); index++) {
                if (index > 0) {
                    out.append(',');
                }
                out.append(escape(index < row.size() ? row.get(index) : null));
            }
            out.append(CRLF);
        }
        return out.toString();
    }

    /**
     * 转义一个字段。
     *
     * @param value 原值（可空）
     * @return CSV 字段
     */
    static String escape(String value) {
        if (value == null) {
            return "";
        }
        String safe = value;
        if (!safe.isEmpty() && FORMULA_PREFIXES.indexOf(safe.charAt(0)) >= 0) {
            // ⚠️ 前置单引号：Excel 会把它当文本而不是公式
            safe = "'" + safe;
        }
        boolean needsQuote = safe.indexOf(',') >= 0
                || safe.indexOf('"') >= 0
                || safe.indexOf('\n') >= 0
                || safe.indexOf('\r') >= 0;
        if (!needsQuote) {
            return safe;
        }
        return '"' + safe.replace("\"", "\"\"") + '"';
    }

    /**
     * 建议的文件名（`chart-12.csv`）。
     *
     * @param chartId 图表
     * @return 文件名
     */
    static String fileName(long chartId) {
        return String.format(Locale.ROOT, "chart-%d.csv", chartId);
    }
}
