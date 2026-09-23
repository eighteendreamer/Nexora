package com.nexora.task.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskType;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TaskStatusPolicy} 的单元测试（状态机是「同一条规则只能有一处实现」的典型）。
 *
 * <p>覆盖 {@code 02-domain-model.md} §3.2（11 条合法边）、§3.3（38 种非法组合）、
 * §3.6（三个错误码的分工）。
 *
 * <p><strong>为什么逐条枚举而不是抽样</strong>：流转表是<strong>图</strong>，
 * 「少一条边」或「多一条边」都不会让编译失败，只会让某个操作在线上莫名成功或失败。
 * 7 个状态共 7×7 = 49 个有序组合，其中 11 个合法、38 个非法——
 * 全量枚举让「多了一条边」与「少了一条边」<strong>同时</strong>被发现。
 *
 * <p><strong>为什么单独测 {@code Transition} 的相等性</strong>：这是 M07 踩过的真实陷阱——
 * record 的默认 {@code equals} <strong>包含</strong> {@code action}，
 * 而流转表里的 {@code action} 非空、查询时传的是 {@code null}，
 * 于是 {@code ALLOWED.contains(...)} 永远返回 {@code false}，
 * 状态机会拒绝<strong>所有</strong>流转，错误信息却是「不允许从 TODO 流转到 IN_PROGRESS」
 * ——看起来像流转表配错了。失败方向指向更严（不越权），但功能完全不可用，
 * 且排查成本极高。
 */
class TaskStatusPolicyTest {

    private final TaskStatusPolicy policy = new TaskStatusPolicy();

    /** 11 条合法边（与 {@code 02-domain-model.md} §3.2 逐行对应）。 */
    private static final List<TaskStatus[]> LEGAL_EDGES = List.of(
            new TaskStatus[] {TaskStatus.TODO, TaskStatus.IN_PROGRESS},
            new TaskStatus[] {TaskStatus.IN_PROGRESS, TaskStatus.REVIEW},
            new TaskStatus[] {TaskStatus.REVIEW, TaskStatus.DONE},
            new TaskStatus[] {TaskStatus.REVIEW, TaskStatus.IN_PROGRESS},
            new TaskStatus[] {TaskStatus.TODO, TaskStatus.CANCELLED},
            new TaskStatus[] {TaskStatus.IN_PROGRESS, TaskStatus.CANCELLED},
            new TaskStatus[] {TaskStatus.REVIEW, TaskStatus.CANCELLED},
            new TaskStatus[] {TaskStatus.DONE, TaskStatus.VERIFIED},
            new TaskStatus[] {TaskStatus.DONE, TaskStatus.REOPENED},
            new TaskStatus[] {TaskStatus.REOPENED, TaskStatus.IN_PROGRESS},
            new TaskStatus[] {TaskStatus.REOPENED, TaskStatus.CANCELLED});

    @Test
    @DisplayName("流转表恰好 11 条边（§3.2）")
    void 边数为11() {
        assertThat(policy.allowedEdgeCount())
                .as("02-domain-model.md §3.2 规定 11 条边（M08 的表已是展开形态，不是 11 行 ≠ 11 边）")
                .isEqualTo(11);
    }

    @Test
    @DisplayName("11 条合法边全部通过（Bug 类型下逐条校验）")
    void 合法边全部通过() {
        for (TaskStatus[] edge : LEGAL_EDGES) {
            assertThat(policy.isAllowed(edge[0], edge[1]))
                    .as("应为合法边：%s → %s", edge[0], edge[1])
                    .isTrue();
            assertThat(policy.requireTransition(edge[0], edge[1], TaskType.BUG))
                    .as("合法边应返回目标状态：%s → %s", edge[0], edge[1])
                    .isEqualTo(edge[1]);
        }
    }

    @Test
    @DisplayName("38 种非法组合全部被拒，且错误码为 TRANSITION_INVALID")
    void 非法组合全部被拒() {
        List<String> illegal = new ArrayList<>();
        for (TaskStatus from : TaskStatus.values()) {
            for (TaskStatus to : TaskStatus.values()) {
                if (policy.isAllowed(from, to)) {
                    continue;
                }
                illegal.add(from + "→" + to);
                // 用 Bug 类型：这样 8/9 号边（verify/reopen）不受类型约束影响，
                // 剩下的非法组合只可能是「边不存在」
                assertThatThrownBy(() -> policy.requireTransition(from, to, TaskType.BUG))
                        .as("非法组合应被拒：%s → %s", from, to)
                        .isInstanceOf(NexoraException.class)
                        .extracting(ex -> ((NexoraException) ex).getErrorCode())
                        .isEqualTo(TaskErrorCode.TASK_STATUS_TRANSITION_INVALID);
            }
        }
        // 7×7 − 11 = 38（含自环：任何状态都不能流转到自身）
        assertThat(illegal)
                .as("非法组合应为 7×7 − 11 = 38 种")
                .hasSize(38);
        // 自环必须全部被拒（状态机不允许「原地流转」）
        for (TaskStatus status : TaskStatus.values()) {
            assertThat(policy.isAllowed(status, status))
                    .as("不允许自环：%s → %s", status, status)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("边界一：非 Bug 的 DONE → VERIFIED 返回 VERIFY_ONLY_FOR_BUG")
    void 非Bug不可确认修复() {
        assertThat(policy.isAllowed(TaskStatus.DONE, TaskStatus.VERIFIED, TaskType.BUG)).isTrue();
        assertThat(policy.isAllowed(TaskStatus.DONE, TaskStatus.VERIFIED, TaskType.TASK)).isFalse();
        assertThatThrownBy(() -> policy.requireTransition(
                TaskStatus.DONE, TaskStatus.VERIFIED, TaskType.TASK))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_VERIFY_ONLY_FOR_BUG);
    }

    @Test
    @DisplayName("边界二：非 Bug 的 DONE → REOPENED 返回 REOPEN_ONLY_FOR_BUG")
    void 非Bug不可重新打开() {
        assertThat(policy.isAllowed(TaskStatus.DONE, TaskStatus.REOPENED, TaskType.BUG)).isTrue();
        assertThat(policy.isAllowed(TaskStatus.DONE, TaskStatus.REOPENED, TaskType.TASK)).isFalse();
        assertThatThrownBy(() -> policy.requireTransition(
                TaskStatus.DONE, TaskStatus.REOPENED, TaskType.TASK))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_REOPEN_ONLY_FOR_BUG);
    }

    @Test
    @DisplayName("边界三：非 Bug 的 TODO → VERIFIED 返回 TRANSITION_INVALID（先判边）")
    void 先判边再判类型() {
        // 「跳步」比「类型不支持」更根本：TODO → VERIFIED 连边都不存在，
        // 因此返回 TRANSITION_INVALID 而不是 VERIFY_ONLY_FOR_BUG。
        // 两个错误码刻意不合并（§3.6）——用户该去「看状态」而不是「看类型」
        assertThatThrownBy(() -> policy.requireTransition(
                TaskStatus.TODO, TaskStatus.VERIFIED, TaskType.BUG))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_STATUS_TRANSITION_INVALID);
    }

    @Test
    @DisplayName("边界四：跳步一律被拒（TODO → DONE / TODO → REVIEW / IN_PROGRESS → DONE）")
    void 跳步被拒() {
        for (TaskStatus[] skip : List.of(
                new TaskStatus[] {TaskStatus.TODO, TaskStatus.DONE},
                new TaskStatus[] {TaskStatus.TODO, TaskStatus.REVIEW},
                new TaskStatus[] {TaskStatus.IN_PROGRESS, TaskStatus.DONE},
                new TaskStatus[] {TaskStatus.REVIEW, TaskStatus.REOPENED},
                new TaskStatus[] {TaskStatus.CANCELLED, TaskStatus.TODO},
                new TaskStatus[] {TaskStatus.VERIFIED, TaskStatus.IN_PROGRESS})) {
            assertThatThrownBy(() -> policy.requireTransition(skip[0], skip[1], TaskType.BUG))
                    .as("跳步应被拒：%s → %s", skip[0], skip[1])
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(TaskErrorCode.TASK_STATUS_TRANSITION_INVALID);
        }
    }

    @Test
    @DisplayName("allowedActions：供 API 与前端渲染的唯一来源")
    void 动作清单() {
        // TODO 可开始、可取消
        assertThat(policy.allowedActions(TaskStatus.TODO, TaskType.TASK))
                .containsExactlyInAnyOrder("start", "cancel");
        // IN_PROGRESS 可提交评审、可取消
        assertThat(policy.allowedActions(TaskStatus.IN_PROGRESS, TaskType.TASK))
                .containsExactlyInAnyOrder("submit-review", "cancel");
        // REVIEW 可完成、可打回、可取消
        assertThat(policy.allowedActions(TaskStatus.REVIEW, TaskType.TASK))
                .containsExactlyInAnyOrder("complete", "request-changes", "cancel");
        // DONE 对 Bug 可 verify / reopen
        assertThat(policy.allowedActions(TaskStatus.DONE, TaskType.BUG))
                .containsExactlyInAnyOrder("verify", "reopen");
        // ★ DONE 对非 Bug **没有任何动作**：verify / reopen 都被类型约束挡掉。
        //   若这里漏掉类型过滤，前端会给一个普通任务渲染出「确认修复」按钮
        assertThat(policy.allowedActions(TaskStatus.DONE, TaskType.TASK)).isEmpty();
        // REOPENED 对 Bug 可再次开始、可取消
        assertThat(policy.allowedActions(TaskStatus.REOPENED, TaskType.BUG))
                .containsExactlyInAnyOrder("start", "cancel");
        // 终态没有任何动作
        assertThat(policy.allowedActions(TaskStatus.CANCELLED, TaskType.BUG)).isEmpty();
        assertThat(policy.allowedActions(TaskStatus.VERIFIED, TaskType.BUG)).isEmpty();
    }

    @Test
    @DisplayName("allowedTargets：不含类型约束（供文档与测试对照）")
    void 目标状态集合() {
        assertThat(policy.allowedTargets(TaskStatus.TODO))
                .containsExactlyInAnyOrder(TaskStatus.IN_PROGRESS, TaskStatus.CANCELLED);
        assertThat(policy.allowedTargets(TaskStatus.REVIEW))
                .containsExactlyInAnyOrder(
                        TaskStatus.DONE, TaskStatus.IN_PROGRESS, TaskStatus.CANCELLED);
        assertThat(policy.allowedTargets(TaskStatus.DONE))
                .containsExactlyInAnyOrder(TaskStatus.VERIFIED, TaskStatus.REOPENED);
        assertThat(policy.allowedTargets(TaskStatus.CANCELLED)).isEmpty();
        assertThat(policy.allowedTargets(TaskStatus.VERIFIED)).isEmpty();
    }

    @Test
    @DisplayName("Transition 的相等性只按 (from, to)，不含 action")
    void 流转相等性只按起止状态() {
        TaskStatusPolicy.Transition withAction =
                new TaskStatusPolicy.Transition(TaskStatus.TODO, TaskStatus.IN_PROGRESS, "start");
        TaskStatusPolicy.Transition withoutAction =
                new TaskStatusPolicy.Transition(TaskStatus.TODO, TaskStatus.IN_PROGRESS, null);
        TaskStatusPolicy.Transition otherAction =
                new TaskStatusPolicy.Transition(TaskStatus.TODO, TaskStatus.IN_PROGRESS, "别的动作");
        // 这正是 M07 的陷阱：默认 equals 会因 action 不同而返回 false，
        // 于是 ALLOWED.contains(...) 恒为 false，状态机拒绝所有流转
        assertThat(withAction).isEqualTo(withoutAction);
        assertThat(withAction).hasSameHashCodeAs(withoutAction);
        assertThat(withAction).isEqualTo(otherAction);
        // 起止状态不同则不等
        assertThat(withAction).isNotEqualTo(
                new TaskStatusPolicy.Transition(TaskStatus.TODO, TaskStatus.REVIEW, "start"));
        // 同一动作名、不同边也不等
        assertThat(withAction).isNotEqualTo(
                new TaskStatusPolicy.Transition(TaskStatus.IN_PROGRESS, TaskStatus.CANCELLED, "start"));
    }

    @Test
    @DisplayName("非 Bug 的 REOPENED → IN_PROGRESS 通过（可达性由入口边保证）")
    void 重新打开后的开始动作() {
        // 这条边在表里标注「仅 Bug」，但类型约束只加在**入口边**
        // （DONE → REOPENED）上：非 Bug 的任务永远到不了 REOPENED，
        // 因此这里无需再判类型（与 isTerminal() 不接收 taskType 同一取舍）。
        // 断言它通过，是为了把「为什么这里不判类型」写进测试而不是注释
        assertThat(policy.isAllowed(TaskStatus.REOPENED, TaskStatus.IN_PROGRESS, TaskType.TASK))
                .isTrue();
        assertThat(policy.allowedActions(TaskStatus.REOPENED, TaskType.TASK))
                .containsExactlyInAnyOrder("start", "cancel");
    }

    @Test
    @DisplayName("返回的集合不可变（防止调用方就地修改共享的流转表）")
    void 返回集合不可变() {
        Set<String> actions = policy.allowedActions(TaskStatus.TODO, TaskType.TASK);
        assertThatThrownBy(() -> actions.add("injected"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
