package com.nexora.core.common.persistence;

import java.sql.Array;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * PostgreSQL <strong>原生数组列</strong>类型处理器的公共骨架。
 *
 * <h2>⚠️⚠️ 为什么它是一个抽象基类（而不是每个类型各写一份）</h2>
 * <p>2026-10-12：`StringArrayTypeHandler`（TD-13 上提到 Core）之后，
 * **M20 的「工作流收件人」又需要 `bigint[]`** —— 那是<strong>同一个形状</strong>
 * （PG 数组 ↔ Java 数组）。
 *
 * <p>⚠️ 按 {@code MEMORY.md} 1.8「<strong>同一「形状」出现在多处 → 抽出一个「形状的家」</strong>」，
 * 这里**不写第二份**：两个具体处理器只提供两样东西 ——
 * ① PG 的<u>元素类型名</u>；② 元素 ↔ Java 类型的转换。
 *
 * <h2>⚠️ 为什么必须自己写（不用框架现成的）</h2>
 * <table border="1">
 *   <caption>核实过的候选</caption>
 *   <tr><th>候选</th><th>为什么不用</th></tr>
 *   <tr><td>{@code com.mybatisflex.core.handler.CommaSplitTypeHandler}</td>
 *       <td>⚠️ 它把值绑成<strong>逗号分隔的字符串</strong>（{@code setString}）——
 *           对<strong>真数组列</strong>会失败。它面向的是「用 {@code varchar} 存逗号串」的表</td></tr>
 *   <tr><td>{@code org.apache.ibatis.type.ArrayTypeHandler}</td>
 *       <td>它的读取返回 <strong>{@code Object[]}</strong>，与实体的
 *           {@code String[]} / {@code Long[]} 字段类型对不上
 *           （MyBatis 按 javaType 找处理器）</td></tr>
 * </table>
 *
 * <h2>⚠️ 绑定必须 {@code free()}</h2>
 * <p>不释放会让 PG 驱动侧累积未回收的数组句柄。
 *
 * <h2>⚠️ 读取必须逐元素转换，不能直接强转</h2>
 * <p>PG 驱动返回的可能是 {@code String[]}，也可能是别的 {@code Object[]} ——
 * 强转失败会是一个<strong>只在真实库上出现</strong>的 {@code ClassCastException}
 * （单测与内存桩都发现不了）。
 *
 * @param <T> Java 侧的数组类型（{@code String[]} / {@code Long[]}）
 */
abstract class PgArrayTypeHandler<T> extends BaseTypeHandler<T> {

    /**
     * PG 的元素类型名（{@code "varchar"} / {@code "int8"}）。
     *
     * <p>⚠️ 它必须与列的<strong>真实元素类型</strong>一致 ——
     * 写错会在 {@code createArrayOf} 时报错（或更糟：被 PG 隐式转换后写进一个不同的类型）。
     *
     * @return 元素类型名
     */
    protected abstract String elementTypeName();

    /**
     * 把 JDBC 数组的一个元素转成 Java 侧的元素。
     *
     * @param raw 原始元素（可为 {@code null}）
     * @return 转换后的元素
     */
    protected abstract Object toJavaElement(Object raw);

    /**
     * 把 Java 侧的元素转成 PG 能接受的元素。
     *
     * @param element Java 元素
     * @return 转换后的元素
     */
    protected abstract Object toPgElement(Object element);

    /**
     * 造一个 Java 侧的数组实例。
     *
     * @param size 长度
     * @return 新数组
     */
    protected abstract Object newArray(int size);

    @Override
    public void setNonNullParameter(
            PreparedStatement ps, int i, T parameter, JdbcType jdbcType) throws SQLException {
        Object[] elements = (Object[]) parameter;
        Object[] converted = new Object[elements.length];
        for (int index = 0; index < elements.length; index++) {
            converted[index] = toPgElement(elements[index]);
        }
        Array array = ps.getConnection().createArrayOf(elementTypeName(), converted);
        try {
            ps.setArray(i, array);
        } finally {
            // ⚠️ 必须 free()：不释放会让 PG 驱动侧累积未回收的数组句柄。
            array.free();
        }
    }

    @Override
    public T getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return extract(rs.getArray(columnName));
    }

    @Override
    public T getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return extract(rs.getArray(columnIndex));
    }

    @Override
    public T getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return extract(cs.getArray(columnIndex));
    }

    /**
     * 把 {@link java.sql.Array} 转成 Java 数组。
     *
     * @param array JDBC 数组，可为 {@code null}
     * @return Java 数组，入参为 {@code null} 时返回 {@code null}
     * @throws SQLException 读取失败
     */
    @SuppressWarnings("unchecked")
    private T extract(Array array) throws SQLException {
        if (array == null) {
            return null;
        }
        try {
            Object raw = array.getArray();
            Object[] objects = (Object[]) raw;
            Object result = newArray(objects.length);
            for (int index = 0; index < objects.length; index++) {
                ((Object[]) result)[index] = toJavaElement(objects[index]);
            }
            return (T) result;
        } finally {
            array.free();
        }
    }
}
