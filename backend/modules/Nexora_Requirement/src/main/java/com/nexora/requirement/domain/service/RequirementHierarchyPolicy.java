package com.nexora.requirement.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementStatus;
import java.util.List;
import java.util.Objects;

/**
 * 需求层级规则的<strong>唯一实现</strong>（环检测 / 树深 / 跨项目 / 子数上限）。
 *
 * <p><strong>为什么层级规则不在聚合里</strong>：需求是<strong>独立聚合</strong>
 * （决策 D21），父子关系是<strong>聚合间引用</strong>。树的不变式（环、树深、同项目）
 * 需要同时看到「自己」与「父 / 子」，因此只能由领域服务在
 * <strong>命令服务的事务内</strong>强制。
 *
 * <table border="1">
 *   <caption>为什么树不独立成聚合</caption>
 *   <tr><th>论点</th><th>内容</th></tr>
 *   <tr><td>一致性边界会变得极大</td>
 *       <td>若树是聚合根，「加一个子需求」要加载整棵树（3 层 × 每层 100 个 = 最多 1 万条）</td></tr>
 *   <tr><td>树的移动是跨聚合操作</td>
 *       <td>「把需求 45 移到 78 下」要同时改 45 与它的全部后代，而每个后代可能
 *           同时被别的操作修改——锁范围会波及整棵树</td></tr>
 * </table>
 *
 * <p><strong>③ 与 ④ 的区别（一个容易漏的点）</strong>：
 *
 * <pre>
 * 场景：maxDepth = 2
 *   A (depth 0)
 *    └─ B (depth 1)
 *        └─ C (depth 2)
 *
 *   把 A 移到 B 下：
 *     ③ newDepth = B.depth + 1 = 2 ≤ 2        → 通过 ✅
 *     ④ subtreeHeight(A) = 2
 *        newDepth + subtreeHeight = 2 + 2 = 4 > 2 → 拒绝 ✅
 *     → 只检查 ③ 会让 C 变成 depth 4，**静默突破树深上限**
 * </pre>
 *
 * <p>「只校验被移动节点本身、忘了校验子树」是典型缺陷：它在手工测试里
 * <strong>看不出来</strong>（手工测试通常只建一层就移），只在「深层子树被移到深层位置」时暴露。
 *
 * <p><strong>两个派生值必须由调用方传入</strong>：
 * {@code newParentChildCount}（新父的现有子需求数）与 {@code movingSubtreeHeight}
 * （被移动节点的子树高度）。库层<strong>没有</strong>
 * {@code child_count} / {@code descendant_count} 冗余列（决策见
 * {@code 03-database-design.md} §3.2：派生计数会与真实数据漂移），
 * 因此它们由仓储在事务内用子查询 / 子树查询得到，不能从聚合上「取」。
 */
public class RequirementHierarchyPolicy {

    /** 默认树深上限（配置项 {@code requirement.tree.max-depth}，03-database-design.md §9）。 */
    public static final int DEFAULT_MAX_DEPTH = 2;

    /** 默认子需求数上限（配置项 {@code requirement.children.max-count}）。 */
    public static final int DEFAULT_MAX_CHILDREN = 100;

    private final int maxDepth;
    private final int maxChildren;

    /**
     * 用配置值构造策略。
     *
     * <p><strong>注意与库层 CHECK 的耦合</strong>：{@code maxDepth} 必须与
     * {@code ck_requirement_depth_range}（{@code depth BETWEEN 0 AND 2}）一致。
     * 把配置改成 3 而不同时新增迁移修改 CHECK，用户会看到「数据库约束违反」
     * 而不是「树深超限」（决策 D58）。
     *
     * @param maxDepth    树深上限（depth 的最大值）
     * @param maxChildren 单个父需求的子需求上限
     */
    public RequirementHierarchyPolicy(int maxDepth, int maxChildren) {
        if (maxDepth < 0) {
            throw new IllegalArgumentException("树深上限不能为负数：" + maxDepth);
        }
        if (maxChildren < 1) {
            throw new IllegalArgumentException("子需求上限必须为正数：" + maxChildren);
        }
        this.maxDepth = maxDepth;
        this.maxChildren = maxChildren;
    }

    /**
     * 平台默认值构造（{@code maxDepth = 2}、{@code maxChildren = 100}）。
     *
     * <p>供领域层的单测与「配置尚不可用」的场景使用；生产装配走
     * {@link #RequirementHierarchyPolicy(int, int)} + M04 的两级配置。
     */
    public RequirementHierarchyPolicy() {
        this(DEFAULT_MAX_DEPTH, DEFAULT_MAX_CHILDREN);
    }

    /**
     * 校验「把 {@code moving} 移到 {@code newParentId} 下」是否合法。
     *
     * <p><strong>不抛异常</strong>，返回失败原因——6 种失败对应 6 个错误码，
     * 见 {@link HierarchyCheckResult}。
     *
     * @param moving              被移动的需求
     * @param newParentId         新父 id；{@code null} 表示提升为根
     * @param newParent           新父需求；{@code newParentId} 为 {@code null} 时忽略
     * @param newParentChildCount 新父当前的子需求数（{@code newParent} 为 {@code null} 时忽略）
     * @param movingSubtreeHeight 被移动需求的子树高度（自己到最远后代的边数；无后代为 0）
     * @return 校验结果
     */
    public HierarchyCheckResult checkMove(
            Requirement moving,
            Long newParentId,
            Requirement newParent,
            int newParentChildCount,
            int movingSubtreeHeight) {
        Objects.requireNonNull(moving, "被移动的需求不能为空");

        // ① 不能成为自己的父
        if (newParentId != null && newParentId.equals(moving.id())) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_HIERARCHY_SELF_PARENT,
                    "不能把需求移到自己下面");
        }

        // ② 新父不能在自己的子树内（环检测）。
        //    依赖 RequirementPath.isAncestorOf 的尾斜杠语义：'/12/45/' 不是 '/12/450/' 的祖先
        if (newParent != null && moving.path().isAncestorOf(newParent.path())) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_HIERARCHY_CYCLE,
                    "不能把需求移到自己的子需求下面（会形成环）");
        }

        // ③ 树深不超过上限
        int newDepth = newParent == null ? 0 : newParent.depth() + 1;
        if (newDepth > maxDepth) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_TREE_DEPTH_EXCEEDED,
                    "树深超过上限 " + maxDepth);
        }

        // ④ 移动后的子树最深层不能超过上限（moving 自己可能是浅的，但它的后代会被一并下移）
        if (newDepth + movingSubtreeHeight > maxDepth) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_TREE_DEPTH_EXCEEDED,
                    "移动后子树最深层将超过上限 " + maxDepth);
        }

        // ⑤ 跨项目移动禁止（决策 D5）。
        //    注意：父与子都可能没有项目（DRAFT），此时两者相等（都 null）→ 放行
        if (newParent != null
                && !Objects.equals(moving.projectId(), newParent.projectId())) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_HIERARCHY_CROSS_PROJECT,
                    "子需求必须与父需求属于同一项目");
        }

        // ⑥ 新父的子需求数不超上限
        if (newParent != null && newParentChildCount >= maxChildren) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_CHILDREN_LIMIT_EXCEEDED,
                    "父需求的子需求数已达上限 " + maxChildren);
        }

        return HierarchyCheckResult.pass(newDepth);
    }

    /**
     * 校验「创建子需求」是否合法（不涉及移动，因此没有环检测）。
     *
     * @param parent        父需求
     * @param childProjectId 子需求的 {@code projectId}，可为 {@code null}
     * @param parentChildCount 父当前的子需求数
     * @return 校验结果
     */
    public HierarchyCheckResult checkAttach(
            Requirement parent, Long childProjectId, int parentChildCount) {
        Objects.requireNonNull(parent, "父需求不能为空");
        int newDepth = parent.depth() + 1;
        if (newDepth > maxDepth) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_TREE_DEPTH_EXCEEDED,
                    "树深超过上限 " + maxDepth);
        }
        if (!Objects.equals(childProjectId, parent.projectId())) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_HIERARCHY_CROSS_PROJECT,
                    "子需求必须与父需求属于同一项目");
        }
        if (parentChildCount >= maxChildren) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_CHILDREN_LIMIT_EXCEEDED,
                    "父需求的子需求数已达上限 " + maxChildren);
        }
        return HierarchyCheckResult.pass(newDepth);
    }

    /**
     * 校验「完成父需求」时所有子需求是否都已终态。
     *
     * <p><strong>本方法抛异常而不是返回结果</strong>：只有一种失败原因、一个错误码，
     * 结果对象在这里没有价值。它与 {@link #checkMove} 的差异是刻意的。
     *
     * <p>与 {@code 01-module-design.md} §4.3.5 一致：状态变更<strong>不级联</strong>，
     * 「父 DONE 而子未完成」在语义上矛盾，因此<strong>拒绝完成父</strong>，
     * 而不是「强制把子改成 DONE」。这是唯一的状态级联约束，方向是「不允许完成」。
     *
     * @param children 直接子需求
     * @throws NexoraException 存在未完成且未取消的子需求
     */
    public void requireChildrenDone(List<Requirement> children) {
        List<Requirement> notDone = children.stream()
                .filter(c -> c.status() != RequirementStatus.DONE
                        && c.status() != RequirementStatus.CANCELLED)
                .toList();
        if (!notDone.isEmpty()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CHILDREN_NOT_DONE,
                    "还有 " + notDone.size() + " 个子需求未完成或未取消");
        }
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
     * 子需求数上限。
     *
     * @return 子需求数上限
     */
    public int maxChildren() {
        return maxChildren;
    }
}
