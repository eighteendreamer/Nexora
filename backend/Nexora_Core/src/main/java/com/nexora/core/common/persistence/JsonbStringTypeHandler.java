package com.nexora.core.common.persistence;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * {@code jsonb} 列的 {@code String} 类型处理器（<strong>平台唯一实现</strong>）。
 *
 * <p><strong>为什么必须有这个类</strong>：MyBatis 默认的 {@code StringTypeHandler} 用
 * {@code setString} 绑定参数，PostgreSQL 会把它声明为 {@code varchar}，而
 * {@code varchar} <strong>不能隐式转成 {@code jsonb}</strong>，插入直接失败：
 * <pre>column "snapshot" is of type jsonb but expression is of type character varying</pre>
 * 这个错误<strong>只在真正写库时出现</strong>，单元测试与内存桩都发现不了——
 * M04 的 {@code sys_custom_field_definition.options} 就是因为这个坑让
 * 「带选项的字段定义」<strong>从交付起就是坏的</strong>
 * （PostgreSQL 静默拒绝，日志里只有一条约束错误，没有任何业务异常）。
 *
 * <p><strong>★ 本类已上提到 Core（2026-09-30），是这条规则唯一的实现。</strong>
 *
 * <table border="1">
 *   <caption>上提的历史</caption>
 *   <tr><th>阶段</th><th>状态</th></tr>
 *   <tr><td>M06 / M07 / M04 各自实现</td>
 *       <td>3 份<strong>代码体完全相同</strong>的副本（已实测核对：忽略注释与包名后逐行一致）。
 *           当时不上提的理由是「跨模块引用对方的适配器实现会越过模块边界」——
 *           那个理由<strong>在「副本放在对方模块里」这个前提下成立</strong>，
 *           但它没有考虑<strong>第三份</strong>的出现</td></tr>
 *   <tr><td><strong>M09 交付时上提（本类）</strong></td>
 *       <td>M09 的 {@code test_case_version.snapshot} 是<strong>第 4 个</strong>
 *           需要 jsonb 的地方。若再照抄，就是第 4 份——
 *           而「正确的写法每抄一次就多一次漂移机会」
 *           （这正是 {@code PageSlice} / {@code CommandSupport} /
 *           {@code ModuleGuardInterceptor} 三次上提时的同一句原话）</td></tr>
 * </table>
 *
 * <p><strong>它为什么是「平台机制」而不是业务代码</strong>：本类只做一件事——
 * 「把 Java 的 {@code String} 以未指定类型送给 PostgreSQL，让它按列类型推断」。
 * 它<strong>不含任何业务语义</strong>（不认识 jsonb 里是什么），
 * 也不依赖任何模块的领域模型。判据与 {@code PageSlice} 上提时相同：
 * <strong>「三个模块各自实现一遍、且实现必须一致」的东西，属于平台</strong>。
 *
 * <p><strong>为什么用 {@code setObject(..., Types.OTHER)}</strong>：PostgreSQL 驱动会以
 * <strong>未指定类型</strong>发送参数，由数据库按列类型推断为 {@code jsonb}。
 * 刻意不引用 {@code PGobject}——那是驱动私有类，
 * 会把 Core（进而所有模块）绑死在 PostgreSQL 驱动上。
 *
 * <p><strong>读取侧直接用 {@code getString}</strong>：驱动会把 {@code jsonb} 原样
 * 返回成 JSON 文本（键顺序与空白可能被数据库归一，但仍是合法 JSON），
 * 仓储层本来就按「文本 → 反序列化」处理它。
 *
 * <p><strong>用法</strong>是在实体字段上显式声明：
 * {@code @Column(typeHandler = JsonbStringTypeHandler.class)}。
 *
 * <p>⚠️ <strong>不要</strong>加 {@code @MappedTypes(String.class)} 去全局注册——
 * 那会让<strong>所有</strong> {@code String} 列都按未指定类型发送，波及整库。
 * 本类的使用方式刻意是「逐列显式声明」：哪个列是 jsonb 由<strong>写实体的人</strong>
 * 决定，而不是由类型推断决定。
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
