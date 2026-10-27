package com.nexora.task.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.TaskActor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * M08 <strong>`TaskAccessPolicy` 的单元测试</strong>。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27）：`TaskAccessPolicy` / `TaskLinkPolicy` / `TaskHierarchyPolicy`
 * 三个领域服务**在全仓测试里零提到**（后两个已补齐）。本类是第三个。
 * <p>⚠️ 与另两个的差别：**`09-test-plan.md` §2 没有给它专属小节**
 * （它只在 §12.1 的权限讨论里被提到）⇒ 本类的用例是**按实现的语义**写的，
 * 并在每条上注明它守的是哪句设计意图（而不是编造一个用例号）。
 *
 * <h2>⚠️ 本类最重要的两条（都是「两处死锁」的解除）</h2>
 * <ol>
 *   <li><b>治理者恒通过</b>（`canActAs` 的第一项）—— 若不这样：
 *       ① 租户管理员**看得见、改不了**；② 唯一负责人离职后**任务无人能管**；</li>
 *   <li><b>`NONE` 对任何角色都不通过**（`ProjectRole` 的等级 0）—— 若把未知角色当 `MEMBER`，
 *       那是**越权**。</li>
 * </ol>
 * <p>⚠️ 两条都是 **fail-closed / fail-open 的方向选择**，方向错了不会报错、只会静默放行。
 *
 * <h2>⚠️ 覆盖边界</h2>
 * <p>本类**不含**「治理者绕过时写 WARN 日志」那条 —— 它在 {@code TaskAccessGuard} 里
 * （有日志断言需求），属集成测试范畴。
 */
class TaskAccessPolicyTest {

    private final TaskAccessPolicy policy = new TaskAccessPolicy();

    /**
     * 造一个操作人。
     *
     * @param role     项目角色
     * @param governor 是否治理者
     * @return 操作人
     */
    private static TaskActor actor(ProjectRole role, boolean governor) {
        return TaskActor.of("u-1", 100L, role, governor);
    }

    // ── 治理者恒通过（两处死锁的解除）────────────────────────────────

    @Nested
    @DisplayName("治理者恒通过")
    class 治理者 {

        @Test
        @DisplayName("⚠️⚠️ 治理者 + NONE 角色 → **仍通过 OWNER 要求**（否则管理员看得见、改不了）")
        void 治理者以NONE身份也能操作() {
            TaskActor governor = actor(ProjectRole.NONE, true);

            assertThat(policy.canActAs(governor, ProjectRole.OWNER))
                    .as("⚠️ 治理者必须是隐式 OWNER —— 与 M06 的 ProjectAccessContext 同一论证")
                    .isTrue();
            assertThatCode(() -> policy.requireAtLeast(governor, ProjectRole.OWNER))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(ProjectRole.class)
        @DisplayName("⚠️ 治理者对**每一个**角色要求都通过（含 OWNER）")
        void 治理者对所有要求都通过(ProjectRole required) {
            assertThat(policy.canActAs(actor(ProjectRole.NONE, true), required))
                    .as("治理者不因被要求的角色而变 —— 要求=" + required)
                    .isTrue();
        }

        @Test
        @DisplayName("⚠️ `requireMember` 对治理者同样通过")
        void 治理者通过成员要求() {
            assertThatCode(() -> policy.requireMember(actor(ProjectRole.NONE, true)))
                    .doesNotThrowAnyException();
        }
    }

    // ── NONE 是 fail-closed 的下限 ──────────────────────────────────

    @Nested
    @DisplayName("NONE 角色（fail-closed 下限）")
    class 非成员 {

        @ParameterizedTest
        @EnumSource(value = ProjectRole.class, names = {"OWNER", "MEMBER", "VIEWER"})
        @DisplayName("⚠️⚠️ 非治理者 + NONE → 对 VIEWER/MEMBER/OWNER 三档要求**都不通过**")
        void 非成员的NONE不通过任何要求(ProjectRole required) {
            TaskActor outsider = actor(ProjectRole.NONE, false);

            assertThat(policy.canActAs(outsider, required))
                    .as("⚠️ 未知/缺失角色必须当作 NONE（fail-closed）—— 当作 MEMBER 是**越权**；"
                            + "要求=" + required)
                    .isFalse();
        }

        @Test
        @DisplayName("⚠️ 边界：要求本身是 `NONE` 时**通过**（「至少不是成员」当然满足）"
                + "—— `atLeast` 是 `>=` 不是 `>`")
        void 要求NONE时通过() {
            assertThat(policy.canActAs(actor(ProjectRole.NONE, false), ProjectRole.NONE))
                    .as("⚠️ 实测确认：NONE.level(0) >= NONE.level(0) ⇒ true。"
                            + "`requireAtLeast(NONE)` 本身是无意义的调用，但语义必须一致（>= 不是 >）")
                    .isTrue();
        }

        @Test
        @DisplayName("⚠️ 非成员执行写操作 → TASK_PERMISSION_DENIED，且消息里带角色与治理者标记")
        void 非成员写操作被拒() {
            assertThatThrownBy(() -> policy.requireMember(actor(ProjectRole.NONE, false)))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("NONE")
                    .hasMessageContaining("false")
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(TaskErrorCode.TASK_PERMISSION_DENIED);
        }
    }

    // ── 等级比较（OWNER > MEMBER > VIEWER > NONE）──────────────────

    @Nested
    @DisplayName("角色等级比较")
    class 等级 {

        @Test
        @DisplayName("⚠️ OWNER 通过 OWNER / MEMBER / VIEWER 三档要求")
        void 负责人通过全部档次() {
            TaskActor owner = actor(ProjectRole.OWNER, false);

            assertThat(policy.canActAs(owner, ProjectRole.OWNER)).isTrue();
            assertThat(policy.canActAs(owner, ProjectRole.MEMBER)).isTrue();
            assertThat(policy.canActAs(owner, ProjectRole.VIEWER)).isTrue();
        }

        @Test
        @DisplayName("⚠️ MEMBER 通过 MEMBER / VIEWER，**不通过 OWNER**")
        void 成员不通过负责人档次() {
            TaskActor member = actor(ProjectRole.MEMBER, false);

            assertThat(policy.canActAs(member, ProjectRole.MEMBER)).isTrue();
            assertThat(policy.canActAs(member, ProjectRole.VIEWER)).isTrue();
            assertThat(policy.canActAs(member, ProjectRole.OWNER))
                    .as("⚠️ 成员不能做负责人的操作（等级 2 < 3）")
                    .isFalse();
        }

        @Test
        @DisplayName("⚠️⚠️ VIEWER **只读**：通过 VIEWER，但**不通过 MEMBER**（写操作下限）")
        void 观察者不能写() {
            TaskActor viewer = actor(ProjectRole.VIEWER, false);

            assertThat(policy.canActAs(viewer, ProjectRole.VIEWER)).isTrue();
            assertThat(policy.canActAs(viewer, ProjectRole.MEMBER))
                    .as("⚠️ 观察者是只读的 —— `requireMember` 是「写操作的下限」，"
                            + "若它通过，观察者就能改任务")
                    .isFalse();
            assertThatThrownBy(() -> policy.requireMember(viewer))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 等级是「≥」不是「=」：OWNER 满足 MEMBER 要求")
        void 等级是比较不是相等() {
            assertThat(policy.canActAs(actor(ProjectRole.OWNER, false), ProjectRole.MEMBER))
                    .as("⚠️ `atLeast` 语义 —— 若实现写成 ==，所有者反而做不了成员的操作")
                    .isTrue();
        }
    }

    // ── 三档要求的分工（写操作的下限）──────────────────────────────

    @Test
    @DisplayName("⚠️ `requireAtLeast` 抛的消息必须能定位（带「要求」「实际」「治理者标记」）")
    void 拒绝消息可定位() {
        assertThatThrownBy(() -> policy.requireAtLeast(actor(ProjectRole.VIEWER, false),
                ProjectRole.OWNER))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("OWNER")
                .hasMessageContaining("VIEWER")
                .as("⚠️ `AGENTS.md`「错误信息必须说明操作、输入和上下文」")
                .satisfies(e -> assertThat(e.getMessage()).contains("治理者标记"));
    }

    @Test
    @DisplayName("⚠️ 通过时不抛异常（`requireAtLeast` 是静默返回，不是返回布尔）")
    void 通过时静默返回() {
        assertThatCode(() -> policy.requireAtLeast(actor(ProjectRole.OWNER, false),
                ProjectRole.MEMBER)).doesNotThrowAnyException();
        assertThatCode(() -> policy.requireAtLeast(actor(ProjectRole.VIEWER, false),
                ProjectRole.VIEWER)).doesNotThrowAnyException();
    }
}