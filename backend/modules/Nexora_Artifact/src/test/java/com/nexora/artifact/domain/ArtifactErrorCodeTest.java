package com.nexora.artifact.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.artifact.domain.model.ArtifactStatus;
import com.nexora.core.common.exception.NexoraError;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * 错误码族与枚举的形状守卫（{@code 02} §六 / §五）。
 *
 * <p>⚠️ 这些断言防的是<b>「清单类」的静默漂移</b>：
 * 多一个码没人用、少一个码某条路径没有码、状态机悄悄变成三态 ——
 * 三者都不会让任何功能测试变红。
 */
@DisplayName("错误码 20 个 / 状态 2 态 / 审计动作 5 个")
class ArtifactErrorCodeTest {

    @Test
    @DisplayName("⚠️ 错误码<b>恰好</b> 20 个，且 code 与 name 一致、无重复")
    void 错误码恰好二十个() {
        List<ArtifactErrorCode> codes = Arrays.asList(ArtifactErrorCode.values());
        assertThat(codes).as("02 §六 定稿 20 个").hasSize(20);

        Set<String> values = codes.stream().map(NexoraError::code).collect(Collectors.toSet());
        assertThat(values).as("code 不能重复（重复 = 两件事共用一个码）").hasSize(20);
        assertThat(codes)
                .as("枚举名与 code 必须一致（否则前端映射表会对不上）")
                .allSatisfy(code -> assertThat(code.code()).isEqualTo(code.name()));
    }

    @Test
    @DisplayName("⚠️ 502 只有一个：STORAGE_UNAVAILABLE（平台缺模块）")
    void 只有一个502() {
        List<ArtifactErrorCode> badGateway = Arrays.stream(ArtifactErrorCode.values())
                .filter(code -> code.httpStatus() == HttpStatus.BAD_GATEWAY)
                .toList();
        assertThat(badGateway)
                .as("502 表示「平台缺模块」—— 用户改不了；不能有第二个码承担这个语义")
                .containsExactly(ArtifactErrorCode.ARTIFACT_STORAGE_UNAVAILABLE);
    }

    @Test
    @DisplayName("⚠️ 「字节没到齐」是 400，不是 409 / 502（下一步动作是用户去等上传）")
    void 字节未到是400() {
        assertThat(ArtifactErrorCode.ARTIFACT_STORAGE_NOT_READY.httpStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ArtifactErrorCode.ARTIFACT_STORAGE_UNAVAILABLE.httpStatus())
                .isEqualTo(HttpStatus.BAD_GATEWAY);
    }

    @Test
    @DisplayName("⚠️⚠️ 状态<b>恰好</b>两态：AVAILABLE / DELETED（EXPIRED 不是状态）")
    void 状态恰好两态() {
        assertThat(ArtifactStatus.values())
                .as("过期是派生值（02 §3.2）—— 加一个 EXPIRED 会让界面永远显示「未过期」")
                .containsExactly(ArtifactStatus.AVAILABLE, ArtifactStatus.DELETED);
        assertThat(ArtifactStatus.DELETED.isTerminal()).isTrue();
        assertThat(ArtifactStatus.AVAILABLE.isTerminal()).isFalse();
    }

    @Test
    @DisplayName("⚠️⚠️ 审计动作<b>恰好</b> 5 个，且都以 `artifact.` 开头")
    void 审计动作恰好五个() throws IllegalAccessException {
        List<String> actions = auditActions();
        assertThat(actions).as("01 D210 定稿 5 个").hasSize(5);
        assertThat(actions).allSatisfy(action -> assertThat(action).startsWith("artifact."));
        assertThat(actions)
                .as("批量清理必须能被单独检索（不可逆动作）")
                .contains("artifact.purge");
    }

    /**
     * 反射取 {@code ArtifactWriteSupport} 的 {@code ACTION_*} 常量。
     *
     * @return 常量值
     * @throws IllegalAccessException 反射失败
     */
    private static List<String> auditActions() throws IllegalAccessException {
        Class<?> support = com.nexora.artifact.application.ArtifactWriteSupport.class;
        List<String> actions = new java.util.ArrayList<>();
        for (Field field : support.getDeclaredFields()) {
            boolean isConstant = Modifier.isStatic(field.getModifiers())
                    && Modifier.isFinal(field.getModifiers())
                    && field.getType() == String.class
                    && field.getName().startsWith("ACTION_");
            if (isConstant) {
                actions.add((String) field.get(null));
            }
        }
        return actions;
    }
}
