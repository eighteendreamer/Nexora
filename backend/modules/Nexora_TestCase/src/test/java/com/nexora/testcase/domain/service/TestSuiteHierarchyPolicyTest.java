package com.nexora.testcase.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.SuitePath;
import com.nexora.testcase.domain.model.TestSuite;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TestSuiteHierarchyPolicy} 的单元测试（六项层级校验）。
 *
 * <p>覆盖 {@code 02-domain-model.md} §5.2：
 * <ol>
 *   <li>父节点存在且同租户（由调用方保证，本策略不涉及）</li>
 *   <li>父节点同项目（M06）</li>
 *   <li>父节点同测试项目（<strong>M09 新增</strong>）</li>
 *   <li>不构成环</li>
 *   <li>深度不超上限（<strong>子树整体下移</strong>时算最深节点）</li>
 *   <li>同一父下名称唯一（<strong>M09 新增</strong>）</li>
 * </ol>
 *
 * <p><strong>为什么「子树最深层」这一条必须有独立用例</strong>：
 * 只校验被移动节点自己会让「自己没超、但最深的后代超了」被放过——
 * 而手工测试通常只建一层就移，<strong>看不出来</strong>。
 */
class TestSuiteHierarchyPolicyTest {

    private static final long TENANT = 1L;
    private static final long PROJECT = 34L;
    private static final long TEST_PROJECT = 12L;

    private final TestSuiteHierarchyPolicy policy = new TestSuiteHierarchyPolicy();

    @Test
    @DisplayName("树深上限默认 3（与 ck_test_suite_depth_range 的 0..3 一致）")
    void 上限为3() {
        assertThat(policy.maxDepth())
                .as("与 V900 的 ck_test_suite_depth_range（depth BETWEEN 0 AND 3）必须一致")
                .isEqualTo(3);
    }

    @Test
    @DisplayName("合法移动：通过，且返回新深度")
    void 合法移动() {
        TestSuite moving = suite(45L, null, "/45/", 0);
        TestSuite newParent = suite(12L, null, "/12/", 0);
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 12L, newParent, 0, 1, 1000, false);
        assertThat(result.ok()).isTrue();
        assertThat(result.newDepth()).isEqualTo(1);
    }

    @Test
    @DisplayName("① 不能成为自己的父")
    void 自父被拒() {
        TestSuite moving = suite(45L, null, "/45/", 0);
        SuiteHierarchyCheckResult result = policy.checkMove(moving, 45L, moving, 0, 1, 1000, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode()).isEqualTo(TestCaseErrorCode.TEST_SUITE_PARENT_SELF);
    }

    @Test
    @DisplayName("② 不能移到自己的子树下（环）—— 依赖尾斜杠语义")
    void 环被拒() {
        TestSuite moving = suite(12L, null, "/12/", 0);
        TestSuite descendant = suite(45L, 12L, "/12/45/", 1);
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 45L, descendant, 0, 1, 1000, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_MOVE_INTO_DESCENDANT);
    }

    @Test
    @DisplayName("② 尾斜杠语义：/12/ 不是 /120/ 的祖先（防相邻编号误判）")
    void 相邻编号不误判() {
        // ⚠️ 这一条是「尾斜杠不是装饰」的守门用例：
        //    '/12/'.startsWith 不是关键，关键在 SuitePath.contains 用 '/12/' 比 '/120/'
        TestSuite moving = suite(12L, null, "/12/", 0);
        TestSuite sibling = suite(120L, null, "/120/", 0);
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 120L, sibling, 0, 1, 1000, false);
        assertThat(result.ok())
                .as("把 12 移到 120 下是**合法**的——120 不是 12 的后代")
                .isTrue();
    }

    @Test
    @DisplayName("③ 跨 M06 项目被拒")
    void 跨项目被拒() {
        TestSuite moving = suite(45L, null, "/45/", 0);
        TestSuite otherProject = TestSuite.restore(
                12L, TENANT, PROJECT + 1, TEST_PROJECT, null, new SuitePath("/12/"), 0,
                "根", 10, 0L, Instant.now(), "t", Instant.now(), "t");
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 12L, otherProject, 0, 1, 1000, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_NOT_IN_SAME_PROJECT);
    }

    @Test
    @DisplayName("③ 跨测试项目被拒（M09 新增的一条）")
    void 跨测试项目被拒() {
        TestSuite moving = suite(45L, null, "/45/", 0);
        TestSuite otherTestProject = TestSuite.restore(
                12L, TENANT, PROJECT, TEST_PROJECT + 1, null, new SuitePath("/12/"), 0,
                "根", 10, 0L, Instant.now(), "t", Instant.now(), "t");
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 12L, otherTestProject, 0, 1, 1000, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_NOT_IN_SAME_PROJECT);
    }

    @Test
    @DisplayName("④ 深度超限被拒（被移动节点自己就超）")
    void 自身超深被拒() {
        TestSuite moving = suite(45L, null, "/45/", 0);
        TestSuite deepParent = suite(12L, null, "/12/34/56/", 3);
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 12L, deepParent, 0, 1, 1000, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_DEPTH_EXCEEDED);
    }

    @Test
    @DisplayName("④ 子树最深层超限被拒（只校验自己会漏掉这一条）")
    void 子树超深被拒() {
        // 场景：maxDepth = 3
        //   新父在 depth 1，被移动节点 A 的子树高度是 2
        //   （A 自己 depth 0，其后代最深在 depth 2）
        //
        //   把 A 移到该父下：
        //     newDepth = 1 + 1 = 2 ≤ 3                  → 单看自己**通过**
        //     newDepth + subtreeHeight = 2 + 2 = 4 > 3  → 看子树**拒绝**
        //
        // ⚠️ 只校验被移动节点自己会让最深的后代变成 depth 4，
        //    **静默突破** ck_test_suite_depth_range 的 0..3
        TestSuite moving = suite(100L, null, "/100/", 0);
        TestSuite parent = suite(34L, 12L, "/12/34/", 1);
        int subtreeHeight = 2;
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 34L, parent, subtreeHeight, 1, 1000, false);
        assertThat(result.ok())
                .as("只校验被移动节点自己会让最深的代超出上限，**静默突破树深约束**")
                .isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_DEPTH_EXCEEDED);
    }

    @Test
    @DisplayName("④ 子树恰好放得下时通过（边界：newDepth + height == maxDepth）")
    void 子树恰好放得下() {
        // 新父 depth 1、子树高度 1 → 1 + 1 + 1 = 3 == maxDepth → **通过**
        // 这条用例防的是「把边界写成 >= 而不是 >」——那会让恰好合法的移动被拒
        TestSuite moving = suite(100L, null, "/100/", 0);
        TestSuite parent = suite(34L, 12L, "/12/34/", 1);
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 34L, parent, 1, 1, 1000, false);
        assertThat(result.ok()).isTrue();
        assertThat(result.newDepth()).isEqualTo(2);
    }

    @Test
    @DisplayName("⑤ 同级同名被拒（M09 新增的一条）")
    void 同级同名被拒() {
        TestSuite moving = suite(45L, null, "/45/", 0);
        TestSuite parent = suite(12L, null, "/12/", 0);
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 12L, parent, 0, 1, 1000, true);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_NAME_DUPLICATED);
    }

    @Test
    @DisplayName("提升为根：newParent 为 null 时深度为 0，且跳过父子校验")
    void 提升为根() {
        TestSuite moving = suite(45L, 12L, "/12/45/", 1);
        SuiteHierarchyCheckResult result = policy.checkMove(moving, null, null, 1, 1, 1000, false);
        assertThat(result.ok()).isTrue();
        assertThat(result.newDepth()).isEqualTo(0);
    }

    @Test
    @DisplayName("⚠️ 用例 43：移动到**当前父**（无变化）→ 拒绝 TEST_SUITE_MOVE_NO_CHANGE")
    void 移动到当前父被拒() {
        // ⚠️ **不是幂等成功**：允许它就会发一个「什么都没变」的域事件
        //    （`06-event-contract.md` §5.1「内容不变不发事件」）。
        //    配套要求：前端「移动」对话框里**当前父应当禁用** —— 它是默认选中项，
        //    不禁用的话用户直接提交就会撞上这个错误。
        TestSuite moving = suite(45L, 12L, "/12/45/", 1);
        TestSuite parent = suite(12L, null, "/12/", 0);
        SuiteHierarchyCheckResult result =
                policy.checkMove(moving, 12L, parent, 0, 1, 1000, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_MOVE_NO_CHANGE);
    }

    @Test
    @DisplayName("⚠️ 用例 43 的成对一半：根套件「移到根」（两边都是 null）同样拒绝")
    void 根套件提升为根被拒() {
        // ⚠️ 这条防的是「只判 `newParentId != null`」那种写法 ——
        //    根套件 parentId 与 newParentId **都是 null**，漏判会把它当成合法移动。
        TestSuite root = suite(45L, null, "/45/", 0);
        SuiteHierarchyCheckResult result = policy.checkMove(root, null, null, 0, 1, 1000, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_MOVE_NO_CHANGE);
    }

    @Test
    @DisplayName("⚠️ 用例 45：子树节点数超上限 → 拒绝 TEST_SUITE_TOO_LARGE")
    void 子树过大被拒() {
        // ⚠️ 库层表达不了这条：SQL 约束限制不了「一次操作影响多少行」。
        //    目的是防止一次移动锁住整张表（`03-database-design.md` §11.1）。
        TestSuiteHierarchyPolicy strict = new TestSuiteHierarchyPolicy(3);
        TestSuite moving = suite(45L, null, "/45/", 0);
        TestSuite parent = suite(12L, null, "/12/", 0);
        SuiteHierarchyCheckResult result =
                strict.checkMove(moving, 12L, parent, 0, 101, 100, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode()).isEqualTo(TestCaseErrorCode.TEST_SUITE_TOO_LARGE);
    }

    @Test
    @DisplayName("⚠️ 用例 45 的边界：恰好等于上限通过（防把 > 写成 >=）")
    void 子树恰好等于上限() {
        TestSuiteHierarchyPolicy strict = new TestSuiteHierarchyPolicy(3);
        TestSuite moving = suite(45L, null, "/45/", 0);
        TestSuite parent = suite(12L, null, "/12/", 0);
        SuiteHierarchyCheckResult result =
                strict.checkMove(moving, 12L, parent, 0, 100, 100, false);
        assertThat(result.ok())
                .as("恰好 100 个节点应当通过 —— 写成 >= 会让合法的移动被拒")
                .isTrue();
    }

    @Test
    @DisplayName("⚠️ 用例 45 的判据不是「高度」：999 个节点的扁平子树（高度 0）也要被拒")
    void 规模判据不能用高度代替() {
        // ⚠️ 这条防的是「拿 subtreeHeight 当规模」那种偷懒实现：
        //    扁平子树高度是 0，用它判规模会让 999 个节点**全部通过**。
        TestSuiteHierarchyPolicy strict = new TestSuiteHierarchyPolicy(3);
        TestSuite moving = suite(45L, null, "/45/", 0);
        TestSuite parent = suite(12L, null, "/12/", 0);
        SuiteHierarchyCheckResult result =
                strict.checkMove(moving, 12L, parent, 0, 999, 100, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode()).isEqualTo(TestCaseErrorCode.TEST_SUITE_TOO_LARGE);
    }

    @Test
    @DisplayName("子树规模上限默认 1000，且它是**调用方传入的参数**（不是策略状态）")
    void 规模上限默认值() {
        // ⚠️ 上限**不能**是策略的字段：它是租户级配置
        //    （`nexora.testcase.suite.max-subtree-size`），
        //    而策略对象是单例、不知道租户。
        //    ⇒ 由 `TestSuiteCommandService` 读 `TestCaseSettings` 后**传参**。
        //    这里只钉默认值本身。
        assertThat(TestSuiteHierarchyPolicy.DEFAULT_MAX_SUBTREE_SIZE).isEqualTo(1000);
    }

    @Test
    @DisplayName("创建子套件：父深度 +1 不超上限则通过")
    void 创建子套件() {
        TestSuite parent = suite(12L, null, "/12/", 0);
        SuiteHierarchyCheckResult result =
                policy.checkAttach(parent, PROJECT, TEST_PROJECT, false);
        assertThat(result.ok()).isTrue();
        assertThat(result.newDepth()).isEqualTo(1);
    }

    @Test
    @DisplayName("创建子套件：父已到最深时被拒")
    void 创建子套件超深被拒() {
        TestSuite deepest = suite(12L, null, "/12/34/56/78/", 3);
        SuiteHierarchyCheckResult result =
                policy.checkAttach(deepest, PROJECT, TEST_PROJECT, false);
        assertThat(result.ok()).isFalse();
        assertThat(result.errorCode())
                .isEqualTo(TestCaseErrorCode.TEST_SUITE_DEPTH_EXCEEDED);
    }

    @Test
    @DisplayName("pathFor 是路径推导的唯一入口（尾斜杠语义只在一处）")
    void 路径推导() {
        assertThat(policy.pathFor(null, 12L).value()).isEqualTo("/12/");
        assertThat(policy.pathFor(new SuitePath("/12/"), 45L).value()).isEqualTo("/12/45/");
        assertThat(policy.pathFor(new SuitePath("/12/45/"), 78L).value())
                .isEqualTo("/12/45/78/");
    }

    /**
     * 构造一个根级或子级套件。
     *
     * @param id    套件标识
     * @param parentId 父套件标识，可为 {@code null}
     * @param path  物化路径
     * @param depth 深度
     * @return 套件
     */
    private static TestSuite suite(long id, Long parentId, String path, int depth) {
        return TestSuite.restore(
                id, TENANT, PROJECT, TEST_PROJECT, parentId, new SuitePath(path), depth,
                "套件" + id, 10, 0L, Instant.now(), "tester", Instant.now(), "tester");
    }
}
