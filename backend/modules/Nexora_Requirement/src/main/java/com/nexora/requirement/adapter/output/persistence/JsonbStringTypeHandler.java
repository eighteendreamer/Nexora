package com.nexora.requirement.adapter.output.persistence;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * {@code jsonb} 列的 {@code String} 类型处理器。
 *
 * <p><strong>为什么必须有这个类</strong>：MyBatis 默认的 {@code StringTypeHandler} 用
 * {@code setString} 绑定参数，PostgreSQL 会把它声明为 {@code varchar}，而
 * {@code varchar} <strong>不能隐式转成 {@code jsonb}</strong>，插入直接失败：
 * <pre>column "default_custom_fields" is of type jsonb but expression is of type character varying</pre>
 * 这个错误只在真正写库时出现，单元测试与内存桩都发现不了——M04 的
 * {@code sys_custom_field_definition.options} 就是因为这个坑让「带选项的字段定义」
 * 从交付起就是坏的（PostgreSQL 静默拒绝，日志里只有一条约束错误）。
 *
 * <p><strong>为什么在 M07 里再写一份、而不是复用 M06 的那一个</strong>：
 * M06 的 {@code JsonbStringTypeHandler} 位于
 * {@code com.nexora.project.adapter.output.persistence}——那是 M06 的
 * <strong>适配器内部实现</strong>，不是它的 {@code api} 包。跨模块引用适配器实现
 * 会越过模块边界（模块间只允许依赖 {@code api} 包），也会让 M07 的编译依赖 M06 的
 * 内部重构。两个类各自 50 行、逻辑完全相同，重复的代价远小于边界被打破的代价。
 *
 * <p>这里改用 {@code setObject(..., Types.OTHER)}：PostgreSQL 驱动会以
 * <strong>未指定类型</strong>发送参数，由数据库按列类型推断为 {@code jsonb}。
 * 刻意不引用 {@code PGobject}——那是驱动私有类，会把模块绑死在 PostgreSQL 驱动上。
 *
 * <p>读取侧直接用 {@code getString}：驱动会把 {@code jsonb} 原样返回成 JSON 文本
 * （键顺序与空白可能被数据库归一，但仍是合法 JSON），仓储层本来就按
 * 「文本 → 反序列化」处理它。
 *
 * <p>用法是在实体字段上显式声明：{@code @Column(typeHandler = JsonbStringTypeHandler.class)}。
 * <strong>不要</strong>加 {@code @MappedTypes(String.class)} 去全局注册——
 * 那会让所有 {@code String} 列都按未指定类型发送，波及整库。
 */
public class JsonbStringTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(
            PreparedStatement ps, int i, String parameter, JdbcType jdbcType) throws SQLException {
        ps.setObject(i, parameter, Types.OTHER);
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}
