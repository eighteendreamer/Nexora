package com.nexora.task.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.tree.MaterializedPaths;
import com.nexora.task.domain.TaskErrorCode;
import java.util.Objects;

/**
 * 任务物化路径（<strong>本模块最重要的值对象</strong>，与 M07 的
 * {@code RequirementPath} 同一形状）。
 *
 * <p>格式 {@code ^/(\d+/)+$}：<strong>首尾都有斜杠</strong>，末段是自身 id
 * （例：{@code id = 45} → {@code path = '/12/45/'}）。
 * 与 M02 的 {@code department.path}、M07 的 {@code requirement.path} 同一约定。
 *
 * <p>⚠️⚠️ <strong>形状规则（格式正则、尾斜杠、{@code depth} 推导、{@code /0/} 中间态）
 * 的「家」在 {@link MaterializedPaths}</strong>（{@code ROADMAP.md} §5.5 的 TD-1）——
 * 本类只保留<strong>领域名与领域错误码</strong>，形状运算一律委托，不再各写一份。
 * 曾踩过的两个坑（尾斜杠的失败方向、{@code depth} 差 1）的完整说明在那里。
 *
 * @param value 路径字符串
 */
public record TaskPath(String value) {

    /** 路径最大长度，与库层 {@code task.path varchar(512)} 一致。 */
    public static final int MAX_LENGTH = MaterializedPaths.MAX_LENGTH;

    /**
     * 构造路径并校验格式。
     *
     * @param value 路径字符串
     * @throws NexoraException 为空、超长或格式非法
     */
    public TaskPath {
        Objects.requireNonNull(value, "路径不可为空");
        if (!MaterializedPaths.isValid(value)) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID,
                    "物化路径格式非法：" + value + "（应为 /id/id/…/ 形式，首尾都有斜杠）");
        }
    }

    /**
     * 未持久化时的占位路径 {@code /0/}（中间态，见 {@link MaterializedPaths} 的类注释）。
     *
     * @return 占位路径
     */
    public static TaskPath placeholder() {
        return new TaskPath(MaterializedPaths.PLACEHOLDER);
    }

    /**
     * 是否为占位路径。
     *
     * <p>{@link Task} 用它区分「尚未回填」与「已回填」，
     * 从而只对后者强制「末段 = 自身 id」。
     *
     * @return 占位返回 {@code true}
     */
    public boolean isPlaceholder() {
        return MaterializedPaths.PLACEHOLDER.equals(value);
    }

    /**
     * 根任务路径：{@code /{自己id}/}。
     *
     * @param selfId 自身 id
     * @return 根路径
     */
    public static TaskPath root(long selfId) {
        return new TaskPath(MaterializedPaths.root(selfId));
    }

    /**
     * 子任务路径：父路径 + 自己 id + {@code /}。
     *
     * @param parentPath 父路径
     * @param selfId     自身 id
     * @return 子路径
     */
    public static TaskPath childOf(TaskPath parentPath, long selfId) {
        Objects.requireNonNull(parentPath, "父路径不可为空");
        return new TaskPath(MaterializedPaths.childOf(parentPath.value, selfId));
    }

    /**
     * 层级深度（0-based，<strong>根 = 0</strong>）。
     *
     * <p>⚠️ 这里曾写成「斜杠数 − 1」，后果见 {@link MaterializedPaths#depth} 的注释。
     *
     * @return 深度，根为 0
     */
    public int depth() {
        return MaterializedPaths.depth(value);
    }

    /**
     * 父路径（去掉最后一段）。根返回 {@code null}。
     *
     * @return 父路径
     */
    public TaskPath parentPath() {
        String parent = MaterializedPaths.parentOf(value);
        return parent == null ? null : new TaskPath(parent);
    }

    /**
     * 本路径是否包含（或等于）另一条路径——<strong>环检测用</strong>。
     *
     * <p>与 M07 的 {@code RequirementPath.isAncestorOf} 的差异：本方法
     * <strong>包含自身</strong>（{@code this.equals(other)} 返回 {@code true}），
     * 因为 {@code 02-domain-model.md} §8.1 第 5 项的判据写作
     * 「合法 ⇔ {@code !parent.path.contains(this.path)}」——把「父是自身」
     * 也当作「包含」而拒绝，与第 4 项（{@code TASK_PARENT_SELF}）互为补充。
     *
     * <p>⚠️ 两个语义都由 {@link MaterializedPaths} 提供，<strong>本类刻意选「含自身」那个</strong>。
     *
     * @param other 另一条路径
     * @return 包含或等于返回 {@code true}
     */
    public boolean contains(TaskPath other) {
        Objects.requireNonNull(other, "被比较的路径不可为空");
        return MaterializedPaths.isAncestorOrSelf(value, other.value);
    }

    /**
     * 子树前缀（<strong>就是自身</strong>，因为格式保证以 {@code /} 结尾）。
     *
     * <p>SQL 只做 {@code LIKE :prefix || '%'}，前缀字符串由本方法在
     * <strong>Java 里</strong>给出——「必须带尾斜杠」这条规则留在 Java 里可以写单测。
     *
     * @return 子树前缀
     */
    public String subtreePrefix() {
        return value;
    }

    /**
     * 相对路径（用于前缀替换：{@code newPrefix + relativeTo(oldPrefix)}）。
     *
     * @param ancestor 祖先路径
     * @return 相对部分
     * @throws IllegalArgumentException 本路径不在 {@code ancestor} 之下
     */
    public String relativeTo(TaskPath ancestor) {
        Objects.requireNonNull(ancestor, "祖先路径不可为空");
        return MaterializedPaths.relativeTo(ancestor.value, value);
    }

    /**
     * 路径的末段（自身 id 的字符串形式）；占位路径返回 {@code "0"}。
     *
     * @return 末段
     */
    public String lastSegment() {
        return MaterializedPaths.lastSegment(value);
    }
}
