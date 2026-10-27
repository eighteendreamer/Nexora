package com.nexora.task.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * M08 <strong>`TaskLinkPolicy` 的单元测试</strong>
 * （`09-test-plan.md` §2.7 用例 <b>87–92</b>）。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27）：`TaskLinkPolicy` / `TaskAccessPolicy` / `TaskHierarchyPolicy`
 * 三个领域服务**在全仓测试里零提到**，而 `09` 承诺过它们的测试类。
 * （`TaskHierarchyPolicyTest` 已在上一轮补齐；本类是第二个。）
 *
 * <h2>⚠️ 覆盖边界（如实写清）</h2>
 * <p>用例 <b>87</b>（关联需求不存在 → `TASK_REQUIREMENT_NOT_FOUND`）**不在本类** ——
 * 实测它在 {@code TaskLinkCommandService}（**应用层**，门面返回 {@code Optional.empty()} 时抛），
 * 因为本规则作用在「**已经拿到快照**之后」，而「拿不到快照」是门面的事。
 * <p>本类覆盖的是 {@link TaskLinkPolicy} 自己的 <b>88–92</b>，外加两条边界。
 *
 * <h2>⚠️ 判定的<u>顺序</u>也是契约（本类专门钉住）</h2>
 * <p>`requireLinkable` 的顺序是：<b>① 数量上限 → ② 项目匹配 → ③ 可写性</b>。
 * <p>⚠️ 顺序**可观察**：传「超限 + 跨项目」时是抛 `LIMIT_EXCEEDED` 而不是 `PROJECT_MISMATCH`
 * ⇒ 若不钉住，将来调换顺序不会有人发现（而错误消息会指向另一个字段）。
 */
class TaskLinkPolicyTest {

    private static final long PROJECT_A = 7_701_102L;

    private static final long PROJECT_B = PROJECT_A + 1;

    private final TaskLinkPolicy policy = new TaskLinkPolicy();

    // ── 用例 88 / 89：项目不匹配 ─────────────────────────────────────

    @Test
    @DisplayName("⚠️ 88 需求与任务**不同项目** → TASK_REQUIREMENT_PROJECT_MISMATCH")
    void 跨项目需求被拒() {
        List<TaskLinkPolicy.RequirementRef> refs =
                List.of(new TaskLinkPolicy.RequirementRef(456L, PROJECT_B, true));

        assertThatThrownBy(() -> policy.requireLinkable(PROJECT_A, refs))
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_REQUIREMENT_PROJECT_MISMATCH);
    }

    @Test
    @DisplayName("⚠️ 89 需求的 projectId 为 null（M07 草稿）→ **同一错误码**（对用户是同一个动作）")
    void 草稿需求被拒() {
        List<TaskLinkPolicy.RequirementRef> refs =
                List.of(new TaskLinkPolicy.RequirementRef(456L, null, true));

        assertThatThrownBy(() -> policy.requireLinkable(PROJECT_A, refs))
                .as("⚠️ 契约刻意把「草稿」与「跨项目」合并成同一错误码 —— "
                        + "对用户的动作都是「换一条需求」")
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_REQUIREMENT_PROJECT_MISMATCH);
    }

    // ── 用例 90：不可写 ─────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 90 需求**不可写** → TASK_REQUIREMENT_READ_ONLY")
    void 不可写需求被拒() {
        List<TaskLinkPolicy.RequirementRef> refs =
                List.of(new TaskLinkPolicy.RequirementRef(456L, PROJECT_A, false));

        assertThatThrownBy(() -> policy.requireLinkable(PROJECT_A, refs))
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_REQUIREMENT_READ_ONLY);
    }

    // ── 用例 91：数量上限 ───────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 91 关联数超上限（21 > 20）→ TASK_REQUIREMENT_LIMIT_EXCEEDED")
    void 超上限被拒() {
        List<TaskLinkPolicy.RequirementRef> refs = new ArrayList<>();
        LongStream.rangeClosed(1, 21)
                .forEach(i -> refs.add(new TaskLinkPolicy.RequirementRef(i, PROJECT_A, true)));

        assertThatThrownBy(() -> policy.requireLinkable(PROJECT_A, refs))
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_REQUIREMENT_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("⚠️ 91b 恰好 20 个（= 上限）→ **允许**（不能把「等于」当「超过」）")
    void 恰好上限被允许() {
        List<TaskLinkPolicy.RequirementRef> refs = new ArrayList<>();
        LongStream.rangeClosed(1, 20)
                .forEach(i -> refs.add(new TaskLinkPolicy.RequirementRef(i, PROJECT_A, true)));

        assertThatCode(() -> policy.requireLinkable(PROJECT_A, refs))
                .as("= maxRequirementsPerTask 必须允许")
                .doesNotThrowAnyException();
    }

    // ── 判定顺序（契约的一部分）─────────────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 判定顺序：**超限 + 跨项目** ⇒ 抛 LIMIT_EXCEEDED（不是 MISMATCH）")
    void 超限优先于项目校验() {
        List<TaskLinkPolicy.RequirementRef> refs = new ArrayList<>();
        // 21 个里第一个就是跨项目 ⇒ 若顺序是「先查项目」，会抛 MISMATCH
        refs.add(new TaskLinkPolicy.RequirementRef(1L, PROJECT_B, true));
        LongStream.rangeClosed(2, 21)
                .forEach(i -> refs.add(new TaskLinkPolicy.RequirementRef(i, PROJECT_A, true)));

        assertThatThrownBy(() -> policy.requireLinkable(PROJECT_A, refs))
                .as("⚠️ 顺序是「① 数量 → ② 项目 → ③ 可写」；调换顺序无人发现 —— 本用例钉住它")
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_REQUIREMENT_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("⚠️⚠️ 判定顺序：**跨项目 + 不可写** ⇒ 抛 MISMATCH（不是 READ_ONLY）")
    void 项目校验优先于可写性() {
        List<TaskLinkPolicy.RequirementRef> refs =
                List.of(new TaskLinkPolicy.RequirementRef(1L, PROJECT_B, false));

        assertThatThrownBy(() -> policy.requireLinkable(PROJECT_A, refs))
                .as("⚠️ 若先查可写性，用户会看到「需求只读」而真实原因是「拿错了项目」")
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_REQUIREMENT_PROJECT_MISMATCH);
    }

    // ── 正常路径 ────────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 全部可写且同项目 → 通过；空集合也通过")
    void 正常关联通过() {
        assertThatCode(() -> policy.requireLinkable(PROJECT_A, List.of(
                new TaskLinkPolicy.RequirementRef(1L, PROJECT_A, true),
                new TaskLinkPolicy.RequirementRef(2L, PROJECT_A, true))))
                .doesNotThrowAnyException();
        assertThatCode(() -> policy.requireLinkable(PROJECT_A, List.of()))
                .as("空集合 = 解除全部关联，必须允许").doesNotThrowAnyException();
    }

    // ── 用例 92：标签不属于该项目 ───────────────────────────────────

    @Test
    @DisplayName("⚠️ 92 标签不属于该项目 → TASK_LABEL_NOT_IN_PROJECT")
    void 标签不属于项目被拒() {
        assertThatThrownBy(() -> policy.requireLabelsInProject(List.of(10L, 11L), List.of(99L)))
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_LABEL_NOT_IN_PROJECT);
    }

    @Test
    @DisplayName("⚠️ 92b 项目下**没有标签**时挂任何一个 → 也拒绝（空集不是「放行」）")
    void 项目无标签时挂载被拒() {
        assertThatThrownBy(() -> policy.requireLabelsInProject(List.of(), List.of(10L)))
                .as("⚠️ M06 不可用时 `labelsOf` 返回空 ⇒ **不能因此放行**（fail-closed）")
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_LABEL_NOT_IN_PROJECT);
    }

    @Test
    @DisplayName("⚠️ 92c 标签数超上限（11 > 10）→ TASK_LABEL_LIMIT_EXCEEDED")
    void 标签超限被拒() {
        List<Long> projectLabels = LongStream.rangeClosed(1, 11).boxed().toList();

        assertThatThrownBy(() -> policy.requireLabelsInProject(projectLabels, projectLabels))
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_LABEL_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("⚠️ 标签全部属于该项目 → 通过；恰好 10 个也通过")
    void 标签正常通过() {
        List<Long> projectLabels = LongStream.rangeClosed(1, 10).boxed().toList();

        assertThatCode(() -> policy.requireLabelsInProject(projectLabels, projectLabels))
                .doesNotThrowAnyException();
    }

    // ── 上限可配置（构造器注入）─────────────────────────────────────

    @Test
    @DisplayName("⚠️ 上限**由构造器注入**（不是硬编码常量）—— 传 2 时 3 个就超限")
    void 上限可配置() {
        TaskLinkPolicy tight = new TaskLinkPolicy(2, 2);
        List<TaskLinkPolicy.RequirementRef> three =
                List.of(new TaskLinkPolicy.RequirementRef(1L, PROJECT_A, true),
                        new TaskLinkPolicy.RequirementRef(2L, PROJECT_A, true),
                        new TaskLinkPolicy.RequirementRef(3L, PROJECT_A, true));

        assertThat(tight.maxRequirementsPerTask()).isEqualTo(2);
        assertThatThrownBy(() -> tight.requireLinkable(PROJECT_A, three))
                .as("⚠️ `AGENTS.md`「不把可管理参数硬编码进代码」—— 上限必须可注入")
                .isInstanceOf(NexoraException.class);
    }
}