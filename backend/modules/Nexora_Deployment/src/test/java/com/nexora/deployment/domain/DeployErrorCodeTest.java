package com.nexora.deployment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 错误码族的形状守卫（{@code 02} §七 —— **恰好 20 个**）。
 *
 * <p>⚠️ 数的是<strong>枚举常量</strong>，不是「{@code 04} 映射表的行数」
 * （那张表把 404 的四个码合并成一行 —— 行数 ≠ 码数）。
 */
class DeployErrorCodeTest {

    @Test
    @DisplayName("⚠️ 错误码恰好 20 个（改这个数字必须先改 02 §七）")
    void 错误码恰好二十个() {
        assertThat(DeployErrorCode.values()).hasSize(20);
    }

    @Test
    @DisplayName("码值唯一且都以 DEPLOY_ 开头（前缀是前端错误文案映射的锚点）")
    void 码值唯一且前缀正确() {
        List<String> codes = Arrays.stream(DeployErrorCode.values())
                .map(DeployErrorCode::code)
                .toList();
        assertThat(codes).doesNotHaveDuplicates();
        assertThat(codes).allMatch(code -> code.startsWith("DEPLOY_"));
        // 枚举常量名与码值必须一致（否则日志里两个名字指同一件事）
        assertThat(Arrays.stream(DeployErrorCode.values())
                        .allMatch(error -> error.name().equals(error.code())))
                .isTrue();
    }

    @Test
    @DisplayName("每个码都有非空文案与 HTTP 状态")
    void 每个码都有文案与状态() {
        for (DeployErrorCode error : DeployErrorCode.values()) {
            assertThat(error.message()).as("%s 的默认文案", error.code()).isNotBlank();
            assertThat(error.httpStatus()).as("%s 的 HTTP 状态", error.code()).isNotNull();
        }
    }

    @Test
    @DisplayName("⚠️ 19 与 20 是两个码（通道坏了 ≠ 你的脚本有危险命令 —— 下一步动作不同）")
    void 通道不可用与危险命令分开() {
        assertThat(DeployErrorCode.DEPLOY_EXECUTOR_UNAVAILABLE.httpStatus().value()).isEqualTo(502);
        assertThat(DeployErrorCode.DEPLOY_STEP_DANGEROUS_COMMAND.httpStatus().value()).isEqualTo(502);
        assertThat(DeployErrorCode.DEPLOY_EXECUTOR_UNAVAILABLE)
                .isNotEqualTo(DeployErrorCode.DEPLOY_STEP_DANGEROUS_COMMAND);
        // ⚠️ 危险命令的文案必须指「改脚本」，不能指「找管理员确认」
        assertThat(DeployErrorCode.DEPLOY_STEP_DANGEROUS_COMMAND.message()).contains("脚本");
        assertThat(DeployErrorCode.DEPLOY_STEP_DANGEROUS_COMMAND.message()).doesNotContain("管理员");
    }
}
