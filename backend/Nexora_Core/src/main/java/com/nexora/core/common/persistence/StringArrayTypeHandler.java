package com.nexora.core.common.persistence;

import java.sql.Array;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * {@code varchar[]} 列 ↔ {@code String[]} 字段的类型处理器。
 *
 * <h2>⚠️⚠️ 为什么必须自己写一个</h2>
 * <p>PostgreSQL 的<strong>原生数组列</strong>（{@code varchar[]}）用 MyBatis 默认的
 * {@code StringTypeHandler} 会失败：它用 {@code setString} 绑定参数 →
 * PG 把它声明成 {@code varchar} → <strong>{@code varchar} 不能隐式转 {@code varchar[]}</strong> →
 * 报 {@code column "..." is of type character varying[] but expression is of type character varying}。
 * ⚠️ 这类错误<strong>只在真实数据库上出现</strong>，内存桩与单测都发现不了
 * （与 {@link JsonbStringTypeHandler} 是同一族问题）。
 *
 * <h2>⚠️ 为什么不用现成的两个</h2>
 * <table border="1">
 *   <caption>核实过的候选（2026-10-09）</caption>
 *   <tr><th>候选</th><th>为什么不用</th></tr>
 *   <tr><td>{@code com.mybatisflex.core.handler.CommaSplitTypeHandler}</td>
 *       <td>⚠️ 它把 {@code List<String>} 用 {@code ps.setString} 绑成
 *           <strong>逗号分隔的字符串</strong> —— 对<strong>真数组列</strong>同样会失败。
 *           它面向的是「用 {@code varchar} 存逗号串」的表</td></tr>
 *   <tr><td>{@code org.apache.ibatis.type.ArrayTypeHandler}</td>
 *       <td>它的读取返回 <strong>{@code Object[]}</strong>，与实体的
 *           {@code String[]} 字段类型对不上（MyBatis 按 javaType 找处理器）</td></tr>
 * </table>
 * <p>→ 本类的写法<strong>照抄</strong> {@code ArrayTypeHandler} 的绑定方式
 * （{@code createArrayOf} + {@code setArray}），只是把类型收窄到 {@code String[]}。
 *
 * <h2>⚠️ 类型名用 {@code "varchar"}</h2>
 * <p>与 {@code ArrayTypeHandler} 的 {@code STANDARD_MAPPING} 一致
 * （{@code String.class} → {@code JdbcType.VARCHAR}）。
 * ⚠️ PG 的 {@code varchar[]} 与 {@code varchar(16)[]} <strong>是同一个数组类型</strong>
 * （长度是列上的 typmod），因此绑定不需要带长度。
 *
 * <h2>⚠️⚠️ 为什么它在 Core 而不是在某个模块里（2026-10-12 上提）</h2>
 * <p>它最初写在 <strong>M20 Nexora_Notification</strong> 的
 * {@code adapter/output/persistence} 下，且那个文件的 javadoc 逐字写着：
 * 「⚠️ 若第二个模块也需要数组列，那时再提升到 {@code Nexora_Core}
 * （与 {@code JsonbStringTypeHandler} 的处境相同）」。
 *
 * <p>→ <strong>M12 Nexora_Monitor 就是那个「第二个模块」</strong>
 * （{@code observability.alert_rule.channels} 也是 {@code varchar(16)[]}）。
 * 按 {@code MEMORY.md} 1.8「<strong>同一「形状」出现在多处 → 抽出一个「形状的家」</strong>」
 * 与 {@code AGENTS.md}「<strong>同一规则只能有一个可信实现</strong>」，
 * <strong>趁第二份还没写出来时上提，成本最低</strong>
 * （TD-1 是「4 份已存在」才上提，TD-12 是「第 2 份即将诞生」时上提 —— 本次属后者）。
 *
 * <p>⚠️ 上提<strong>没有改动任何公开 API</strong>：M20 的
 * {@code @Column(typeHandler = ...)} 只是换了 import，行为一字不变
 * （{@code MEMORY.md} 1.8：公开 API 一字不改 ⇒ 调用方零改动）。
 *
 * <h2>⚠️ 现在有两个模块用它</h2>
 * <ul>
 *   <li>M20 {@code platform.notification_workflow.channels}；</li>
 *   <li>M12 {@code observability.alert_rule.channels}。</li>
 * </ul>
 * ⚠️ 第三个模块要用数组列时<strong>直接 import 本类</strong>，不要再写一份。
 */
public class StringArrayTypeHandler extends BaseTypeHandler<String[]> {

    /** PG 数组的元素类型名。 */
    private static final String ARRAY_TYPE_NAME = "varchar";

    /**
     * 绑定参数：用 {@code createArrayOf} 造一个真正的 PG 数组。
     *
     * @param ps        PreparedStatement
     * @param i         参数下标
     * @param parameter 数组
     * @param jdbcType  JDBC 类型（本实现不使用 —— 数组类型由 {@link #ARRAY_TYPE_NAME} 决定）
     * @throws SQLException 绑定失败
     */
    @Override
    public void setNonNullParameter(
            PreparedStatement ps, int i, String[] parameter, JdbcType jdbcType) throws SQLException {
        Array array = ps.getConnection().createArrayOf(ARRAY_TYPE_NAME, parameter);
        try {
            ps.setArray(i, array);
        } finally {
            // ⚠️ 必须 free()：不释放会让 PG 驱动侧累积未回收的数组句柄
            array.free();
        }
    }

    /**
     * 读取（按列名）。
     *
     * @param rs         结果集
     * @param columnName 列名
     * @return 数组，{@code NULL} 时为 {@code null}
     * @throws SQLException 读取失败
     */
    @Override
    public String[] getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return extract(rs.getArray(columnName));
    }

    /**
     * 读取（按下标）。
     *
     * @param rs          结果集
     * @param columnIndex 列下标
     * @return 数组，{@code NULL} 时为 {@code null}
     * @throws SQLException 读取失败
     */
    @Override
    public String[] getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return extract(rs.getArray(columnIndex));
    }

    /**
     * 读取（存储过程出参）。
     *
     * @param cs          CallableStatement
     * @param columnIndex 列下标
     * @return 数组，{@code NULL} 时为 {@code null}
     * @throws SQLException 读取失败
     */
    @Override
    public String[] getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return extract(cs.getArray(columnIndex));
    }

    /**
     * 把 {@link java.sql.Array} 转成 {@code String[]}。
     *
     * <p>⚠️ 逐元素 {@code toString()} 而不是直接强转：PG 驱动返回的可能是
     * {@code String[]}，也可能是别的 {@code Object[]} ——
     * 强转失败会是一个<strong>只在真实库上出现</strong>的 {@code ClassCastException}。
     *
     * @param array JDBC 数组，可为 {@code null}
     * @return 字符串数组，入参为 {@code null} 时返回 {@code null}
     * @throws SQLException 读取失败
     */
    private static String[] extract(Array array) throws SQLException {
        if (array == null) {
            return null;
        }
        try {
            Object raw = array.getArray();
            if (raw instanceof String[] strings) {
                return strings;
            }
            Object[] objects = (Object[]) raw;
            String[] result = new String[objects.length];
            for (int i = 0; i < objects.length; i++) {
                result[i] = objects[i] == null ? null : objects[i].toString();
            }
            return result;
        } finally {
            array.free();
        }
    }
}
