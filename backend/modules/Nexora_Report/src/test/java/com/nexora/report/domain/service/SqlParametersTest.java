package com.nexora.report.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.DatasetParameter;
import com.nexora.report.domain.model.ParameterType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 参数替换（{@code 09} 的 1850–1856 —— <b>本模块唯一的注入面</b>）。
 */
@DisplayName("SqlParameters：转义 / 数字 / 缺参 / 表达式 / 反斜杠")
class SqlParametersTest {

    private static final List<DatasetParameter> DECLARED = List.of(
            new DatasetParameter("region", ParameterType.TEXT, "区域", true, null),
            new DatasetParameter("limit", ParameterType.NUMBER, "上限", false, "10"));

    @Test
    @DisplayName("文本值 → 单引号包裹")
    void 文本加引号() {
        String sql = SqlParameters.substitute(
                "select * from t where region = :region", DECLARED, Map.of("region", "华东"));
        assertThat(sql).isEqualTo("select * from t where region = '华东'");
    }

    @Test
    @DisplayName("⚠️ 值里的单引号 → ''（不逃逸）")
    void 单引号转义() {
        String sql = SqlParameters.substitute(
                "select * from t where region = :region", DECLARED, Map.of("region", "O'Brien"));
        assertThat(sql).isEqualTo("select * from t where region = 'O''Brien'");
    }

    @Test
    @DisplayName("⚠️ 注入尝试变成一个字符串字面量（语句数仍为 1）")
    void 注入尝试() {
        String sql = SqlParameters.substitute(
                "select * from t where region = :region", DECLARED,
                Map.of("region", "'; DROP TABLE x; --"));
        assertThat(sql).isEqualTo("select * from t where region = '''; DROP TABLE x; --'");
        assertThat(sql.chars().filter(ch -> ch == ';').count())
                .as("分号只在字面量内部")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("数字参数不加引号；缺省值生效")
    void 数字参数与默认值() {
        String sql = SqlParameters.substitute(
                "select * from t where region = :region limit :limit", DECLARED,
                Map.of("region", "华东"));
        assertThat(sql).isEqualTo("select * from t where region = '华东' limit 10");
    }

    @Test
    @DisplayName("数字参数给了非数字 → 400 PARAMETER_INVALID")
    void 数字非法() {
        assertThatThrownBy(() -> SqlParameters.substitute(
                        "select 1 limit :limit", DECLARED,
                        Map.of("region", "x", "limit", "abc")))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ReportErrorCode.REPORT_PARAMETER_INVALID));
    }

    @Test
    @DisplayName("缺必填参数 → 400 PARAMETER_MISSING")
    void 缺必填() {
        assertThatThrownBy(() -> SqlParameters.substitute(
                        "select * from t where region = :region", DECLARED, Map.of()))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ReportErrorCode.REPORT_PARAMETER_MISSING));
    }

    @Test
    @DisplayName("⚠️ ${...} 表达式 → 400（不支持）")
    void 表达式拒绝() {
        assertThatThrownBy(() -> SqlParameters.substitute(
                        "select * from ${table}", DECLARED, Map.of("region", "x")))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ReportErrorCode.REPORT_PARAMETER_INVALID));
    }

    @Test
    @DisplayName("⚠️ 文本值含反斜杠 → 400（fail-closed：无法区分方言转义）")
    void 反斜杠拒绝() {
        assertThatThrownBy(() -> SqlParameters.substitute(
                        "select * from t where region = :region", DECLARED,
                        Map.of("region", "a\\'b")))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ReportErrorCode.REPORT_PARAMETER_INVALID));
    }

    @Test
    @DisplayName("⚠️ PostgreSQL ::type 类型转换与字符串字面量里的 :name 不得误判为参数")
    void 跳过PG类型转换与字符串字面量() {
        String sql = SqlParameters.substitute(
                "select created_at::date, amount::numeric, 'prefix:literal' as tag "
                        + "from t where region = :region",
                DECLARED,
                Map.of("region", "华东"));
        assertThat(sql)
                .isEqualTo("select created_at::date, amount::numeric, 'prefix:literal' as tag "
                        + "from t where region = '华东'");
        assertThat(SqlParameters.referencedNames(
                "select created_at::date, ':ignored' from t where region = :region"))
                .containsExactly("region");
    }
}
