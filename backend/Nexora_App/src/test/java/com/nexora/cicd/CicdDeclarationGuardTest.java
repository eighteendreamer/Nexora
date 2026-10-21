package com.nexora.cicd;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.cicd.adapter.output.alert.CiNotificationAdapter;
import com.nexora.cicd.application.CiWriteSupport;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.infrastructure.CiConfigKeys;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * M14 的**清单类守卫**（{@code 09-test-plan.md} §六 用例 1319–1321）。
 *
 * <h2>⚠️ 为什么清单要守卫（{@code MEMORY.md} 4.7：错误码清单最易漏）</h2>
 * <p>「码对了、HTTP 码错了」「多一个码没人发现」「键名写错一个字母」都是**静默漂移**——
 * 它们不会让任何一条业务用例变红。清单守卫把「恰好是那 N 个」写成断言
 * （{@code MEMORY.md} 1.6：javadoc 的 {@code @link} 不参与编译校验，所以清单一致性只能靠守卫）。
 */
@Tag("guard")
@DisplayName("M14 清单守卫（错误码 / 配置键 / 审计动作 / 事件码）")
class CicdDeclarationGuardTest {

    @Test
    @DisplayName("1319：CiErrorCode 恰好 19 个，且 HTTP 码与 04 §3.5 逐条一致")
    void 错误码恰好二十个且状态码一致() {
        Map<String, HttpStatus> 契约 = new LinkedHashMap<>();
        // 404（不存在 / 跨租户 / 软删 —— **不区分**）
        for (String code : List.of(
                "CI_PIPELINE_NOT_FOUND", "CI_REPOSITORY_NOT_FOUND", "CI_RUN_NOT_FOUND",
                "CI_RUNNER_SERVER_NOT_FOUND")) {
            契约.put(code, HttpStatus.NOT_FOUND);
        }
        // 409（各类冲突）
        for (String code : List.of(
                "CI_PIPELINE_NAME_DUPLICATE", "CI_REPOSITORY_NAME_DUPLICATE", "CI_SECRET_KEY_CONFLICT",
                "CI_VERSION_CONFLICT", "CI_RUN_ALREADY_RUNNING", "CI_RUN_ALREADY_FINISHED",
                // ⚠️ 第 20 个：实现期补（原契约漏了「租户并发运行数上限」）——已回写 04 §3.5
                "CI_RUN_TENANT_LIMIT",
                "CI_PIPELINE_DISABLED", "CI_REPOSITORY_DISABLED")) {
            契约.put(code, HttpStatus.CONFLICT);
        }
        // 400（定义 / 值形状）
        for (String code : List.of(
                "CI_YAML_INVALID", "CI_YAML_FORBIDDEN_SYNTAX", "CI_DEFINITION_INVALID",
                "CI_SECRET_INVALID", "CI_VARIABLE_INVALID")) {
            契约.put(code, HttpStatus.BAD_REQUEST);
        }
        // 502（步骤命中危险命令 —— 执行期）与 401（webhook token）
        契约.put("CI_STEP_DANGEROUS_COMMAND", HttpStatus.BAD_GATEWAY);
        契约.put("CI_WEBHOOK_TOKEN_INVALID", HttpStatus.UNAUTHORIZED);

        assertThat(契约).as("契约表自身必须恰好 20 条（改这里要同步 04 §3.5）").hasSize(20);

        Map<String, HttpStatus> 实现 = new LinkedHashMap<>();
        for (CiErrorCode code : CiErrorCode.values()) {
            实现.put(code.code(), code.httpStatus());
        }
        assertThat(实现.keySet())
                .as("⚠️ 枚举常量恰好是 04 §3.5 的那 19 个（多一个 = 多一份对外承诺）")
                .containsExactlyInAnyOrderElementsOf(契约.keySet());
        assertThat(实现)
                .as("⚠️ 每个码的 HTTP 状态必须与契约一致（码对了、HTTP 码错了是静默漂移）")
                .isEqualTo(契约);
        // 形态：全大写 + CI_ 前缀（平台命名约定）
        assertThat(实现.keySet()).allSatisfy(code -> assertThat(code).matches("^CI_[A-Z_]+$"));
    }

    @Test
    @DisplayName("1320：CiConfigKeys 恰好 4 个键、前缀正确（键名不散写在调用点）")
    void 配置键恰好四个() throws Exception {
        Map<String, String> keys = new LinkedHashMap<>();
        for (Field field : CiConfigKeys.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())
                    && field.getType() == String.class
                    && field.getName().startsWith("DEFAULT_") == false
                    && field.getName().startsWith("MAX_") == false) {
                keys.put(field.getName(), (String) field.get(null));
            }
        }
        assertThat(keys.keySet())
                .as("⚠️ 恰好四个键（02 §八）——多一个就是多一个运行时配置面")
                .containsExactlyInAnyOrder(
                        "RUN_RETENTION_DAYS", "STEP_TIMEOUT_SECONDS",
                        "RUN_MAX_CONCURRENT", "LOG_SEGMENT_MAX_KB");
        assertThat(keys.values())
                .as("⚠️ 键名统一前缀 nexora.cicd.（散写会让「有的调用点回落默认、有的不会」）")
                .allSatisfy(key -> assertThat(key).startsWith("nexora.cicd."))
                .doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("1321：审计动作常量恰好 15 个、形态为 ci.<实体>.<动作>")
    void 审计动作恰好十五个() throws Exception {
        Map<String, String> actions = new LinkedHashMap<>();
        for (Field field : CiWriteSupport.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())
                    && field.getType() == String.class
                    && field.getName().startsWith("ACTION_")) {
                actions.put(field.getName(), (String) field.get(null));
            }
        }
        assertThat(actions)
                .as("⚠️ 审计动作清单（06 §三）——改数量要同步 06 与 09")
                .hasSize(15);
        assertThat(actions.values())
                .as("⚠️ 动作名形态：ci.<实体>.<动作>（与库层 ck_audit_log_action_format 一致）")
                .allSatisfy(action -> assertThat(action).matches("^ci\\.[a-z-]+\\.[a-z-]+$"))
                .doesNotHaveDuplicates();
        assertThat(actions.values())
                .as("⚠️ 危险命令被拒是**安全事件**，动作名必须存在（D111 的唯一落点）")
                .contains("ci.step.dangerous-command");
        assertThat(CiWriteSupport.RESOURCE_TYPE).isEqualTo("ci");
    }

    @Test
    @DisplayName("1322：与 M20 的契约事件码恰好一个（ci.run.failed）")
    void 通知事件码唯一() {
        assertThat(CiNotificationAdapter.EVENT_RUN_FAILED)
                .as("⚠️ 与 M20 工作流的事件码对齐（06 §二）——改名要同步 M20 的文档与配置")
                .isEqualTo("ci.run.failed");
    }

    @Test
    @DisplayName("1323：模块对外名称统一 Nexora_CICD（AGENTS.md 的命名约定）")
    void 模块对外名称() {
        assertThat(CiErrorCode.class.getPackageName())
                .as("包名是模块身份的机器可读形态")
                .startsWith("com.nexora.cicd");
        assertThat(Arrays.stream(CiErrorCode.values()).map(CiErrorCode::code).toList())
                .allSatisfy(code -> assertThat(code).startsWith("CI_"));
    }
}
