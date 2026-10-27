package com.nexora.task.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskFixtures;
import com.nexora.task.domain.model.TaskPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * M08 <strong>`TaskHierarchyPolicy` 的单元测试</strong>
 * （`09-test-plan.md` §2.3 用例 <b>53–66</b>）。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27）：`TaskHierarchyPolicy` / `TaskAccessPolicy` / `TaskLinkPolicy`
 * **在全仓测试里零提到**，而 `09` 承诺过它们的测试类。
 * <p>⚠️ 补它的**前置**是「能造出有 id / path / depth 的 Task」—— `Task.create(...)` 做不到
 * （id 为 {@code null}、path 是占位 `/0/`）⇒ 本轮先做了 {@link TaskFixtures}，本类是其第一个消费者。
 *
 * <h2>⚠️ 本类覆盖的是「环检测」——它此前<u>完全测不到</u></h2>
 * <p>{@code checkMove} 的环检测用的是 {@code moving.path().contains(newParent.path())}，
 * 而 `Task.create` 给的路径是占位 {@code /0/} ⇒ **没有夹具时这条逻辑在任何测试里都不成立**。
 * <p>⇒ 用例 57 / 58 / 66 是本类**最重要**的三条（`MEMORY.md` 5.x：判据要能覆盖到目标行为）。
 *
 * <h2>⚠️ 覆盖边界（如实写清）</h2>
 * <p>用例 **53 / 54**（父任务不存在 / 不可见）**不在本类**：
 * 它们是「父任务**加载**」的失败路径（走仓储与可见性门面），属集成测试范畴
 * （`TaskApiIntegrationTest` 已覆盖「父不存在」的 HTTP 形态）。
 */
class TaskHierarchyPolicyTest {

    private static final long PROJECT_A = TaskFixtures.PROJECT;

    private static final long PROJECT_B = TaskFixtures.PROJECT + 1;

    private final TaskHierarchyPolicy policy = new TaskHierarchyPolicy();

    // ── 用例 56：不能成为自己的父 ────────────────────────────────────

    @Test
    @DisplayName("⚠️ 56 父任务 = 自身 → TASK_PARENT_SELF")
    void 不能成为自己的父() {
        Task task = TaskFixtures.persisted(42L, PROJECT_A, 0);

        TaskHierarchyCheckResult result = policy.checkMove(task, task.id(), task, 0);

        assertThat(result.ok()).as("把自己挂到自己下面必须被拒").isFalse();
        assertThat(result.errorCode()).isEqualTo(TaskErrorCode.TASK_PARENT_SELF);
    }

    // ── 用例 57：直接环 ─────────────────────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 57 直接环（父的父 = 子）→ TASK_PARENT_CYCLE（★ 无夹具时测不到）")
    void 直接环被拒() {
        // ⚠️⚠️ **方向必须搞对**（2026-10-27 实测踩到）：`checkMove` 的环检测是
        //    `moving.path().contains(newParent.path())`，语义是「**moving 包含 newParent**」
        //    ⇒ 即「**新父是我的后代**」。
        //    ⇒ 「把 /9/12/ 移到 /9/ 下」**不是环**（那是把子挂到父下，正常操作）；
        //      真正的环是「把 /9/ 移到 /9/12/ 下」—— 新父是自己的后代。
        Task moving = TaskFixtures.persistedAt(9L, PROJECT_A, 0, "/9/");
        Task descendant = TaskFixtures.persistedAt(12L, PROJECT_A, 1, "/9/12/");

        TaskHierarchyCheckResult result =
                policy.checkMove(moving, descendant.id(), descendant, 0);

        assertThat(result.ok())
                .as("⚠️ 移到自己后代下面会成环 —— 这条逻辑依赖真实 path，占位路径下测不到")
                .isFalse();
        assertThat(result.errorCode()).isEqualTo(TaskErrorCode.TASK_PARENT_CYCLE);
    }

    // ── 用例 58：间接环 ─────────────────────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 58 间接环（A→B→C，把 A 移到 C 下）→ TASK_PARENT_CYCLE")
    void 间接环被拒() {
        // A = /9/12/13/ ；目标父 C = /9/12/13/14/（在 A 的子树内）
        Task a = TaskFixtures.persistedAt(13L, PROJECT_A, 2, "/9/12/13/");
        Task c = TaskFixtures.persistedAt(14L, PROJECT_A, 3, "/9/12/13/14/");

        TaskHierarchyCheckResult result = policy.checkMove(a, c.id(), c, 0);

        assertThat(result.ok()).as("移到自己后代下面必须被拒").isFalse();
        assertThat(result.errorCode()).isEqualTo(TaskErrorCode.TASK_PARENT_CYCLE);
    }

    // ── 用例 66：目标父是自身的后代（与 58 同源，显式记一条）──────────

    @Test
    @DisplayName("⚠️ 66 目标父是自身的后代 → TASK_PARENT_CYCLE")
    void 目标是自身后代被拒() {
        Task moving = TaskFixtures.persistedAt(20L, PROJECT_A, 1, "/5/20/");
        Task descendant = TaskFixtures.persistedAt(21L, PROJECT_A, 2, "/5/20/21/");

        assertThat(policy.checkMove(moving, descendant.id(), descendant, 0).errorCode())
                .isEqualTo(TaskErrorCode.TASK_PARENT_CYCLE);
    }

    // ── 用例 55：跨项目 ─────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 55 父任务不同项目 → TASK_PARENT_CROSS_PROJECT")
    void 跨项目移动被拒() {
        Task moving = TaskFixtures.persisted(30L, PROJECT_A, 0);
        Task otherProjectParent = TaskFixtures.persisted(31L, PROJECT_B, 0);

        TaskHierarchyCheckResult result = policy.checkMove(moving, 31L, otherProjectParent, 0);

        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode()).isEqualTo(TaskErrorCode.TASK_PARENT_CROSS_PROJECT);
    }

    // ── 用例 59：移到根 ─────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 59 移到根（parentId = null）→ 允许，depth = 0")
    void 移到根被允许() {
        Task moving = TaskFixtures.persistedAt(40L, PROJECT_A, 2, "/8/9/40/");

        TaskHierarchyCheckResult result = policy.checkMove(moving, null, null, 0);

        assertThat(result.ok()).as("提升为根必须允许").isTrue();
        assertThat(result.newDepth()).as("根深度为 0").isZero();
    }

    // ── 用例 60 / 61 / 62：深度上限 ─────────────────────────────────

    @Test
    @DisplayName("⚠️ 60 深度超限（目标父 depth=2）→ TASK_DEPTH_EXCEEDED")
    void 深度超限被拒() {
        Task moving = TaskFixtures.persisted(50L, PROJECT_A, 0);
        Task deepParent = TaskFixtures.persistedAt(51L, PROJECT_A, 2, "/7/8/51/");

        TaskHierarchyCheckResult result = policy.checkMove(moving, 51L, deepParent, 0);

        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode()).isEqualTo(TaskErrorCode.TASK_DEPTH_EXCEEDED);
    }

    @Test
    @DisplayName("⚠️⚠️ 61 **子树高度也要算**（目标父 depth=1 + 子树 1 层 = 3 > 2）→ 拒绝")
    void 子树高度计入深度() {
        Task moving = TaskFixtures.persisted(60L, PROJECT_A, 0);   // 自己 depth=0
        Task parent = TaskFixtures.persistedAt(61L, PROJECT_A, 1, "/9/61/");  // 父 depth=1

        // 子树高度 1 ⇒ 移动后最深层 = 1 + 1 + 1 = 3 > maxDepth(2)
        TaskHierarchyCheckResult result = policy.checkMove(moving, 61L, parent, 1);

        assertThat(result.ok())
                .as("⚠️ 只检查「目标父深度」会漏掉后代被一并下移 —— 手工测试通常只建一层，看不出来")
                .isFalse();
        assertThat(result.errorCode()).isEqualTo(TaskErrorCode.TASK_DEPTH_EXCEEDED);
    }

    @Test
    @DisplayName("⚠️ 62 深度刚好到上限（父 depth=1 + 子树 0 层 = 2）→ 允许")
    void 深度刚好到上限被允许() {
        Task moving = TaskFixtures.persisted(62L, PROJECT_A, 0);
        Task parent = TaskFixtures.persistedAt(63L, PROJECT_A, 1, "/9/63/");

        TaskHierarchyCheckResult result = policy.checkMove(moving, 63L, parent, 0);

        assertThat(result.ok()).as("= maxDepth 必须允许（不能把「等于」当「超过」）").isTrue();
        assertThat(result.newDepth()).isEqualTo(2);
    }

    // ── 用例 65：depth 增量 ─────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 65 移动后 depth 增量 = 父 depth + 1")
    void 深度增量正确() {
        Task moving = TaskFixtures.persisted(70L, PROJECT_A, 0);
        Task parent = TaskFixtures.persistedAt(71L, PROJECT_A, 1, "/9/71/");

        assertThat(policy.checkMove(moving, 71L, parent, 0).newDepth())
                .as("从 depth=0 移到 depth=1 的父下 ⇒ 新 depth = 2")
                .isEqualTo(2);
    }

    // ── 用例 63 / 64：允许的情形（跨类型、兄弟前缀不误判）────────────

    @Test
    @DisplayName("⚠️ 63 跨类型父子（父 TASK、子 BUG）→ 允许")
    void 跨类型父子被允许() {
        Task moving = TaskFixtures.persistedAt(80L, PROJECT_A, 0, "/80/");
        // ⚠️ `TaskHierarchyPolicy` 的签名里**没有类型参数** ⇒ 「跨类型允许」这件事
        //    由「它不判定类型」保证。本用例断言：**同项目、非环 ⇒ 通过**。
        TaskHierarchyCheckResult result = policy.checkMove(moving, 81L,
                TaskFixtures.persistedAt(81L, PROJECT_A, 0, "/81/"), 0);

        assertThat(result.ok())
                .as("类型不参与层级校验（D5a：允许 TASK 下有 BUG）—— 只判项目/环/深度")
                .isTrue();
    }

    @Test
    @DisplayName("⚠️⚠️ 64 兄弟节点的前缀不误判（/12/45/ 不包含 /12/450/）→ 允许")
    void 兄弟前缀不误判() {
        // moving = /12/45/ ；新父 = /12/450/ —— 字符串前缀看似命中，但尾斜杠语义下不是祖先
        Task moving = TaskFixtures.persistedAt(45L, PROJECT_A, 1, "/12/45/");
        Task siblingParent = TaskFixtures.persistedAt(450L, PROJECT_A, 1, "/12/450/");

        TaskHierarchyCheckResult result = policy.checkMove(moving, 450L, siblingParent, 0);

        assertThat(result.ok())
                .as("⚠️ 若用裸字符串 startsWith，'/12/450/' 会被误判为 '/12/45/' 的后代 —— "
                        + "`TaskPath.contains` 的尾斜杠语义正是为此")
                .isTrue();
        assertThat(result.errorCode()).isNull();
    }

    // ── 构造契约（`TaskHierarchyCheckResult` 的形态保证）──────────────

    @Nested
    @DisplayName("TaskHierarchyCheckResult 的形态保证")
    class 结果形态 {

        @Test
        @DisplayName("通过的结果不能带错误码")
        void 通过不带错误码() {
            assertThatThrownBy(() -> new TaskHierarchyCheckResult(
                    true, TaskErrorCode.TASK_PARENT_SELF, "不该有", 0))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("失败的结果必须带错误码")
        void 失败必须带错误码() {
            assertThatThrownBy(() -> new TaskHierarchyCheckResult(false, null, "原因", 0))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    // ── checkAttach（创建子任务时的校验）────────────────────────────

    @Test
    @DisplayName("⚠️ checkAttach：跨项目 → TASK_PARENT_CROSS_PROJECT")
    void 挂到别的项目父下被拒() {
        Task parent = TaskFixtures.persisted(90L, PROJECT_B, 0);

        assertThat(policy.checkAttach(parent, PROJECT_A).errorCode())
                .isEqualTo(TaskErrorCode.TASK_PARENT_CROSS_PROJECT);
    }

    @Test
    @DisplayName("⚠️ checkAttach：父已在上限深度 → TASK_DEPTH_EXCEEDED")
    void 挂到最深父下被拒() {
        Task parent = TaskFixtures.persistedAt(91L, PROJECT_A, 2, "/7/8/91/");

        assertThat(policy.checkAttach(parent, PROJECT_A).errorCode())
                .isEqualTo(TaskErrorCode.TASK_DEPTH_EXCEEDED);
    }

    @Test
    @DisplayName("⚠️ checkAttach：正常情形 → 允许，深度 = 父 + 1")
    void 正常挂载被允许() {
        Task parent = TaskFixtures.persistedAt(92L, PROJECT_A, 1, "/9/92/");

        TaskHierarchyCheckResult result = policy.checkAttach(parent, PROJECT_A);

        assertThat(result.ok()).isTrue();
        assertThat(result.newDepth()).isEqualTo(2);
    }

    // ── 夹具本身的守卫（防「夹具静默造非法对象」）────────────────────

    @Test
    @DisplayName("⚠️ 夹具：depth 与 path 不一致时**构造器必须抛**（不能静默造非法对象）")
    void 夹具不会造非法对象() {
        assertThatThrownBy(() -> TaskFixtures.persisted(99L, "T-99", PROJECT_A, 2, "/99/"))
                .as("⚠️ `withPersistedIdentity` 会重跑不变式 ⇒ path.depth() != depth 时必须抛 —— "
                        + "这保证**测试失败不会是「夹具造错了」造成的**")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️ 夹具：persisted 造出的任务有真实 id 与 path（不再是占位 /0/）")
    void 夹具造出真实标识() {
        Task task = TaskFixtures.persistedAt(123L, PROJECT_A, 1, "/9/123/");

        assertThat(task.id()).isEqualTo(123L);
        assertThat(task.path()).isEqualTo(new TaskPath("/9/123/"));
        assertThat(task.path().isPlaceholder()).as("不能再是 /0/ 占位").isFalse();
        assertThat(task.depth()).isEqualTo(1);
    }
}