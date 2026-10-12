package com.nexora.core.common.persistence;

/**
 * {@code bigint[]}（PG 的 {@code int8[]}）列 ↔ {@code Long[]} 字段的类型处理器。
 *
 * <h2>⚠️ 它只提供两样东西</h2>
 * <p>① PG 的元素类型名 {@code "int8"}；② 元素 ↔ {@code Long} 的转换。
 * <strong>共用的绑定 / 读取骨架在 {@link PgArrayTypeHandler}</strong>
 * —— 那是「形状的家」（{@code MEMORY.md} 1.8），不要在本类里再写一遍。
 *
 * <h2>⚠️ 为什么元素类型名是 {@code "int8"} 而不是 {@code "bigint"}</h2>
 * <p>PG 的 {@code bigint} 与 {@code int8} <strong>是同一个类型</strong>
 * （{@code int8} 是它的内部名）。⚠️ 而 {@code createArrayOf} 接受的是
 * <strong>PG 的类型名</strong> —— 两者都能用，本类取 {@code int8}
 * （与 JDBC 驱动返回的 {@code pg_type.typname} 一致）。
 *
 * <h2>⚠️ 读取时元素可能是 {@code Integer}（不是 {@code Long}）</h2>
 * <p>JDBC 驱动对 {@code int8[]} 通常返回 {@code Long[]}，但<strong>不保证</strong>
 * （取决于驱动版本与列的实际类型）。因此逐元素走
 * {@code Number.longValue()}，而不是强转 —— 强转失败会是一个
 * <strong>只在真实库上出现</strong>的 {@code ClassCastException}。
 */
public class LongArrayTypeHandler extends PgArrayTypeHandler<Long[]> {

    @Override
    protected String elementTypeName() {
        return "int8";
    }

    @Override
    protected Object toJavaElement(Object raw) {
        if (raw == null) {
            return null;
        }
        // ⚠️ 走 Number 而不是 (Long) —— 驱动可能给 Integer/BigInteger。
        return raw instanceof Number number ? number.longValue() : Long.valueOf(raw.toString());
    }

    @Override
    protected Object toPgElement(Object element) {
        return element;
    }

    @Override
    protected Object newArray(int size) {
        return new Long[size];
    }
}
