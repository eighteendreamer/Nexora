package com.nexora.core.common.persistence;

/**
 * {@code varchar[]} 列 ↔ {@code String[]} 字段的类型处理器。
 *
 * <h2>⚠️ 它只提供两样东西</h2>
 * <p>① PG 的元素类型名 {@code "varchar"}；② 元素 ↔ {@code String} 的转换。
 * <strong>共用的绑定 / 读取骨架在 {@link PgArrayTypeHandler}</strong>
 * —— 那是「形状的家」（{@code MEMORY.md} 1.8）。
 *
 * <h2>⚠️⚠️ 为什么必须自己写一个</h2>
 * <p>PostgreSQL 的<strong>原生数组列</strong>用 MyBatis 默认的 {@code StringTypeHandler}
 * 会失败：它用 {@code setString} 绑定参数 → PG 把它声明成 {@code varchar} →
 * <strong>{@code varchar} 不能隐式转 {@code varchar[]}</strong> →
 * 报 {@code column "..." is of type character varying[] but expression is of type character varying}。
 * ⚠️ 这类错误<strong>只在真实数据库上出现</strong>，内存桩与单测都发现不了
 * （与 {@link JsonbStringTypeHandler} 是同一族问题）。
 *
 * <h2>⚠️ 类型名不带长度</h2>
 * <p>PG 的 {@code varchar[]} 与 {@code varchar(16)[]} <strong>是同一个数组类型</strong>
 * （长度是列上的 typmod），因此绑定不需要带长度。
 *
 * <h2>⚠️ 谁在用它（2026-10-12 已两处）</h2>
 * <ul>
 *   <li>M20 {@code platform.notification_workflow.channels}；</li>
 *   <li>M12 {@code observability.alert_rule.channels}。</li>
 * </ul>
 * ⚠️ 第三个模块要用数组列时<strong>直接 import 本类</strong>（或 {@link LongArrayTypeHandler}），
 * 不要再写一份。
 */
public class StringArrayTypeHandler extends PgArrayTypeHandler<String[]> {

    @Override
    protected String elementTypeName() {
        return "varchar";
    }

    @Override
    protected Object toJavaElement(Object raw) {
        return raw == null ? null : raw.toString();
    }

    @Override
    protected Object toPgElement(Object element) {
        return element;
    }

    @Override
    protected Object newArray(int size) {
        return new String[size];
    }
}
