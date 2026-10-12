package com.nexora.log;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.log.api.LogLineSnapshot;
import com.nexora.log.api.LogQueryFacade;
import com.nexora.log.domain.LogErrorCode;
import com.nexora.log.domain.model.LogRuleState;
import com.nexora.log.domain.model.SourceKind;
import com.nexora.log.domain.service.LabelPolicy;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.modulith.NamedInterface;

/**
 * M13 的<strong>声明守卫</strong>（{@code 09-test-plan.md} §六 的核心组）。
 *
 * <h2>⚠️⚠️ 为什么「声明类」也要守卫</h2>
 * <p>这些断言的共同点：<strong>它们守护的东西「错了不会让任何功能变坏」</strong>——
 * 错误码多一个（死配置）、api 包漏了导出声明（下一个消费者才发现）、
 * 标签白名单长了第四个（基数悄悄膨胀）。<strong>清单类断言必须逐个列全——
 * 而「漏列一个」与「通过」在测试结果上看起来一样。</strong>
 */
@DisplayName("M13 声明守卫（09 §六）")
class LogDeclarationGuardTest {

    @Test
    @DisplayName("⚠️ 755：错误码恰好是那 14 个")
    void 错误码恰好14个() {
        Set<String> codes = Arrays.stream(LogErrorCode.values())
                .map(LogErrorCode::code)
                .collect(Collectors.toSet());
        assertThat(codes).containsExactlyInAnyOrder(
                "LOG_SOURCE_NOT_FOUND",
                "LOG_RULE_NOT_FOUND",
                "LOG_SOURCE_NAME_DUPLICATE",
                "LOG_RULE_NAME_DUPLICATE",
                "LOG_SOURCE_KIND_MISMATCH",
                "LOG_SOURCE_TARGET_INVALID",
                "LOG_SOURCE_INTERVAL_INVALID",
                "LOG_SOURCE_KIND_IMMUTABLE",
                "LOG_RULE_CONDITION_MISMATCH",
                "LOG_RULE_PATTERN_INVALID",
                "LOG_RULE_PARAM_INVALID",
                "LOG_RULE_CHANNEL_INVALID",
                "LOG_QUERY_INVALID",
                "LOG_VERSION_CONFLICT");
    }

    @Test
    @DisplayName("⚠️ 756：错误码的 HTTP 状态与 04 §四 一致")
    void 错误码HTTP状态() {
        assertThat(LogErrorCode.LOG_SOURCE_NOT_FOUND.httpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(LogErrorCode.LOG_RULE_NOT_FOUND.httpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(LogErrorCode.LOG_SOURCE_NAME_DUPLICATE.httpStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(LogErrorCode.LOG_RULE_NAME_DUPLICATE.httpStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(LogErrorCode.LOG_VERSION_CONFLICT.httpStatus()).isEqualTo(HttpStatus.CONFLICT);
        // 其余全是 400（逐个断言 —— 「恰好」而不是抽查）
        assertThat(List.of(
                LogErrorCode.LOG_SOURCE_KIND_MISMATCH,
                LogErrorCode.LOG_SOURCE_TARGET_INVALID,
                LogErrorCode.LOG_SOURCE_INTERVAL_INVALID,
                LogErrorCode.LOG_SOURCE_KIND_IMMUTABLE,
                LogErrorCode.LOG_RULE_CONDITION_MISMATCH,
                LogErrorCode.LOG_RULE_PATTERN_INVALID,
                LogErrorCode.LOG_RULE_PARAM_INVALID,
                LogErrorCode.LOG_RULE_CHANNEL_INVALID,
                LogErrorCode.LOG_QUERY_INVALID))
                .allSatisfy(code ->
                        assertThat(code.httpStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    @DisplayName("⚠️ 757：枚举「恰好」—— SourceKind=3 / 告警状态=2（不多不少）")
    void 枚举恰好() {
        assertThat(SourceKind.values()).hasSize(3);
        assertThat(LogRuleState.values()).hasSize(2);
    }

    @Test
    @DisplayName("⚠️ 747：LabelPolicy 白名单恰好 3 个（server_id / source_id / kind）")
    void 标签白名单恰好3个() {
        assertThat(LabelPolicy.ALLOWED_LABELS)
                .containsExactlyInAnyOrder("server_id", "source_id", "kind");
    }

    @Test
    @DisplayName("⚠️ 735：api 包有 @NamedInterface(\"api\")（直接检查声明本身）")
    void api包有命名接口声明() {
        NamedInterface annotation =
                LogQueryFacade.class.getPackage().getAnnotation(NamedInterface.class);
        assertThat(annotation)
                .as("⚠️ api 包漏了 @NamedInterface —— 下一个消费者会在 NexoraModulithTest 才发现"
                        + "（而当前调用方为零，那道测试也不会红）")
                .isNotNull();
        // ⚠️ NamedInterface#value() 是 String[]（一个包可以声明多个命名接口）——用 containsExactly。
        assertThat(annotation.value()).containsExactly("api");
    }

    @Test
    @DisplayName("⚠️ 门面形状自检：恰好一个抽象方法（没有消费者的契约只能这样守）")
    void 门面恰好一个方法() {
        Method[] abstractMethods = Arrays.stream(LogQueryFacade.class.getDeclaredMethods())
                .filter(method -> Modifier.isAbstract(method.getModifiers()))
                .toArray(Method[]::new);
        assertThat(abstractMethods)
                .as("⚠️ v1 刻意只留最小面（扩面要有真实调用方）——「发着没人用」是被禁止的")
                .hasSize(1);
        assertThat(abstractMethods[0].getName()).isEqualTo("search");
        assertThat(abstractMethods[0].getReturnType())
                .isEqualTo(java.util.List.class);
        assertThat(LogLineSnapshot.class.isRecord()).isTrue();
    }
}
