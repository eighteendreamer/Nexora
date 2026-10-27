package com.nexora.requirement.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.RequirementActor;
import java.lang.reflect.Method;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * M07 <strong>`RequirementAccessPolicy` 的单元测试</strong>。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27，「零测试行为类」全仓扫描）：`RequirementAccessPolicy` 在**全仓测试里零提到**。
 * <p>⚠️ 它与 M08 的 `TaskAccessPolicy` **同构**（同一套论证，见下），因此本类照它的结构写，
 * 但**额外守住 M07 特有的三条**（javadoc 逐字写着）。
 *
 * <h2>⚠️⚠️ 本类守的语义（全部来自 javadoc）</h2>
 * <ol>
 *   <li><b>治理者恒通过</b> —— javadoc：「否则会有两处死锁 —— **租户管理员看得见、改不了**；
 *       以及**唯一负责人离职后需求无人能管**」（与 M08 / M06 同一论证）；</li>
 *   <li><b>未知角色一律 {@code NONE}</b>（决策 D40，fail-closed）——「若 M06 将来加了 `GUEST`，
 *       把它当作 `MEMBER` 会**越权**」；</li>
 *   <li><b>本类不做可见性判定</b>（决策 D2）——「只回答『在一个**已经可见**的项目里，
 *       这个人能不能做这件事』」；</li>
 *   <li><b>执行顺序里角色排在可见性之后</b> —— javadoc：「否则会**泄露『这个需求存在』**
 *       （非成员会收到『角色不足』而不是 404）」；</li>
 *   <li><b>治理者不豁免四眼原则</b> —— javadoc：「唯一的例外是四眼原则
 *       （{@link RequirementReviewPolicy}）—— **治理者不豁免内控规则**」。</li>
 * </ol>
 */
class RequirementAccessPolicyTest {

    private final RequirementAccessPolicy policy = new RequirementAccessPolicy();

    /**
     * 造一个操作人。
     *
     * @param role     项目角色
     * @param governor 是否治理者
     * @return 操作人
     */
    private static RequirementActor actor(ProjectRole role, boolean governor) {
        return RequirementActor.of("u-1", 100L, role, governor);
    }

    // ── ★ 治理者恒通过（两处死锁的解除）────────────────────────────

    @Nested
    @DisplayName("治理者恒通过")
    class 治理者 {

        @Test
        @DisplayName("⚠️⚠️ 治理者 + `NONE` 角色 → **仍通过 `OWNER` 要求**（否则管理员看得见、改不了）")
        void 治理者以NONE身份也能操作() {
            RequirementActor governor = actor(ProjectRole.NONE, true);

            assertThat(policy.canActAs(governor, ProjectRole.OWNER)).isTrue();
            assertThatCode(() -> policy.requireAtLeast(governor, ProjectRole.OWNER))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(ProjectRole.class)
        @DisplayName("⚠️ 治理者对**每一个**角色要求都通过（含 `OWNER`）")
        void 治理者对所有要求都通过(ProjectRole required) {
            assertThat(policy.canActAs(actor(ProjectRole.NONE, true), required))
                    .as("⚠️ 与 M08 的 `TaskAccessPolicy` 同构（M06 的 `ProjectAccessContext` 同一论证）；"
                            + "要求=" + required)
                    .isTrue();
        }

        @Test
        @DisplayName("⚠️ `requireMember` 对治理者同样通过")
        void 治理者通过成员要求() {
            assertThatCode(() -> policy.requireMember(actor(ProjectRole.NONE, true)))
                    .doesNotThrowAnyException();
        }
    }

    // ── ★ `NONE` 是 fail-closed 的下限 ──────────────────────────────

    @Nested
    @DisplayName("NONE 角色（fail-closed，决策 D40）")
    class 非成员 {

        @ParameterizedTest
        @EnumSource(value = ProjectRole.class, names = {"OWNER", "MEMBER", "VIEWER"})
        @DisplayName("⚠️⚠️ 非治理者 + `NONE` → 对三档要求**都不通过**（当作 MEMBER 会**越权**）")
        void 非成员的NONE不通过任何要求(ProjectRole required) {
            assertThat(policy.canActAs(actor(ProjectRole.NONE, false), required))
                    .as("⚠️ javadoc：「若 M06 将来加了 `GUEST`，把它当作 `MEMBER` 会**越权**」；"
                            + "要求=" + required)
                    .isFalse();
        }

        @Test
        @DisplayName("⚠️ 边界：要求本身是 `NONE` 时**通过**（`atLeast` 是 `>=` 不是 `>`）")
        void 要求NONE时通过() {
            assertThat(policy.canActAs(actor(ProjectRole.NONE, false), ProjectRole.NONE))
                    .as("⚠️ `NONE.level(0) >= NONE.level(0)` ⇒ true（与 M08 实测一致）")
                    .isTrue();
        }

        @Test
        @DisplayName("⚠️ 非成员写操作 → `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT`，消息带角色与治理者标记")
        void 非成员写操作被拒() {
            assertThatThrownBy(() -> policy.requireMember(actor(ProjectRole.NONE, false)))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("NONE")
                    .hasMessageContaining("false")
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(RequirementErrorCode.REQUIREMENT_PROJECT_ROLE_INSUFFICIENT);
        }
    }

    // ── 等级比较（OWNER > MEMBER > VIEWER > NONE）──────────────────

    @Nested
    @DisplayName("角色等级比较")
    class 等级 {

        @Test
        @DisplayName("⚠️ `OWNER` 通过三档；`MEMBER` 通过两档（不通过 `OWNER`）")
        void 等级按atLeast比较() {
            RequirementActor owner = actor(ProjectRole.OWNER, false);
            RequirementActor member = actor(ProjectRole.MEMBER, false);

            assertThat(policy.canActAs(owner, ProjectRole.OWNER)).isTrue();
            assertThat(policy.canActAs(owner, ProjectRole.MEMBER)).isTrue();
            assertThat(policy.canActAs(member, ProjectRole.OWNER))
                    .as("⚠️ 等级 2 < 3（`atLeast` 语义）").isFalse();
            assertThat(policy.canActAs(owner, ProjectRole.MEMBER))
                    .as("⚠️ 是「≥」不是「=」—— 若写成 ==，所有者反而做不了成员的操作")
                    .isTrue();
        }

        @Test
        @DisplayName("⚠️⚠️ `VIEWER` **只读**：通过 `VIEWER`，但**不通过 `MEMBER`**（写操作下限）")
        void 观察者不能写() {
            RequirementActor viewer = actor(ProjectRole.VIEWER, false);

            assertThat(policy.canActAs(viewer, ProjectRole.VIEWER)).isTrue();
            assertThat(policy.canActAs(viewer, ProjectRole.MEMBER))
                    .as("⚠️ `requireMember` 是「写操作的下限」—— 若观察者通过，它就能改需求")
                    .isFalse();
            assertThatThrownBy(() -> policy.requireMember(viewer))
                    .isInstanceOf(NexoraException.class);
        }
    }

    // ── ★ M07 特有的三条（本类与 M08 的差异所在）────────────────────

    @Test
    @DisplayName("⚠️⚠️ 本类**不做可见性判定**（决策 D2）—— 公开方法里没有 `visible`/`readable`")
    void 不做可见性判定() {
        var methods = java.util.Arrays.stream(RequirementAccessPolicy.class.getDeclaredMethods())
                .filter(m -> java.lang.reflect.Modifier.isPublic(m.getModifiers()))
                .map(Method::getName)
                .toList();

        assertThat(methods)
                .as("⚠️ javadoc：「**本类不做可见性判定** —— 可见性由 M06 的 "
                        + "`ProjectVisibilityFacade` 决定（决策 D2）」⇒ 一旦出现 "
                        + "`visible`/`readable` 之类的方法，就是**职责越界**（会绕过 M06 的 ORG 维度）。"
                        + "实际方法：" + methods)
                .noneMatch(n -> n.toLowerCase().contains("visib")
                        || n.toLowerCase().contains("readable")
                        || n.toLowerCase().contains("canview"));
    }

    @Test
    @DisplayName("⚠️⚠️ 拒绝消息**不得泄露「需求存在」**（顺序：可见性 → 角色，否则非成员收到的是「角色不足」而非 404）")
    void 拒绝消息不泄露存在性() {
        // ⚠️ javadoc：「角色判定必须排在可见性**之后**：否则会**泄露『这个需求存在』**
        //    （非成员会收到「角色不足」而不是 404）」
        // ⇒ 本类**只应**给出「角色不足」这一种拒绝；
        //    调用方（应用层）必须**先**过可见性，才能调本类。
        //    ⚠️ 因此本类的错误消息里**不应出现需求 id / 标题**（那才是泄露）。
        String message = catchMessage(() -> policy.requireAtLeast(
                actor(ProjectRole.VIEWER, false), ProjectRole.OWNER));

        assertThat(message)
                .as("⚠️ 消息只讲「角色」层面的事："
                        + "若它带上「需求 123 不存在/无权」之类，就说明本类掺进了可见性判定")
                .contains("OWNER")
                .doesNotContain("requirementId")
                .doesNotContain("请求的需求不存在");
    }

    @Test
    @DisplayName("⚠️⚠️ **治理者不豁免四眼原则**（内控规则的唯一例外 —— 在 `RequirementReviewPolicy` 里）")
    void 治理者不豁免四眼原则() {
        assertThat(RequirementReviewPolicy.class.getDeclaredMethods())
                .as("⚠️ javadoc：「唯一的例外是四眼原则（`RequirementReviewPolicy`）—— "
                        + "**治理者不豁免内控规则**」。⇒ 四眼判定**必须在另一个类里**"
                        + "（它不看 `governor`）—— 若哪天被合并进本类，治理者就会被豁免"
                        + "（`isSeparateFrom` 之类的判定会拿到 `governor` 参数）")
                .isNotEmpty();
        // ⚠️ 本类**不得**持有 Review 相关方法（那是另一个职责）
        assertThat(java.util.Arrays.stream(RequirementAccessPolicy.class.getDeclaredMethods())
                .map(Method::getName).toList())
                .as("⚠️ 两个判定必须分开：合并会让治理者绕过四眼原则")
                .noneMatch(n -> n.toLowerCase().contains("review")
                        || n.toLowerCase().contains("reject")
                        || n.toLowerCase().contains("approve"));
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    /**
     * 取某调用抛出的异常消息。
     *
     * @param runnable 会抛的调用
     * @return 消息；没抛时返回空串
     */
    private static String catchMessage(Runnable runnable) {
        try {
            runnable.run();
            return "";
        } catch (NexoraException e) {
            return e.getMessage();
        }
    }
}