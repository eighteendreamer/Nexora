package com.nexora.testcase.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestCaseStatus;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TestCaseStatusPolicy} 的单元测试（状态机是「同一条规则只能有一处实现」的典型）。
 *
 * <p>覆盖 {@code 02-domain-model.md} §3.2（6 条合法边）、§3.3（10 种非法组合）、
 * §3.5（三个错误码的分工）。
 *
 * <p><strong>为什么逐条枚举而不是抽样</strong>：流转表是<strong>图</strong>，
 * 「少一条边」或「多一条边」都不会让编译失败，只会让某个操作在线上莫名成功或失败。
 * 4 个状态共 4×4 = 16 个有序组合，其中 6 个合法、10 个非法——
 * 全量枚举让「多了一条边」与「少了一条边」<strong>同时</strong>被发现。
 *
 * <p><strong>为什么单独测 {@code Transition} 的相等性</strong>：这是 M07 / M08 踩过的
 * 真实陷阱——record 的默认 {@code equals} <strong>包含</strong> {@code action}，
 * 而流转表里的 {@code action} 非空、查询时传的是 {@code null}，
 * 于是 {@code ALLOWED.contains(...)} 永远返回 {@code false}，
 * 状态机会拒绝<strong>所有</strong>流转，错误信息却是「不允许从 DRAFT 流转到 ACTIVE」
 * ——看起来像流转表配错了。失败方向指向更严（不越权），但功能完全不可用，
 * 且排查成本极高。
 *
 * <p><strong>为什么错误码的分工要单独测</strong>（§3.5）：三个拒绝
 * （终态 / 无变化 / 非法边）<strong>刻意不合并</strong>——
 * 合并会让用户拿着错误提示去找错地方。而「判定顺序」本身
 * （先终态、再无变化）也会影响用户看到哪一条，
 * 因此 {@code ARCHIVED → ARCHIVED} 必须报<strong>终态</strong>而不是「无变化」。
 */
class TestCaseStatusPolicyTest {

    private final TestCaseStatusPolicy policy = new TestCaseStatusPolicy();

    /** 6 条合法边（与 {@code 02-domain-model.md} §3.2 逐行对应）。 */
    private static final List<TestCaseStatus[]> LEGAL_EDGES = List.of(
            new TestCaseStatus[] {TestCaseStatus.DRAFT, TestCaseStatus.ACTIVE},
            new TestCaseStatus[] {TestCaseStatus.DRAFT, TestCaseStatus.ARCHIVED},
            new TestCaseStatus[] {TestCaseStatus.ACTIVE, TestCaseStatus.DEPRECATED},
            new TestCaseStatus[] {TestCaseStatus.ACTIVE, TestCaseStatus.ARCHIVED},
            new TestCaseStatus[] {TestCaseStatus.DEPRECATED, TestCaseStatus.ACTIVE},
            new TestCaseStatus[] {TestCaseStatus.DEPRECATED, TestCaseStatus.ARCHIVED});

    @Test
    @DisplayName("流转表恰好 6 条边（§3.2）")
    void 边数为6() {
        assertThat(policy.allowedEdgeCount())
                .as("02-domain-model.md §3.2 规定 6 条边；多一条或少一条都是缺陷")
                .isEqualTo(6);
    }

    @Test
    @DisplayName("6 条合法边全部通过")
    void 合法边全部通过() {
        for (TestCaseStatus[] edge : LEGAL_EDGES) {
            assertThat(policy.isAllowed(edge[0], edge[1]))
                    .as("应为合法边：%s → %s", edge[0], edge[1])
                    .isTrue();
            assertThat(policy.requireTransition(edge[0], edge[1]))
                    .as("合法边应返回目标状态：%s → %s", edge[0], edge[1])
                    .isEqualTo(edge[1]);
        }
    }

    @Test
    @DisplayName("16 个组合中恰好 6 个合法、10 个非法（全量枚举）")
    void 全量枚举() {
        List<String> legal = new ArrayList<>();
        List<String> illegal = new ArrayList<>();
        for (TestCaseStatus from : TestCaseStatus.values()) {
            for (TestCaseStatus to : TestCaseStatus.values()) {
                if (policy.isAllowed(from, to)) {
                    legal.add(from + "→" + to);
                } else {
                    illegal.add(from + "→" + to);
                }
            }
        }
        assertThat(legal).as("合法边清单").hasSize(6);
        assertThat(illegal).as("非法组合清单").hasSize(10);
        // 逐个核对合法边集合与文档一致（不只看数量）
        assertThat(legal).containsExactlyInAnyOrder(
                "DRAFT→ACTIVE", "DRAFT→ARCHIVED",
                "ACTIVE→DEPRECATED", "ACTIVE→ARCHIVED",
                "DEPRECATED→ACTIVE", "DEPRECATED→ARCHIVED");
    }

    @Test
    @DisplayName("10 种非法组合逐条被拒，且错误码正确（§3.3）")
    void 非法组合逐条被拒() {
        // 非法组合 = 16 - 6。逐条列出而不是「用两层循环跳过合法边」——
        // 后者在合法边写错时会连带把错误码断言也弄错，掩盖真正的缺陷
        assertError(TestCaseStatus.DRAFT, TestCaseStatus.DRAFT,
                TestCaseErrorCode.TEST_CASE_STATUS_NO_CHANGE);
        assertError(TestCaseStatus.DRAFT, TestCaseStatus.DEPRECATED,
                TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID);
        assertError(TestCaseStatus.ACTIVE, TestCaseStatus.ACTIVE,
                TestCaseErrorCode.TEST_CASE_STATUS_NO_CHANGE);
        assertError(TestCaseStatus.ACTIVE, TestCaseStatus.DRAFT,
                TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID);
        assertError(TestCaseStatus.DEPRECATED, TestCaseStatus.DEPRECATED,
                TestCaseErrorCode.TEST_CASE_STATUS_NO_CHANGE);
        assertError(TestCaseStatus.DEPRECATED, TestCaseStatus.DRAFT,
                TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID);
        // ⚠️ ARCHIVED 是终态：它到任何状态（**含自身**）都报终态
        assertError(TestCaseStatus.ARCHIVED, TestCaseStatus.DRAFT,
                TestCaseErrorCode.TEST_CASE_STATUS_TERMINAL);
        assertError(TestCaseStatus.ARCHIVED, TestCaseStatus.ACTIVE,
                TestCaseErrorCode.TEST_CASE_STATUS_TERMINAL);
        assertError(TestCaseStatus.ARCHIVED, TestCaseStatus.DEPRECATED,
                TestCaseErrorCode.TEST_CASE_STATUS_TERMINAL);
        assertError(TestCaseStatus.ARCHIVED, TestCaseStatus.ARCHIVED,
                TestCaseErrorCode.TEST_CASE_STATUS_TERMINAL);
    }

    @Test
    @DisplayName("ARCHIVED → ARCHIVED 报终态而不是「无变化」（判定顺序，D27）")
    void 终态优先于无变化() {
        // 这一条是「判定顺序」的守门用例：若把「无变化」判在前面，
        // 用户对已归档用例再点一次归档会看到「已经是该状态」——
        // 而真实含义是「它已经被封存了，不能再动」
        assertThatThrownBy(() ->
                policy.requireTransition(TestCaseStatus.ARCHIVED, TestCaseStatus.ARCHIVED))
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat((TestCaseErrorCode) ((NexoraException) ex).getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_STATUS_TERMINAL));
    }

    @Test
    @DisplayName("Transition 相等性只按 (from, to)，不按 action（M07/M08 的坑）")
    void 相等性忽略action() {
        TestCaseStatusPolicy.Transition withAction =
                new TestCaseStatusPolicy.Transition(
                        TestCaseStatus.DRAFT, TestCaseStatus.ACTIVE, "activate");
        TestCaseStatusPolicy.Transition withoutAction =
                new TestCaseStatusPolicy.Transition(
                        TestCaseStatus.DRAFT, TestCaseStatus.ACTIVE, null);
        assertThat(withAction)
                .as("action 不参与相等性——否则 ALLOWED.contains(...) 恒为 false，"
                        + "状态机会拒绝所有流转，而错误信息看起来像流转表配错了")
                .isEqualTo(withoutAction);
        assertThat(withAction.hashCode()).isEqualTo(withoutAction.hashCode());
    }

    @Test
    @DisplayName("resolveTarget 把动作名映射到目标状态（唯一实现）")
    void 动作名映射() {
        assertThat(policy.resolveTarget(TestCaseStatus.DRAFT, "activate"))
                .isEqualTo(TestCaseStatus.ACTIVE);
        assertThat(policy.resolveTarget(TestCaseStatus.DEPRECATED, "activate"))
                .isEqualTo(TestCaseStatus.ACTIVE);
        assertThat(policy.resolveTarget(TestCaseStatus.ACTIVE, "deprecate"))
                .isEqualTo(TestCaseStatus.DEPRECATED);
        assertThat(policy.resolveTarget(TestCaseStatus.DRAFT, "archive"))
                .isEqualTo(TestCaseStatus.ARCHIVED);
        assertThat(policy.resolveTarget(TestCaseStatus.ACTIVE, "archive"))
                .isEqualTo(TestCaseStatus.ARCHIVED);
        assertThat(policy.resolveTarget(TestCaseStatus.DEPRECATED, "archive"))
                .isEqualTo(TestCaseStatus.ARCHIVED);
    }

    @Test
    @DisplayName("resolveTarget 对非法动作抛非法边（不是「无变化」）")
    void 非法动作被拒() {
        // 「该动作在这条线上走不通」与「已经是该状态」是两个不同的问题
        assertThatThrownBy(() -> policy.resolveTarget(TestCaseStatus.ACTIVE, "activate"))
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat((TestCaseErrorCode) ((NexoraException) ex).getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID));
        assertThatThrownBy(() -> policy.resolveTarget(TestCaseStatus.DRAFT, "deprecate"))
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat((TestCaseErrorCode) ((NexoraException) ex).getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID));
    }

    @Test
    @DisplayName("allowedActions 与流转表一致（每个状态的动作清单）")
    void 动作清单一致() {
        // 四个状态的可用动作——与 04-api-contract.md §4.4.1 的 allowedActions 同源
        assertThat(policy.allowedActions(TestCaseStatus.DRAFT))
                .containsExactlyInAnyOrder("activate", "archive");
        assertThat(policy.allowedActions(TestCaseStatus.ACTIVE))
                .containsExactlyInAnyOrder("deprecate", "archive");
        assertThat(policy.allowedActions(TestCaseStatus.DEPRECATED))
                .containsExactlyInAnyOrder("activate", "archive");
        assertThat(policy.allowedActions(TestCaseStatus.ARCHIVED))
                .as("终态没有任何可用动作——这是 allowedActions 里唯一为空的")
                .isEmpty();
    }

    @Test
    @DisplayName("allowedTargets 与流转表一致")
    void 目标状态清单一致() {
        assertThat(policy.allowedTargets(TestCaseStatus.DRAFT))
                .containsExactlyInAnyOrder(TestCaseStatus.ACTIVE, TestCaseStatus.ARCHIVED);
        assertThat(policy.allowedTargets(TestCaseStatus.ACTIVE))
                .containsExactlyInAnyOrder(TestCaseStatus.DEPRECATED, TestCaseStatus.ARCHIVED);
        assertThat(policy.allowedTargets(TestCaseStatus.DEPRECATED))
                .containsExactlyInAnyOrder(TestCaseStatus.ACTIVE, TestCaseStatus.ARCHIVED);
        assertThat(policy.allowedTargets(TestCaseStatus.ARCHIVED)).isEmpty();
    }

    /**
     * 断言某个流转被拒，且错误码正确。
     *
     * @param from      起始状态
     * @param to        目标状态
     * @param errorCode 期望的错误码
     */
    private void assertError(
            TestCaseStatus from, TestCaseStatus to, TestCaseErrorCode errorCode) {
        assertThatThrownBy(() -> policy.requireTransition(from, to))
                .as("应为非法：%s → %s", from, to)
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat((TestCaseErrorCode) ((NexoraException) ex).getErrorCode())
                        .as("%s → %s 的错误码", from, to)
                        .isEqualTo(errorCode));
    }
}
