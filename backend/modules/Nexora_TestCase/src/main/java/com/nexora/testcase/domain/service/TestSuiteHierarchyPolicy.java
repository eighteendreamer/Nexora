package com.nexora.testcase.domain.service;

import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.SuitePath;
import com.nexora.testcase.domain.model.TestSuite;
import java.util.Objects;

/**
 * 测试套件层级规则的<strong>唯一实现</strong>（环检测 / 树深 / 跨项目 / 同测试项目 / 同级同名）。
 *
 * <p>依据 {@code 02-domain-model.md} §5.2 的六项校验。
 *
 * <p><strong>为什么层级规则不在聚合里</strong>（照抄 M07 的
 * {@code RequirementHierarchyPolicy}）：套件是<strong>独立聚合</strong>，
 * 父子关系是<strong>聚合间引用</strong>。树的不变式（环、树深、同项目）需要同时看到
 * 「自己」与「父 / 子」，因此只能由领域服务在<strong>命令服务的事务内</strong>强制。
 *
 * <table border="1">
 *   <caption>M09 相对 M07 / M08 新增的两条</caption>
 *   <tr><th>#</th><th>校验</th><th>为什么 M09 需要而 M07 / M08 没有</th></tr>
 *   <tr><td>③</td><td>父节点<strong>同测试项目</strong></td>
 *       <td>M07 / M08 没有「测试项目」这一层容器</td></tr>
 *   <tr><td>⑥</td><td><strong>同一父下名称唯一</strong></td>
 *       <td>M07 / M08 允许同名；<strong>套件同名会让选择器无法区分</strong>
 *           （用户在下拉里看到两个「登录相关」）</td></tr>
 * </table>
 *
 * <p><strong>③ 与 ⑤ 的区别（一个容易漏的点，照抄 M07 的说明）</strong>：
 *
 * <pre>
 * 场景：maxDepth = 3
 *   A (depth 0)
 *    └─ B (depth 1)
 *        └─ C (depth 2)
 *            └─ D (depth 3)
 *
 *   把 A 移到 B 下：
 *     ⑤ newDepth = B.depth + 1 = 2 ≤ 3        → 通过 ✅
 *     ⑤ 子树最深节点 D 会变成 depth 5
 *        newDepth + subtreeHeight = 2 + 2 = 4 > 3 → 拒绝 ✅
 *     → 只检查「被移动节点自己」会让 D 变成 depth 5，**静默突破树深上限**
 * </pre>
 *
 * <p>「只校验被移动节点本身、忘了校验子树」是典型缺陷：它在手工测试里
 * <strong>看不出来</strong>（手工测试通常只建一层就移），只在「深层子树被移到深层位置」时暴露。
 *
 * <p><strong>派生值必须由调用方传入</strong>：
 * {@code movingSubtreeHeight}（被移动节点的子树高度）。
 * 库层<strong>没有</strong> {@code descendant_count} 冗余列
 * （派生计数会与真实数据漂移），因此它由仓储在事务内用子树查询得到。
 */
public class TestSuiteHierarchyPolicy {

    /**
     * 默认树深上限（配置项 {@code testcase.suite.max-depth}，
     * 与 {@code ck_test_suite_depth_range} 的 {@code depth BETWEEN 0 AND 3} 一致）。
     */
    public static final int DEFAULT_MAX_DEPTH = 3;

    /**
     * 一次移动允许影响的**节点数**上限（配置项 {@code testcase.suite.max-subtree-size}）。
     *
     * <p>⚠️ <strong>这条约束库层表达不了</strong>：SQL 约束限制不了「一次操作影响多少行」。
     * 目的是防止一次移动<strong>锁住整张表</strong> —— 移动要批量重写子树的
     * {@code path} / {@code depth}，上万节点时那条 UPDATE 会长时间持锁
     * （{@code 03-database-design.md} §11.1）。
     *
     * <p>⚠️ 计数口径是「**子树节点数，含被移动节点自己**」——
     * 不含自己的话，「移动一个 999 节点的叶子」与「移动一个 999 节点的根」会被当成同一件事。
     */
    public static final int DEFAULT_MAX_SUBTREE_SIZE = 1000;

    private final int maxDepth;

    private final int maxSubtreeSize;

    /**
     * 用配置值构造策略。
     *
     * <p><strong>注意与库层 CHECK 的耦合</strong>：{@code maxDepth} 必须与
     * {@code ck_test_suite_depth_range} 一致。把配置改成 5 而不同时新增迁移修改 CHECK，
     * 用户会看到「数据库约束违反」而不是「层级过深」。
     *
     * @param maxDepth 树深上限（{@code depth} 的最大值）
     */
    public TestSuiteHierarchyPolicy(int maxDepth) {
        this(maxDepth, DEFAULT_MAX_SUBTREE_SIZE);
    }

    /**
     * 用完整配置构造策略。
     *
     * @param maxDepth       树深上限（{@code depth} 的最大值）
     * @param maxSubtreeSize 一次移动允许影响的节点数上限（含被移动节点自己）
     */
    public TestSuiteHierarchyPolicy(int maxDepth, int maxSubtreeSize) {
        if (maxDepth < 0) {
            throw new IllegalArgumentException("树深上限不能为负数：" + maxDepth);
        }
        if (maxSubtreeSize <= 0) {
            throw new IllegalArgumentException("子树规模上限必须为正数：" + maxSubtreeSize);
        }
        this.maxDepth = maxDepth;
        this.maxSubtreeSize = maxSubtreeSize;
    }

    /**
     * 平台默认值构造（{@code maxDepth = 3}）。
     *
     * <p>供领域层单测与「配置尚不可用」的场景使用；生产装配走
     * {@link #TestSuiteHierarchyPolicy(int)} + M04 的两级配置。
     */
    public TestSuiteHierarchyPolicy() {
        this(DEFAULT_MAX_DEPTH);
    }

    /**
     * 校验「把 {@code moving} 移到 {@code newParentId} 下」是否合法。
     *
     * <p><strong>不抛异常</strong>，返回失败原因——多种失败对应多个错误码，
     * 见 {@link SuiteHierarchyCheckResult}。
     *
     * @param moving              被移动的套件
     * @param newParentId         新父 id；{@code null} 表示提升为根
     * @param newParent           新父套件；{@code newParentId} 为 {@code null} 时忽略
     * @param movingSubtreeHeight 被移动套件的子树高度（自己到最远后代的边数；无后代为 0）
     * @param movingSubtreeSize   被移动套件的子树**节点数，含自己**
     *                            （{@code 09-test-plan} 用例 45 的规模上限用）
     * @param sameNameSiblingExists 新父下（或根层级）是否已有同名套件（**排除自身**）
     * @return 校验结果
     */
    public SuiteHierarchyCheckResult checkMove(
            TestSuite moving,
            Long newParentId,
            TestSuite newParent,
            int movingSubtreeHeight,
            int movingSubtreeSize,
            boolean sameNameSiblingExists) {
        Objects.requireNonNull(moving, "被移动的套件不能为空");

        // ① 不能成为自己的父
        if (newParentId != null && newParentId.equals(moving.id())) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_PARENT_SELF, "不能把套件移到它自己下面");
        }

        // ①' **移动到当前父 = 无变化 → 拒绝**（`09-test-plan` 用例 43）。
        //     ⚠️ 不是幂等成功：允许它就会发一个「什么都没变」的域事件
        //     （`06-event-contract.md` §5.1「内容不变不发事件」），
        //     下游通知 / 审计 / 索引会收到一次没有信息量的变更。
        //     ⚠️ 根套件「移到根」同样是 no-change（两边都是 null），一并拒绝。
        if (Objects.equals(newParentId, moving.parentId())) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_MOVE_NO_CHANGE,
                    "套件已经在该父级下，无需移动");
        }

        // ①'' **子树规模上限**（`09-test-plan` 用例 45）—— 资源保护，早于其余校验。
        //      ⚠️ 库层表达不了这条：SQL 约束限制不了「一次操作影响多少行」。
        //      移动要批量重写子树 path/depth，上万节点时那条 UPDATE 会长时间持锁
        //      （`03-database-design.md` §11.1）。
        if (movingSubtreeSize > maxSubtreeSize) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_TOO_LARGE,
                    "移动的子树含 " + movingSubtreeSize + " 个套件，超过上限 "
                            + maxSubtreeSize + "，请分批调整");
        }

        // ② 新父不能在自己的子树内（环检测）。
        //    依赖 SuitePath 的尾斜杠语义：'/12/45/' 不是 '/12/450/' 的祖先
        if (newParent != null && moving.path().contains(newParent.path())) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_MOVE_INTO_DESCENDANT,
                    "不能把套件移到它自己的子套件下面（会形成环）");
        }

        // ③ 跨 M06 项目移动禁止
        if (newParent != null && moving.projectId() != newParent.projectId()) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_NOT_IN_SAME_PROJECT,
                    "套件必须与父套件属于同一个项目");
        }

        // ④ 跨测试项目移动禁止（M09 新增的一条）
        if (newParent != null && moving.testProjectId() != newParent.testProjectId()) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_NOT_IN_SAME_PROJECT,
                    "套件必须与父套件属于同一个测试项目");
        }

        // ⑤ 移动后的子树最深层不能超过上限
        int newDepth = newParent == null ? 0 : newParent.depth() + 1;
        if (newDepth > maxDepth) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_DEPTH_EXCEEDED,
                    "套件层级超过上限（最大深度 " + maxDepth + "）");
        }
        if (newDepth + movingSubtreeHeight > maxDepth) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_DEPTH_EXCEEDED,
                    "移动后子树最深层将超过上限（最大深度 " + maxDepth + "）");
        }

        // ⑥ 同一父下名称唯一（M09 新增的一条）
        if (sameNameSiblingExists) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_NAME_DUPLICATED, "同一层级下已存在同名套件");
        }

        return SuiteHierarchyCheckResult.pass(newDepth);
    }

    /**
     * 校验「创建子套件」是否合法（不涉及移动，因此没有环检测）。
     *
     * @param parent                父套件
     * @param childProjectId        子套件的 M06 项目
     * @param childTestProjectId    子套件的测试项目
     * @param sameNameSiblingExists 父下是否已有同名套件
     * @return 校验结果
     */
    public SuiteHierarchyCheckResult checkAttach(
            TestSuite parent,
            long childProjectId,
            long childTestProjectId,
            boolean sameNameSiblingExists) {
        Objects.requireNonNull(parent, "父套件不能为空");

        int newDepth = parent.depth() + 1;
        if (newDepth > maxDepth) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_DEPTH_EXCEEDED,
                    "套件层级超过上限（最大深度 " + maxDepth + "）");
        }
        if (parent.projectId() != childProjectId
                || parent.testProjectId() != childTestProjectId) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_NOT_IN_SAME_PROJECT,
                    "子套件必须与父套件属于同一个项目与测试项目");
        }
        if (sameNameSiblingExists) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_NAME_DUPLICATED, "同一层级下已存在同名套件");
        }
        return SuiteHierarchyCheckResult.pass(newDepth);
    }

    /**
     * 根层级创建时的深度校验。
     *
     * @param sameNameAtRootExists 根层级是否已有同名套件
     * @return 校验结果
     */
    public SuiteHierarchyCheckResult checkRoot(boolean sameNameAtRootExists) {
        if (sameNameAtRootExists) {
            return SuiteHierarchyCheckResult.fail(
                    TestCaseErrorCode.TEST_SUITE_NAME_DUPLICATED, "同一层级下已存在同名套件");
        }
        return SuiteHierarchyCheckResult.pass(0);
    }

    /**
     * 由父路径推导新路径。
     *
     * <p><strong>唯一的路径推导入口</strong>——调用方不得自己拼字符串，
     * 否则尾斜杠语义会有两处实现（而它是正确性的一部分）。
     *
     * @param parentPath 父路径；根层级传 {@code null}
     * @param id         套件标识
     * @return 新路径
     */
    public SuitePath pathFor(SuitePath parentPath, long id) {
        return SuitePath.childOf(parentPath, id);
    }

    /**
     * 树深上限（供一致性断言与前端提示使用）。
     *
     * @return 树深上限
     */
    public int maxDepth() {
        return maxDepth;
    }

    /**
     * 一次移动允许影响的节点数上限（供一致性断言与前端提示使用）。
     *
     * @return 子树规模上限
     */
    public int maxSubtreeSize() {
        return maxSubtreeSize;
    }
}
