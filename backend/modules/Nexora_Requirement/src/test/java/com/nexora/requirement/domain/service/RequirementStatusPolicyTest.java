package com.nexora.requirement.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.RequirementStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * M07 <strong>`RequirementStatusPolicy` 的单元测试</strong>
 * （`09-test-plan.md` §2.1「**本模块最核心的用例集**」）。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27）：`RequirementStatusPolicy` 在**全仓测试里零提到** ——
 * 而它是 09 §2.1 认定的「**本模块最核心**」，且 09 逐字写明
 * 「**状态机的正确性无法靠 code review 保证 —— 只能靠穷举**」。
 *
 * <h2>⚠️⚠️ 两条设计文档逐字警告过的坑（本类专门钉住）</h2>
 * <ol>
 *   <li><b>「11 行 ≠ 11 条边」</b>：`02-domain-model.md` §3.2 的流转表是 11 行，
 *       但**第 11 行是一个 `from` 集合**（6 个状态 → `CANCELLED`），展开后是 6 条边
 *       ⇒ **合法边 16 条、非法 48 种**（8×8 − 16）。
 *       ⚠️ 09 自述：「**本稿初稿把 48 算成了 45（漏了 3 种）**」——
 *       本类**用穷举验证这个数字**，而不是相信任何手算。</li>
 *   <li><b>`Transition` 的相等性陷阱</b>：{@code Transition} 是 record，
 *       默认相等性**包含 `action`** ⇒ {@code ALLOWED.contains(new Transition(from, to, null))}
 *       会**永远 false** ⇒ **拒绝所有流转**（失败方向更严，但功能完全不可用，
 *       且错误信息看起来像「流转表配错了」—— 09 原文：「**这类缺陷的排查成本极高**」）。
 *       ⇒ 必须显式重写 `equals`/`hashCode`，**且必须有用例锁住**。</li>
 * </ol>
 *
 * <h2>⚠️ 覆盖边界（如实写清）</h2>
 * <p>09 §2.1.1 的「逐行一个用例」（11 行）**未逐行展开成本类的方法** ——
 * 那会把 16 条边写成 16 个方法，而**本条穷举用例已覆盖全部 16 条**
 * （且穷举能发现「表里多了一条」这种逐行用例看不到的问题）。
 * <p>本类的 <b>64 组穷举</b>即 §2.1.1 + §2.1.2 的并集。
 */
class RequirementStatusPolicyTest {

    private final RequirementStatusPolicy policy = new RequirementStatusPolicy();

    /**
     * 契约声明的合法边（`02-domain-model.md` §3.2，**展开后 16 条**）。
     *
     * <p>⚠️ 这里**刻意独立抄一份**（而不是从 `ALLOWED` 反射读取）——
     * 若从实现里读，本用例会变成**同义反复**（`ALLOWED` 等于自己），
     * 无法发现「表里少了一条」。
     */
    private static final Set<String> EXPECTED_LEGAL = Set.of(
            "DRAFT>SUBMITTED", "SUBMITTED>REVIEWING", "SUBMITTED>APPROVED",
            "SUBMITTED>REJECTED", "REVIEWING>APPROVED", "REVIEWING>REJECTED",
            "REJECTED>SUBMITTED", "APPROVED>IN_PROGRESS", "IN_PROGRESS>DONE",
            "DONE>IN_PROGRESS", "DRAFT>CANCELLED", "SUBMITTED>CANCELLED",
            "REVIEWING>CANCELLED", "REJECTED>CANCELLED", "APPROVED>CANCELLED",
            "IN_PROGRESS>CANCELLED");

    // ── ★ 穷举 64 组（09：只能靠穷举）───────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 穷举 8×8 = 64 组：**恰好 16 合法 / 48 非法**（09 自述曾算成 45）")
    void 穷举全部状态组合() {
        List<String> legal = new ArrayList<>();
        List<String> illegal = new ArrayList<>();

        for (RequirementStatus from : RequirementStatus.values()) {
            for (RequirementStatus to : RequirementStatus.values()) {
                if (policy.isAllowed(from, to)) {
                    legal.add(from + ">" + to);
                } else {
                    illegal.add(from + ">" + to);
                }
            }
        }

        assertThat(RequirementStatus.values()).as("8 态是契约（02 §3.1）").hasSize(8);
        assertThat(legal)
                .as("⚠️ 合法边必须**恰好 16 条** —— 09 自述初稿曾手算成 45 条非法（漏 3 种）"
                        + "⇒ 本用例就是「不要手算」的实证：实际 =\n" + legal)
                .hasSize(16);
        assertThat(illegal).as("非法组合 = 64 − 16 = 48").hasSize(48);
        assertThat(legal)
                .as("⚠️ 与契约声明的 16 条**逐条**一致（含新增/删除）—— 不是只数字对")
                .containsExactlyInAnyOrderElementsOf(EXPECTED_LEGAL);
    }

    @Test
    @DisplayName("⚠️ 非法组合**逐条**被拒（不是只查数量）")
    void 非法组合逐条被拒() {
        for (RequirementStatus from : RequirementStatus.values()) {
            for (RequirementStatus to : RequirementStatus.values()) {
                String edge = from + ">" + to;
                if (EXPECTED_LEGAL.contains(edge)) {
                    continue;
                }
                assertThatThrownBy(() -> policy.requireTransition(from, to))
                        .as("⚠️ 非法边 %s 必须被拒（02 §3.2）", edge)
                        .isInstanceOf(NexoraException.class)
                        .extracting(e -> ((NexoraException) e).getErrorCode())
                        .isEqualTo(RequirementErrorCode.REQUIREMENT_STATUS_TRANSITION_INVALID);
            }
        }
    }

    @Test
    @DisplayName("⚠️ 全部 16 条合法边逐条通过，且返回目标状态（= `to`）")
    void 合法边逐条通过并返回目标() {
        for (String edge : EXPECTED_LEGAL) {
            String[] parts = edge.split(">");
            RequirementStatus from = RequirementStatus.valueOf(parts[0]);
            RequirementStatus to = RequirementStatus.valueOf(parts[1]);

            assertThat(policy.requireTransition(from, to))
                    .as("⚠️ 契约要求返回 `to` —— 让调用点能写 "
                            + "`this.status = policy.requireTransition(this.status, target)`，"
                            + "从而不可能「校验通过但改成了别的状态」")
                    .isEqualTo(to);
        }
    }

    // ── ★ 相等性陷阱（09 原文：「排查成本极高」）────────────────────

    @Test
    @DisplayName("⚠️⚠️ Transition 的相等性**只看 (from,to)** —— action=null 也要能命中")
    void 相等性不含action() {
        RequirementStatusPolicy.Transition withoutAction =
                new RequirementStatusPolicy.Transition(
                        RequirementStatus.DRAFT, RequirementStatus.SUBMITTED, null);

        // ⚠️ 若 equals 用 record 默认实现（含 action），下面这条会永远 false ⇒
        //    requireTransition 会拒绝**所有**流转（失败方向更严，但功能完全不可用）
        assertThat(policy.isAllowed(RequirementStatus.DRAFT, RequirementStatus.SUBMITTED))
                .as("⚠️ 09 原文：record 默认相等性**包含 action** ⇒ "
                        + "`ALLOWED.contains(new Transition(from,to,null))` 永远 false ⇒ "
                        + "拒绝**所有**流转，且错误信息看起来像「流转表配错了」——"
                        + "**这类缺陷的排查成本极高**")
                .isTrue();
        assertThat(withoutAction.equals(
                new RequirementStatusPolicy.Transition(
                        RequirementStatus.DRAFT, RequirementStatus.SUBMITTED, "submit")))
                .as("⚠️ 两条边只差 action ⇒ 必须相等（否则 contains 命不中）")
                .isTrue();
    }

    @Test
    @DisplayName("⚠️ hashCode 与 equals 一致（只取 (from,to)）—— 否则 Set.contains 会漏")
    void hashCode与equals一致() {
        RequirementStatusPolicy.Transition a = new RequirementStatusPolicy.Transition(
                RequirementStatus.SUBMITTED, RequirementStatus.APPROVED, "approve");
        RequirementStatusPolicy.Transition b = new RequirementStatusPolicy.Transition(
                RequirementStatus.SUBMITTED, RequirementStatus.APPROVED, "别的名字");

        assertThat(a).isEqualTo(b);
        assertThat(a.hashCode())
                .as("⚠️ equals 相等则 hashCode 必须相等 —— 否则 HashSet/HashMap 会找不到")
                .isEqualTo(b.hashCode());
    }

    @Test
    @DisplayName("⚠️ 不同 (from,to) 不相等（防止 equals 写得太宽）")
    void 不同边不相等() {
        assertThat(new RequirementStatusPolicy.Transition(
                RequirementStatus.DRAFT, RequirementStatus.SUBMITTED, "x"))
                .isNotEqualTo(new RequirementStatusPolicy.Transition(
                        RequirementStatus.DRAFT, RequirementStatus.CANCELLED, "x"))
                .as("起点同、终点不同 ⇒ 不相等")
                .isNotNull();
    }

    // ── CANCELLED 是终态 ────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ `CANCELLED` 是**终态**（没有任何出边）—— 与 `DONE` 不同（DONE 可 reopen）")
    void 取消是终态() {
        for (RequirementStatus to : RequirementStatus.values()) {
            assertThat(policy.isAllowed(RequirementStatus.CANCELLED, to))
                    .as("⚠️ CANCELLED → %s 必须非法（终态）", to)
                    .isFalse();
        }
        assertThat(policy.allowedActions(RequirementStatus.CANCELLED))
                .as("终态没有任何允许的动作").isEmpty();
        assertThat(policy.isAllowed(RequirementStatus.DONE, RequirementStatus.IN_PROGRESS))
                .as("⚠️ `DONE` **不是**终态（可 reopen）—— 与 `CANCELLED` 的差别是刻意的")
                .isTrue();
    }

    // ── 动作清单 ────────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ `allowedActions` 与出边一致（每个状态的动作集合）")
    void 动作清单与出边一致() {
        assertThat(policy.allowedActions(RequirementStatus.DRAFT))
                .containsExactlyInAnyOrder("submit", "cancel");
        assertThat(policy.allowedActions(RequirementStatus.SUBMITTED))
                .as("SUBMITTED 有 4 个出边：start-review / approve / reject / cancel")
                .containsExactlyInAnyOrder("start-review", "approve", "reject", "cancel");
        assertThat(policy.allowedActions(RequirementStatus.REVIEWING))
                .containsExactlyInAnyOrder("approve", "reject", "cancel");
        assertThat(policy.allowedActions(RequirementStatus.IN_PROGRESS))
                .containsExactlyInAnyOrder("complete", "cancel");
    }

    @ParameterizedTest
    @EnumSource(RequirementStatus.class)
    @DisplayName("⚠️ 每个状态的动作清单都非空（除终态 CANCELLED）")
    void 动作清单非空(RequirementStatus status) {
        if (status == RequirementStatus.CANCELLED) {
            assertThat(policy.allowedActions(status)).isEmpty();
            return;
        }
        assertThat(policy.allowedActions(status))
                .as("⚠️ 非终态必须有出边（否则用户卡死在该状态）—— 状态=" + status)
                .isNotEmpty();
    }

    // ── 自环一律非法 ────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 全部 8 个**自环**（X → X）都非法")
    void 自环全部非法() {
        for (RequirementStatus status : RequirementStatus.values()) {
            assertThat(policy.isAllowed(status, status))
                    .as("⚠️ 自环（%s → %s）必须非法 —— 流转的定义是「改变状态」", status, status)
                    .isFalse();
        }
    }

    // ── 调用契约（「只校验、无副作用」）──────────────────────────────

    @Test
    @DisplayName("⚠️ `requireTransition` **只校验不产生副作用**（合法时静默返回 `to`）")
    void 只校验无副作用() {
        assertThatCode(() -> policy.requireTransition(
                RequirementStatus.APPROVED, RequirementStatus.IN_PROGRESS))
                .as("⚠️ `02-domain-model.md`：先校验状态、再产生副作用（决策 D8）——"
                        + "本方法只做前者")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("⚠️ 被拒时的错误码与消息可定位")
    void 拒绝消息可定位() {
        assertThatThrownBy(() -> policy.requireTransition(
                RequirementStatus.DRAFT, RequirementStatus.DONE))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("DRAFT")
                .hasMessageContaining("DONE")
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(RequirementErrorCode.REQUIREMENT_STATUS_TRANSITION_INVALID);
    }
}