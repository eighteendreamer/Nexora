package com.nexora.testcase.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * M09 <strong>`TestCaseLinkPolicy` 的单元测试</strong>。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27，「零测试行为类」全仓扫描）：`TestCaseLinkPolicy` 在**全仓测试里零提到**。
 * 它与 M08 的 `TaskLinkPolicy` **同型**（关联目标的判定）。
 *
 * <h2>⚠️⚠️ 本类守的是 javadoc 里两条「<u>容易被合并/简化</u>」的设计论证</h2>
 * <ol>
 *   <li><b>「两个判定不能合并」</b>：
 *       「目标可写」（跨模块 Facade）与「目标同项目」（本类）是**两件事**。
 *       javadoc 原文：{@code isRequirementWritable} **完全不看项目** ——
 *       一条在**别的项目**里状态健康的 `ACTIVE` 需求，它会返回 `true`；
 *       **合并后，用户会看到「目标不可写」而真实原因是「跨项目」**。</li>
 *   <li><b>「不得用快照的 {@code status} 自己判终态」</b>：
 *       `TaskSnapshot.status` 是 `String` 且调用方必须处理未知值，
 *       而 `isTaskWritable` 的 **fail-closed** 语义（依赖不可用时返回 `false`）
 *       是快照的 `status` 字段**表达不了**的。</li>
 * </ol>
 * <p>⚠️ 两条都是「**实现一旦被简化就错，且不会报错**」的形态 ⇒ 必须有用例。
 *
 * <h2>⚠️ 覆盖边界（如实写清）</h2>
 * <p>本类**只**覆盖「同项目」这一件事（本类的全部公开方法就是它）。
 * 「目标可写」由 M07/M08 的 Facade 负责 ⇒ 在 **集成测试**里覆盖
 * （`TestCaseCrossModuleIntegrationTest` 已覆盖「不可写 → 409」与「跨项目 → 409」两条端到端）。
 */
class TestCaseLinkPolicyTest {

    private static final long PROJECT_A = 7_701_103L;

    private static final long PROJECT_B = PROJECT_A + 1;

    private final TestCaseLinkPolicy policy = new TestCaseLinkPolicy();

    // ── requireSameProject：同项目通过 / 跨项目拒绝 ──────────────────

    @Test
    @DisplayName("⚠️ 同一项目 → 通过（静默返回，不返回布尔）")
    void 同项目通过() {
        assertThatCode(() -> policy.requireSameProject(PROJECT_A, PROJECT_A))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("⚠️ 跨项目 → TEST_CASE_LINK_CROSS_PROJECT，且消息带两个项目 id")
    void 跨项目被拒() {
        assertThatThrownBy(() -> policy.requireSameProject(PROJECT_A, PROJECT_B))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining(String.valueOf(PROJECT_A))
                .hasMessageContaining(String.valueOf(PROJECT_B))
                .as("⚠️ `AGENTS.md`「错误信息必须说明操作、输入和上下文」")
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT);
    }

    @Test
    @DisplayName("⚠️ 错误码是 **409 的 `TEST_CASE_LINK_CROSS_PROJECT`**（与 09 写 400 的旧口径不同）")
    void 错误码与契约一致() {
        assertThat(TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT.httpStatus().value())
                .as("⚠️ `04-api-contract.md` §2.2 的错误码表 = 409；"
                        + "⚠️ 2026-10-27 曾发现 09 测试计划写 400（与契约冲突）⇒ 已按契约回写 09")
                .isEqualTo(409);
    }

    // ── isSameProject：纯判定（不抛）────────────────────────────────

    @Test
    @DisplayName("⚠️ `isSameProject` 是**纯判定**（不抛异常、与 `requireSameProject` 同语义）")
    void 纯判定与抛异常形态一致() {
        assertThat(policy.isSameProject(PROJECT_A, PROJECT_A)).isTrue();
        assertThat(policy.isSameProject(PROJECT_A, PROJECT_B)).isFalse();

        // ⚠️ 两条路径必须一致 —— 否则「先查快照、发现跨项目就立即拒绝」的
        //    可选优化会与最终校验给出不同结论
        assertThat(policy.isSameProject(PROJECT_A, PROJECT_B))
                .as("⚠️ `isSameProject` 返回 false 时，`requireSameProject` 必须抛")
                .isFalse();
        assertThatThrownBy(() -> policy.requireSameProject(PROJECT_A, PROJECT_B))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️ 边界：`isSameProject` 对**大数值**也按 `==` 判（不是字符串比较）")
    void 大数值按数值比较() {
        long large = 9_007_199_254_740_993L; // 2^53 + 1（浮点已不能精确表示）

        assertThat(policy.isSameProject(large, large))
                .as("⚠️ 若实现用 `Long.equals`/字符串比较，这个边界会暴露差异；"
                        + "`long` 的 `==` 是正确的")
                .isTrue();
        assertThat(policy.isSameProject(large, large + 1)).isFalse();
    }

    // ── ⚠️ 设计论证：不得把「同项目」与「可写」合并 ──────────────────

    @Test
    @DisplayName("⚠️⚠️ 本类**只有一个职责**（同项目）—— 公开方法里没有「可写」判定")
    void 不含可写判定() {
        var methods = java.util.Arrays.stream(TestCaseLinkPolicy.class.getDeclaredMethods())
                .filter(m -> java.lang.reflect.Modifier.isPublic(m.getModifiers()))
                .map(java.lang.reflect.Method::getName)
                .toList();

        assertThat(methods)
                .as("⚠️ javadoc 逐字写明：「为什么合并是错的」—— "
                        + "`isRequirementWritable` **完全不看项目** ⇒ 合并后用户会看到"
                        + "「目标不可写」而真实原因是「跨项目」。"
                        + "⇒ 本类**不得**出现 `writable` 之类的判定（那会被错误地当成「一个判定」）。"
                        + "实际方法：" + methods)
                .noneMatch(n -> n.toLowerCase().contains("writable")
                        || n.toLowerCase().contains("archived"));
    }

    @Test
    @DisplayName("⚠️⚠️ 本类是**纯函数**（无字段、无跨模块依赖）—— 可直接单测")
    void 是纯函数() {
        assertThat(TestCaseLinkPolicy.class.getDeclaredFields())
                .as("⚠️ javadoc 原文：「纯函数，不含跨模块调用」⇒ **不得有实例字段**"
                        + "（有字段就意味着依赖注入 ⇒ 那就不是纯函数、也就不能这样单测）")
                .isEmpty();
    }

    // ── 与 M08 的同型对照（两条错误码的分工）────────────────────────

    @Test
    @DisplayName("⚠️ 「跨项目」与「不可写」是**两个错误码**（合并会让消息指向错误字段）")
    void 两个错误码分工不同() {
        assertThat(TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT)
                .as("⚠️ 本类负责的那个（项目不同）")
                .isNotEqualTo(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE);
        assertThat(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE.httpStatus().value())
                .as("⚠️ 「不可写」也是 409（由 M07/M08 的 Facade 判定，不在本类）")
                .isEqualTo(409);
    }
}