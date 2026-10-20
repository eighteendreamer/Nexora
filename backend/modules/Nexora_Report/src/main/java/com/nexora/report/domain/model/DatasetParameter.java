package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 数据集参数（`Filter` 的落点 —— {@code 00} §二 #4：**属性**，不建表）。
 *
 * <h2>⚠️ 名字正则与「不重复」都在这里</h2>
 * <p>集合级校验（最多 20 个 / 不重名）放在 {@link #parseList}：
 * 单条校验看不出重复，而重复参数会让替换时**静默只替换一个**。
 *
 * @param name         参数名（不含冒号）
 * @param type         类型
 * @param label        显示名（可空）
 * @param required     是否必填
 * @param defaultValue 默认值（可空）
 */
public record DatasetParameter(
        String name, ParameterType type, String label, boolean required, String defaultValue) {

    /** 名字正则（⚠️ 与 {@code 02} §2.2 不变式 3 同源）。 */
    private static final Pattern NAME = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]{0,31}$");

    /** 最多参数个数。 */
    public static final int MAX_PARAMETERS = 20;

    /**
     * 构造（校验单条形状）。
     *
     * @param name         名字
     * @param type         类型
     * @param label        显示名
     * @param required     是否必填
     * @param defaultValue 默认值
     */
    public DatasetParameter {
        if (name == null || !NAME.matcher(name.trim()).matches()) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_PARAMETER_INVALID,
                    "参数名必须以字母或下划线开头、只含字母数字下划线、≤32 字符，实际：" + name);
        }
        name = name.trim();
        if (type == null) {
            type = ParameterType.TEXT;
        }
        if (label != null && label.length() > 64) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_PARAMETER_INVALID, "参数标签不能超过 64 个字符");
        }
    }

    /**
     * 解析一组参数（**集合级校验**：≤20 个、不重名）。
     *
     * @param raw 原始列表（可空 → 空列表）
     * @return 不可变列表
     * @throws NexoraException 非法（400）
     */
    public static List<DatasetParameter> parseList(List<DatasetParameter> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.size() > MAX_PARAMETERS) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_PARAMETER_INVALID,
                    "参数最多 " + MAX_PARAMETERS + " 个，实际：" + raw.size());
        }
        Set<String> seen = new LinkedHashSet<>();
        for (DatasetParameter parameter : raw) {
            if (!seen.add(parameter.name())) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_PARAMETER_INVALID,
                        "参数名重复：" + parameter.name());
            }
        }
        return List.copyOf(new ArrayList<>(raw));
    }
}
