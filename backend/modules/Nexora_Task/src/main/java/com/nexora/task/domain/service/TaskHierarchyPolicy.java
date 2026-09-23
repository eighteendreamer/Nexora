package com.nexora.task.domain.service;

import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.Task;
import java.util.Objects;

/**
 * 任务层级规则的<strong>唯一实现</strong>（自父 / 环 / 跨项目 / 树深 / 子树最深层）。
 *
 * <p><strong>为什么层级规则不在聚合里</strong>：任务是<strong>独立聚合</strong>，
 * 父子关系是<strong>聚合间引用</strong>。树的不变式（环、树深、同项目）需要同时看到
 * 「自己」与「父」，因此只能由领域服务在<strong>命令服务的事务内</strong>强制
 * （与 M07 的 {@code RequirementHierarchyPolicy} 同一论证）。
 *
 * <p><strong>六项校验与错误码</strong>（{@code 02-domain-model.md} §8.1）：
 *
 * <table border="1">
 *   <caption>校验与失败错误码</caption>
 *   <tr><th>#</th><th>校验</th><th>错误码</th></tr>
 *   <tr><td>1</td><td>父任务存在（同租户）—— 由调用方（仓储）先查，查不到直接抛</td>
 *       <td>{@code TASK_PARENT_NOT_FOUND}</td></tr>
 *   <tr><td>2</td><td>父任务不可见时视同不存在 —— 同上</td>
 *       <td>{@code TASK_PARENT_NOT_FOUND}</td></tr>
 *   <tr><td>3</td><td>父任务与子任务同项目</td><td>{@code TASK_PARENT_CROSS_PROJECT}</td></tr>
 *   <tr><td>4</td><td>父任务 ≠ 自身</td><td>{@code TASK_PARENT_SELF}</td></tr>
 *   <tr><td>5</td><td>不产生环</td><td>{@code TASK_PARENT_CYCLE}</td></tr>
 *   <tr><td>6</td><td>移动后的深度 ≤ {@code max-depth}（含整棵子树的深度增量）</td>
 *       <td>{@code TASK_DEPTH_EXCEEDED}</td></tr>
 * </table>
 *
 * <p><strong>第 5 项的判据（含一处对设计文档的纠正）</strong>：
 * 合法 ⇔ <strong>父任务不在本任务的子树内</strong>，即
 * {@code ! moving.path.contains(newParent.path)}。
 *
 * <p>{@code 02-domain-model.md} §8.1 第 5 项把判据写作
 * 「{@code ! parent.path.contains(this.path)}」——方向<strong>相反</strong>。
 * 按文档字面实现会：① 拒绝「把子任务提升到祖父之下」这类<strong>合法</strong>移动
 * （此时新父确实是自己的祖先）；② 放过「把任务移到自己后代之下」这个真正的环。
 * 本实现采用<strong>与 M07 的 {@code RequirementHierarchyPolicy} 一致的正确方向</strong>
 * （M07 写作 {@code moving.path().isAncestorOf(newParent.path())}）。
 * 该差异已记入实现报告。
 *
 * <p>用 {@link com.nexora.task.domain.model.TaskPath#contains}（{@code startsWith} +
 * <strong>尾斜杠</strong>）而不是字符串比较 —— 尾斜杠防 {@code /12/450/} 误判
 * （{@code 02-domain-model.md} §2.2.4）。
 *
 * <p><strong>两个派生值必须由调用方传入</strong>：{@code movingSubtreeHeight}
 * （被移动任务的子树高度）与父任务本身。库层<strong>没有</strong>
 * {@code descendant_count} 冗余列（派生计数会漂移），因此它们由仓储在事务内用
 * 子树查询得到，不能从聚合上「取」。
 *
 * <p><strong>没有「子任务数上限」</strong>：与 M07 不同，M08 的配置项里
 * <strong>没有</strong> {@code children.max-count}（{@code 03-database-design.md} §9），
 * 因此不做这一项校验。
 */
public class TaskHierarchyPolicy {

    /** 默认树深上限（配置项 {@code nexora.task.tree.max-depth}，03-database-design.md §9）。 */
    public static final int DEFAULT_MAX_DEPTH = 2;

    private final int maxDepth;

    /**
     * 用配置值构造策略。
     *
     * <p><strong>注意与库层 CHECK 的耦合</strong>：{@code maxDepth} 必须与
     * {@code ck_task_depth_range}（{@code depth BETWEEN 0 AND 2}）一致。
     * 把配置改成 3 而不同时新增迁移修改 CHECK，用户会看到「数据库约束违反」
     * 而不是「层级超限」（{@code 03-database-design.md} §9 的 D43）。
     *
     * @param maxDepth 树深上限（depth 的最大值）
     */
    public TaskHierarchyPolicy(int maxDepth) {
        if (maxDepth < 0) {
            throw new IllegalArgumentException("树深上限不能为负数：" + maxDepth);
        }
        this.maxDepth = maxDepth;
    }

    /**
     * 平台默认值构造（{@code maxDepth = 2}）。
     *
     * <p>供领域层的单测与「配置尚不可用」的场景使用；生产装配走
     * {@link #TaskHierarchyPolicy(int)} + M04 的两级配置。
     */
    public TaskHierarchyPolicy() {
        this(DEFAULT_MAX_DEPTH);
    }

    /**
     * 校验「把 {@code moving} 移到 {@code newParentId} 下」是否合法。
     *
     * <p><strong>不抛异常</strong>，返回失败原因——5 种失败对应 5 个错误码。
     *
     * @param moving              被移动的任务
     * @param newParentId         新父 id；{@code null} 表示提升为根
     * @param newParent           新父任务；{@code newParentId} 为 {@code null} 时忽略
     * @param movingSubtreeHeight 被移动任务的子树高度（自己到最远后代的边数；无后代为 0）
     * @return 校验结果
     */
    public TaskHierarchyCheckResult checkMove(
            Task moving, Long newParentId, Task newParent, int movingSubtreeHeight) {
        Objects.requireNonNull(moving, "被移动的任务不能为空");

        // ① 不能成为自己的父（对应 §8.1 第 4 项）
        if (newParentId != null && newParentId.equals(moving.id())) {
            return TaskHierarchyCheckResult.fail(
                    TaskErrorCode.TASK_PARENT_SELF, "不能把任务挂到自己下面");
        }

        // ② 新父不能在自己的子树内（环检测，对应 §8.1 第 5 项）。
        //    依赖 TaskPath.contains 的尾斜杠语义：'/12/45/' 不包含 '/12/450/'
        if (newParent != null && moving.path().contains(newParent.path())) {
            return TaskHierarchyCheckResult.fail(
                    TaskErrorCode.TASK_PARENT_CYCLE,
                    "不能把任务移到自己的子任务下面（会形成环）");
        }

        // ③ 跨项目移动禁止（对应 §8.1 第 3 项）
        if (newParent != null
                && !Objects.equals(moving.projectId(), newParent.projectId())) {
            return TaskHierarchyCheckResult.fail(
                    TaskErrorCode.TASK_PARENT_CROSS_PROJECT,
                    "父任务必须与子任务属于同一项目");
        }

        // ④ 树深不超过上限（对应 §8.1 第 6 项的前半）
        int newDepth = newParent == null ? 0 : newParent.depth() + 1;
        if (newDepth > maxDepth) {
            return TaskHierarchyCheckResult.fail(
                    TaskErrorCode.TASK_DEPTH_EXCEEDED, "任务层级超过上限 " + maxDepth);
        }

        // ⑤ 移动后的子树最深层不能超过上限（对应 §8.1 第 6 项的后半）。
        //    moving 自己可能是浅的，但它的后代会被一并下移。
        //    只检查 ④ 会让后代静默突破上限——手工测试通常只建一层，看不出来
        if (newDepth + movingSubtreeHeight > maxDepth) {
            return TaskHierarchyCheckResult.fail(
                    TaskErrorCode.TASK_DEPTH_EXCEEDED,
                    "移动后子树最深层将超过上限 " + maxDepth);
        }

        return TaskHierarchyCheckResult.pass(newDepth);
    }

    /**
     * 校验「在 {@code parent} 下创建子任务」是否合法（不涉及移动，因此没有环检测）。
     *
     * @param parent         父任务
     * @param childProjectId 子任务的项目 id（M08 恒非空）
     * @return 校验结果
     */
    public TaskHierarchyCheckResult checkAttach(Task parent, long childProjectId) {
        Objects.requireNonNull(parent, "父任务不能为空");
        if (parent.projectId() != childProjectId) {
            return TaskHierarchyCheckResult.fail(
                    TaskErrorCode.TASK_PARENT_CROSS_PROJECT,
                    "父任务必须与子任务属于同一项目");
        }
        int newDepth = parent.depth() + 1;
        if (newDepth > maxDepth) {
            return TaskHierarchyCheckResult.fail(
                    TaskErrorCode.TASK_DEPTH_EXCEEDED, "任务层级超过上限 " + maxDepth);
        }
        return TaskHierarchyCheckResult.pass(newDepth);
    }

    /**
     * 树深上限（供一致性断言与前端提示使用）。
     *
     * @return 树深上限
     */
    public int maxDepth() {
        return maxDepth;
    }
}
