package com.nexora.audit.adapter.output.persistence;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * {@code inet} 列的 {@code String} 类型处理器。
 *
 * <p><strong>为什么必须有这个类</strong>：MyBatis 默认的 {@code StringTypeHandler} 用
 * {@code setString} 绑定参数，PostgreSQL 会把它声明为 {@code varchar}，而
 * {@code varchar} <strong>不能隐式转成 {@code inet}</strong>，插入直接失败：
 * <pre>column "client_ip" is of type inet but expression is of type character varying</pre>
 * 与 {@link com.nexora.core.common.persistence.JsonbStringTypeHandler} 是同一类问题、同一套解法。
 *
 * <p>这里改用 {@code setObject(..., Types.OTHER)}：PostgreSQL 驱动会以
 * <strong>未指定类型</strong>发送参数，由数据库按列类型推断为 {@code inet}。
 * 刻意不引用 {@code PGobject}——那是驱动私有类，会把模块绑死在 PostgreSQL 驱动上。
 *
 * <p>读取侧直接用 {@code getString}：驱动会把 {@code inet} 原样返回成文本
 * （如 {@code 192.168.1.1} 或 {@code 2001:db8::1}），领域层的
 * {@link com.nexora.audit.domain.model.ClientIp} 本来就按「文本 + 严格字面量校验」处理它。
 *
 * <p><strong>不要</strong>加 {@code @MappedTypes(String.class)} 去全局注册——
 * 那会让所有 {@code String} 列都按未指定类型发送，波及整库。
 */
public class InetTypeHandler extends BaseTypeHandler<String> {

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
