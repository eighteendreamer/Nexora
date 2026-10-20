package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;

/**
 * 列元数据（数据集的列快照 / 渲染结果的列）。
 *
 * <p>⚠️ {@code kind} 是<b>字符串</b>而不是枚举：它来自 M17 的
 * {@code QueryResultSnapshot.Column.kind()}（`NUMBER` / `TEXT` / `DATETIME` / `BOOLEAN` /
 * `BINARY` / `OTHER`）—— 跨模块契约不共享类型名字（{@code MEMORY.md} 1.8②）。
 * 本模块只关心一件事：**是不是 {@code NUMBER}**（决定能不能当度量）。
 *
 * @param name     列名
 * @param typeName 目标库原文的类型名（可空）
 * @param kind     档位（`NUMBER` / `TEXT` / …）
 */
public record ColumnMeta(String name, String typeName, String kind) {

    /** 数字档位（⚠️ 唯一一个本模块要判的值）。 */
    public static final String KIND_NUMBER = "NUMBER";

    /**
     * 构造（校验列名）。
     *
     * @param name     列名
     * @param typeName 类型名
     * @param kind     档位
     */
    public ColumnMeta {
        if (name == null || name.isBlank()) {
            throw new NexoraException(ReportErrorCode.REPORT_COLUMN_NOT_FOUND, "列名不能为空");
        }
        name = name.trim();
        if (kind == null || kind.isBlank()) {
            kind = "OTHER";
        }
    }

    /**
     * 是否数字列（可当度量）。
     *
     * @return {@code true} 表示可聚合
     */
    public boolean numeric() {
        return KIND_NUMBER.equals(kind);
    }
}
