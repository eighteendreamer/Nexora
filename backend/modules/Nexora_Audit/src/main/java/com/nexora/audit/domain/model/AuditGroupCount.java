package com.nexora.audit.domain.model;

/**
 * 分组计数结果（按结果 / 按动作 / 按操作人聚合）。
 *
 * <p>一个记录承载三种聚合：它们的形状完全一致（一个 key + 一个计数），
 * 为它们各写一个类型只会让仓储接口多出两个同构类型，
 * 而三者之间没有任何差异可承载语义（与 M04 把 {@code ResolvedConfig} 上提同一取舍）。
 *
 * <p>{@code key} 的含义由调用方法决定：{@code countByResult} 时是结果名，
 * {@code topActions} 时是动作标识，{@code topOperators} 时是操作人标识。
 *
 * @param key   分组键
 * @param count 计数
 */
public record AuditGroupCount(String key, long count) {
}
