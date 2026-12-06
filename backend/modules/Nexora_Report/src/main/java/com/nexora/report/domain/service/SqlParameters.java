package com.nexora.report.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.DatasetParameter;
import com.nexora.report.domain.model.ParameterType;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 命名参数替换（{@code 01} §十一 —— <b>本模块唯一的注入面</b>）。
 *
 * <h2>⚠️⚠️ 三条硬纪律</h2>
 * <ol>
 *   <li>只支持 {@code :name}，**不支持表达式**（{@code ${...}} 一律 400）；</li>
 *   <li>{@code TEXT} 值：单引号包裹 + {@code '} → {@code ''}；</li>
 *   <li>{@code NUMBER} 值：{@code BigDecimal} 解析成功才不加引号。</li>
 * </ol>
 *
 * <h2>⚠️ 为什么<b>拒绝</b>含反斜杠的文本值（如实登记的限制）</h2>
 * <p>MySQL 默认把 {@code \} 当转义符（{@code \'} 能跳出引号 = 注入），
 * 而 PostgreSQL 在 {@code standard_conforming_strings=on} 时把 {@code \} 当**普通字符**
 * （转义它反而会**改坏数据**）。M17 的执行门面只收「成品 SQL」，**不告诉我们方言** ——
 * 无法同时安全地处理两者。→ **fail-closed**：含 {@code \} 的文本值直接 400，
 * 让用户改用不含反斜杠的值（或把过滤写进 SQL）。这比「猜方言」安全。
 *
 * <p>⚠️ 为什么不用绑定参数：{@code DatabaseQueryFacade.execute} 只收 SQL 字符串
 * （M17 的契约），没有 bind 通道。这条限制**登记**在 {@code 00} §六。
 */
public final class SqlParameters {

    /** 表达式模板（**明确不支持**）。 */
    private static final Pattern TEMPLATE = Pattern.compile("\\$\\{[^}]*}");

    private SqlParameters() {
    }

    /**
     * 提取 SQL 中引用的命名参数名（按出现顺序去重），自动跳过单引号字符串字面量与
     * PostgreSQL {@code ::type} 类型转换。
     *
     * @param sql 原始 SQL
     * @return 参数名列表
     */
    public static List<String> referencedNames(String sql) {
        List<String> names = new java.util.ArrayList<>();
        scan(sql, (name, out) -> {
            if (!names.contains(name)) {
                names.add(name);
            }
            out.append(':').append(name);
        });
        return names;
    }

    /**
     * 替换参数。
     *
     * @param sql        原始 SQL
     * @param declared   声明的参数
     * @param provided   本次取值（可空 —— 缺的用默认值）
     * @return 成品 SQL
     * @throws NexoraException 缺必填（400）/ 数字非法（400）/ 含反斜杠（400）/ 表达式模板（400）
     */
    public static String substitute(
            String sql, List<DatasetParameter> declared, Map<String, String> provided) {
        if (TEMPLATE.matcher(sql).find()) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_PARAMETER_INVALID,
                    "不支持 ${...} 表达式 —— 只支持 :name 命名参数");
        }
        Map<String, DatasetParameter> byName = new HashMap<>();
        for (DatasetParameter parameter : declared) {
            byName.put(parameter.name(), parameter);
        }

        return scan(sql, (name, out) -> {
            DatasetParameter parameter = byName.get(name);
            if (parameter == null) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_PARAMETER_MISSING,
                        "SQL 里引用了未声明的参数 :" + name + " —— 请在数据集的参数里声明它");
            }
            String value = resolve(parameter, provided);
            out.append(literal(parameter.type(), value));
        });
    }

    @FunctionalInterface
    private interface ParamHandler {
        void handle(String name, StringBuilder out);
    }

    /**
     * 词法级扫描 SQL：跳过单引号字符串（含 {@code ''} 转义）与双冒号 {@code ::type} 转换，
     * 仅将独立 {@code :name} 交给 {@code handler}。
     */
    private static String scan(String sql, ParamHandler handler) {
        StringBuilder out = new StringBuilder(sql.length());
        int len = sql.length();
        int i = 0;
        while (i < len) {
            char ch = sql.charAt(i);
            // 跳过单引号字符串字面量（保留原样，不误将 ':foo' 当参数）
            if (ch == '\'') {
                out.append(ch);
                i++;
                while (i < len) {
                    char inner = sql.charAt(i);
                    out.append(inner);
                    i++;
                    if (inner == '\'') {
                        if (i < len && sql.charAt(i) == '\'') {
                            out.append('\'');
                            i++;
                        } else {
                            break;
                        }
                    }
                }
                continue;
            }
            // 跳过 PostgreSQL 类型转换 `::type`（如 created_at::date、amount::numeric）
            if (ch == ':' && i + 1 < len && sql.charAt(i + 1) == ':') {
                out.append("::");
                i += 2;
                while (i < len && isIdentPart(sql.charAt(i))) {
                    out.append(sql.charAt(i));
                    i++;
                }
                continue;
            }
            if (ch == ':' && i + 1 < len && isIdentStart(sql.charAt(i + 1))) {
                int start = i + 1;
                int end = start + 1;
                while (end < len && isIdentPart(sql.charAt(end))) {
                    end++;
                }
                handler.handle(sql.substring(start, end), out);
                i = end;
                continue;
            }
            out.append(ch);
            i++;
        }
        return out.toString();
    }

    private static boolean isIdentStart(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || c == '_';
    }

    private static boolean isIdentPart(char c) {
        return isIdentStart(c) || (c >= '0' && c <= '9');
    }

    /** 取值：显式传入 > 默认值；必填且都没有 → 400。 */
    private static String resolve(DatasetParameter parameter, Map<String, String> provided) {
        String value = provided == null ? null : provided.get(parameter.name());
        if (value == null || value.isBlank()) {
            value = parameter.defaultValue();
        }
        if (value == null || value.isBlank()) {
            if (parameter.required()) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_PARAMETER_MISSING,
                        "缺少必填参数「" + (parameter.label() == null ? parameter.name() : parameter.label())
                                + "」（:" + parameter.name() + "）");
            }
            return "";
        }
        return value;
    }

    /** 按类型生成 SQL 字面量。 */
    private static String literal(ParameterType type, String value) {
        if (type == ParameterType.NUMBER) {
            try {
                return new BigDecimal(value.trim()).toPlainString();
            } catch (NumberFormatException error) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_PARAMETER_INVALID,
                        "参数值必须是数字，实际：" + value);
            }
        }
        if (value.indexOf('\\') >= 0) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_PARAMETER_INVALID,
                    "参数值不得包含反斜杠（执行链只收成品 SQL，无法区分方言的转义规则）");
        }
        return "'" + value.replace("'", "''") + "'";
    }
}
