package com.nexora.requirement.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 直接验证现有纯判定，不证明应用空集合接线、M04落库/替换、503或真实租户隔离。
 * 敏感形态样本均在测试内合成，不使用真实凭据。
 */
class RequirementCustomFieldValidatorTest {

    private final RequirementCustomFieldValidator validator = new RequirementCustomFieldValidator();

    private static CustomFieldDefinitionSnapshot field(
            Long id, String entityType, String type, boolean required, boolean enabled,
            String options, String validation) {
        return new CustomFieldDefinitionSnapshot(
                id, entityType, "field_" + id, "测试字段", type, required,
                null, options, validation, 0, enabled);
    }

    private static CustomFieldDefinitionSnapshot field(String type) {
        return field(1L, "requirement", type, false, true, null, null);
    }

    private void validate(List<CustomFieldDefinitionSnapshot> definitions, Map<Long, String> values) {
        validator.validate(42L, definitions, values,
                (tenant, id) -> { throw new AssertionError("非引用字段不应查询用户"); },
                (tenant, id) -> { throw new AssertionError("非引用字段不应查询部门"); },
                (tenant, id) -> { throw new AssertionError("非引用字段不应查询项目"); });
    }

    private void invalid(List<CustomFieldDefinitionSnapshot> definitions,
            Map<Long, String> values, RequirementErrorCode code) {
        assertThatThrownBy(() -> validate(definitions, values))
                .isInstanceOfSatisfying(NexoraException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }

    @Test
    void 空定义与空取值可用但未知键即使值为空仍拒绝() {
        assertThatCode(() -> validate(null, null)).doesNotThrowAnyException();
        assertThatCode(() -> validate(List.of(), Map.of())).doesNotThrowAnyException();
        Map<Long, String> values = new LinkedHashMap<>();
        values.put(99L, null);
        invalid(null, values, RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNKNOWN);
    }

    @Test
    void 过滤空定义空标识及其他对象类型且不修改输入() {
        var definitions = new ArrayList<>(Arrays.asList(null,
                field(null, "requirement", "string", true, true, null, null),
                field(2L, "project", "string", true, true, null, null), field("string")));
        var original = new ArrayList<>(definitions);
        Map<Long, String> values = new LinkedHashMap<>(Map.of(1L, "正常描述"));
        validate(definitions, values);
        assertThat(definitions).isEqualTo(original);
        assertThat(values).containsExactlyEntriesOf(Map.of(1L, "正常描述"));
        invalid(definitions, Map.of(2L, "值"), RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNKNOWN);
    }

    @Test
    void 领域必填检查不因空集合而跳过() {
        var definitions = List.of(field(1L, "requirement", "string", true, true, null, null));
        invalid(definitions, null, RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_REQUIRED);
        invalid(definitions, Map.of(), RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_REQUIRED);
        invalid(definitions, Map.of(1L, " \t"), RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_REQUIRED);
        assertThatCode(() -> validate(definitions, Map.of(1L, "已填写"))).doesNotThrowAnyException();
    }

    @Test
    void 已停用必填字段可省略但不能写入非空值() {
        var definitions = List.of(field(1L, "requirement", "string", true, false, null, null));
        validate(definitions, null);
        validate(definitions, Map.of(1L, " \t"));
        invalid(definitions, Map.of(1L, "值"), RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID);
    }

    @Test
    void 长度边界与空白可选字段() {
        validate(List.of(field("string")), Map.of(1L, "中".repeat(4096)));
        invalid(List.of(field("string")), Map.of(1L, "中".repeat(4097)),
                RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID);
        validate(List.of(field("number")), Map.of(1L, " \t"));
    }

    static Stream<Arguments> validTypes() {
        return Stream.of(
                Arguments.of("string", "普通说明"), Arguments.of("text", "重置了密码"),
                Arguments.of("number", " -9223372036854775808 "),
                Arguments.of("number", "9223372036854775807"),
                Arguments.of("decimal", "-0.125"), Arguments.of("boolean", " TrUe "),
                Arguments.of("boolean", "FALSE"), Arguments.of("date", "2024-02-29"),
                Arguments.of("datetime", "2026-10-28T01:00:00"),
                Arguments.of("datetime", "2026-10-28T01:00:00Z"),
                Arguments.of(" NUMBER ", "12"));
    }

    @ParameterizedTest
    @MethodSource("validTypes")
    void 类型合法值允许且不触发引用查询(String type, String value) {
        validate(List.of(field(type)), Map.of(1L, value));
    }

    static Stream<Arguments> invalidTypes() {
        return Stream.of(
                Arguments.of("number", "1.2"), Arguments.of("number", "9223372036854775808"),
                Arguments.of("decimal", "NaN"), Arguments.of("boolean", "1"),
                Arguments.of("date", "2023-02-29"), Arguments.of("datetime", "昨天"),
                Arguments.of("server", "1"), Arguments.of("unknown", "值"),
                Arguments.of(null, "值"));
    }

    @ParameterizedTest
    @MethodSource("invalidTypes")
    void 类型不符或暂未支持类型拒绝(String type, String value) {
        invalid(List.of(field(type)), Map.of(1L, value),
                RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.25", "2.50"})
    void 小数边界包含端点(String value) {
        validate(List.of(field(1L, "requirement", "decimal", false, true,
                null, "{\"min\":1.25,\"max\":2.50}")), Map.of(1L, value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.249", "2.501"})
    void 小数超出任一端拒绝(String value) {
        invalid(List.of(field(1L, "requirement", "decimal", false, true,
                null, "{\"min\":1.25,\"max\":2.50}")), Map.of(1L, value),
                RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID);
    }

    @Test
    void 小数单边界不凭空添加另一端() {
        validate(List.of(field(1L, "requirement", "decimal", false, true,
                null, "{\"max\":2}")), Map.of(1L, "-100"));
        validate(List.of(field(1L, "requirement", "decimal", false, true,
                null, "{\"min\":-2}")), Map.of(1L, "100"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[\"HIGH\",\"LOW\"]", "[{\"label\":\"高\",\"value\":\"HIGH\"}]"})
    void 两种选项结构均按取值而非标签匹配(String options) {
        var definitions = List.of(field(1L, "requirement", "select", false, true, options, null));
        validate(definitions, Map.of(1L, "HIGH"));
        invalid(definitions, Map.of(1L, "高"), RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"broken-json", "{}", "[]", "[{\"label\":\"HIGH\"}]", "[null,1]"})
    void 选项配置不能解析出合法取值时拒绝(String options) {
        invalid(List.of(field(1L, "requirement", "select", false, true, options, null)),
                Map.of(1L, "HIGH"), RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID);
    }

    @Test
    void 多选逐项检查且不修改原始输入() {
        var definitions = List.of(field(1L, "requirement", "multi_select", false, true,
                "[\"A\",\"B\"]", null));
        Map<Long, String> values = new LinkedHashMap<>(Map.of(1L, " A, B,A "));
        validate(definitions, values);
        assertThat(values.get(1L)).isEqualTo(" A, B,A ");
        for (String value : List.of("A,", ",A", "A,,B", "A,C")) {
            invalid(definitions, Map.of(1L, value), RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "department", "project"})
    void 引用将租户与主键交给对应端口并区分格式错误(String type) {
        List<String> calls = new ArrayList<>();
        var definitions = List.of(field(type));
        validator.validate(42L, definitions, Map.of(1L, " 73 "),
                (tenant, id) -> { calls.add("user:" + tenant + ":" + id); return true; },
                (tenant, id) -> { calls.add("department:" + tenant + ":" + id); return true; },
                (tenant, id) -> { calls.add("project:" + tenant + ":" + id); return true; });
        assertThat(calls).containsExactly(type + ":42:73");
        for (String value : List.of("0", "-1", "x", "9223372036854775808")) {
            invalid(definitions, Map.of(1L, value), RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID);
        }
        calls.clear();
        assertThatThrownBy(() -> validator.validate(42L, definitions, Map.of(1L, "73"),
                (tenant, id) -> { calls.add("user:" + tenant + ":" + id); return false; },
                (tenant, id) -> { calls.add("department:" + tenant + ":" + id); return false; },
                (tenant, id) -> { calls.add("project:" + tenant + ":" + id); return false; }))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(error.getErrorCode())
                        .isEqualTo(RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_REFERENCE_INVALID));
        assertThat(calls).containsExactly(type + ":42:73");
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "department", "project"})
    void 引用端口异常原样传播不伪装成对象不存在(String type) {
        var failure = new IllegalStateException("测试端口不可用");
        List<String> calls = new ArrayList<>();
        assertThatThrownBy(() -> validator.validate(42L, List.of(field(type)), Map.of(1L, "73"),
                (tenant, id) -> { calls.add("user:" + tenant + ":" + id); throw failure; },
                (tenant, id) -> { calls.add("department:" + tenant + ":" + id); throw failure; },
                (tenant, id) -> { calls.add("project:" + tenant + ":" + id); throw failure; })).isSameAs(failure);
        assertThat(calls).containsExactly(type + ":42:73");
    }

    static Stream<Arguments> sensitiveShapes() {
        String marker = "synthetic" + "OnlyTestValue123";
        return Stream.of(
                "password=" + marker, "Authorization: Bearer " + marker,
                "Bearer " + marker, "eyJ" + "a".repeat(12) + "." + "b".repeat(12) + "." + "c".repeat(12),
                "-----BEGIN PRIVATE KEY-----\n" + marker + "\n-----END PRIVATE KEY-----",
                "scheme://testuser:" + marker + "@invalid.example",
                "AKIA" + "A".repeat(16))
                .flatMap(value -> Stream.of(Arguments.of("string", value), Arguments.of("text", value)));
    }

    @ParameterizedTest
    @MethodSource("sensitiveShapes")
    void 合成凭据形态拒绝且错误不回显原值(String type, String value) {
        assertThatThrownBy(() -> validate(List.of(field(type)), Map.of(1L, value)))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_SENSITIVE);
                    assertThat(error.getMessage()).isEqualTo(
                            "自定义字段 field_1 的取值疑似凭据（需求数据不应存放凭据），已拒绝写入");
                    assertThat(error.getCause()).isNull();
                });
    }
}
